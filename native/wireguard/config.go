// Package wg is the Android bridge to the official wireguard-go device and its
// gVisor netstack. It exposes only what Pinnace needs: a tunnel parsed from a
// wg-quick .conf, its live status, and loopback TCP/UDP forwarders that reach a
// fixed target inside the tunnel.
//
// Nothing in this package implements WireGuard cryptography or TCP/IP. The
// tunnel is wireguard-go; the stack is gVisor's; this file only validates
// configuration and translates it to the official UAPI that wireguard-go reads.
//
// gomobile does not bind slice-typed fields or some slice-typed signatures, so
// configuration and status cross the language boundary as JSON. Go keeps the
// typed structs below; Kotlin mirrors them with kotlinx.serialization data
// classes in core/wireguard.
package wg

import (
	"context"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/netip"
	"strconv"
	"strings"
	"time"
)

const (
	// DefaultMTU matches wg-quick's default and leaves room for WireGuard and
	// IPv6 headers on a 1500-byte path.
	DefaultMTU = 1420
	// MinMTU and MaxMTU bound a value that is handed to gVisor's stack.
	MinMTU = 576
	MaxMTU = 65535
)

type peerConfig struct {
	PublicKey           string   `json:"publicKey"`
	PresharedKey        string   `json:"presharedKey,omitempty"`
	Endpoint            string   `json:"endpoint,omitempty"`
	AllowedIPs          []string `json:"allowedIPs"`
	PersistentKeepalive int      `json:"persistentKeepalive"`
}

type parsedConfig struct {
	PrivateKey string       `json:"privateKey"`
	Addresses  []string     `json:"addresses"`
	DNS        []string     `json:"dns"`
	MTU        int          `json:"mtu"`
	ListenPort int          `json:"listenPort"`
	Peers      []peerConfig `json:"peers"`
}

// unsupportedInterfaceKeys are wg-quick directives that would run scripts or
// change the host's routing table. An Android userspace tunnel must not do
// either, so importing such a file is refused with a specific message instead
// of silently ignoring it.
var unsupportedInterfaceKeys = map[string]string{
	"postup":     "PostUp runs a script and is not supported on Android",
	"postdown":   "PostDown runs a script and is not supported on Android",
	"preup":      "PreUp runs a script and is not supported on Android",
	"predown":    "PreDown runs a script and is not supported on Android",
	"table":      "Table changes the system routing table and is not supported; the tunnel is userspace-only",
	"saveconfig": "SaveConfig is not supported; edit the tunnel in Pinnace instead",
	"fwmark":     "FwMark applies to the kernel interface and is not supported",
	"jc":         "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"jmin":       "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"jmax":       "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"s1":         "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"s2":         "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"h1":         "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"h2":         "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"h3":         "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"h4":         "WireGuard obfuscation (Jc/Jmin/Jmax/S1/S2/H1-H4) is not part of the standard protocol",
	"dns_search": "DNS search domains are not supported; only DNS server addresses are used",
	"dnssearch":  "DNS search domains are not supported; only DNS server addresses are used",
}

// ParseConfig reads wg-quick's INI format and returns the validated
// configuration as JSON. It accepts only the keys this userspace tunnel can
// honour and reports unsupported directives instead of dropping them.
func ParseConfig(text string) (string, error) {
	config, err := parseConfigText(text)
	if err != nil {
		return "", err
	}
	encoded, err := json.Marshal(config)
	if err != nil {
		return "", fmt.Errorf("encode the configuration: %w", err)
	}
	return string(encoded), nil
}

// ValidateConfigJSON checks a configuration built by the app's editor. It is
// the same validation StartTunnel applies, exposed so the UI can show an error
// before saving.
func ValidateConfigJSON(configJSON string) error {
	config, err := decodeConfig(configJSON)
	if err != nil {
		return err
	}
	return validateConfig(config)
}

func decodeConfig(configJSON string) (*parsedConfig, error) {
	decoder := json.NewDecoder(strings.NewReader(configJSON))
	decoder.DisallowUnknownFields()
	var config parsedConfig
	if err := decoder.Decode(&config); err != nil {
		return nil, fmt.Errorf("the configuration is not valid: %w", err)
	}
	if decoder.More() {
		return nil, errors.New("the configuration has trailing JSON")
	}
	return &config, nil
}

func parseConfigText(text string) (*parsedConfig, error) {
	config := &parsedConfig{MTU: DefaultMTU}
	section := ""
	seenInterface := false
	seenPeer := false
	seenPrivateKey := false
	seenMTU := false
	seenListenPort := false
	peer := peerConfig{}
	peers := []peerConfig{}

	finishPeer := func() {
		if seenPeer {
			peers = append(peers, peer)
		}
		peer = peerConfig{}
		seenPeer = false
	}

	lines := strings.Split(strings.ReplaceAll(text, "\r\n", "\n"), "\n")
	for number, raw := range lines {
		line := strings.TrimSpace(strings.TrimSuffix(raw, "\r"))
		if line == "" || strings.HasPrefix(line, "#") || strings.HasPrefix(line, ";") {
			continue
		}
		if strings.HasPrefix(line, "[") {
			if !strings.HasSuffix(line, "]") {
				return nil, fmt.Errorf("line %d: a section header must end with ']'", number+1)
			}
			name := strings.ToLower(strings.TrimSpace(line[1 : len(line)-1]))
			switch name {
			case "interface":
				if seenInterface {
					return nil, fmt.Errorf("line %d: a configuration has one [Interface] section", number+1)
				}
				finishPeer()
				seenInterface = true
				section = "interface"
			case "peer":
				finishPeer()
				seenPeer = true
				section = "peer"
			default:
				return nil, fmt.Errorf("line %d: unknown section [%s]", number+1, name)
			}
			continue
		}
		key, value, ok := strings.Cut(line, "=")
		if !ok {
			return nil, fmt.Errorf("line %d: expected Key = Value", number+1)
		}
		key = strings.ToLower(strings.TrimSpace(key))
		value = strings.TrimSpace(value)
		if key == "" {
			return nil, fmt.Errorf("line %d: the key is empty", number+1)
		}
		switch section {
		case "interface":
			switch key {
			case "privatekey":
				if seenPrivateKey {
					return nil, fmt.Errorf("line %d: PrivateKey appears twice", number+1)
				}
				seenPrivateKey = true
				config.PrivateKey = value
			case "address":
				config.Addresses = append(config.Addresses, splitList(value)...)
			case "dns":
				config.DNS = append(config.DNS, splitList(value)...)
			case "mtu":
				if seenMTU {
					return nil, fmt.Errorf("line %d: MTU appears twice", number+1)
				}
				seenMTU = true
				mtu, err := strconv.Atoi(value)
				if err != nil {
					return nil, fmt.Errorf("line %d: MTU must be a number", number+1)
				}
				config.MTU = mtu
			case "listenport":
				if seenListenPort {
					return nil, fmt.Errorf("line %d: ListenPort appears twice", number+1)
				}
				seenListenPort = true
				port, err := strconv.Atoi(value)
				if err != nil || port < 0 || port > 65535 {
					return nil, fmt.Errorf("line %d: ListenPort must be 0–65535", number+1)
				}
				config.ListenPort = port
			default:
				if reason, unsupported := unsupportedInterfaceKeys[key]; unsupported {
					return nil, fmt.Errorf("line %d: %s", number+1, reason)
				}
				return nil, fmt.Errorf("line %d: unsupported Interface key %q", number+1, key)
			}
		case "peer":
			switch key {
			case "publickey":
				peer.PublicKey = value
			case "presharedkey":
				peer.PresharedKey = value
			case "endpoint":
				peer.Endpoint = value
			case "allowedips":
				peer.AllowedIPs = append(peer.AllowedIPs, splitList(value)...)
			case "persistentkeepalive":
				keepalive, err := parseKeepalive(value)
				if err != nil {
					return nil, fmt.Errorf("line %d: %v", number+1, err)
				}
				peer.PersistentKeepalive = keepalive
			default:
				return nil, fmt.Errorf("line %d: unsupported Peer key %q", number+1, key)
			}
		default:
			return nil, fmt.Errorf("line %d: a key appears before any section", number+1)
		}
	}
	finishPeer()
	config.Peers = peers
	if !seenInterface {
		return nil, errors.New("the configuration has no [Interface] section")
	}
	if err := validateConfig(config); err != nil {
		return nil, err
	}
	return config, nil
}

func validateConfig(config *parsedConfig) error {
	if config == nil {
		return errors.New("the configuration is empty")
	}
	if _, err := parseKey(config.PrivateKey); err != nil {
		return fmt.Errorf("PrivateKey: %w", err)
	}
	if len(config.Addresses) == 0 {
		return errors.New("at least one Interface Address is required")
	}
	for _, address := range config.Addresses {
		prefix, err := netip.ParsePrefix(strings.TrimSpace(address))
		if err != nil {
			return fmt.Errorf("Address %q is not a CIDR prefix", address)
		}
		if prefix.Addr().Zone() != "" {
			return fmt.Errorf("Address %q has a zone, which is not supported", address)
		}
	}
	for _, server := range config.DNS {
		if _, err := netip.ParseAddr(strings.TrimSpace(server)); err != nil {
			return fmt.Errorf("DNS %q is not an IP address; search domains are not supported", server)
		}
	}
	if config.MTU == 0 {
		config.MTU = DefaultMTU
	}
	if config.MTU < MinMTU || config.MTU > MaxMTU {
		return fmt.Errorf("MTU must be %d–%d", MinMTU, MaxMTU)
	}
	if config.ListenPort < 0 || config.ListenPort > 65535 {
		return errors.New("ListenPort must be 0–65535")
	}
	if len(config.Peers) == 0 {
		return errors.New("at least one [Peer] is required")
	}
	seen := map[string]bool{}
	for index, peer := range config.Peers {
		if _, err := parseKey(peer.PublicKey); err != nil {
			return fmt.Errorf("Peer %d PublicKey: %w", index+1, err)
		}
		if peer.PresharedKey != "" {
			if _, err := parseKeyAllowZero(peer.PresharedKey); err != nil {
				return fmt.Errorf("Peer %d PresharedKey: %w", index+1, err)
			}
		}
		if peer.Endpoint != "" {
			if err := validateEndpoint(peer.Endpoint); err != nil {
				return fmt.Errorf("Peer %d Endpoint: %w", index+1, err)
			}
		}
		if len(peer.AllowedIPs) == 0 {
			return fmt.Errorf("Peer %d has no AllowedIPs", index+1)
		}
		for _, allowed := range peer.AllowedIPs {
			if _, err := netip.ParsePrefix(strings.TrimSpace(allowed)); err != nil {
				return fmt.Errorf("Peer %d AllowedIPs %q is not a CIDR prefix", index+1, allowed)
			}
		}
		if peer.PersistentKeepalive < 0 || peer.PersistentKeepalive > 65535 {
			return fmt.Errorf("Peer %d PersistentKeepalive must be 0–65535", index+1)
		}
		canonical := strings.ToLower(strings.ReplaceAll(peer.PublicKey, " ", ""))
		if seen[canonical] {
			return fmt.Errorf("Peer %d repeats a PublicKey", index+1)
		}
		seen[canonical] = true
	}
	return nil
}

func splitList(value string) []string {
	parts := strings.Split(value, ",")
	result := make([]string, 0, len(parts))
	for _, part := range parts {
		if trimmed := strings.TrimSpace(part); trimmed != "" {
			result = append(result, trimmed)
		}
	}
	return result
}

func parseKeepalive(value string) (int, error) {
	if strings.EqualFold(value, "off") {
		return 0, nil
	}
	seconds, err := strconv.Atoi(value)
	if err != nil || seconds < 0 || seconds > 65535 {
		return 0, errors.New("PersistentKeepalive must be a number of seconds or 'off'")
	}
	return seconds, nil
}

func validateEndpoint(value string) error {
	host, portText, err := net.SplitHostPort(value)
	if err != nil {
		return errors.New("must be host:port (IPv6 in brackets)")
	}
	if host == "" {
		return errors.New("the host is empty")
	}
	port, err := strconv.Atoi(portText)
	if err != nil || port < 1 || port > 65535 {
		return errors.New("the port must be 1–65535")
	}
	if ip, err := netip.ParseAddr(host); err == nil && ip.Zone() != "" {
		return errors.New("a zone is not supported")
	}
	return nil
}

const zeroKeyHex = "0000000000000000000000000000000000000000000000000000000000000000"

// parseKey accepts WireGuard's standard base64 spelling of a 32-byte key and
// refuses the all-zero key, which cannot identify a peer or a device.
func parseKey(value string) ([32]byte, error) {
	key, err := parseKeyAllowZero(value)
	if err != nil {
		return key, err
	}
	zero := true
	for _, b := range key {
		if b != 0 {
			zero = false
			break
		}
	}
	if zero {
		return key, errors.New("is all zeros")
	}
	return key, nil
}

// parseKeyAllowZero is for a preshared key, where all zeros means "none".
func parseKeyAllowZero(value string) ([32]byte, error) {
	var key [32]byte
	text := strings.TrimSpace(value)
	if text == "" {
		return key, errors.New("is empty")
	}
	raw, err := base64.StdEncoding.DecodeString(text)
	if err != nil {
		if raw, err = base64.RawStdEncoding.DecodeString(text); err != nil {
			return key, errors.New("is not valid base64")
		}
	}
	if len(raw) != 32 {
		return key, fmt.Errorf("is %d bytes, not 32", len(raw))
	}
	copy(key[:], raw)
	return key, nil
}

func keyHex(value string) (string, error) {
	key, err := parseKey(value)
	if err != nil {
		return "", err
	}
	return hex.EncodeToString(key[:]), nil
}

func keyHexAllowZero(value string) (string, error) {
	key, err := parseKeyAllowZero(value)
	if err != nil {
		return "", err
	}
	return hex.EncodeToString(key[:]), nil
}

func hexToBase64(value string) string {
	raw, err := hex.DecodeString(value)
	if err != nil || len(raw) != 32 {
		return value
	}
	return base64.StdEncoding.EncodeToString(raw)
}

// uapi renders the official userspace configuration wireguard-go reads. Every
// key here is hex, as the UAPI requires; the .conf spelling is base64.
func (config *parsedConfig) uapi() (string, error) {
	privateKey, err := keyHex(config.PrivateKey)
	if err != nil {
		return "", fmt.Errorf("PrivateKey: %w", err)
	}
	var b strings.Builder
	fmt.Fprintf(&b, "private_key=%s\n", privateKey)
	if config.ListenPort != 0 {
		fmt.Fprintf(&b, "listen_port=%d\n", config.ListenPort)
	}
	b.WriteString("replace_peers=true\n")
	for index, peer := range config.Peers {
		publicKey, err := keyHex(peer.PublicKey)
		if err != nil {
			return "", fmt.Errorf("PublicKey: %w", err)
		}
		fmt.Fprintf(&b, "public_key=%s\n", publicKey)
		if peer.PresharedKey != "" {
			preshared, err := keyHexAllowZero(peer.PresharedKey)
			if err != nil {
				return "", fmt.Errorf("PresharedKey: %w", err)
			}
			// An all-zero key is WireGuard's spelling of "no preshared key";
			// wireguard-go clears it, and omitting it is equivalent.
			if preshared != zeroKeyHex {
				fmt.Fprintf(&b, "preshared_key=%s\n", preshared)
			}
		}
		if peer.Endpoint != "" {
			endpoint, err := resolveEndpoint(peer.Endpoint)
			if err != nil {
				return "", fmt.Errorf("Peer %d Endpoint: %w", index+1, err)
			}
			fmt.Fprintf(&b, "endpoint=%s\n", endpoint)
		}
		if peer.PersistentKeepalive != 0 {
			fmt.Fprintf(&b, "persistent_keepalive_interval=%d\n", peer.PersistentKeepalive)
		}
		b.WriteString("replace_allowed_ips=true\n")
		for _, allowed := range peer.AllowedIPs {
			fmt.Fprintf(&b, "allowed_ip=%s\n", strings.TrimSpace(allowed))
		}
	}
	return b.String(), nil
}

// resolveEndpoint turns a wg-quick Endpoint into the IP literal wireguard-go's
// UAPI parser requires. wireguard-go's StdNetBind.ParseEndpoint uses
// netip.ParseAddrPort and does not resolve names. Resolution happens once when
// the tunnel starts, like wg-quick; a DNS change needs a tunnel restart.
func resolveEndpoint(value string) (string, error) {
	host, port, err := net.SplitHostPort(value)
	if err != nil {
		return "", errors.New("must be host:port (IPv6 in brackets)")
	}
	if ip, err := netip.ParseAddr(host); err == nil {
		if ip.Zone() != "" {
			return "", errors.New("a zone is not supported")
		}
		return net.JoinHostPort(ip.Unmap().String(), port), nil
	}
	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	addresses, err := net.DefaultResolver.LookupNetIP(ctx, "ip", host)
	if err != nil {
		return "", fmt.Errorf("resolving %q: %w", value, err)
	}
	if len(addresses) == 0 {
		return "", fmt.Errorf("resolving %q: no addresses", value)
	}
	// Prefer IPv4 when a name has both, as a mobile network is more likely to
	// have a working IPv4 path; an IPv6-only name still works.
	chosen := addresses[0]
	for _, address := range addresses {
		if address.Is4() {
			chosen = address
			break
		}
	}
	return net.JoinHostPort(chosen.Unmap().String(), port), nil
}

func interfaceAddresses(config *parsedConfig) []netip.Addr {
	addresses := make([]netip.Addr, 0, len(config.Addresses))
	for _, raw := range config.Addresses {
		if prefix, err := netip.ParsePrefix(strings.TrimSpace(raw)); err == nil {
			addresses = append(addresses, prefix.Addr())
		}
	}
	return addresses
}

func dnsServers(config *parsedConfig) []netip.Addr {
	servers := make([]netip.Addr, 0, len(config.DNS))
	for _, raw := range config.DNS {
		if addr, err := netip.ParseAddr(strings.TrimSpace(raw)); err == nil {
			servers = append(servers, addr)
		}
	}
	return servers
}

// targetAllowed reports whether target falls in one of the peers' AllowedIPs.
// The WireGuard device enforces the same rule; checking here yields a clear
// error instead of packets that disappear, and makes the forwarder's fixed
// target auditable.
func targetAllowed(config *parsedConfig, target netip.Addr) bool {
	for _, peer := range config.Peers {
		for _, raw := range peer.AllowedIPs {
			prefix, err := netip.ParsePrefix(strings.TrimSpace(raw))
			if err == nil && prefix.Contains(target) {
				return true
			}
		}
	}
	return false
}
