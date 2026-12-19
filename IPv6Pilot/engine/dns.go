package main

import (
	"encoding/binary"
	"golang.org/x/net/dns/dnsmessage"
	"io"
	"math/rand/v2"
	"net"
	"net/netip"
	"sync"
	"time"
)

// Keep 198.18.0.0/16 available for networks with their own DNS mapping.
var aliasRange = netip.MustParsePrefix("198.19.0.0/16")
var localDNS = netip.MustParseAddr("10.83.0.2")

type record struct {
	dst   destination
	until time.Time
}
type aliases struct {
	mu      sync.Mutex
	next    uint32
	records map[netip.Addr]record
	current map[destination]netip.Addr
}

func newAliases() *aliases {
	return &aliases{next: rand.Uint32(), records: make(map[netip.Addr]record), current: make(map[destination]netip.Addr)}
}

// Each synthetic address represents one exact pair of answers. Never infer a
// hostname from a shared CDN address, and never forward a stale alias as IPv4.
func (a *aliases) put(d destination, seconds uint32) netip.Addr {
	a.mu.Lock()
	defer a.mu.Unlock()
	now := time.Now()
	ip, found := a.current[d]
	if !found {
		if len(a.records) >= 8192 {
			for addr, r := range a.records {
				if now.After(r.until) {
					delete(a.records, addr)
					delete(a.current, r.dst)
				}
			}
			if len(a.records) >= 8192 {
				return netip.Addr{}
			}
		}
		for {
			a.next++
			ip = netip.AddrFrom4([4]byte{198, 19, byte(a.next >> 8), byte(a.next)})
			if _, exists := a.records[ip]; !exists {
				break
			}
		}
		a.current[d] = ip
	}
	a.records[ip] = record{d, now.Add(time.Duration(seconds) * time.Second)}
	return ip
}
func (a *aliases) route(addr netip.Addr) destination {
	addr = addr.Unmap()
	if !addr.IsGlobalUnicast() {
		return destination{}
	}
	if addr.Is6() {
		return destination{six: addr}
	}
	if !aliasRange.Contains(addr) {
		return destination{four: addr}
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	r := a.records[addr]
	if time.Now().After(r.until) {
		return destination{}
	}
	return r.dst
}

type resolver func([]byte) []byte

func dnsFailure(q []byte) []byte {
	if len(q) < 12 {
		return nil
	}
	h := dnsmessage.Header{ID: binary.BigEndian.Uint16(q), Response: true, RecursionAvailable: true, RCode: dnsmessage.RCodeServerFailure}
	answer, _ := (&dnsmessage.Message{Header: h}).Pack()
	return answer
}

// Relay raw DNS via Android's physical network. For a dual-stack domain,
// replace only the A answers delivered to the managed apps, never AAAA.
// Preserve single-stack, local, signed and unrecognized answers unchanged.
func (a *aliases) answer(raw []byte, resolve resolver, prefer bool) []byte {
	var q dnsmessage.Message
	if q.Unpack(raw) != nil || q.Response || len(q.Questions) != 1 {
		return dnsFailure(raw)
	}
	question := q.Questions[0]
	if !prefer || question.Type != dnsmessage.TypeA || question.Class != dnsmessage.ClassINET || q.AuthenticData || q.CheckingDisabled {
		if r := resolve(raw); len(r) > 0 {
			return r
		}
		return dnsFailure(raw)
	}
	for _, x := range q.Additionals {
		if x.Header.Type != dnsmessage.TypeOPT || (x.Header.TTL&0x8000) != 0 {
			if r := resolve(raw); len(r) > 0 {
				return r
			}
			return dnsFailure(raw)
		}
	}
	var other = q
	other.Questions = append([]dnsmessage.Question(nil), q.Questions...)
	other.Questions[0].Type = dnsmessage.TypeAAAA
	other.ID++
	q6, _ := other.Pack()
	v6 := make(chan []byte, 1)
	go func() { v6 <- resolve(q6) }()
	r4 := resolve(raw)
	if len(r4) == 0 {
		return dnsFailure(raw)
	}
	var m4, m6 dnsmessage.Message
	if m4.Unpack(r4) != nil || m4.ID != q.ID || !m4.Response || m4.Truncated || m4.AuthenticData || m4.RCode != 0 || len(m4.Answers) == 0 {
		return r4
	}
	select {
	case r6 := <-v6:
		if m6.Unpack(r6) != nil || m6.ID != other.ID || !m6.Response || m6.Truncated || m6.RCode != 0 {
			return r4
		}
	case <-time.After(180 * time.Millisecond):
		return r4
	}
	var six netip.Addr
	var ttl uint32 = 60
	for _, ans := range m6.Answers {
		if v, ok := ans.Body.(*dnsmessage.AAAAResource); ok {
			ip := netip.AddrFrom16(v.AAAA)
			if !ip.Is4In6() && ip.IsGlobalUnicast() && !ip.IsPrivate() {
				six = ip
				ttl = min(ttl, ans.Header.TTL)
				break
			}
		}
	}
	if !six.IsValid() || ttl == 0 {
		return r4
	}
	for i := range m4.Answers {
		rr := &m4.Answers[i]
		if _, ok := rr.Body.(*dnsmessage.CNAMEResource); ok {
			continue
		}
		v, ok := rr.Body.(*dnsmessage.AResource)
		if !ok {
			return r4
		}
		four := netip.AddrFrom4(v.A)
		if !four.IsGlobalUnicast() || four.IsPrivate() || aliasRange.Contains(four) || rr.Header.TTL == 0 {
			return r4
		}
		rr.Header.TTL = min(ttl, rr.Header.TTL)
		temp := a.put(destination{six, four}, rr.Header.TTL+30)
		if !temp.IsValid() {
			return r4
		}
		v.A = temp.As4()
	}
	m4.Authorities = nil
	m4.Additionals = nil
	if buf, e := m4.Pack(); e == nil && len(buf) <= max(512, len(r4)) {
		return buf
	}
	return r4
}

func (r *router) serveDNS(conn net.Conn, tcp bool) {
	defer conn.Close()
	buf := make([]byte, 65535)
	for {
		conn.SetDeadline(time.Now().Add(10 * time.Second))
		var n int
		var err error
		if tcp {
			if _, err = io.ReadFull(conn, buf[:2]); err != nil {
				return
			}
			n = int(binary.BigEndian.Uint16(buf))
			_, err = io.ReadFull(conn, buf[:n])
		} else {
			n, err = conn.Read(buf)
		}
		if err != nil || n < 12 {
			return
		}
		res := r.names.answer(buf[:n], r.resolve, r.prefer)
		if tcp {
			res = append(binary.BigEndian.AppendUint16(nil, uint16(len(res))), res...)
		}
		if _, err = conn.Write(res); err != nil {
			return
		}
	}
}
