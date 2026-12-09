package wg

import (
	"context"
	"crypto/rand"
	"encoding/base64"
	"fmt"
	"io"
	"net"
	"runtime"
	"sync"
	"testing"
	"time"

	"golang.org/x/crypto/curve25519"
)

// testKey is a WireGuard key pair in the base64 spelling a .conf uses.
type testKey struct {
	private string
	public  string
}

func newTestKey(t testing.TB) testKey {
	t.Helper()
	private := make([]byte, 32)
	if _, err := rand.Read(private); err != nil {
		t.Fatalf("read private key: %v", err)
	}
	private[0] &= 248
	private[31] &= 127
	private[31] |= 64
	public, err := curve25519.X25519(private, curve25519.Basepoint)
	if err != nil {
		t.Fatalf("derive public key: %v", err)
	}
	return testKey{
		private: base64.StdEncoding.EncodeToString(private),
		public:  base64.StdEncoding.EncodeToString(public),
	}
}

func reserveUDPPorts(t testing.TB, count int) []int {
	t.Helper()
	sockets := make([]*net.UDPConn, 0, count)
	ports := make([]int, 0, count)
	for len(ports) < count {
		socket, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: 0})
		if err != nil {
			t.Fatalf("reserve a port: %v", err)
		}
		sockets = append(sockets, socket)
		ports = append(ports, socket.LocalAddr().(*net.UDPAddr).Port)
	}
	for _, socket := range sockets {
		_ = socket.Close()
	}
	return ports
}

func pairedConfigs(t testing.TB) (*parsedConfig, *parsedConfig) {
	t.Helper()
	a := newTestKey(t)
	b := newTestKey(t)
	ports := reserveUDPPorts(t, 2)

	localhostA := []string{"10.13.0.1/24", "fd00:13::1/64"}
	localhostB := []string{"10.13.0.2/24", "fd00:13::2/64"}
	allowedA := []string{"10.13.0.2/32", "fd00:13::2/128"}
	allowedB := []string{"10.13.0.1/32", "fd00:13::1/128"}

	aConfig := &parsedConfig{
		PrivateKey: a.private,
		Addresses:  localhostA,
		MTU:        DefaultMTU,
		ListenPort: ports[0],
		Peers: []peerConfig{{
			PublicKey:           b.public,
			Endpoint:            fmt.Sprintf("127.0.0.1:%d", ports[1]),
			AllowedIPs:          allowedA,
			PersistentKeepalive: 1,
		}},
	}
	bConfig := &parsedConfig{
		PrivateKey: b.private,
		Addresses:  localhostB,
		MTU:        DefaultMTU,
		ListenPort: ports[1],
		Peers: []peerConfig{{
			PublicKey:  a.public,
			Endpoint:   fmt.Sprintf("127.0.0.1:%d", ports[0]),
			AllowedIPs: allowedB,
		}},
	}
	return aConfig, bConfig
}

func startPair(t testing.TB) (*Tunnel, *Tunnel) {
	t.Helper()
	aConfig, bConfig := pairedConfigs(t)
	// B first: A's first handshake then reaches a listening peer, instead of
	// being lost and retried after WireGuard's five-second handshake interval.
	b, err := startTunnel(bConfig)
	if err != nil {
		t.Fatalf("start B: %v", err)
	}
	a, err := startTunnel(aConfig)
	if err != nil {
		b.Close()
		t.Fatalf("start A: %v", err)
	}
	t.Cleanup(func() {
		a.Close()
		b.Close()
	})
	return a, b
}

func tcpEcho(t testing.TB, tunnel *Tunnel, address string) (int, func()) {
	t.Helper()
	listener, err := tunnel.net.ListenTCP(&net.TCPAddr{IP: net.ParseIP(address), Port: 0})
	if err != nil {
		t.Fatalf("listen on %s: %v", address, err)
	}
	var wg sync.WaitGroup
	stop := func() {
		_ = listener.Close()
		wg.Wait()
	}
	wg.Add(1)
	go func() {
		defer wg.Done()
		for {
			conn, err := listener.Accept()
			if err != nil {
				return
			}
			wg.Add(1)
			go func() {
				defer wg.Done()
				defer conn.Close()
				_, _ = io.Copy(conn, conn)
			}()
		}
	}()
	return listener.Addr().(*net.TCPAddr).Port, stop
}

func udpEcho(t testing.TB, tunnel *Tunnel, address string) (int, func()) {
	t.Helper()
	conn, err := tunnel.net.ListenUDP(&net.UDPAddr{IP: net.ParseIP(address), Port: 0})
	if err != nil {
		t.Fatalf("listen UDP on %s: %v", address, err)
	}
	var wg sync.WaitGroup
	wg.Add(1)
	go func() {
		defer wg.Done()
		buffer := make([]byte, 64*1024)
		for {
			size, from, err := conn.ReadFrom(buffer)
			if err != nil {
				return
			}
			if _, err := conn.WriteTo(buffer[:size], from); err != nil {
				return
			}
		}
	}()
	stop := func() {
		_ = conn.Close()
		wg.Wait()
	}
	return conn.LocalAddr().(*net.UDPAddr).Port, stop
}

func TestTunnelCarriesTCPAndUDPOverIPv4AndIPv6(t *testing.T) {
	a, b := startPair(t)

	tcpPort, stopTCP := tcpEcho(t, b, "10.13.0.2")
	defer stopTCP()
	tcp6Port, stopTCP6 := tcpEcho(t, b, "fd00:13::2")
	defer stopTCP6()
	udpPort, stopUDP := udpEcho(t, b, "10.13.0.2")
	defer stopUDP()

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	conn, err := a.net.DialContextTCP(ctx, &net.TCPAddr{IP: net.ParseIP("10.13.0.2"), Port: tcpPort})
	if err != nil {
		t.Fatalf("dial TCP through the tunnel: %v", err)
	}
	payload := []byte("pinnace over wireguard")
	if _, err := conn.Write(payload); err != nil {
		t.Fatalf("write TCP: %v", err)
	}
	received := make([]byte, len(payload))
	if _, err := io.ReadFull(conn, received); err != nil {
		t.Fatalf("read TCP: %v", err)
	}
	if string(received) != string(payload) {
		t.Fatalf("TCP echo mismatch: %q", received)
	}
	_ = conn.Close()

	ctx6, cancel6 := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel6()
	conn6, err := a.net.DialContextTCP(ctx6, &net.TCPAddr{IP: net.ParseIP("fd00:13::2"), Port: tcp6Port})
	if err != nil {
		t.Fatalf("dial IPv6 TCP through the tunnel: %v", err)
	}
	if _, err := conn6.Write(payload); err != nil {
		t.Fatalf("write IPv6 TCP: %v", err)
	}
	if _, err := io.ReadFull(conn6, received); err != nil {
		t.Fatalf("read IPv6 TCP: %v", err)
	}
	_ = conn6.Close()

	udp, err := a.net.DialUDP(nil, &net.UDPAddr{IP: net.ParseIP("10.13.0.2"), Port: udpPort})
	if err != nil {
		t.Fatalf("dial UDP through the tunnel: %v", err)
	}
	defer udp.Close()
	if _, err := udp.Write(payload); err != nil {
		t.Fatalf("write UDP: %v", err)
	}
	if err := udp.SetReadDeadline(time.Now().Add(10 * time.Second)); err != nil {
		t.Fatalf("set UDP deadline: %v", err)
	}
	if _, err := io.ReadFull(udp, received); err != nil {
		t.Fatalf("read UDP: %v", err)
	}

	waitForHandshake(t, a)
}

func waitForHandshake(t testing.TB, tunnel *Tunnel) *tunnelStatus {
	t.Helper()
	deadline := time.Now().Add(5 * time.Second)
	var last *tunnelStatus
	for time.Now().Before(deadline) {
		status, err := tunnel.status()
		if err == nil && status.HasHandshake {
			last = status
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	if last == nil {
		t.Fatal("the tunnel never reported a handshake")
	}
	var rx, tx int64
	for _, peer := range last.Peers {
		rx += peer.RxBytes
		tx += peer.TxBytes
	}
	if rx == 0 || tx == 0 {
		t.Fatalf("handshake reported but counters are zero: %+v", last.Peers)
	}
	return last
}

func TestForwarderSharesOneLoopbackPort(t *testing.T) {
	a, b := startPair(t)
	tcpPort, stopTCP := tcpEcho(t, b, "10.13.0.2")
	defer stopTCP()
	udpPort, stopUDP := udpEcho(t, b, "10.13.0.2")
	defer stopUDP()

	forwarder, err := a.Forward("10.13.0.2", tcpPort)
	if err != nil {
		t.Fatalf("forward TCP: %v", err)
	}
	defer forwarder.Close()
	if forwarder.LocalPort() < 1 {
		t.Fatal("the forwarder did not choose a port")
	}
	local := fmt.Sprintf("127.0.0.1:%d", forwarder.LocalPort())

	conn, err := net.DialTimeout("tcp4", local, 5*time.Second)
	if err != nil {
		t.Fatalf("dial the forwarder: %v", err)
	}
	payload := []byte("forwarded TCP")
	if _, err := conn.Write(payload); err != nil {
		t.Fatalf("write forwarded TCP: %v", err)
	}
	received := make([]byte, len(payload))
	_ = conn.SetReadDeadline(time.Now().Add(10 * time.Second))
	if _, err := io.ReadFull(conn, received); err != nil {
		t.Fatalf("read forwarded TCP: %v", err)
	}
	if string(received) != string(payload) {
		t.Fatalf("forwarded TCP echo mismatch: %q", received)
	}
	_ = conn.Close()

	udpForwarder, err := a.Forward("10.13.0.2", udpPort)
	if err != nil {
		t.Fatalf("forward UDP: %v", err)
	}
	defer udpForwarder.Close()
	udpLocal, err := net.DialUDP("udp4", nil, &net.UDPAddr{
		IP:   net.IPv4(127, 0, 0, 1),
		Port: udpForwarder.LocalPort(),
	})
	if err != nil {
		t.Fatalf("dial the UDP forwarder: %v", err)
	}
	defer udpLocal.Close()
	for index := 0; index < 8; index++ {
		message := []byte(fmt.Sprintf("datagram %d", index))
		if _, err := udpLocal.Write(message); err != nil {
			t.Fatalf("write datagram %d: %v", index, err)
		}
		_ = udpLocal.SetReadDeadline(time.Now().Add(10 * time.Second))
		if _, err := io.ReadFull(udpLocal, received[:len(message)]); err != nil {
			t.Fatalf("read datagram %d: %v", index, err)
		}
	}
}

func TestForwarderRefusesTargetOutsideAllowedIPs(t *testing.T) {
	a, _ := startPair(t)
	if _, err := a.Forward("192.0.2.10", 5988); err == nil {
		t.Fatal("expected a target outside AllowedIPs to be refused")
	}
	if _, err := a.Forward("not-an-ip", 5988); err == nil {
		t.Fatal("expected a hostname target to be refused")
	}
	if _, err := a.Forward("10.13.0.2", 0); err == nil {
		t.Fatal("expected an invalid port to be refused")
	}
}

func TestForwarderCloseIsIdempotent(t *testing.T) {
	a, b := startPair(t)
	port, stop := tcpEcho(t, b, "10.13.0.2")
	defer stop()
	forwarder, err := a.Forward("10.13.0.2", port)
	if err != nil {
		t.Fatalf("forward: %v", err)
	}
	forwarder.Close()
	forwarder.Close()
	if forwarder.LocalPort() == 0 {
		t.Fatal("the port should remain readable after close")
	}
}

func TestStatusBeforeHandshake(t *testing.T) {
	a, _ := startPair(t)
	status, err := a.status()
	if err != nil {
		t.Fatalf("status: %v", err)
	}
	if status.HasHandshake {
		t.Fatal("a fresh tunnel must not claim a handshake")
	}
	if status.ListenPort == 0 {
		t.Fatal("the device should report its listen port")
	}
}

func TestCloseReleasesSocketsAndGoroutines(t *testing.T) {
	before := runtime.NumGoroutine()
	a, b := startPair(t)
	status, err := a.status()
	if err != nil {
		t.Fatalf("status: %v", err)
	}
	port := status.ListenPort
	if port == 0 {
		t.Fatal("no listen port")
	}
	// A forwarder adds goroutines and loopback sockets that must also go away.
	forwarder, err := a.Forward("10.13.0.2", 5988)
	if err != nil {
		t.Fatalf("forward: %v", err)
	}
	a.Close()
	b.Close()
	forwarder.Close()

	// The tunnel's UDP port must be free again.
	socket, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4zero, Port: port})
	if err != nil {
		t.Fatalf("the tunnel's UDP port %d was not released: %v", port, err)
	}
	_ = socket.Close()

	// Wireguard-go and gVisor leave a few runtime goroutines; allow a small
	// margin and give the runtime a moment to reap them.
	deadline := time.Now().Add(5 * time.Second)
	for {
		now := runtime.NumGoroutine()
		if now <= before+6 {
			break
		}
		if time.Now().After(deadline) {
			t.Fatalf("goroutines did not settle: before=%d after=%d", before, now)
		}
		time.Sleep(20 * time.Millisecond)
	}
}

func TestRefreshAndDoubleClose(t *testing.T) {
	a, _ := startPair(t)
	if err := a.Refresh(); err != nil {
		t.Fatalf("refresh: %v", err)
	}
	a.Close()
	a.Close()
	if _, err := a.status(); err == nil {
		t.Fatal("a closed tunnel must not report status")
	}
	if _, err := a.Forward("10.13.0.2", 5988); err == nil {
		t.Fatal("a closed tunnel must not create forwarders")
	}
}
