package wg

import (
	"context"
	"fmt"
	"io"
	"net"
	"testing"
	"time"
)

// These benchmarks measure the userspace path on the development host. They are
// not Android, real-peer or Wi-Fi/cellular numbers: both ends are wireguard-go
// devices on loopback. The optional forwarder benchmark is the extra hop the app
// adds between the Rust core and the tunnel.

func benchmarkTCPThroughTunnel(b *testing.B, forward bool) {
	a, server := startPair(b)
	port, stop := tcpEcho(b, server, "10.13.0.2")
	defer stop()

	var conn net.Conn
	var err error
	if forward {
		forwarder, forwardErr := a.Forward("10.13.0.2", port)
		if forwardErr != nil {
			b.Fatalf("forward: %v", forwardErr)
		}
		defer forwarder.Close()
		conn, err = net.DialTimeout("tcp4", fmt.Sprintf("127.0.0.1:%d", forwarder.LocalPort()), 5*time.Second)
	} else {
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		conn, err = a.net.DialContextTCP(ctx, &net.TCPAddr{IP: net.ParseIP("10.13.0.2"), Port: port})
		cancel()
	}
	if err != nil {
		b.Fatalf("dial: %v", err)
	}
	defer conn.Close()

	payload := make([]byte, 64*1024)
	received := make([]byte, len(payload))
	b.SetBytes(int64(len(payload)))
	b.ResetTimer()
	for index := 0; index < b.N; index++ {
		if _, err := conn.Write(payload); err != nil {
			b.Fatalf("write: %v", err)
		}
		if _, err := io.ReadFull(conn, received); err != nil {
			b.Fatalf("read: %v", err)
		}
	}
	b.StopTimer()
}

func BenchmarkTunnelTCP(b *testing.B) {
	benchmarkTCPThroughTunnel(b, false)
}

func BenchmarkForwarderTCP(b *testing.B) {
	benchmarkTCPThroughTunnel(b, true)
}

func benchmarkTCPStreamThroughTunnel(b *testing.B, forward bool) {
	a, server := startPair(b)
	port, stop := tcpEcho(b, server, "10.13.0.2")
	defer stop()

	var conn net.Conn
	var err error
	if forward {
		forwarder, forwardErr := a.Forward("10.13.0.2", port)
		if forwardErr != nil {
			b.Fatalf("forward: %v", forwardErr)
		}
		defer forwarder.Close()
		conn, err = net.DialTimeout("tcp4", fmt.Sprintf("127.0.0.1:%d", forwarder.LocalPort()), 5*time.Second)
	} else {
		ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		conn, err = a.net.DialContextTCP(ctx, &net.TCPAddr{IP: net.ParseIP("10.13.0.2"), Port: port})
		cancel()
	}
	if err != nil {
		b.Fatalf("dial: %v", err)
	}
	defer conn.Close()

	const chunkSize = 64 * 1024
	payload := make([]byte, chunkSize)
	received := make([]byte, chunkSize)
	b.SetBytes(chunkSize)

	writeErr := make(chan error, 1)
	b.ResetTimer()
	go func() {
		for index := 0; index < b.N; index++ {
			if _, err := conn.Write(payload); err != nil {
				writeErr <- err
				return
			}
		}
		writeErr <- nil
	}()
	for index := 0; index < b.N; index++ {
		if _, err := io.ReadFull(conn, received); err != nil {
			b.Fatalf("read: %v", err)
		}
	}
	if err := <-writeErr; err != nil {
		b.Fatalf("write: %v", err)
	}
	b.StopTimer()
}

func BenchmarkTunnelTCPStream(b *testing.B) {
	benchmarkTCPStreamThroughTunnel(b, false)
}

func BenchmarkForwarderTCPStream(b *testing.B) {
	benchmarkTCPStreamThroughTunnel(b, true)
}

func BenchmarkForwarderUDPWindow(b *testing.B) {
	a, server := startPair(b)
	port, stop := udpEcho(b, server, "10.13.0.2")
	defer stop()
	forwarder, err := a.Forward("10.13.0.2", port)
	if err != nil {
		b.Fatalf("forward: %v", err)
	}
	defer forwarder.Close()
	local, err := net.DialUDP("udp4", nil, &net.UDPAddr{
		IP:   net.IPv4(127, 0, 0, 1),
		Port: forwarder.LocalPort(),
	})
	if err != nil {
		b.Fatalf("dial UDP: %v", err)
	}
	defer local.Close()

	const window = 32
	const datagram = 1200
	payload := make([]byte, datagram)
	received := make([]byte, datagram)
	b.SetBytes(window * datagram)
	if err := local.SetReadDeadline(time.Now().Add(time.Minute)); err != nil {
		b.Fatalf("deadline: %v", err)
	}
	b.ResetTimer()
	for index := 0; index < b.N; index++ {
		for w := 0; w < window; w++ {
			if _, err := local.Write(payload); err != nil {
				b.Fatalf("write: %v", err)
			}
		}
		for w := 0; w < window; w++ {
			if _, err := io.ReadFull(local, received); err != nil {
				b.Fatalf("read: %v", err)
			}
		}
	}
	b.StopTimer()
}

func BenchmarkForwarderUDPStream(b *testing.B) {
	a, server := startPair(b)
	port, stop := udpEcho(b, server, "10.13.0.2")
	defer stop()
	forwarder, err := a.Forward("10.13.0.2", port)
	if err != nil {
		b.Fatalf("forward: %v", err)
	}
	defer forwarder.Close()
	local, err := net.DialUDP("udp4", nil, &net.UDPAddr{
		IP:   net.IPv4(127, 0, 0, 1),
		Port: forwarder.LocalPort(),
	})
	if err != nil {
		b.Fatalf("dial UDP: %v", err)
	}
	defer local.Close()
	_ = local.SetReadBuffer(1 << 20)
	_ = local.SetWriteBuffer(1 << 20)

	const inflight = 64
	const datagram = 1200
	payload := make([]byte, datagram)
	received := make([]byte, datagram)
	b.SetBytes(datagram)
	if err := local.SetReadDeadline(time.Now().Add(time.Minute)); err != nil {
		b.Fatalf("deadline: %v", err)
	}

	tokens := make(chan struct{}, inflight)
	for i := 0; i < inflight; i++ {
		tokens <- struct{}{}
	}
	writeErr := make(chan error, 1)
	b.ResetTimer()
	go func() {
		for index := 0; index < b.N; index++ {
			<-tokens
			if _, err := local.Write(payload); err != nil {
				writeErr <- err
				return
			}
		}
		writeErr <- nil
	}()
	for index := 0; index < b.N; index++ {
		if _, err := io.ReadFull(local, received); err != nil {
			b.Fatalf("read: %v", err)
		}
		tokens <- struct{}{}
	}
	if err := <-writeErr; err != nil {
		b.Fatalf("write: %v", err)
	}
	b.StopTimer()
}

func BenchmarkForwarderUDP(b *testing.B) {
	a, server := startPair(b)
	port, stop := udpEcho(b, server, "10.13.0.2")
	defer stop()
	forwarder, err := a.Forward("10.13.0.2", port)
	if err != nil {
		b.Fatalf("forward: %v", err)
	}
	defer forwarder.Close()
	local, err := net.DialUDP("udp4", nil, &net.UDPAddr{
		IP:   net.IPv4(127, 0, 0, 1),
		Port: forwarder.LocalPort(),
	})
	if err != nil {
		b.Fatalf("dial UDP: %v", err)
	}
	defer local.Close()

	payload := make([]byte, 1200)
	received := make([]byte, len(payload))
	b.SetBytes(int64(len(payload)))
	if err := local.SetReadDeadline(time.Now().Add(time.Minute)); err != nil {
		b.Fatalf("deadline: %v", err)
	}
	b.ResetTimer()
	for index := 0; index < b.N; index++ {
		if _, err := local.Write(payload); err != nil {
			b.Fatalf("write: %v", err)
		}
		if _, err := io.ReadFull(local, received); err != nil {
			b.Fatalf("read: %v", err)
		}
	}
	b.StopTimer()
}

// BenchmarkLoopbackTCPBaseline is a plain host loopback echo, for comparison
// with the extra userspace work above.
func BenchmarkLoopbackTCPBaseline(b *testing.B) {
	listener, err := net.Listen("tcp4", "127.0.0.1:0")
	if err != nil {
		b.Fatalf("listen: %v", err)
	}
	defer listener.Close()
	go func() {
		conn, err := listener.Accept()
		if err != nil {
			return
		}
		defer conn.Close()
		_, _ = io.Copy(conn, conn)
	}()
	conn, err := net.DialTimeout("tcp4", listener.Addr().String(), 5*time.Second)
	if err != nil {
		b.Fatalf("dial: %v", err)
	}
	defer conn.Close()
	payload := make([]byte, 64*1024)
	received := make([]byte, len(payload))
	b.SetBytes(int64(len(payload)))
	b.ResetTimer()
	for index := 0; index < b.N; index++ {
		if _, err := conn.Write(payload); err != nil {
			b.Fatalf("write: %v", err)
		}
		if _, err := io.ReadFull(conn, received); err != nil {
			b.Fatalf("read: %v", err)
		}
	}
	b.StopTimer()
}
