"""Local-only TCP and UDP echo fixture for a disposable Android emulator."""
import socket
import socketserver
import threading


class Tcp(socketserver.BaseRequestHandler):
    def handle(self):
        with self.request as conn:
            conn.settimeout(10)
            try:
                message = conn.recv(1024)
                if message == b'bulk':
                    conn.sendall(b'x' * 1200000)
                else:
                    conn.sendall(b'pong:' + message)
            except OSError:
                pass


class Udp(socketserver.BaseRequestHandler):
    def handle(self):
        data, conn = self.request
        conn.sendto(b'pong:' + data, self.client_address)


for addr, family in [('127.0.0.1', socket.AF_INET), ('::1', socket.AF_INET6)]:
    for base, handler in [(socketserver.ThreadingTCPServer, Tcp), (socketserver.UDPServer, Udp)]:
        cls = type('Local', (base,), dict(address_family=family, allow_reuse_address=True))
        server = cls((addr, 18761), handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()
print('Echo ready on both loopbacks', flush=True)
threading.Event().wait(2700)
