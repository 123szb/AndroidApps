package main

import (
	"context"
	"errors"
	"io"
	"net"
	"net/netip"
	"os"
	"sync"
	"sync/atomic"
	"time"

	"gvisor.dev/gvisor/pkg/buffer"
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/header"
	"gvisor.dev/gvisor/pkg/tcpip/link/channel"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv4"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv6"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
	"gvisor.dev/gvisor/pkg/waiter"
)

// A connection is attributed once using its original tuple, before DNS
// substitution. The selected upstream socket decides the actual IP family.
type policy func(stack.TransportEndpointID, bool) (int, bool)
type router struct {
	ctx     context.Context
	stop    context.CancelFunc
	stack   *stack.Stack
	link    *channel.Endpoint
	tun     *os.File
	names   *aliases
	prefer  bool
	owner   policy
	apps    []usage
	resolve resolver
	dial    connector
	meter
	failed atomic.Bool
	active chan struct{}
	loops  sync.WaitGroup
}

func newRouter(tun *os.File, dial connector, resolve resolver, owner policy, appSlots int, prefer bool, limit int64) (*router, error) {
	ctx, cancel := context.WithCancel(context.Background())
	r := &router{ctx: ctx, stop: cancel, tun: tun, names: newAliases(), dial: dial, resolve: resolve, owner: owner, apps: make([]usage, appSlots), prefer: prefer, active: make(chan struct{}, 384)}
	r.limit.Store(limit)
	s := stack.New(stack.Options{NetworkProtocols: []stack.NetworkProtocolFactory{ipv4.NewProtocol, ipv6.NewProtocol}, TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocol, udp.NewProtocol}})
	r.stack = s
	r.link = channel.New(512, 1500, "")
	const nic tcpip.NICID = 1
	if s.CreateNIC(nic, r.link) != nil || s.SetPromiscuousMode(nic, true) != nil || s.SetSpoofing(nic, true) != nil {
		r.close()
		return nil, errors.New("network stack unavailable")
	}
	s.SetRouteTable([]tcpip.Route{{Destination: header.IPv4EmptySubnet, NIC: nic}, {Destination: header.IPv6EmptySubnet, NIC: nic}})
	s.SetTransportProtocolHandler(tcp.ProtocolNumber, tcp.NewForwarder(s, 0, 256, r.tcp).HandlePacket)
	s.SetTransportProtocolHandler(udp.ProtocolNumber, udp.NewForwarder(s, r.udp).HandlePacket)
	r.loops.Add(2)
	go r.readTun()
	go r.writeTun()
	return r, nil
}
func (r *router) close() {
	r.stop()
	r.tun.Close()
	r.loops.Wait()
	r.stack.Destroy()
	r.link.Close()
}
func (r *router) readTun() {
	defer r.loops.Done()
	buf := make([]byte, 65535)
	for r.ctx.Err() == nil {
		n, e := r.tun.Read(buf)
		if e != nil {
			if r.ctx.Err() == nil {
				r.failed.Store(true)
			}
			return
		}
		if n == 0 {
			continue
		}
		proto := ipv4.ProtocolNumber
		if buf[0]>>4 == 6 {
			proto = ipv6.ProtocolNumber
		} else if buf[0]>>4 != 4 {
			continue
		}
		pkt := stack.NewPacketBuffer(stack.PacketBufferOptions{Payload: buffer.MakeWithData(append([]byte(nil), buf[:n]...))})
		r.link.InjectInbound(proto, pkt)
		pkt.DecRef()
	}
}
func (r *router) writeTun() {
	defer r.loops.Done()
	for {
		pkt := r.link.ReadContext(r.ctx)
		if pkt == nil {
			return
		}
		view := pkt.ToView()
		_, e := r.tun.Write(view.AsSlice())
		view.Release()
		pkt.DecRef()
		if e != nil {
			if r.ctx.Err() == nil {
				r.failed.Store(true)
			}
			return
		}
	}
}
func asIP(a tcpip.Address) netip.Addr {
	ip, _ := netip.AddrFromSlice(a.AsSlice())
	return ip.Unmap()
}
func (r *router) upstream(id stack.TransportEndpointID, isTCP bool) (net.Conn, bool, *usage, error) {
	slot, allow4 := r.owner(id, isTCP)
	if slot < 0 || slot >= len(r.apps) {
		slot = 0
		allow4 = false
	}
	dst := r.names.route(asIP(id.LocalAddress))
	allow := dst.four.IsValid() && r.can4() && allow4
	if !allow && !dst.six.IsValid() {
		r.denied.Add(1)
		return nil, false, nil, errUnavailable
	}
	ctx, cancel := context.WithTimeout(r.ctx, 10*time.Second)
	defer cancel()
	proto := "udp"
	if isTCP {
		proto = "tcp"
	}
	c, six, err := connect(ctx, r.dial, proto, dst, id.LocalPort, allow, 300*time.Millisecond)
	return c, six, &r.apps[slot], err
}
func dnsRequest(id stack.TransportEndpointID) bool {
	return id.LocalPort == 53 && asIP(id.LocalAddress) == localDNS
}
func (r *router) tcp(req *tcp.ForwarderRequest) {
	select {
	case r.active <- struct{}{}:
		defer func() { <-r.active }()
	default:
		req.Complete(true)
		return
	}
	id := req.ID()
	var remote net.Conn
	var six bool
	var app *usage
	if !dnsRequest(id) {
		var e error
		remote, six, app, e = r.upstream(id, true)
		if e != nil {
			req.Complete(true)
			return
		}
		defer remote.Close()
	}
	var q waiter.Queue
	ep, err := req.CreateEndpoint(&q)
	req.Complete(err != nil)
	if err != nil {
		return
	}
	local := gonet.NewTCPConn(&q, ep)
	if remote == nil {
		r.serveDNS(local, true)
		return
	}
	r.relay(local, remote, true, six, app)
}
func (r *router) udp(req *udp.ForwarderRequest) {
	var q waiter.Queue
	ep, err := req.CreateEndpoint(&q)
	if err != nil {
		return
	}
	local := gonet.NewUDPConn(&q, ep)
	id := req.ID()
	select {
	case r.active <- struct{}{}:
	default:
		local.Close()
		return
	}
	go func() {
		defer func() { <-r.active }()
		if dnsRequest(id) {
			r.serveDNS(local, false)
			return
		}
		remote, six, app, e := r.upstream(id, false)
		if e != nil {
			local.Close()
			return
		}
		defer remote.Close()
		r.relay(local, remote, false, six, app)
	}()
}
func (r *router) relay(local, remote net.Conn, tcp, six bool, app *usage) {
	defer local.Close()
	shutdown := sync.OnceFunc(func() { remote.Close(); local.Close() })
	cancel := context.AfterFunc(r.ctx, shutdown)
	defer cancel()
	idle := 90 * time.Second
	size := 65535
	if tcp {
		idle = 10 * time.Minute
		size = 24576
	}
	refresh := func() {
		deadline := time.Now().Add(idle)
		local.SetDeadline(deadline)
		remote.SetDeadline(deadline)
	}
	refresh()
	copyTo := func(dst, src net.Conn) {
		buf := make([]byte, size)
		for {
			n, err := src.Read(buf)
			if n > 0 {
				granted := r.reserve(six, tcp, n)
				if granted == 0 {
					shutdown()
					return
				}
				sent, e := dst.Write(buf[:granted])
				app.sent(six, sent)
				if sent < granted {
					r.refund(six, granted-sent)
				}
				if e != nil || sent != n {
					shutdown()
					return
				}
				refresh()
			}
			if err != nil {
				if tcp && err == io.EOF {
					if w, ok := dst.(interface{ CloseWrite() error }); ok {
						w.CloseWrite()
						return
					}
				}
				shutdown()
				return
			}
		}
	}
	done := make(chan struct{})
	go func() { copyTo(remote, local); close(done) }()
	copyTo(local, remote)
	<-done
}
