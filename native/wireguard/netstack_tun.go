package wg

import (
	"context"
	"fmt"
	"net"
	"net/netip"
	"os"
	"sync"
	"syscall"

	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/tun"
	"gvisor.dev/gvisor/pkg/buffer"
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/header"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv4"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv6"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"gvisor.dev/gvisor/pkg/tcpip/transport/icmp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
)

const (
	tunBatchSize          = 8
	stackSlotsCap         = conn.IdealBatchSize
	outboundQueueCap      = 1024
	defaultSlotCap        = 2048
	stackUDPBufferDefault = 1 << 20
	stackUDPBufferMax     = 4 << 20
)

type packetSlot struct {
	data []byte
	n    int
}

// netTun implements tun.Device over a gVisor stack with batched outbound reads
// (BatchSize == conn.IdealBatchSize) and pooled packet slots instead of the
// single-packet unbuffered channel in upstream wireguard-go/tun/netstack.
type netTun struct {
	stack      *stack.Stack
	ep         *tunLinkEndpoint
	events     chan tun.Event
	dnsServers []netip.Addr
	mtu        int
	hasV4      bool
	hasV6      bool

	slotPool sync.Pool

	mu     sync.Mutex
	notify chan struct{}
	ring   [outboundQueueCap]*packetSlot
	head   int
	tail   int
	count  int
	closed bool

	closeOnce sync.Once
}

type tunnelNet netTun

type tunLinkEndpoint struct {
	tun *netTun

	dispMu     sync.RWMutex
	dispatcher stack.NetworkDispatcher
}

var (
	_ tun.Device         = (*netTun)(nil)
	_ stack.LinkEndpoint = (*tunLinkEndpoint)(nil)
)

func createNetTUN(localAddresses, dnsServers []netip.Addr, mtu int) (tun.Device, *tunnelNet, error) {
	opts := stack.Options{
		NetworkProtocols:   []stack.NetworkProtocolFactory{ipv4.NewProtocol, ipv6.NewProtocol},
		TransportProtocols: []stack.TransportProtocolFactory{tcp.NewProtocolCUBIC, udp.NewProtocol, icmp.NewProtocol6, icmp.NewProtocol4},
		HandleLocal:        true,
	}
	st := stack.New(opts)

	sackEnabledOpt := tcpip.TCPSACKEnabled(true)
	if tcpipErr := st.SetTransportProtocolOption(tcp.ProtocolNumber, &sackEnabledOpt); tcpipErr != nil {
		st.Close()
		return nil, nil, fmt.Errorf("could not enable TCP SACK: %v", tcpipErr)
	}
	// Raise non-TCP (UDP) socket buffer defaults above gVisor's 32 KiB default
	// so bursts on QUIC streams do not drop before the forwarder drains them.
	_ = st.SetOption(tcpip.SendBufferSizeOption{
		Min:     stack.MinBufferSize,
		Default: stackUDPBufferDefault,
		Max:     stackUDPBufferMax,
	})
	_ = st.SetOption(tcpip.ReceiveBufferSizeOption{
		Min:     stack.MinBufferSize,
		Default: stackUDPBufferDefault,
		Max:     stackUDPBufferMax,
	})

	slotCap := defaultSlotCap
	if mtu > slotCap {
		slotCap = mtu
	}
	dev := &netTun{
		stack:      st,
		events:     make(chan tun.Event, 10),
		notify:     make(chan struct{}, 1),
		dnsServers: dnsServers,
		mtu:        mtu,
	}
	dev.slotPool = sync.Pool{
		New: func() any {
			return &packetSlot{data: make([]byte, slotCap)}
		},
	}
	dev.ep = &tunLinkEndpoint{tun: dev}

	if tcpipErr := st.CreateNIC(1, dev.ep); tcpipErr != nil {
		st.Close()
		return nil, nil, fmt.Errorf("CreateNIC: %v", tcpipErr)
	}
	for _, ip := range localAddresses {
		var protoNumber tcpip.NetworkProtocolNumber
		if ip.Is4() {
			protoNumber = ipv4.ProtocolNumber
		} else if ip.Is6() {
			protoNumber = ipv6.ProtocolNumber
		}
		protoAddr := tcpip.ProtocolAddress{
			Protocol:          protoNumber,
			AddressWithPrefix: tcpip.AddrFromSlice(ip.AsSlice()).WithPrefix(),
		}
		if tcpipErr := st.AddProtocolAddress(1, protoAddr, stack.AddressProperties{}); tcpipErr != nil {
			st.RemoveNIC(1)
			st.Close()
			return nil, nil, fmt.Errorf("AddProtocolAddress(%v): %v", ip, tcpipErr)
		}
		if ip.Is4() {
			dev.hasV4 = true
		} else if ip.Is6() {
			dev.hasV6 = true
		}
	}
	if dev.hasV4 {
		st.AddRoute(tcpip.Route{Destination: header.IPv4EmptySubnet, NIC: 1})
	}
	if dev.hasV6 {
		st.AddRoute(tcpip.Route{Destination: header.IPv6EmptySubnet, NIC: 1})
	}

	dev.events <- tun.EventUp
	return dev, (*tunnelNet)(dev), nil
}

func (tun *netTun) getSlot(size int) *packetSlot {
	slot := tun.slotPool.Get().(*packetSlot)
	if cap(slot.data) < size {
		slot.data = make([]byte, size)
	}
	slot.data = slot.data[:size]
	slot.n = 0
	return slot
}

func (tun *netTun) putSlot(slot *packetSlot) {
	if slot == nil {
		return
	}
	slot.n = 0
	tun.slotPool.Put(slot)
}

func (tun *netTun) Name() (string, error) {
	return "go", nil
}

func (tun *netTun) File() *os.File {
	return nil
}

func (tun *netTun) Events() <-chan tun.Event {
	return tun.events
}

func (tun *netTun) MTU() (int, error) {
	return tun.mtu, nil
}

func (tun *netTun) BatchSize() int {
	return tunBatchSize
}

func (tun *netTun) Read(bufs [][]byte, sizes []int, offset int) (int, error) {
	if len(bufs) == 0 {
		return 0, nil
	}
	var batch [tunBatchSize]*packetSlot

	var n int
	for {
		tun.mu.Lock()
		if tun.closed {
			tun.mu.Unlock()
			return 0, os.ErrClosed
		}
		if tun.count > 0 {
			n = tun.count
			if n > len(bufs) {
				n = len(bufs)
			}
			if n > len(batch) {
				n = len(batch)
			}
			for i := 0; i < n; i++ {
				batch[i] = tun.ring[tun.head]
				tun.ring[tun.head] = nil
				tun.head = (tun.head + 1) % outboundQueueCap
			}
			tun.count -= n
			tun.mu.Unlock()
			break
		}
		tun.mu.Unlock()

		if _, ok := <-tun.notify; !ok {
			return 0, os.ErrClosed
		}
	}

	for i := 0; i < n; i++ {
		slot := batch[i]
		batch[i] = nil
		sizes[i] = copy(bufs[i][offset:], slot.data[:slot.n])
		tun.putSlot(slot)
	}
	return n, nil
}

func (tun *netTun) Write(bufs [][]byte, offset int) (int, error) {
	tun.ep.dispMu.RLock()
	d := tun.ep.dispatcher
	tun.ep.dispMu.RUnlock()

	for _, buf := range bufs {
		packet := buf[offset:]
		if len(packet) == 0 {
			continue
		}
		var proto tcpip.NetworkProtocolNumber
		switch packet[0] >> 4 {
		case 4:
			proto = header.IPv4ProtocolNumber
		case 6:
			proto = header.IPv6ProtocolNumber
		default:
			return 0, syscall.EAFNOSUPPORT
		}
		if d == nil {
			continue
		}
		v := buffer.NewViewWithData(packet)
		pkb := stack.NewPacketBuffer(stack.PacketBufferOptions{Payload: buffer.MakeWithView(v)})
		d.DeliverNetworkPacket(proto, pkb)
		pkb.DecRef()
	}
	return len(bufs), nil
}

func (tun *netTun) Close() error {
	tun.closeOnce.Do(func() {
		tun.stack.RemoveNIC(1)
		tun.stack.Close()
		tun.ep.Close()
		close(tun.events)

		tun.mu.Lock()
		tun.closed = true
		for tun.count > 0 {
			slot := tun.ring[tun.head]
			tun.ring[tun.head] = nil
			tun.head = (tun.head + 1) % outboundQueueCap
			tun.count--
			tun.putSlot(slot)
		}
		tun.mu.Unlock()
		close(tun.notify)
	})
	return nil
}

func (e *tunLinkEndpoint) MTU() uint32 {
	return uint32(e.tun.mtu)
}

func (e *tunLinkEndpoint) SetMTU(uint32) {}

func (*tunLinkEndpoint) MaxHeaderLength() uint16 {
	return 0
}

func (*tunLinkEndpoint) LinkAddress() tcpip.LinkAddress {
	return ""
}

func (*tunLinkEndpoint) SetLinkAddress(tcpip.LinkAddress) {}

func (*tunLinkEndpoint) Capabilities() stack.LinkEndpointCapabilities {
	return 0
}

func (e *tunLinkEndpoint) Attach(dispatcher stack.NetworkDispatcher) {
	e.dispMu.Lock()
	e.dispatcher = dispatcher
	e.dispMu.Unlock()
}

func (e *tunLinkEndpoint) IsAttached() bool {
	e.dispMu.RLock()
	defer e.dispMu.RUnlock()
	return e.dispatcher != nil
}

func (*tunLinkEndpoint) Wait() {}

func (*tunLinkEndpoint) ARPHardwareType() header.ARPHardwareType {
	return header.ARPHardwareNone
}

func (*tunLinkEndpoint) AddHeader(*stack.PacketBuffer) {}

func (*tunLinkEndpoint) ParseHeader(*stack.PacketBuffer) bool {
	return true
}

func (e *tunLinkEndpoint) Close() {
	e.Attach(nil)
}

func (*tunLinkEndpoint) SetOnCloseAction(func()) {}

func (e *tunLinkEndpoint) WritePackets(pkts stack.PacketBufferList) (int, tcpip.Error) {
	pktSlice := pkts.AsSlice()
	if len(pktSlice) == 0 {
		return 0, nil
	}

	var stackSlots [stackSlotsCap]*packetSlot
	slots := stackSlots[:0]
	if len(pktSlice) > cap(stackSlots) {
		slots = make([]*packetSlot, 0, len(pktSlice))
	}

	for _, pkt := range pktSlice {
		size := pkt.Size()
		slot := e.tun.getSlot(size)
		vl, hdrOff := pkt.AsViewList()
		written := 0
		skip := hdrOff
		for v := vl.Front(); v != nil; v = v.Next() {
			s := v.AsSlice()
			if skip >= len(s) {
				skip -= len(s)
				continue
			}
			if skip > 0 {
				s = s[skip:]
				skip = 0
			}
			written += copy(slot.data[written:], s)
		}
		slot.n = written
		slots = append(slots, slot)
	}

	tun := e.tun
	tun.mu.Lock()
	if tun.closed {
		tun.mu.Unlock()
		for _, slot := range slots {
			tun.putSlot(slot)
		}
		return 0, &tcpip.ErrClosedForSend{}
	}
	wasEmpty := tun.count == 0
	pushed := 0
	for _, slot := range slots {
		if tun.count == outboundQueueCap {
			break
		}
		tun.ring[tun.tail] = slot
		tun.tail = (tun.tail + 1) % outboundQueueCap
		tun.count++
		pushed++
	}
	if wasEmpty && pushed > 0 {
		select {
		case tun.notify <- struct{}{}:
		default:
		}
	}
	tun.mu.Unlock()

	for i := pushed; i < len(slots); i++ {
		tun.putSlot(slots[i])
	}
	if pushed == 0 {
		return 0, &tcpip.ErrNoBufferSpace{}
	}
	return pushed, nil
}

func convertToFullAddr(endpoint netip.AddrPort) (tcpip.FullAddress, tcpip.NetworkProtocolNumber) {
	var protoNumber tcpip.NetworkProtocolNumber
	if endpoint.Addr().Is4() {
		protoNumber = ipv4.ProtocolNumber
	} else {
		protoNumber = ipv6.ProtocolNumber
	}
	return tcpip.FullAddress{
		NIC:  1,
		Addr: tcpip.AddrFromSlice(endpoint.Addr().AsSlice()),
		Port: endpoint.Port(),
	}, protoNumber
}

func (net *tunnelNet) DialContextTCPAddrPort(ctx context.Context, addr netip.AddrPort) (*gonet.TCPConn, error) {
	fa, pn := convertToFullAddr(addr)
	return gonet.DialContextTCP(ctx, net.stack, fa, pn)
}

func (net *tunnelNet) DialContextTCP(ctx context.Context, addr *net.TCPAddr) (*gonet.TCPConn, error) {
	if addr == nil {
		return net.DialContextTCPAddrPort(ctx, netip.AddrPort{})
	}
	ip, _ := netip.AddrFromSlice(addr.IP)
	return net.DialContextTCPAddrPort(ctx, netip.AddrPortFrom(ip, uint16(addr.Port)))
}

func (net *tunnelNet) ListenTCPAddrPort(addr netip.AddrPort) (*gonet.TCPListener, error) {
	fa, pn := convertToFullAddr(addr)
	return gonet.ListenTCP(net.stack, fa, pn)
}

func (net *tunnelNet) ListenTCP(addr *net.TCPAddr) (*gonet.TCPListener, error) {
	if addr == nil {
		return net.ListenTCPAddrPort(netip.AddrPort{})
	}
	ip, _ := netip.AddrFromSlice(addr.IP)
	return net.ListenTCPAddrPort(netip.AddrPortFrom(ip, uint16(addr.Port)))
}

func (net *tunnelNet) DialUDPAddrPort(laddr, raddr netip.AddrPort) (*gonet.UDPConn, error) {
	var lfa, rfa *tcpip.FullAddress
	var pn tcpip.NetworkProtocolNumber
	if laddr.IsValid() || laddr.Port() > 0 {
		var addr tcpip.FullAddress
		addr, pn = convertToFullAddr(laddr)
		lfa = &addr
	}
	if raddr.IsValid() || raddr.Port() > 0 {
		var addr tcpip.FullAddress
		addr, pn = convertToFullAddr(raddr)
		rfa = &addr
	}
	return gonet.DialUDP(net.stack, lfa, rfa, pn)
}

func (net *tunnelNet) DialUDP(laddr, raddr *net.UDPAddr) (*gonet.UDPConn, error) {
	var la, ra netip.AddrPort
	if laddr != nil {
		ip, _ := netip.AddrFromSlice(laddr.IP)
		la = netip.AddrPortFrom(ip, uint16(laddr.Port))
	}
	if raddr != nil {
		ip, _ := netip.AddrFromSlice(raddr.IP)
		ra = netip.AddrPortFrom(ip, uint16(raddr.Port))
	}
	return net.DialUDPAddrPort(la, ra)
}

func (net *tunnelNet) ListenUDP(laddr *net.UDPAddr) (*gonet.UDPConn, error) {
	return net.DialUDP(laddr, nil)
}
