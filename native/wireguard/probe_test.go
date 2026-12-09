package wg

import (
	"encoding/json"
	"testing"
	"time"
)

func awaitProbe(t *testing.T, probe *TCPProbe) tcpProbeResult {
	t.Helper()
	encoded, err := probe.Await()
	if err != nil {
		t.Fatalf("await probe: %v", err)
	}
	var result tcpProbeResult
	if err := json.Unmarshal([]byte(encoded), &result); err != nil {
		t.Fatalf("decode probe result %q: %v", encoded, err)
	}
	return result
}

func TestProbeReachesARealRemoteListener(t *testing.T) {
	a, b := startPair(t)
	port, stop := tcpEcho(t, b, "10.13.0.2")
	defer stop()

	probe, err := a.BeginProbe("10.13.0.2", port, 12_000)
	if err != nil {
		t.Fatalf("begin probe: %v", err)
	}
	result := awaitProbe(t, probe)
	if result.Outcome != "reachable" {
		t.Fatalf("expected reachable, got %+v", result)
	}
	if result.Millis < 0 || result.Millis > 12_000 {
		t.Fatalf("unreasonable remote connect time: %+v", result)
	}
}

func TestProbeDoesNotAcceptALocalForwarderForADeadRemote(t *testing.T) {
	aConfig, _ := pairedConfigs(t)
	aConfig.Peers[0].Endpoint = "127.0.0.1:1" // the peer never answers
	a, err := startTunnel(aConfig)
	if err != nil {
		t.Fatalf("start tunnel: %v", err)
	}
	defer a.Close()
	// The forwarder binds a healthy loopback listener, but its WireGuard peer
	// does not exist, so the remote target cannot be reached.
	forwarder, err := a.Forward("10.13.0.2", 5988)
	if err != nil {
		t.Fatalf("forward: %v", err)
	}
	defer forwarder.Close()

	probe, err := a.BeginProbe("10.13.0.2", 5988, 500)
	if err != nil {
		t.Fatalf("begin probe: %v", err)
	}
	result := awaitProbe(t, probe)
	if result.Outcome == "reachable" {
		t.Fatalf("a live local listener must not make a dead remote target reachable: %+v", result)
	}
	if result.Outcome != "timeout" && result.Outcome != "unreachable" {
		t.Fatalf("expected timeout/unreachable, got %+v", result)
	}
}

func TestProbeReportsRefusedWhenTheRemotePortIsClosed(t *testing.T) {
	a, _ := startPair(t)
	probe, err := a.BeginProbe("10.13.0.2", 1, 12_000)
	if err != nil {
		t.Fatalf("begin probe: %v", err)
	}
	result := awaitProbe(t, probe)
	if result.Outcome != "refused" {
		t.Fatalf("expected refused for a closed remote port, got %+v", result)
	}
}

func TestProbeTimesOutWhenThePeerNeverAnswers(t *testing.T) {
	aConfig, _ := pairedConfigs(t)
	aConfig.Peers[0].Endpoint = "127.0.0.1:1" // nothing listens there
	a, err := startTunnel(aConfig)
	if err != nil {
		t.Fatalf("start tunnel: %v", err)
	}
	defer a.Close()

	started := time.Now()
	probe, err := a.BeginProbe("10.13.0.2", 5988, 400)
	if err != nil {
		t.Fatalf("begin probe: %v", err)
	}
	result := awaitProbe(t, probe)
	if result.Outcome != "timeout" {
		t.Fatalf("expected timeout, got %+v", result)
	}
	if elapsed := time.Since(started); elapsed > 3*time.Second {
		t.Fatalf("the probe took %v; the timeout was not respected", elapsed)
	}
}

func TestProbeCancelReleasesTheDial(t *testing.T) {
	aConfig, _ := pairedConfigs(t)
	aConfig.Peers[0].Endpoint = "127.0.0.1:1"
	a, err := startTunnel(aConfig)
	if err != nil {
		t.Fatalf("start tunnel: %v", err)
	}
	defer a.Close()

	probe, err := a.BeginProbe("10.13.0.2", 5988, 30_000)
	if err != nil {
		t.Fatalf("begin probe: %v", err)
	}
	done := make(chan tcpProbeResult, 1)
	go func() {
		encoded, err := probe.Await()
		if err != nil {
			done <- tcpProbeResult{Outcome: "error:" + err.Error()}
			return
		}
		var result tcpProbeResult
		_ = json.Unmarshal([]byte(encoded), &result)
		done <- result
	}()
	time.Sleep(100 * time.Millisecond)
	probe.Cancel()
	select {
	case result := <-done:
		if result.Outcome != "canceled" {
			t.Fatalf("expected canceled, got %+v", result)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("Cancel did not stop the probe")
	}
}

func TestProbeValidatesItsTarget(t *testing.T) {
	a, _ := startPair(t)
	if _, err := a.BeginProbe("192.0.2.10", 5988, 1_000); err == nil {
		t.Fatal("a target outside AllowedIPs must be refused")
	}
	if _, err := a.BeginProbe("mac.local", 5988, 1_000); err == nil {
		t.Fatal("a hostname target must be refused")
	}
	if _, err := a.BeginProbe("10.13.0.2", 0, 1_000); err == nil {
		t.Fatal("an invalid port must be refused")
	}
	a.Close()
	if _, err := a.BeginProbe("10.13.0.2", 5988, 1_000); err == nil {
		t.Fatal("a closed tunnel must refuse the probe")
	}
}
