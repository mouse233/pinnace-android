package wg

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net"
	"net/netip"
	"sync"
	"sync/atomic"
	"time"

	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
)

const (
	// loopback is the only interface a forwarder binds. The app reaches it from
	// its own process; it is never exposed to Wi-Fi, cellular or a LAN.
	loopback = "127.0.0.1"

	tcpDialTimeout = 10 * time.Second
	maxTCPConns    = 128
	maxUDPSessions = 64
	// udpIdleTimeout bounds sessions that stopped carrying datagrams. QUIC's
	// own idle timeout is shorter; this only prevents stale state.
	udpIdleTimeout    = 5 * time.Minute
	udpWriteTimeout   = 5 * time.Second
	udpDeadlinePeriod = int64(time.Second)
	coarseClockTick   = time.Second
	reapTicks         = 30
	datagramSize      = 64 * 1024
	tcpCopyBufSize    = 64 * 1024
	loopbackUDPBuf    = 1 << 20
)

var tcpCopyBufPool = sync.Pool{
	New: func() any {
		buf := make([]byte, tcpCopyBufSize)
		return &buf
	},
}

// Forwarder exposes one fixed target inside a tunnel on a dynamically chosen
// loopback port. TCP and UDP share the port when the system allows it, so the
// Rust core can add one address and choose its carrier as usual.
type Forwarder struct {
	stack  *tunnelNet
	target netip.AddrPort
	port   int

	ctx    context.Context
	cancel context.CancelFunc
	wg     sync.WaitGroup

	tcpListener *net.TCPListener
	udpConn     *net.UDPConn
	nowNano     atomic.Int64

	mu       sync.Mutex
	tcpConns map[net.Conn]struct{}
	sessions map[netip.AddrPort]*udpSession
	closed   bool
}

type udpSession struct {
	client       netip.AddrPort
	conn         *gonet.UDPConn
	lastActive   atomic.Int64
	lastDeadline atomic.Int64
	closed       atomic.Bool
}

// Forward binds a loopback TCP and UDP port for the fixed target. The target
// must be an IP literal covered by a peer's AllowedIPs; the WireGuard device
// applies the same rule, and refusing other targets here keeps this from
// becoming a general-purpose proxy.
func (tunnel *Tunnel) Forward(targetHost string, targetPort int) (*Forwarder, error) {
	stack, config, err := tunnel.stack()
	if err != nil {
		return nil, err
	}
	if targetPort < 1 || targetPort > 65535 {
		return nil, errors.New("the target port must be 1–65535")
	}
	target, err := netip.ParseAddr(targetHost)
	if err != nil {
		return nil, errors.New("the tunnel target must be an IP address")
	}
	if target.Zone() != "" {
		return nil, errors.New("the tunnel target must not have a zone")
	}
	if !targetAllowed(config, target) {
		return nil, fmt.Errorf("%s is not covered by any peer's AllowedIPs", target)
	}
	target = target.Unmap()

	var tcpListener *net.TCPListener
	var udpConn *net.UDPConn
	var port int
	for attempt := 0; attempt < 32; attempt++ {
		listener, err := net.ListenTCP("tcp4", &net.TCPAddr{IP: net.IPv4(127, 0, 0, 1), Port: 0})
		if err != nil {
			return nil, fmt.Errorf("bind the forwarder's TCP port: %w", err)
		}
		candidate := listener.Addr().(*net.TCPAddr).Port
		socket, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: candidate})
		if err != nil {
			listener.Close()
			continue
		}
		tcpListener = listener
		udpConn = socket
		port = candidate
		break
	}
	if tcpListener == nil || udpConn == nil {
		return nil, errors.New("could not reserve one loopback port for TCP and UDP")
	}
	_ = udpConn.SetReadBuffer(loopbackUDPBuf)
	_ = udpConn.SetWriteBuffer(loopbackUDPBuf)

	ctx, cancel := context.WithCancel(context.Background())
	forwarder := &Forwarder{
		stack:       stack,
		target:      netip.AddrPortFrom(target, uint16(targetPort)),
		port:        port,
		ctx:         ctx,
		cancel:      cancel,
		tcpListener: tcpListener,
		udpConn:     udpConn,
		tcpConns:    make(map[net.Conn]struct{}),
		sessions:    make(map[netip.AddrPort]*udpSession),
	}
	forwarder.nowNano.Store(time.Now().UnixNano())
	forwarder.wg.Add(3)
	go forwarder.acceptLoop()
	go forwarder.datagramLoop()
	go forwarder.reapLoop()
	return forwarder, nil
}

// LocalPort is the loopback port both carriers listen on.
func (forwarder *Forwarder) LocalPort() int {
	if forwarder == nil {
		return 0
	}
	return forwarder.port
}

// Close releases the listeners, every accepted connection and every UDP
// session. It is safe to call more than once.
func (forwarder *Forwarder) Close() {
	if forwarder == nil {
		return
	}
	forwarder.mu.Lock()
	if forwarder.closed {
		forwarder.mu.Unlock()
		return
	}
	forwarder.closed = true
	tcpConns := make([]net.Conn, 0, len(forwarder.tcpConns))
	for conn := range forwarder.tcpConns {
		tcpConns = append(tcpConns, conn)
	}
	sessions := make([]*udpSession, 0, len(forwarder.sessions))
	for _, session := range forwarder.sessions {
		sessions = append(sessions, session)
	}
	forwarder.sessions = map[netip.AddrPort]*udpSession{}
	forwarder.tcpConns = map[net.Conn]struct{}{}
	forwarder.mu.Unlock()

	forwarder.cancel()
	_ = forwarder.tcpListener.Close()
	_ = forwarder.udpConn.Close()
	for _, conn := range tcpConns {
		_ = conn.Close()
	}
	for _, session := range sessions {
		closeSession(session)
	}
	forwarder.wg.Wait()
}

func (forwarder *Forwarder) acceptLoop() {
	defer forwarder.wg.Done()
	for {
		conn, err := forwarder.tcpListener.AcceptTCP()
		if err != nil {
			if forwarder.ctx.Err() != nil {
				return
			}
			var netErr net.Error
			if errors.As(err, &netErr) && netErr.Timeout() {
				continue
			}
			return
		}
		forwarder.mu.Lock()
		if forwarder.closed {
			forwarder.mu.Unlock()
			_ = conn.Close()
			return
		}
		if len(forwarder.tcpConns) >= maxTCPConns {
			forwarder.mu.Unlock()
			_ = conn.Close()
			continue
		}
		forwarder.tcpConns[conn] = struct{}{}
		forwarder.wg.Add(1)
		forwarder.mu.Unlock()
		go forwarder.handleTCP(conn)
	}
}

func (forwarder *Forwarder) handleTCP(local *net.TCPConn) {
	defer forwarder.wg.Done()
	defer func() {
		forwarder.mu.Lock()
		delete(forwarder.tcpConns, local)
		forwarder.mu.Unlock()
		_ = local.Close()
	}()

	dialCtx, cancel := context.WithTimeout(forwarder.ctx, tcpDialTimeout)
	remote, err := forwarder.stack.DialContextTCPAddrPort(dialCtx, forwarder.target)
	cancel()
	if err != nil {
		return
	}
	forwarder.mu.Lock()
	if forwarder.closed {
		forwarder.mu.Unlock()
		_ = remote.Close()
		return
	}
	forwarder.tcpConns[remote] = struct{}{}
	forwarder.mu.Unlock()
	defer func() {
		forwarder.mu.Lock()
		delete(forwarder.tcpConns, remote)
		forwarder.mu.Unlock()
		_ = remote.Close()
	}()

	var copies sync.WaitGroup
	copies.Add(2)
	go func() {
		defer copies.Done()
		copyHalf(remote, local)
	}()
	go func() {
		defer copies.Done()
		copyHalf(local, remote)
	}()
	copies.Wait()
}

// copyHalf copies one direction and forwards the half-close, so a TLS/TCP
// connection ends the way its peer ended it instead of waiting for a timeout.
func copyHalf(dst, src net.Conn) {
	bufPtr := tcpCopyBufPool.Get().(*[]byte)
	_, _ = io.CopyBuffer(dst, src, *bufPtr)
	tcpCopyBufPool.Put(bufPtr)
	if half, ok := dst.(interface{ CloseWrite() error }); ok {
		_ = half.CloseWrite()
	} else {
		_ = dst.Close()
	}
	if half, ok := src.(interface{ CloseRead() error }); ok {
		_ = half.CloseRead()
	}
}

func (forwarder *Forwarder) datagramLoop() {
	defer forwarder.wg.Done()
	buffer := make([]byte, datagramSize)
	for {
		size, client, err := forwarder.udpConn.ReadFromUDPAddrPort(buffer)
		if err != nil {
			if forwarder.ctx.Err() != nil {
				return
			}
			var netErr net.Error
			if errors.As(err, &netErr) && netErr.Timeout() {
				continue
			}
			return
		}
		if size == 0 {
			continue
		}
		client = netip.AddrPortFrom(client.Addr().Unmap(), client.Port())
		session := forwarder.sessionFor(client)
		if session == nil {
			continue
		}
		now := forwarder.nowNano.Load()
		session.lastActive.Store(now)
		forwarder.refreshWriteDeadline(session, now)
		// The datagram loop is single-threaded and gVisor's Write consumes the
		// slice before returning, so the read buffer can be reused directly.
		if _, err := session.conn.Write(buffer[:size]); err != nil {
			// A session can die after the stack reports the peer gone. Replace it
			// once so the next datagram (for example a QUIC retry) is not lost.
			forwarder.dropSession(client, session)
			session = forwarder.sessionFor(client)
			if session == nil {
				continue
			}
			now = forwarder.nowNano.Load()
			session.lastActive.Store(now)
			forwarder.refreshWriteDeadline(session, now)
			_, _ = session.conn.Write(buffer[:size])
		}
	}
}

func (forwarder *Forwarder) refreshWriteDeadline(session *udpSession, now int64) {
	last := session.lastDeadline.Load()
	if now-last < udpDeadlinePeriod {
		return
	}
	if session.lastDeadline.CompareAndSwap(last, now) {
		// A wedged session must not block every other client on the single
		// datagram loop; refreshing at most once per second keeps timer overhead
		// off the per-packet hot path while still bounding stalled writes.
		_ = session.conn.SetWriteDeadline(time.Unix(0, now).Add(udpWriteTimeout))
	}
}

func (forwarder *Forwarder) sessionFor(client netip.AddrPort) *udpSession {
	forwarder.mu.Lock()
	if forwarder.closed {
		forwarder.mu.Unlock()
		return nil
	}
	if existing, ok := forwarder.sessions[client]; ok {
		forwarder.mu.Unlock()
		return existing
	}
	forwarder.mu.Unlock()

	conn, err := forwarder.stack.DialUDPAddrPort(netip.AddrPort{}, forwarder.target)
	if err != nil {
		return nil
	}
	session := &udpSession{client: client, conn: conn}
	session.lastActive.Store(forwarder.nowNano.Load())

	forwarder.mu.Lock()
	if forwarder.closed {
		forwarder.mu.Unlock()
		_ = conn.Close()
		return nil
	}
	if len(forwarder.sessions) >= maxUDPSessions {
		forwarder.evictOldestLocked()
	}
	if existing, ok := forwarder.sessions[client]; ok {
		forwarder.mu.Unlock()
		_ = conn.Close()
		return existing
	}
	forwarder.sessions[client] = session
	forwarder.wg.Add(1)
	forwarder.mu.Unlock()
	go forwarder.readDatagrams(client, session)
	return session
}

func (forwarder *Forwarder) readDatagrams(key netip.AddrPort, session *udpSession) {
	defer forwarder.wg.Done()
	buffer := make([]byte, datagramSize)
	for {
		size, err := session.conn.Read(buffer)
		if err != nil {
			forwarder.dropSession(key, session)
			return
		}
		if size == 0 {
			continue
		}
		session.lastActive.Store(forwarder.nowNano.Load())
		if _, err := forwarder.udpConn.WriteToUDPAddrPort(buffer[:size], session.client); err != nil {
			forwarder.dropSession(key, session)
			return
		}
	}
}

func (forwarder *Forwarder) dropSession(key netip.AddrPort, session *udpSession) {
	forwarder.mu.Lock()
	if current, ok := forwarder.sessions[key]; ok && current == session {
		delete(forwarder.sessions, key)
	}
	forwarder.mu.Unlock()
	closeSession(session)
}

func closeSession(session *udpSession) {
	if session.closed.CompareAndSwap(false, true) {
		_ = session.conn.Close()
	}
}

func (forwarder *Forwarder) evictOldestLocked() {
	var oldestKey netip.AddrPort
	var oldest int64
	hasOldest := false
	for key, session := range forwarder.sessions {
		active := session.lastActive.Load()
		if !hasOldest || active < oldest {
			oldestKey = key
			oldest = active
			hasOldest = true
		}
	}
	if hasOldest {
		session := forwarder.sessions[oldestKey]
		delete(forwarder.sessions, oldestKey)
		closeSession(session)
	}
}

func (forwarder *Forwarder) reapLoop() {
	defer forwarder.wg.Done()
	ticker := time.NewTicker(coarseClockTick)
	defer ticker.Stop()
	ticks := 0
	for {
		select {
		case <-forwarder.ctx.Done():
			return
		case now := <-ticker.C:
			forwarder.nowNano.Store(now.UnixNano())
			ticks++
			if ticks < reapTicks {
				continue
			}
			ticks = 0
			cutoff := now.Add(-udpIdleTimeout).UnixNano()
			var expired []*udpSession
			forwarder.mu.Lock()
			for key, session := range forwarder.sessions {
				if session.lastActive.Load() < cutoff {
					expired = append(expired, session)
					delete(forwarder.sessions, key)
				}
			}
			forwarder.mu.Unlock()
			for _, session := range expired {
				closeSession(session)
			}
		}
	}
}
