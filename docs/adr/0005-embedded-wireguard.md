# ADR 0005: Embedded userspace WireGuard via wireguard-go and gVisor

- Status: accepted
- Date: 2026-12-09

## Context

The product owner asked for WireGuard as a connection route for Pinnace without:

- implementing WireGuard or TCP/IP ourselves,
- using Android `VpnService`, a system TUN device, root or system routes,
- taking the system VPN slot,
- changing the pinned PinnaceHost Rust core or reimplementing its protocol, QUIC, TLS,
  pairing or identity checks.

The Android client already reaches a host through the Rust core's `PathGroup.addAddress`, which
accepts any IP literal and port and then performs QUIC or TLS/TCP, key pinning and admission. A
WireGuard integration should therefore give the Rust core a normal TCP/UDP endpoint while the
actual traffic leaves through WireGuard.

## Decision

### Libraries and build

- Use the official `golang.zx2c4.com/wireguard` module (`device`, `conn`,
  `tun/netstack`) and its pinned `gvisor.dev/gvisor` dependency.
- Build one gomobile bindings library from `native/wireguard` for `arm64-v8a` and `x86_64`.
- Pin Go 1.27.3, `golang.org/x/mobile` `v0.0.0-20261202152028-1141fba19917`, and the
  module versions in `native/wireguard/go.mod` / `go.sum`.
- `scripts/build-wireguard.sh` runs `gomobile bind`, verifies both ABIs and `0x4000` ELF LOAD
  alignment, and unpacks the result into `core/wireguard`. The AAR, jar and `.so` files are build
  products and are not committed.
- `core:wireguard` consumes the generated `classes.jar` and `src/main/jniLibs` directly. A local
  AAR dependency was rejected: an Android library cannot repackage a local AAR transitively.
- Gradle registers the script as an `Exec` task with declared inputs/outputs, so an unchanged Go
  module is not rebuilt on every Android build. The script also keeps a content stamp.

### Bridge shape

gomobile does not bind slice-typed struct fields (and dropped methods whose signatures used
slices), so configuration and status cross the boundary as JSON strings:

- `Wg.parseConfig(text) -> JSON`
- `Wg.validateConfigJSON(json)`
- `Wg.startTunnel(json) -> Tunnel`
- `Tunnel.statusJSON() -> JSON`
- `Tunnel.forward(host, port) -> Forwarder`
- `Forwarder.localPort()`

Go keeps typed structs internally; Kotlin mirrors them with kotlinx.serialization data classes in
`core:wireguard`. The Go decoder rejects unknown fields, so a model mismatch fails loudly. Secrets
are redacted from `toString`.

### Data path: loopback forwarder

For a WireGuard profile the app:

1. loads the saved tunnel configuration from Keystore-protected storage;
2. starts (or joins) one wireguard-go device with `netstack.CreateNetTUN`;
3. asks Go for one forwarder bound to `127.0.0.1:<random port>` whose TCP and UDP sockets share
   that port;
4. adds `127.0.0.1:<port>` to the existing Rust `PathGroup`;
5. leaves QUIC, TLS/TCP fallback, host-key pinning, pairing, admission and session handling
   unchanged.

The Go forwarder dials only the fixed target through `netstack.DialContextTCP` / `DialUDP`. UDP
keeps one connected netstack socket per local client address (datagram boundaries and sessions are
preserved); TCP supports concurrent connections and half-close. Targets must be IP literals inside
a peer's `AllowedIPs`, checked both by the forwarder and by wireguard-go; an out-of-tunnel target
can therefore never be sent through the system network.

### Lifecycle

- `WireGuardTunnelManager` owns every running device and forwarder, keyed by tunnel id and
  `(tunnel, target)`.
- Tunnels start on demand and are reference-counted across device-list probes, connection tests,
  pairing, sessions and reconnects. A 60-second idle grace avoids stopping and restarting a device
  between a probe and the session that follows it; nothing runs in the background by itself.
- A configuration edit does not cut a live session: the running device keeps the configuration it
  started with, and the next start uses the new one.
- `ConnectedHost.close()` releases its route lease; a route lease released after its last user
  closes the Go forwarder, and the forwarder's own reference keeps the device alive until the idle
  grace expires.
- Deleting a tunnel removes its encrypted document immediately and points bound profiles back at
  Direct. A device already serving a session keeps running from memory until that session releases
  its lease, then stops; no new connection can select the deleted tunnel.
- Android's default-network callback calls `Tunnel.Refresh()` (`device.BindUpdate`) for every
  running tunnel; the Rust core's own `networkChanged` path is unchanged.

### Storage and identity

- The full tunnel document, including the private key and any preshared keys, is encrypted with a
  non-exportable Android Keystore AES-256-GCM key and stored in app-private files. DataStore holds
  only tunnel id, name and timestamp.
- Imported `.conf` plaintext is parsed in Go and not retained.
- WireGuard identity is separate from the Pinnace device identity and the host's pinned key. A
  tunnel never replaces host-key pinning or admission.
- Deleting a tunnel deletes its encrypted document and points bound profiles back at Direct.

## Consequences and limits

- The app needs no VPN permission and coexists with a system VPN. Only `INTERNET` and the existing
  network-state permission are used; the WireGuard data path is ordinary UDP from the app process.
- The loopback port is not app-private on Android: another local app that guesses it can open the
  same fixed target. It still cannot bypass Pinnace admission or host-key pinning, and the port is
  chosen randomly per forwarder. This is documented in `docs/architecture.md`.
- `PostUp`, `PostDown`, `PreUp`, `PreDown`, `Table`, `SaveConfig`, `FwMark` and WireGuard
  obfuscation keys are rejected at import with explicit errors; they would run scripts, change
  system routing, or are not standard WireGuard.
- DNS is used only inside the tunnel (`netstack` resolver); the forwarder target must be an IP
  literal so the Rust core cannot resolve a name through the system resolver.
- MTU: the tunnel interface uses the configured MTU (default 1420; minimum 576, though IPv6 paths
  should use at least 1280). gVisor segments TCP to that MTU and fragments oversized UDP. The
  loopback socket the Rust core sees advertises a much larger MTU, so QUIC must not assume it can
  send large datagrams: the tunnel and any intermediate path decide. Pinnace's QUIC traffic is
  expected to stay near the usual ~1200-byte UDP payload; no application-level fragmentation or
  MTU spoofing is added.
- Peer `Endpoint` host names are resolved once when the tunnel starts, through the system resolver,
  because wireguard-go's `StdNetBind.ParseEndpoint` accepts only IP literals. The resolved address
  is what the device uses until the tunnel restarts; a DNS change needs a restart. The forwarder's
  *target* remains an IP literal and is never resolved through the system resolver.
- DNS: the configured DNS servers are handed to gVisor (`CreateNetTUN`), but the forwarder's target
  is required to be an IP literal so the Rust core never performs a system DNS lookup that would
  leave the tunnel. Search domains are rejected. DNS therefore only affects code that asks the
  netstack to resolve a name; the current Pinnace transport does not.
- Reachability of an unpaired host uses the Go `TCPProbe` (`BeginProbe`/`Await`), which dials the
  fixed target through gVisor. The forwarder's local listener accepting a connection is never
  treated as remote reachability.
- The client calls `PathGroup.connect()` directly under a finite timeout. In the pinned core,
  `confirmed()` observes QUIC probes only while `connect()` performs the QUIC/TLS-TCP race, so a
  QUIC-first gate would block TCP fallback. The timeout runs on the caller's dispatcher while the
  blocking UniFFI poll runs on `Dispatchers.IO`, so a busy native poll cannot freeze the UI. A
  cancelled/timed-out `connect()` frees the UniFFI Rust future, and the Kotlin finally block
  closes the connection, path group, identity and route lease.
- Test harness note: an in-process Rust `Listener` and client `PathGroup` share one Rust runtime
  and UniFFI poll table. On the emulator that combination intermittently stalls inside
  `ffi_*_rust_future_poll_*`; it is not the production shape (the host is a separate process).
  The stable Android transport tests therefore use TCP-only and timeout/cancel cases; QUIC-only
  and QUIC-preference are covered by the upstream Rust transport tests with a real Listener.
- Upstream limitation: a changed pinned key over QUIC sets `refusedKey()`; over a TCP-only path the
  pinning still fails the TLS handshake, but the typed API exposes it only as a network error, so
  the UI cannot always label that case "different device". It never accepts the host. A future
  upstream error variant could remove this ambiguity without changing the client's trust model.
- No real remote WireGuard peer or real PinnaceHost session was available in this environment.
  The Go tests run two real wireguard-go devices over loopback and exercise handshake, IPv4/IPv6,
  TCP/UDP, the forwarder and cleanup; device load/parse is covered by an instrumentation test.
  These are not remote-interoperability or real-Mac tests.

## Rejected alternatives

- **`VpnService`/system TUN**: takes the VPN slot, needs a foreground service and system routing,
  and contradicts the requirement that only Pinnace's own traffic uses the tunnel.
- **Forking or patching the Rust core** to add a custom transport: the loopback forwarder reuses
  every existing Rust path and identity check. No Rust change is needed, so non-necessity means no
  fork.
- **Binding an AAR into a library module**: AGP cannot repackage a local AAR transitively; the
  generated jar plus `jniLibs` is the supported layout here.
