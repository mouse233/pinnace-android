# ADR 0006: Tailscale and Cloudflare remote routes

- Status: accepted
- Date: 2026-12-12

## Context

The Android client started with direct IP and embedded WireGuard routes. The product owner asked
for the same remote access the macOS host already offers: an embedded Tailscale node, and the
person's own Cloudflare account as an ICE mailbox and TURN relay.

The pinned PinnaceHost `v0.1.6` core already exports everything the client side needs:

- `Tailnet.resume`, `TailnetLogin`, `tailnetGenerateMachineKey`, `tailnetLoginWithAuthKey`, and
  `Tailnet.join(group, hostKey, ip, label)`.
- `IceAgent.gather/candidates/credentials/mapping/addRemote/join(group, label, ufrag, pwd)/cancel`.
- `PathGroup.addAddress/connect/networkChanged/best/active/refusedKey`.

Both `Tailnet.join` and `IceAgent.join` add a **way** to an existing `PathGroup`. Rust keeps path
confirmation, ranking and migration; QUIC/TLS, host-key pinning, pairing and admission stay
unchanged. The Tailnet module is pure Rust and does not use `NEPacketTunnelProvider`, a TUN device,
root or a system VPN slot. The Cloudflare mailbox and TURN credentials are already produced by the
host and published in D1.

## Decision

### Shared route model

- `ConnectionMode` gains `Tailscale` and `Cloudflare`; both are explicit per-host modes, never a
  silent fallback from Direct or WireGuard.
- `ConnectionRoute` gains `Tailscale(ip, name)` and `Cloudflare(name)`.
- `RouteLease.prepare(group)` is the seam. Direct/WireGuard leases add addresses; remote leases run
  their `join` against the same group. `HostConnector` and `HostProbe` call it under a route-specific
  budget instead of assuming every route is a socket endpoint.
- A Cloudflare key read from D1 is stored as `cloudflareTargetKey` for signal addressing only.
  `hostKey` remains the pinned identity and is written only after a proven admission. The target key
  must match the admitted host key, or the connection is refused.

### Tailscale

- One process-wide `TailnetManager` owns the embedded node and its persisted state.
- Machine key and state JSON are sealed with Android Keystore AES-GCM (`SecretStore`); ordinary
  sign-out keeps the machine key but deletes the state.
- Interactive sign-in opens the Tailscale/Headscale URL; auth-key sign-in is available for headless
  and Headscale setups.
- A profile in Tailscale mode joins through `Tailnet.join`; peer discovery uses `Tailnet.peers()`.
  The first connection pairs exactly like a direct one.

### Cloudflare

- Kotlin implements the control plane the host's Swift code describes: OAuth Authorization Code +
  PKCE with a loopback redirect on `127.0.0.1`, rotating refresh tokens, D1 queries, and the flat
  offer/answer JSON from Protocol v1 section 11.
- The client is a consumer: it reads the `host` directory, inserts offers, and deletes the answer to
  its own attempt. It never creates the database, TURN key or host row.
- Two ICE attempts run concurrently: punching with the public STUN servers, and relaying with the
  host-published TURN credentials when present. `IceAgent.join` adds each selected pair to the same
  group; the first success returns, and the other attempt may later add a better way.
- The client requests only `account-settings.read`, `d1.read`, `d1.write` and `offline_access`
  (optionally account analytics for usage). It does not request `realtime.*`: the host publishes
  short-lived TURN credentials in its `host` row.
- The OAuth client ID is a public build value (`PINNACE_CLOUDFLARE_CLIENT_ID` /
  `pinnaceCloudflareClientId`). A build without it hides the Cloudflare controls; the host behaves
  the same way.

## Consequences

- No `VpnService`, system VPN slot, WebRTC stack, Pinnace-operated relay or account is introduced.
- The Android client still needs real-device verification against a real Mac, Tailnet and
  Cloudflare account, including CGNAT, UDP-blocked networks and network changes. The code compiles,
  and JVM tests cover PKCE and the signal JSON, but that is not interoperating evidence.
- The vendored ICE supports only `turn:` over UDP. Cloudflare relay therefore cannot recover on a
  network that blocks UDP; Tailscale DERP over TCP 443 is the better fallback there.
- D1 has no per-device row authorization: every device signed in to the same Cloudflare account can
  read host rows and signals. TLS pinning prevents impersonation, but not metadata exposure or a
  denial-of-service attempt. The privacy text says so.
- The client does not poll the mailbox in the background. Offers/answers are exchanged only during a
  connection attempt, and the device list does not probe remote routes on every foreground visit.
- Upstream's tailnet control code still reports an Android node as `linux` in its hostinfo. This is
  cosmetic for the client's own connection but can make the phone look host-capable to other
  Pinnace peers; a small upstream platform-name patch is a follow-up, not a blocker.

## Verification

- `./gradlew :app:testDebugUnitTest` covers RFC 7636 PKCE vectors, attempt generation, signal
  decoding/rejection, relay-candidate detection and mapping serialization.
- `./gradlew :app:compileDebugKotlin` and `:app:assembleDebug` pass.
- Real-device verification still needs: Tailscale browser/auth-key sign-in against a Headscale or
  Tailscale tailnet; Cloudflare OAuth against an OAuth client that allows loopback redirects; a host
  with remote access on; direct punch and TURN-only attempts; network switch during a live session;
  process death and Doze.
