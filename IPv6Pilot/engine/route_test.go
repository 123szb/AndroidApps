package main

import (
	"context"
	"errors"
	"net"
	"net/netip"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"golang.org/x/net/dns/dnsmessage"
)

var (
	test4 = netip.MustParseAddr("192.0.2.15")
	test6 = netip.MustParseAddr("2001:db8::25")
	pair  = destination{test6, test4}
)

func queryA() []byte {
	q := dnsmessage.Message{Header: dnsmessage.Header{ID: 89, RecursionDesired: true}, Questions: []dnsmessage.Question{
		{Name: dnsmessage.MustNewName("video.test."), Type: dnsmessage.TypeA, Class: dnsmessage.ClassINET}}}
	raw, _ := q.Pack()
	return raw
}

// The same interface is used for Wi-Fi DNS in the Android build.
func fixture(dst destination) resolver {
	return func(query []byte) []byte {
		var msg dnsmessage.Message
		if msg.Unpack(query) != nil {
			return nil
		}
		q := msg.Questions[0]
		msg.Response = true
		h := dnsmessage.ResourceHeader{Name: q.Name, Type: q.Type, Class: q.Class, TTL: 120}
		if q.Type == dnsmessage.TypeA && dst.four.IsValid() {
			msg.Answers = []dnsmessage.Resource{{Header: h, Body: &dnsmessage.AResource{A: dst.four.As4()}}}
		}
		if q.Type == dnsmessage.TypeAAAA && dst.six.IsValid() {
			msg.Answers = []dnsmessage.Resource{{Header: h, Body: &dnsmessage.AAAAResource{AAAA: dst.six.As16()}}}
		}
		buf, _ := msg.Pack()
		return buf
	}
}
func lookup(t *testing.T, a *aliases, ips destination, prefer bool) netip.Addr {
	t.Helper()
	res := a.answer(queryA(), fixture(ips), prefer)
	var reply dnsmessage.Message
	if reply.Unpack(res) != nil || len(reply.Answers) != 1 || reply.ID != 89 || !reply.Response {
		t.Fatal("invalid DNS response")
	}
	return netip.AddrFrom4(reply.Answers[0].Body.(*dnsmessage.AResource).A)
}

func TestDNSPairingAndExpiry(t *testing.T) {
	a := newAliases()
	addr := lookup(t, a, pair, true)
	if !aliasRange.Contains(addr) || a.route(addr) != pair {
		t.Fatal("dual-stack answer lost")
	}
	// An identical IPv4 address on another hostname must not inherit this AAAA.
	second := destination{netip.MustParseAddr("2001:db8::ab"), test4}
	if a.route(lookup(t, a, second, true)) != second || a.route(addr) != pair {
		t.Fatal("shared IPv4 conflict")
	}
	a.records[addr] = record{pair, time.Now().Add(-time.Second)}
	if a.route(addr) != (destination{}) {
		t.Fatal("stale alias was routed")
	}
	for _, four := range []string{"192.0.2.12", "10.0.2.2", "198.18.0.28"} {
		ip := netip.MustParseAddr(four)
		if got := a.route(lookup(t, a, destination{four: ip}, true)); got.four != ip || got.six.IsValid() {
			t.Fatal(got)
		}
	}
	if got := lookup(t, a, pair, false); got != test4 {
		t.Fatal("unexpected alias in compatibility mode")
	}
	if got := lookup(t, a, destination{test6, netip.MustParseAddr("10.0.2.2")}, true); got.String() != "10.0.2.2" {
		t.Fatal("private address replaced")
	}
}

func TestDNSAndRealLoopback(t *testing.T) {
	a := newAliases()
	dst := a.route(lookup(t, a, pair, true))
	for _, test := range []struct {
		name                         string
		fail6, allow4, want6, wantOK bool
	}{
		{"IPv6_first", false, true, true, true},
		{"IPv4_fallback", true, true, false, true},
		{"strict_no_IPv4", true, false, false, false},
	} {
		t.Run(test.name, func(t *testing.T) {
			tcp4, e := net.Listen("tcp4", "127.0.0.1:0")
			if e != nil {
				t.Fatal(e)
			}
			defer tcp4.Close()
			tcp6, e := net.Listen("tcp6", "[::1]:0")
			if e != nil {
				t.Fatal(e)
			}
			defer tcp6.Close()
			var called4 atomic.Bool
			dial := func(c context.Context, p string, remote netip.AddrPort) (net.Conn, error) {
				target := tcp6
				if remote.Addr() == test4 {
					called4.Store(true)
					target = tcp4
				} else if remote.Addr() != test6 || test.fail6 {
					return nil, errors.New("test IPv6 unavailable")
				}
				return new(net.Dialer).DialContext(c, p, target.Addr().String())
			}
			c, six, e := connect(context.Background(), dial, "tcp", dst, 443, test.allow4, 200*time.Millisecond)
			if c != nil {
				defer c.Close()
			}
			if (e == nil) != test.wantOK || test.wantOK && test.want6 != six || called4.Load() != (test.wantOK && !test.want6) {
				t.Fatalf("wrong route six=%v err=%v", six, e)
			}
		})
	}
}
func TestSlowIPv6(t *testing.T) {
	stop := make(chan struct{})
	dial := func(ctx context.Context, _ string, ip netip.AddrPort) (net.Conn, error) {
		if ip.Addr().Is6() {
			<-ctx.Done()
			close(stop)
			return nil, ctx.Err()
		}
		c, b := net.Pipe()
		b.Close()
		return c, nil
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Second)
	defer cancel()
	c, six, e := connect(ctx, dial, "tcp", pair, 443, true, 20*time.Millisecond)
	if e != nil || six {
		t.Fatalf("no fallback: %v", e)
	}
	c.Close()
	select {
	case <-stop:
	case <-ctx.Done():
		t.Fatal("unused handshake leaked")
	}
}
func TestConcurrentLimit(t *testing.T) {
	var m meter
	m.limit.Store(100001)
	var actual atomic.Int64
	var wg sync.WaitGroup
	for i := 0; i < 80; i++ {
		wg.Add(1)
		go func() { defer wg.Done(); actual.Add(int64(m.reserve(false, true, 8192))) }()
	}
	wg.Wait()
	if m.can4() || actual.Load() != 100001 || m.v4.Load() != 100001 {
		t.Fatal(m.v4.Load(), actual.Load())
	}
	if m.reserve(true, false, 37) != 37 {
		t.Fatal("IPv6 blocked at IPv4 quota")
	}
	m.limit.Store(100005)
	if m.reserve(false, false, 6) != 0 || m.reserve(false, false, 4) != 4 {
		t.Fatal("UDP must be indivisible")
	}
}

func TestPerAppCounters(t *testing.T) {
	var counters [3]usage // unknown, first app, second app
	var wg sync.WaitGroup
	for j := 0; j < 32; j++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for i := 0; i < 500; i++ {
				counters[1].sent(false, 4)
				counters[1].sent(true, 7)
				counters[2].sent(true, 9)
			}
		}()
	}
	wg.Wait()
	for i, want := range [][2]int64{{0, 0}, {64000, 112000}, {0, 144000}} {
		four, six := counters[i].take()
		if four != want[0] || six != want[1] {
			t.Fatalf("slot %d: IPv4=%d, IPv6=%d, want %v", i, four, six, want)
		}
		if four, six = counters[i].take(); four != 0 || six != 0 {
			t.Fatal("previous sample counted twice")
		}
	}
}
