package main

/*
#cgo LDFLAGS: -landroid
#include <stdlib.h>
#include <android/multinetwork.h>
int ask_android(long long handle,void* input,int n,void* output);
int owner_slot(int proto,void* source,int sourceport,void* dest,int destport,int length);
*/
import "C"

import (
	"context"
	"errors"
	"golang.org/x/sys/unix"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"net"
	"net/netip"
	"os"
	"sync"
	"syscall"
	"unsafe"
)

var guard sync.Mutex
var current *router

//export startRelay
func startRelay(fd C.int, handle C.longlong, slots C.int, allowUnknown C.int, prefer C.int, limit C.longlong) C.int {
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
	// Only allowlisted clients enter TUN. The service's own sockets are excluded,
	// and bound to the chosen physical network so they cannot migrate to mobile.
	d := &net.Dialer{Control: func(_, _ string, c syscall.RawConn) error {
		var bindErr error
		err := c.Control(func(n uintptr) {
			if C.android_setsocknetwork(C.net_handle_t(handle), C.int(n)) != 0 {
				bindErr = errors.New("network unavailable")
			}
		})
		if err != nil {
			return err
		}
		return bindErr
	}}
	dial := func(ctx context.Context, proto string, addr netip.AddrPort) (net.Conn, error) {
		return d.DialContext(ctx, proto, addr.String())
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
	owner := func(id stack.TransportEndpointID, tcp bool) (int, bool) {
		src, dst := id.RemoteAddress.AsSlice(), id.LocalAddress.AsSlice()
		if len(src) != len(dst) || len(src) == 0 {
			return 0, false
		}
		proto := 17
		if tcp {
			proto = 6
		}
		slot := int(C.owner_slot(C.int(proto), unsafe.Pointer(&src[0]), C.int(id.RemotePort), unsafe.Pointer(&dst[0]), C.int(id.LocalPort), C.int(len(src))))
		if slot < 0 {
			return -slot, false
		}
		return slot, slot > 0 || allowUnknown != 0
	}
	r, e := newRouter(file, dial, dns, owner, int(slots), prefer != 0, int64(limit))
	if e != nil {
		return 0
	}
	current = r
	return 1
}

//export readRelay
func readRelay(out *C.longlong, length C.int, finish C.int, reset C.longlong) {
	guard.Lock()
	defer guard.Unlock()
	values := unsafe.Slice(out, int(length))
	clear(values)
	r := current
	if r == nil || len(values) != 2+2*len(r.apps) {
		values[1] = 1
		return
	}
	if finish != 0 {
		r.close()
		current = nil
	}
	values[0] = C.longlong(r.denied.Load())
	for i := range r.apps {
		four, six := r.apps[i].take()
		values[2+i*2], values[3+i*2] = C.longlong(four), C.longlong(six)
	}
	if r.failed.Load() {
		values[1] = 1
	}
	if reset >= -1 {
		r.v4.Store(0)
		r.denied.Store(0)
		r.limit.Store(int64(reset))
	}
}
