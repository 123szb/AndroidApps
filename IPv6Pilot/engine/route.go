package main

import (
	"context"
	"errors"
	"net"
	"net/netip"
	"sync/atomic"
	"time"
)

// The quota reserves bytes before a write. The per-app counters below only
// record bytes which actually made it through the write.
type meter struct {
	v4, denied atomic.Int64
	limit      atomic.Int64 // -1 means unlimited; 0 means exhausted
}

type usage struct {
	four, six atomic.Int64
}

func (u *usage) sent(six bool, n int) {
	if six {
		u.six.Add(int64(n))
	} else {
		u.four.Add(int64(n))
	}
}

func (u *usage) take() (int64, int64) {
	return u.four.Swap(0), u.six.Swap(0)
}

func (m *meter) can4() bool {
	limit := m.limit.Load()
	return limit < 0 || m.v4.Load() < limit
}

// Reserve before forwarding. Concurrent connections share a single daily allowance.
func (m *meter) reserve(v6, stream bool, n int) int {
	if v6 {
		return n
	}
	for {
		before, limit := m.v4.Load(), m.limit.Load()
		granted := n
		if limit >= 0 && before+int64(n) > limit {
			if !stream || before >= limit {
				m.denied.Add(1)
				return 0
			}
			granted = int(limit - before)
		}
		if m.v4.CompareAndSwap(before, before+int64(granted)) {
			if granted < n {
				m.denied.Add(1)
			}
			return granted
		}
	}
}
func (m *meter) refund(v6 bool, n int) {
	if !v6 {
		m.v4.Add(-int64(n))
	}
}

type destination struct{ six, four netip.Addr }

type connector func(context.Context, string, netip.AddrPort) (net.Conn, error)

var errUnavailable = errors.New("no permitted route")

// Only TCP handshakes race. Payload is sent exactly once, after choosing a socket.
// For UDP, including QUIC, we never replay a datagram onto another path.
func connect(ctx context.Context, dial connector, network string, dst destination, port uint16, allow4 bool, delay time.Duration) (net.Conn, bool, error) {
	if !allow4 {
		dst.four = netip.Addr{}
	}
	if !dst.six.IsValid() && !dst.four.IsValid() {
		return nil, false, errUnavailable
	}
	try := func(ctx context.Context, addr netip.Addr) (net.Conn, error) {
		return dial(ctx, network, netip.AddrPortFrom(addr, port))
	}
	if !dst.six.IsValid() {
		c, e := try(ctx, dst.four)
		return c, false, e
	}
	if !dst.four.IsValid() || network == "udp" {
		c, e := try(ctx, dst.six)
		if e != nil && dst.four.IsValid() {
			c, e = try(ctx, dst.four)
			return c, false, e
		}
		return c, true, e
	}
	child, cancel := context.WithCancel(ctx)
	defer cancel()
	type attempt struct {
		c   net.Conn
		six bool
	}
	done := make(chan attempt)
	start := func(ip netip.Addr) {
		c, _ := try(child, ip)
		select {
		case done <- attempt{c, ip.Is6()}:
		case <-child.Done():
			if c != nil {
				c.Close()
			}
		}
	}
	go start(dst.six)
	timer := time.NewTimer(delay)
	defer timer.Stop()
	var fallback bool
	failed := 0
	for failed < 2 {
		select {
		case <-ctx.Done():
			return nil, false, ctx.Err()
		case <-timer.C:
			if !fallback {
				fallback = true
				go start(dst.four)
			}
		case result := <-done:
			if result.c != nil {
				return result.c, result.six, nil
			}
			failed++
			if !fallback {
				fallback = true
				go start(dst.four)
			}
		}
	}
	return nil, false, errUnavailable
}
