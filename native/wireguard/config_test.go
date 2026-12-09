package wg

import (
	"crypto/rand"
	"encoding/base64"
	"fmt"
	"net/netip"
	"strings"
	"testing"
)

func newKey(t testing.TB) string {
	t.Helper()
	key := make([]byte, 32)
	if _, err := rand.Read(key); err != nil {
		t.Fatalf("read random key: %v", err)
	}
	// Clamp the same way WireGuard does; the device accepts any non-zero key,
	// but a clamped key is what a real .conf carries.
	key[0] &= 248
	key[31] &= 127
	key[31] |= 64
	return base64.StdEncoding.EncodeToString(key)
}

func sampleConfig(t testing.TB) string {
	t.Helper()
	return fmt.Sprintf(`
# a comment
[Interface]
PrivateKey = %s
Address = 10.7.0.2/24, fd00:7::2/64
DNS = 1.1.1.1, 2606:4700:4700::1111
MTU = 1280
ListenPort = 51820

[Peer]
PublicKey = %s
PresharedKey = %s
Endpoint = vpn.example.com:51820
AllowedIPs = 0.0.0.0/0, ::/0
PersistentKeepalive = 25

[Peer]
PublicKey = %s
Endpoint = [2001:db8::1]:51820
AllowedIPs = 10.9.0.0/16
`, newKey(t), newKey(t), newKey(t), newKey(t))
}

func TestParseConfig(t *testing.T) {
	config, err := parseConfigText(sampleConfig(t))
	if err != nil {
		t.Fatalf("ParseConfig: %v", err)
	}
	if config.MTU != 1280 || config.ListenPort != 51820 {
		t.Fatalf("unexpected interface: %+v", config)
	}
	if len(config.Addresses) != 2 || len(config.DNS) != 2 {
		t.Fatalf("unexpected addresses/dns: %+v", config)
	}
	if len(config.Peers) != 2 {
		t.Fatalf("expected two peers, got %d", len(config.Peers))
	}
	if config.Peers[0].PersistentKeepalive != 25 {
		t.Fatalf("unexpected keepalive: %+v", config.Peers[0])
	}
	if config.Peers[1].Endpoint != "[2001:db8::1]:51820" {
		t.Fatalf("unexpected endpoint: %q", config.Peers[1].Endpoint)
	}
	if got := len(config.Peers[1].AllowedIPs); got != 1 {
		t.Fatalf("expected one AllowedIPs entry, got %d", got)
	}
}

func TestParseConfigRejectsUnsupportedDirectives(t *testing.T) {
	cases := map[string]string{
		"script":     "[Interface]\nPrivateKey = " + newKey(t) + "\nAddress = 10.0.0.2/32\nPostUp = echo hi\n[Peer]\nPublicKey = " + newKey(t) + "\nAllowedIPs = 0.0.0.0/0\n",
		"table":      "[Interface]\nPrivateKey = " + newKey(t) + "\nAddress = 10.0.0.2/32\nTable = off\n[Peer]\nPublicKey = " + newKey(t) + "\nAllowedIPs = 0.0.0.0/0\n",
		"saveconfig": "[Interface]\nPrivateKey = " + newKey(t) + "\nAddress = 10.0.0.2/32\nSaveConfig = true\n[Peer]\nPublicKey = " + newKey(t) + "\nAllowedIPs = 0.0.0.0/0\n",
	}
	for name, text := range cases {
		t.Run(name, func(t *testing.T) {
			if _, err := ParseConfig(text); err == nil {
				t.Fatal("expected an unsupported-directive error")
			}
		})
	}
}

func TestValidateConfig(t *testing.T) {
	private := newKey(t)
	public := newKey(t)
	valid := func() *parsedConfig {
		return &parsedConfig{
			PrivateKey: private,
			Addresses:  []string{"10.0.0.2/32"},
			Peers: []peerConfig{{
				PublicKey:  public,
				Endpoint:   "127.0.0.1:51820",
				AllowedIPs: []string{"10.0.0.0/24"},
			}},
		}
	}
	if err := validateConfig(valid()); err != nil {
		t.Fatalf("valid config rejected: %v", err)
	}

	cases := map[string]func(*parsedConfig){
		"private key":      func(c *parsedConfig) { c.PrivateKey = "not base64" },
		"missing address":  func(c *parsedConfig) { c.Addresses = nil },
		"bad address":      func(c *parsedConfig) { c.Addresses = []string{"10.0.0.2"} },
		"bad dns":          func(c *parsedConfig) { c.DNS = []string{"example.com"} },
		"low mtu":          func(c *parsedConfig) { c.MTU = 100 },
		"missing peers":    func(c *parsedConfig) { c.Peers = nil },
		"no allowed ips":   func(c *parsedConfig) { c.Peers[0].AllowedIPs = nil },
		"bad allowed ip":   func(c *parsedConfig) { c.Peers[0].AllowedIPs = []string{"10.0.0.0"} },
		"bad endpoint":     func(c *parsedConfig) { c.Peers[0].Endpoint = "127.0.0.1" },
		"bad keepalive":    func(c *parsedConfig) { c.Peers[0].PersistentKeepalive = 70000 },
		"repeated peer":    func(c *parsedConfig) { c.Peers = append(c.Peers, c.Peers[0]) },
		"zero private key": func(c *parsedConfig) { c.PrivateKey = base64.StdEncoding.EncodeToString(make([]byte, 32)) },
	}
	for name, mutate := range cases {
		t.Run(name, func(t *testing.T) {
			config := valid()
			mutate(config)
			if err := validateConfig(config); err == nil {
				t.Fatalf("expected %s to be rejected", name)
			}
		})
	}
}

func TestUAPIIsHex(t *testing.T) {
	private := newKey(t)
	public := newKey(t)
	config := &parsedConfig{
		PrivateKey: private,
		Addresses:  []string{"10.0.0.2/32"},
		MTU:        DefaultMTU,
		ListenPort: 51820,
		Peers: []peerConfig{{
			PublicKey:  public,
			Endpoint:   "192.0.2.1:51820",
			AllowedIPs: []string{"0.0.0.0/0"},
		}},
	}
	uapi, err := config.uapi()
	if err != nil {
		t.Fatalf("uapi: %v", err)
	}
	if !strings.Contains(uapi, "replace_peers=true") {
		t.Fatalf("UAPI is missing replace_peers:\n%s", uapi)
	}
	if strings.Contains(uapi, private) || strings.Contains(uapi, public) {
		t.Fatalf("UAPI leaked the base64 key instead of its hex form:\n%s", uapi)
	}
	if !strings.Contains(uapi, "allowed_ip=0.0.0.0/0") {
		t.Fatalf("UAPI is missing the allowed prefix:\n%s", uapi)
	}
}

func netipMustParse(t testing.TB, text string) netip.Addr {
	t.Helper()
	addr, err := netip.ParseAddr(text)
	if err != nil {
		t.Fatalf("parse %q: %v", text, err)
	}
	return addr
}

func TestUAPIResolvesEndpointHostname(t *testing.T) {
	config := &parsedConfig{
		PrivateKey: newKey(t),
		Addresses:  []string{"10.0.0.2/32"},
		Peers: []peerConfig{{
			PublicKey:  newKey(t),
			Endpoint:   "localhost:51820",
			AllowedIPs: []string{"10.0.0.0/24"},
		}},
	}
	uapi, err := config.uapi()
	if err != nil {
		t.Fatalf("uapi: %v", err)
	}
	var endpoint string
	for _, line := range strings.Split(uapi, "\n") {
		if strings.HasPrefix(line, "endpoint=") {
			endpoint = strings.TrimPrefix(line, "endpoint=")
		}
	}
	if endpoint == "" {
		t.Fatalf("UAPI has no endpoint:\n%s", uapi)
	}
	parsed, err := netip.ParseAddrPort(endpoint)
	if err != nil {
		t.Fatalf("endpoint %q is not an IP literal: %v", endpoint, err)
	}
	if parsed.Port() != 51820 {
		t.Fatalf("endpoint %q lost its port", endpoint)
	}
	if strings.Contains(uapi, "localhost") {
		t.Fatalf("UAPI still carries a hostname:\n%s", uapi)
	}
}

func TestResolveEndpointKeepsIpLiterals(t *testing.T) {
	for _, value := range []string{"192.0.2.1:51820", "[2001:db8::1]:51820"} {
		resolved, err := resolveEndpoint(value)
		if err != nil {
			t.Fatalf("resolve %q: %v", value, err)
		}
		if _, err := netip.ParseAddrPort(resolved); err != nil {
			t.Fatalf("resolved %q to %q, not an IP literal", value, resolved)
		}
	}
}

func TestZeroPresharedKeyIsOmitted(t *testing.T) {
	config := &parsedConfig{
		PrivateKey: newKey(t),
		Addresses:  []string{"10.0.0.2/32"},
		Peers: []peerConfig{{
			PublicKey:    newKey(t),
			PresharedKey: "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
			AllowedIPs:   []string{"10.0.0.0/24"},
		}},
	}
	if err := validateConfig(config); err != nil {
		t.Fatalf("an all-zero preshared key means none: %v", err)
	}
	uapi, err := config.uapi()
	if err != nil {
		t.Fatalf("uapi: %v", err)
	}
	if strings.Contains(uapi, "preshared_key") {
		t.Fatalf("a zero preshared key must be omitted:\n%s", uapi)
	}
}

func TestTargetAllowed(t *testing.T) {
	config := &parsedConfig{Peers: []peerConfig{{
		AllowedIPs: []string{"10.8.0.0/24", "fd00:8::/64"},
	}}}
	if !targetAllowed(config, netipMustParse(t, "10.8.0.5")) {
		t.Fatal("expected 10.8.0.5 to be allowed")
	}
	if !targetAllowed(config, netipMustParse(t, "fd00:8::5")) {
		t.Fatal("expected fd00:8::5 to be allowed")
	}
	if targetAllowed(config, netipMustParse(t, "10.9.0.5")) {
		t.Fatal("expected 10.9.0.5 to be refused")
	}
}
