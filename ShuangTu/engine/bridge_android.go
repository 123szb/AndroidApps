package main

/*
#cgo LDFLAGS: -landroid
#include <stdlib.h>
#include <android/multinetwork.h>
int ask_android(long long handle,void* input,int n,void* output);
*/
import "C"

import (
	"context"
	"errors"
	"golang.org/x/sys/unix"
	"net"
	"net/netip"
	"os"
	"sync"
	"sync/atomic"
	"syscall"
	"time"
	"unsafe"
)

var guard sync.Mutex
var current *router

type path struct {
	handle int64
	first  bool
}

var route atomic.Pointer[path]

//export startRelay
func startRelay(fd C.int, handle C.longlong, video C.int, limit C.longlong) C.int {
	guard.Lock()
	defer guard.Unlock()
	if current != nil {
		return 0
	}
	dup, err := unix.Dup(int(fd))
	if err != nil {
		return 0
	}
	unix.CloseOnExec(dup)
	if unix.SetNonblock(dup, true) != nil {
		unix.Close(dup)
		return 0
	}
	file := os.NewFile(uintptr(dup), "vpn-tun")
	route.Store(&path{})
	dial := func(ctx context.Context, proto string, addr netip.AddrPort, permitted bool) (net.Conn, bool, error) {
		p := route.Load()
		attempt := func(ctx context.Context, wifi bool) (net.Conn, error) {
			h := handle
			if !wifi {
				h = C.longlong(p.handle)
			}
			d := &net.Dialer{Control: func(_, _ string, c syscall.RawConn) error {
				var bindErr error
				err := c.Control(func(n uintptr) {
					if C.android_setsocknetwork(C.net_handle_t(h), C.int(n)) != 0 {
						bindErr = errors.New("network unavailable")
					}
				})
				if err != nil {
					return err
				}
				return bindErr
			}}
			return d.DialContext(ctx, proto, addr.String())
		}
		return choose(ctx, attempt, permitted && p.handle != 0, p.first, video != 0 && proto == "tcp", 180*time.Millisecond)
	}
	dns := func(msg []byte) []byte {
		if len(msg) == 0 {
			return nil
		}
		answer := make([]byte, 65535)
		n := int(C.ask_android(handle, unsafe.Pointer(&msg[0]), C.int(len(msg)), unsafe.Pointer(&answer[0])))
		if n <= 0 {
			return nil
		}
		return answer[:n]
	}
	r, e := newRouter(file, dial, dns, int64(limit))
	if e != nil {
		return 0
	}
	current = r
	return 1
}

//export updatePath
func updatePath(h C.longlong, first C.int) { route.Store(&path{int64(h), first != 0}) }

//export readRelay
func readRelay(out *C.longlong, finish C.int) {
	guard.Lock()
	defer guard.Unlock()
	v := unsafe.Slice(out, 4)
	clear(v)
	r := current
	if r == nil {
		v[1] = 1
		return
	}
	if finish != 0 {
		r.close()
		current = nil
	}
	if r.failed.Load() {
		v[1] = 1
	}
	if !r.canMobile() || r.denied.Load() > 0 {
		v[0] = 1
	}
	cell, wifi := r.usage.take()
	v[2] = C.longlong(cell)
	v[3] = C.longlong(wifi)
}
