# Pinnace for Android

Unofficial Android client for Pinnace. Not affiliated with or endorsed by the original developer.

A native Android remote desktop client for macOS hosts, built on the upstream
[PinnaceHost](https://github.com/hiouttime/PinnaceHost) Rust protocol core. Kotlin, Jetpack
Compose, and Material 3 Expressive — no WebView, no cross-platform UI framework, no reimplemented
wire protocol.

## Status

Milestones **M0** (upstream audit and toolchain) and **M1** (native core) are complete. **M2**
(direct connection and authentication), the **M3** media pipeline, the **M4** input/audio layer,
the **M5** product UI, the **M6** release preparation, the **M7** launcher and display
correctness work, the **M8** preview, bitrate, unlock and close-control completion, and the **M9**
protocol completion are implemented but **not yet verified against a real, unmodified
PinnaceHost** — no reachable Mac was available. The app has host-profile storage, a
Keystore-wrapped identity, strict IP parsing, the admission/pairing state machine, a
`beginSession`/video decoder/receiver-report pipeline, pointer/scroll/magnify/key/text input with
control ownership, an AAC-ELD/Opus audio path, and the Material 3 screens: device list with grid/list
views, add/edit with address testing, the connect/pairing/password flow, a remote session with a
SurfaceView, touch and trackpad gestures, IME text entry, statistics, and settings. After a
session is ready, hosts that advertise the launcher feature show a Material 3 launcher built
from the Mac's real windows, Dock and installed apps (with host-supplied icons and window
thumbnails); choosing one opens it on the display with a persistent title bar carrying Actions
and More. Hosts without the feature go straight to the display. The picture is fitted inside the
safe drawing area above the bar, touches on black bars are ignored, and viewport changes send
`resizeDisplay`. M8 adds the host's remaining client-facing messages: a screen preview fetched
before the session starts (kept in memory only), a live bitrate cap, a locked-Mac unlock overlay
with Android biometric/device-credential auth for an optionally saved password, and the
two-step traffic-light close control. M9 closes the five remaining MVP protocol gaps: a
`ConnectivityManager` callback re-races the connection's paths after a network change, only
codecs the client can decode are advertised, the profile's bitrate/frame/audio settings seed the
session, a banner names the device operating the Mac (or says none does) with take-control, and
the IME row follows the host's focused field and caret. M10 closes the remaining client-side
protocol preferences: a fitted/original-size layout toggle sent as `setFitsContent`, a per-host
watch-only role (`SessionRole.OBSERVE`), HDR and 4:4:4 advertised only when the device's HEVC
decoder reports them, and an IME row gated on `HostFeature.TEXT_INPUT`. Full camera capture stays
out of scope: the client answers a camera request with `captureFailed(off)`. M11 adds the iOS-style
per-host connection settings to the Edit page — sound, automatic or custom performance, maximum
frame rate and bitrate, and HDR — with automatic mode lowering quality on a metered network, and
makes that page reachable both from the Devices menu and, without dropping the stream, from a live
session's More sheet. A later pass closed the remaining client-side gaps: DNS-SD discovery of
hosts with their pairing window open, authenticated reachability checks on the device list, the
core's transport log in Settings, path diagnostics in the statistics sheet, Opus decoding when the
device's decoder accepts it, automatic reconnection with backoff after a dropped connection, and
passphrase-protected backup/restore of the device identity so pairings survive a reinstall. The
WireGuard extension adds an embedded userspace tunnel (official wireguard-go + gVisor, no
`VpnService`), `.conf`/QR-image import, Keystore-sealed tunnel keys, a per-device Direct or
WireGuard route, and a loopback TCP/UDP forwarder that keeps the Rust core's QUIC/TLS, host-key
pinning and admission unchanged. See [docs/adr/0005-embedded-wireguard.md](docs/adr/0005-embedded-wireguard.md)
and [docs/release.md](docs/release.md) for what remains unverified. A streaming display
also continues in a native picture-in-picture window: swiping home animates the picture into a
PiP window with
automatic entry, the same Surface keeps decoding, and the Mac's display keeps its resolution until
the window grows back. Claims stay at that level until they are true: **no authenticated session
or remote desktop has been rendered from a real host yet**, and the launcher's real-host content,
icons, thumbnails and launch results are equally unverified.

Verified on 2026-12-07 (M10/M11 unit tests on 2026-12-08):

- Upstream pinned to `v0.1.6` (`2b45092...`), protocol v1, Apache-2.0.
- `pinnace-ffi` cross-compiled for `arm64-v8a` and `x86_64` with NDK r30; every `.so` is 16 KB
  aligned.
- Host tests: `cargo test` (97 tests) and the FFI protocol vectors (8 tests) pass.
- Debug APK builds with AGP 9.4.1, Gradle 9.8.1, Kotlin 2.5.0, Compose BOM 2026.12.00 (Material 3
  overridden to 1.6.0-alpha02) against API 37.2; `lintDebug` passes.
- Unit tests pass 69/69: strict IPv4/IPv6 and port parsing, TCP reachability probing, X11
  keysym mapping, AAC-ELD AudioSpecificConfig generation, launcher search/menu-path mapping,
  aspect-fit viewport math, IME row placement, PiP aspect capping, close-control rectangle
  mapping, HEVC capability mapping, the memory-only preview cache, and automatic/custom stream
  limit selection.
- Instrumented tests pass 18/18 on an API 37 ARM64 emulator with 16 KB page size: four
  native-core codec/identity smoke tests, four admission tests against a fake host built from the
  upstream passkey functions, five video-packet validation tests, one end-to-end media test that
  encodes H.264 on the device, wraps it in the protocol's packet layout, parses it, and decodes all
  six frames through `VideoDecoder`, one check that the device AAC decoder accepts the AAC-ELD
  configuration `AudioPlayer` uses, one UI regression test that launches `MainActivity` and opens
  the add-device and settings screens, and two launcher rendering tests (sections, search
  filtering) against a synthetic snapshot.
- On the same emulator the product UI renders and navigates: empty state, add/edit host, saved
  host card, connect failure to an unreachable address (which exercises identity creation, the
  native connector, and the failure path), and settings with theme selection and identity reset.
- A fresh clone of the committed tree builds without the Gradle build cache:
  `scripts/build-native.sh release` (Rust and NDK), then `clean testDebugUnitTest lintDebug
  assembleDebug`. CI performs the same steps from the pinned submodule.
- Not verified: a real TLS/QUIC/TCP connection to PinnaceHost, pairing against a Mac,
  `beginSession`, HEVC on a real host, audio playback with real host packets, any remote desktop
  rendering, or the launcher (`fetchLauncher`, icons/thumbnails, `openApp`/`showWindow`,
  `closeWindow`, menu bar/menu, Dock menu) against a Mac. The launcher also needs PinnaceHost's
  Accessibility permission; without it the host returns a notice and the app shows it. Preview,
  bitrate, unlock and the two-step close control are likewise untested against a host, as are the
  ownership banner, the caret-following IME row, network-change recovery and picture-in-picture.
  The fitted/original-size layout switch, the watch-only role, and capability-gated HDR/4:4:4 are
  likewise unverified against a host (and, for HDR, against an HDR display). The connection
  settings' chosen limits and their metered-network fallback are unverified against a host too.

See [docs/protocol-compatibility.md](docs/protocol-compatibility.md) for the full evidence and
open questions, and [docs/release.md](docs/release.md) for the installable artifact, CI scope,
security review and the complete **Not tested** matrix.

## Documents

- [WHITEPAPER.md](WHITEPAPER.md) — product scope, engineering standards, milestones.
- [docs/protocol-compatibility.md](docs/protocol-compatibility.md) — upstream pin, FFI audit,
  defects, unverified items.
- [docs/architecture.md](docs/architecture.md) — module boundaries and session plan.
- [docs/testing.md](docs/testing.md) — setup and commands.
- [docs/release.md](docs/release.md) — APK, CI, security review, test matrix, limitations.
- [docs/adr/](docs/adr/) — architecture decisions.

## Requirements

- PinnaceHost running on a Mac reachable by IP address (default port `5988`).
- Android 12 (API 31) or later; `arm64-v8a` as the shipping ABI.
- Direct connections by address, a host found through its DNS-SD advertisement, or an embedded
  WireGuard tunnel to an address inside it. No system VPN, relay, NAT traversal or accounts; the
  WireGuard route does not take the Android VPN slot and can coexist with a system VPN.

## Building

Prerequisites and exact versions are in [docs/testing.md](docs/testing.md).

```sh
git submodule update --init --recursive

scripts/build-native.sh release       # arm64-v8a + x86_64 Rust core, 16 KB checked
scripts/build-wireguard.sh            # wireguard-go + gVisor AAR, 16 KB checked
scripts/generate-bindings.sh          # Kotlin UniFFI bindings (committed)
JAVA_HOME=<jdk21> ./gradlew :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. CI builds it on every push and
attaches it to the workflow run. Release builds are unsigned; see
[docs/release.md](docs/release.md) for signing and the security review.

## First connection and troubleshooting

1. Run PinnaceHost v0.1.6 on the Mac, grant Screen Recording (and Audio Recording for sound), and
   open its pairing window.
2. Add the Mac's IPv4/IPv6 address and port (default `5988`) in the app, or use the search action
   to pick up a host advertising `_pinnace._tcp` with its pairing window open.
3. Connect and enter the six-digit code; a Mac login password is asked only if the host wants one.
   On Android 17 the system also asks to allow local network access; a direct connection needs it,
   and after a denial the app offers a shortcut to its settings.
4. To reach a Mac through WireGuard, import its `.conf` (or a QR image) in Settings → WireGuard
   tunnels, then choose WireGuard in the device's Connection route and enter the PinnaceHost IP
   and port inside that tunnel. The tunnel starts when a probe or session uses it and stops after
   an idle minute; it never captures other apps' traffic.

- "No answer from the host": check the address, that both devices are on the same network, and
  that the host's pairing window is open. "Test connection" only proves the TCP port answers; it
  does not prove identity.
- "A different device answered": the saved host key no longer matches. If you replaced the Mac or
  reinstalled PinnaceHost, forget the pairing and pair again.
- "Screen Recording permission": grant it in System Settings and restart PinnaceHost.
- A host that chooses H.264 is supported; a compatible host normally sends HEVC, which every
  API 31+ device with an HEVC decoder can play.

Tests:

```sh
scripts/verify-native.sh
JAVA_HOME=<jdk21> ./gradlew :app:connectedDebugAndroidTest
```

## Explicitly out of scope

- Tailscale, Cloudflare, ICE/STUN/TURN, relays. (The embedded WireGuard route was added after the
  MVP as a userspace extension; it is not `VpnService` and does not capture other apps.)
- Active network scanning. Discovery only consumes a host's DNS-SD advertisement, which the
  protocol publishes while its pairing window is open.
- Accounts, telemetry, ads, or developer-operated services.
- Camera capture and Conversations. HDR and 4:4:4 are advertised only when the device's decoder
  reports them; neither path has been verified against a host or an HDR display.

The native Mac window/Dock/menu-bar launcher and the Touch Bar UI are outside the whitepaper's
MVP list (section 2); they were added as M7 at the product owner's request using only the pinned
host's launcher messages.
It is not a modification of PinnaceHost and does not invent protocol messages.

## License

[Apache License 2.0](LICENSE). Upstream code remains under its own license; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
