# Pinnace for Android

Unofficial Android client for Pinnace. Not affiliated with or endorsed by the original developer.

A native Android remote desktop client for macOS hosts, built on the upstream
[PinnaceHost](https://github.com/hiouttime/PinnaceHost) Rust protocol core. Kotlin, Jetpack
Compose, and Material 3 Expressive — no WebView, no cross-platform UI framework, no reimplemented
wire protocol.

## Status

Milestones **M0** (upstream audit and toolchain) and **M1** (native core) are complete. **M2**
(direct connection and authentication), the **M3** media pipeline, the **M4** input/audio layer,
and the **M5** product UI are implemented but **not yet verified against a real, unmodified
PinnaceHost** — no reachable Mac was available. The app has host-profile storage, a
Keystore-wrapped identity, strict IP parsing, the admission/pairing state machine, a
`beginSession`/video decoder/receiver-report pipeline, pointer/scroll/magnify/key/text input with
control ownership, an AAC-ELD audio path, and the Material 3 screens: device list with grid/list
views, add/edit with address testing, the connect/pairing/password flow, a remote session with a
SurfaceView, touch and trackpad gestures, IME text entry, toolbar, statistics, and settings.
Claims stay at that level until they are true: **no authenticated session or remote desktop has
been rendered from a real host yet**.

Verified on 2026-12-07:

- Upstream pinned to `v0.1.5` (`c8f41be...`), protocol v1, Apache-2.0.
- `pinnace-ffi` cross-compiled for `arm64-v8a` and `x86_64` with NDK r30; every `.so` is 16 KB
  aligned.
- Host tests: `cargo test` (97 tests) and the FFI protocol vectors (8 tests) pass.
- Debug APK builds with AGP 9.4.1, Gradle 9.8.1, Kotlin 2.5.0, Compose BOM 2026.12.00 against
  API 37.1; `lintDebug` passes.
- Unit tests pass 13/13: strict IPv4/IPv6 and port parsing, TCP reachability probing, X11
  keysym mapping, and AAC-ELD AudioSpecificConfig generation.
- Instrumented tests pass 15/15 on an API 37 ARM64 emulator with 16 KB page size: four
  native-core codec/identity smoke tests, four admission tests against a fake host built from the
  upstream passkey functions, five video-packet validation tests, one end-to-end media test that
  encodes H.264 on the device, wraps it in the protocol's packet layout, parses it, and decodes all
  six frames through `VideoDecoder`, and one check that the device AAC decoder accepts the
  AAC-ELD configuration `AudioPlayer` uses.
- On the same emulator the product UI renders and navigates: empty state, add/edit host, saved
  host card, connect failure to an unreachable address (which exercises identity creation, the
  native connector, and the failure path), and settings with theme selection and identity reset.
- Not verified: a real TLS/QUIC/TCP connection to PinnaceHost, pairing against a Mac,
  `beginSession`, HEVC on a real host, audio playback with real host packets, or any remote
  desktop rendering.

See [docs/protocol-compatibility.md](docs/protocol-compatibility.md) for the full evidence and
open questions.

## Documents

- [WHITEPAPER.md](WHITEPAPER.md) — product scope, engineering standards, milestones.
- [docs/protocol-compatibility.md](docs/protocol-compatibility.md) — upstream pin, FFI audit,
  defects, unverified items.
- [docs/architecture.md](docs/architecture.md) — module boundaries and session plan.
- [docs/testing.md](docs/testing.md) — setup and commands.
- [docs/adr/](docs/adr/) — architecture decisions.

## Planned requirements

- PinnaceHost running on a Mac reachable by IP address (default port `5988`).
- Android 12 (API 31) or later; `arm64-v8a` as the shipping ABI.
- Direct IP connection only — no built-in VPN, relay, NAT traversal, discovery, or accounts.

## Building

Prerequisites and exact versions are in [docs/testing.md](docs/testing.md).

```sh
git submodule update --init --recursive

scripts/build-native.sh release       # arm64-v8a + x86_64 Rust core, 16 KB checked
scripts/generate-bindings.sh          # Kotlin UniFFI bindings (committed)
JAVA_HOME=<jdk21> ./gradlew :app:assembleDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`.

Tests:

```sh
scripts/verify-native.sh
JAVA_HOME=<jdk21> ./gradlew :app:connectedDebugAndroidTest
```

## Explicitly out of scope (MVP)

- Tailscale, WireGuard, Cloudflare, ICE/STUN/TURN, relays.
- mDNS/NSD discovery and network scanning.
- Accounts, telemetry, ads, or developer-operated services.
- Camera, HDR, 4:4:4, Conversations, window/Dock/Touch Bar UI.

## License

[Apache License 2.0](LICENSE). Upstream code remains under its own license; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
