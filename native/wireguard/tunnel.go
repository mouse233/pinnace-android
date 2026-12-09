package wg

import (
	"encoding/json"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"sync"

	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

type peerStatus struct {
	PublicKey           string   `json:"publicKey"`
	Endpoint            string   `json:"endpoint"`
	AllowedIPs          []string `json:"allowedIPs"`
	LastHandshakeUnix   int64    `json:"lastHandshakeUnix"`
	RxBytes             int64    `json:"rxBytes"`
	TxBytes             int64    `json:"txBytes"`
	PersistentKeepalive int      `json:"persistentKeepalive"`
}

type tunnelStatus struct {
	ListenPort        int          `json:"listenPort"`
	Peers             []peerStatus `json:"peers"`
	HasHandshake      bool         `json:"hasHandshake"`
	LastHandshakeUnix int64        `json:"lastHandshakeUnix"`
}

// Tunnel owns one wireguard-go device over a gVisor userspace stack. Its
// sockets live in this process; no VpnService, TUN device or system route is
// involved.
type Tunnel struct {
	mu     sync.Mutex
	config *parsedConfig
	device *device.Device
	net    *netstack.Net
	tun    tun.Device
	closed bool
}

// StartTunnel decodes the JSON configuration the app built or imported,
// creates the userspace stack, loads the official UAPI configuration and
// brings the device up. The tunnel is independent of any Android VPN slot and
// can coexist with a system VPN.
func StartTunnel(configJSON string) (*Tunnel, error) {
	config, err := decodeConfig(configJSON)
	if err != nil {
		return nil, err
	}
	return startTunnel(config)
}

func startTunnel(config *parsedConfig) (*Tunnel, error) {
	if err := validateConfig(config); err != nil {
		return nil, err
	}
	uapi, err := config.uapi()
	if err != nil {
		return nil, err
	}
	mtu := config.MTU
	if mtu == 0 {
		mtu = DefaultMTU
	}
	tunDevice, stack, err := netstack.CreateNetTUN(interfaceAddresses(config), dnsServers(config), mtu)
	if err != nil {
		return nil, fmt.Errorf("create userspace network stack: %w", err)
	}
	logger := device.NewLogger(device.LogLevelError, "pinnace-wireguard: ")
	dev := device.NewDevice(tunDevice, conn.NewDefaultBind(), logger)
	if err := dev.IpcSet(uapi); err != nil {
		dev.Close()
		return nil, fmt.Errorf("apply WireGuard configuration: %w", err)
	}
	if err := dev.Up(); err != nil {
		dev.Close()
		return nil, fmt.Errorf("bring the tunnel up: %w", err)
	}
	return &Tunnel{
		config: cloneConfig(config),
		device: dev,
		net:    stack,
		tun:    tunDevice,
	}, nil
}

// Close stops the device and its stack. It is safe to call more than once.
func (tunnel *Tunnel) Close() {
	if tunnel == nil {
		return
	}
	tunnel.mu.Lock()
	if tunnel.closed {
		tunnel.mu.Unlock()
		return
	}
	tunnel.closed = true
	dev := tunnel.device
	tunnel.device = nil
	tunnel.net = nil
	tunnel.tun = nil
	tunnel.mu.Unlock()
	if dev != nil {
		// device.Close closes the TUN before stopping peers, so a peer's
		// receive goroutine can call netstack's WriteNotify and send on the
		// now-closed incomingPacket channel. Down stops and waits for every
		// peer first; Close then closes the TUN with no writers left.
		_ = dev.Down()
		dev.Close()
	}
}

// Refresh rebinds the device's UDP sockets. Android can move the process
// between Wi-Fi and cellular without the socket knowing; calling this after
// ConnectivityManager reports a new default network restores the tunnel.
func (tunnel *Tunnel) Refresh() error {
	tunnel.mu.Lock()
	dev := tunnel.device
	closed := tunnel.closed
	tunnel.mu.Unlock()
	if closed || dev == nil {
		return errors.New("the tunnel is not running")
	}
	if err := dev.BindUpdate(); err != nil {
		return fmt.Errorf("rebind the tunnel: %w", err)
	}
	return nil
}

// StatusJSON reads the official UAPI dump and returns it as JSON. It reports
// real counters and handshake times only; absent values stay zero.
func (tunnel *Tunnel) StatusJSON() (string, error) {
	status, err := tunnel.status()
	if err != nil {
		return "", err
	}
	encoded, err := json.Marshal(status)
	if err != nil {
		return "", fmt.Errorf("encode tunnel status: %w", err)
	}
	return string(encoded), nil
}

func (tunnel *Tunnel) status() (*tunnelStatus, error) {
	tunnel.mu.Lock()
	dev := tunnel.device
	closed := tunnel.closed
	tunnel.mu.Unlock()
	if closed || dev == nil {
		return nil, errors.New("the tunnel is not running")
	}
	dump, err := dev.IpcGet()
	if err != nil {
		return nil, fmt.Errorf("read tunnel status: %w", err)
	}
	return parseStatus(dump)
}

func parseStatus(dump string) (*tunnelStatus, error) {
	status := &tunnelStatus{}
	var peer *peerStatus
	commit := func() {
		if peer != nil {
			status.Peers = append(status.Peers, *peer)
		}
		peer = nil
	}
	for _, line := range strings.Split(dump, "\n") {
		if line == "" {
			continue
		}
		key, value, ok := strings.Cut(line, "=")
		if !ok {
			continue
		}
		switch key {
		case "public_key":
			commit()
			peer = &peerStatus{PublicKey: hexToBase64(value)}
		case "listen_port":
			if port, err := strconv.Atoi(value); err == nil {
				status.ListenPort = port
			}
		case "endpoint":
			if peer != nil {
				peer.Endpoint = value
			}
		case "allowed_ip":
			if peer != nil {
				peer.AllowedIPs = append(peer.AllowedIPs, value)
			}
		case "last_handshake_time_sec":
			if peer == nil {
				continue
			}
			seconds, err := strconv.ParseInt(value, 10, 64)
			if err != nil || seconds <= 0 {
				continue
			}
			peer.LastHandshakeUnix = seconds
			if seconds > status.LastHandshakeUnix {
				status.LastHandshakeUnix = seconds
			}
			status.HasHandshake = true
		case "rx_bytes":
			if peer != nil {
				if bytes, err := strconv.ParseInt(value, 10, 64); err == nil {
					peer.RxBytes = bytes
				}
			}
		case "tx_bytes":
			if peer != nil {
				if bytes, err := strconv.ParseInt(value, 10, 64); err == nil {
					peer.TxBytes = bytes
				}
			}
		case "persistent_keepalive_interval":
			if peer != nil {
				if seconds, err := strconv.Atoi(value); err == nil {
					peer.PersistentKeepalive = seconds
				}
			}
		}
	}
	commit()
	return status, nil
}

func (tunnel *Tunnel) stack() (*netstack.Net, *parsedConfig, error) {
	tunnel.mu.Lock()
	defer tunnel.mu.Unlock()
	if tunnel.closed || tunnel.net == nil || tunnel.device == nil {
		return nil, nil, errors.New("the tunnel is not running")
	}
	return tunnel.net, tunnel.config, nil
}

func cloneConfig(config *parsedConfig) *parsedConfig {
	if config == nil {
		return nil
	}
	clone := &parsedConfig{
		PrivateKey: config.PrivateKey,
		Addresses:  append([]string(nil), config.Addresses...),
		DNS:        append([]string(nil), config.DNS...),
		MTU:        config.MTU,
		ListenPort: config.ListenPort,
		Peers:      make([]peerConfig, 0, len(config.Peers)),
	}
	for _, peer := range config.Peers {
		clone.Peers = append(clone.Peers, peerConfig{
			PublicKey:           peer.PublicKey,
			PresharedKey:        peer.PresharedKey,
			Endpoint:            peer.Endpoint,
			AllowedIPs:          append([]string(nil), peer.AllowedIPs...),
			PersistentKeepalive: peer.PersistentKeepalive,
		})
	}
	return clone
}
