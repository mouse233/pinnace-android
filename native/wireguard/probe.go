package wg

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/netip"
	"strings"
	"sync"
	"time"

	"golang.zx2c4.com/wireguard/tun/netstack"
)

const (
	defaultProbeTimeout = 8 * time.Second
	maxProbeTimeout     = 60 * time.Second
)

// tcpProbeResult is what the app receives from a remote TCP probe. The outcome
// is one of reachable, refused, timeout, unreachable, unavailable, canceled or
// failed; millis measures the real dial through the tunnel, never the loopback
// forwarder's local accept.
type tcpProbeResult struct {
	Outcome string `json:"outcome"`
	Millis  int64  `json:"millis"`
	Detail  string `json:"detail,omitempty"`
}

// TCPProbe is one in-flight remote TCP reachability check through a tunnel.
// BeginProbe creates it; Await performs the dial once; Cancel may stop the dial
// from another goroutine. The handle carries no tunnel reference of its own:
// the app's WireGuardTunnelManager route lease keeps the tunnel alive.
type TCPProbe struct {
	mu     sync.Mutex
	stack  *netstack.Net
	target netip.AddrPort
	ctx    context.Context
	cancel context.CancelFunc
	waited bool
}

// BeginProbe validates a remote target and prepares a TCP dial through the
// gVisor stack. It does not connect yet, so the caller can arrange cancellation
// before blocking in Await. A target outside the peers' AllowedIPs is refused
// here and can never be sent through the system network.
func (tunnel *Tunnel) BeginProbe(targetHost string, targetPort, timeoutMs int) (*TCPProbe, error) {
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
	target = target.Unmap()
	if !targetAllowed(config, target) {
		return nil, fmt.Errorf("%s is not covered by any peer's AllowedIPs", target)
	}
	timeout := defaultProbeTimeout
	if timeoutMs > 0 {
		timeout = time.Duration(timeoutMs) * time.Millisecond
	}
	if timeout > maxProbeTimeout {
		timeout = maxProbeTimeout
	}
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	return &TCPProbe{
		stack:  stack,
		target: netip.AddrPortFrom(target, uint16(targetPort)),
		ctx:    ctx,
		cancel: cancel,
	}, nil
}

// Await performs the remote TCP connection and returns its JSON result. Only a
// completed TCP handshake with the target is reported as reachable; a live local
// forwarder listener is irrelevant to this call.
func (probe *TCPProbe) Await() (string, error) {
	if probe == nil {
		return "", errors.New("the probe is empty")
	}
	probe.mu.Lock()
	if probe.waited {
		probe.mu.Unlock()
		return "", errors.New("the probe already ran")
	}
	probe.waited = true
	stack := probe.stack
	target := probe.target
	ctx := probe.ctx
	probe.mu.Unlock()
	defer probe.cancel()

	started := time.Now()
	conn, err := stack.DialContextTCP(ctx, &net.TCPAddr{
		IP:   net.IP(target.Addr().AsSlice()),
		Port: int(target.Port()),
	})
	millis := time.Since(started).Milliseconds()
	if err == nil {
		_ = conn.Close()
		return marshalProbe(tcpProbeResult{Outcome: "reachable", Millis: millis})
	}
	return marshalProbe(classifyProbeError(err, ctx, millis))
}

// Cancel stops Await, if it is running, and makes a later Await return canceled.
// It is idempotent and safe to call after Await returned.
func (probe *TCPProbe) Cancel() {
	if probe == nil {
		return
	}
	probe.mu.Lock()
	cancel := probe.cancel
	probe.mu.Unlock()
	if cancel != nil {
		cancel()
	}
}

func marshalProbe(result tcpProbeResult) (string, error) {
	encoded, err := json.Marshal(result)
	if err != nil {
		return "", fmt.Errorf("encode probe result: %w", err)
	}
	return string(encoded), nil
}

func classifyProbeError(err error, ctx context.Context, millis int64) tcpProbeResult {
	result := tcpProbeResult{Millis: millis, Detail: err.Error()}
	switch {
	case errors.Is(err, context.Canceled), errors.Is(ctx.Err(), context.Canceled):
		result.Outcome = "canceled"
	case errors.Is(err, context.DeadlineExceeded), errors.Is(ctx.Err(), context.DeadlineExceeded):
		result.Outcome = "timeout"
	default:
		var netErr net.Error
		if errors.As(err, &netErr) && netErr.Timeout() {
			result.Outcome = "timeout"
			break
		}
		text := strings.ToLower(err.Error())
		switch {
		case strings.Contains(text, "refused"):
			result.Outcome = "refused"
		case strings.Contains(text, "unreachable"), strings.Contains(text, "no route"),
			strings.Contains(text, "host is down"):
			result.Outcome = "unreachable"
		case strings.Contains(text, "closed"), strings.Contains(text, "not running"):
			result.Outcome = "unavailable"
		default:
			result.Outcome = "failed"
		}
	}
	if result.Outcome == "canceled" {
		result.Detail = "the probe was canceled"
	} else if result.Outcome == "timeout" {
		result.Detail = "the tunnel target did not answer in time"
	}
	return result
}
