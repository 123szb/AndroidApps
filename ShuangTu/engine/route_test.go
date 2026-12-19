package main

import (
	"context"
	"net"
	"sync/atomic"
	"testing"
	"time"
)

func TestChoice(t *testing.T) {
	for _, tt := range []struct{ enabled, first, race, slow, fail, wantWifi bool }{
		{false, true, true, false, false, true}, {true, false, true, false, false, true},
		{true, false, true, true, false, false}, {true, false, true, false, true, false},
		{true, true, false, false, false, false}, {true, true, false, false, true, true},
	} {
		var count atomic.Int32
		c, w, e := choose(context.Background(), func(ctx context.Context, wifi bool) (net.Conn, error) {
			if !wifi {
				count.Add(1)
			}
			if tt.fail && wifi != tt.first {
				return nil, errUnavailable
			}
			if tt.slow && wifi {
				<-ctx.Done()
				return nil, ctx.Err()
			}
			a, b := net.Pipe()
			b.Close()
			return a, nil
		}, tt.enabled, tt.first, tt.race, time.Millisecond*20)
		if e != nil || w != tt.wantWifi || !tt.enabled && count.Load() != 0 {
			t.Fatal(tt, e, w)
		}
		c.Close()
	}
}
func TestCap(t *testing.T) {
	var m meter
	m.limit.Store(10)
	if m.reserve(false, false, 8) != 8 || m.reserve(false, false, 3) != 0 || m.reserve(false, true, 4) != 2 || m.canMobile() || m.reserve(true, true, 100) != 100 {
		t.Fatal("cap")
	}
}
