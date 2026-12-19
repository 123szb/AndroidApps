package main

import (
	"encoding/binary"
	"golang.org/x/net/dns/dnsmessage"
	"io"

	"net"
	"net/netip"

	"time"
)

var localDNS = netip.MustParseAddr("10.83.0.2")

type resolver func([]byte) []byte

func dnsFailure(q []byte) []byte {
	if len(q) < 12 {
		return nil
	}
	h := dnsmessage.Header{ID: binary.BigEndian.Uint16(q), Response: true, RecursionAvailable: true, RCode: dnsmessage.RCodeServerFailure}
	answer, _ := (&dnsmessage.Message{Header: h}).Pack()
	return answer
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
		res := r.resolve(buf[:n])
		if len(res) == 0 {
			res = dnsFailure(buf[:n])
		}
		if tcp {
			res = append(binary.BigEndian.AppendUint16(nil, uint16(len(res))), res...)
		}
		if _, err = conn.Write(res); err != nil {
			return
		}
	}
}
