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
	mobile, denied atomic.Int64
	limit          atomic.Int64 // -1 means unlimited; 0 means exhausted
}

type usage struct {
	cell, wifi atomic.Int64
}

func (u *usage) sent(wifi bool, n int) {
	if wifi {
		u.wifi.Add(int64(n))
	} else {
		u.cell.Add(int64(n))
	}
}

func (u *usage) take() (int64, int64) {
	return u.cell.Swap(0), u.wifi.Swap(0)
}

func (m *meter) canMobile() bool {
	limit := m.limit.Load()
	return limit < 0 || m.mobile.Load() < limit
}

// Reserve before forwarding. Concurrent connections share a single session allowance.
func (m *meter) reserve(wifi, stream bool, n int) int {
	if wifi {
		return n
	}
	for {
		before, limit := m.mobile.Load(), m.limit.Load()
		granted := n
		if limit >= 0 && before+int64(n) > limit {
			if !stream || before >= limit {
				m.denied.Add(1)
				return 0
			}
			granted = int(limit - before)
		}
		if m.mobile.CompareAndSwap(before, before+int64(granted)) {
			if granted < n {
				m.denied.Add(1)
			}
			return granted
		}
	}
}
func (m *meter) refund(wifi bool, n int) {
	if !wifi {
		m.mobile.Add(-int64(n))
	}
}

type connector func(context.Context, string, netip.AddrPort, bool) (net.Conn, bool, error)

var errUnavailable = errors.New("no permitted route")

// Only TCP handshakes race. Payload is sent exactly once, after choosing a socket.
// For UDP, including QUIC, we never replay a datagram onto another path.
func choose(ctx context.Context, try func(context.Context, bool) (net.Conn, error), mobile, preferCell, race bool, delay time.Duration) (net.Conn, bool, error) {
	if !mobile {
		c, e := try(ctx, true)
		return c, true, e
	}
	if !race {
		c, e := try(ctx, !preferCell)
		if e == nil {
			return c, !preferCell, nil
		}
		c, e = try(ctx, preferCell)
		return c, preferCell, e
	}
	child, cancel := context.WithCancel(ctx)
	defer cancel()
	type attempt struct {
		c    net.Conn
		wifi bool
	}
	done := make(chan attempt)
	start := func(wifi bool) {
		c, _ := try(child, wifi)
		select {
		case done <- attempt{c, wifi}:
		case <-child.Done():
			if c != nil {
				c.Close()
			}
		}
	}
	go start(!preferCell)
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
				go start(preferCell)
			}
		case result := <-done:
			if result.c != nil {
				return result.c, result.wifi, nil
			}
			failed++
			if !fallback {
				fallback = true
				go start(preferCell)
			}
		}
	}
	return nil, false, errUnavailable
}
