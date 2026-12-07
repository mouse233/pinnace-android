# Pinnace for Android

Unofficial Android client for Pinnace. Not affiliated with or endorsed by the original developer.

A native Android remote desktop client for macOS hosts, built on the upstream
[PinnaceHost](https://github.com/hiouttime/PinnaceHost) Rust protocol core. Kotlin, Jetpack
Compose, and Material 3 Expressive — no WebView, no cross-platform UI framework, no reimplemented
wire protocol.

## Status

Milestone **M0** (upstream audit and toolchain) is complete; early M1 groundwork is in place.
The app currently installs and runs a Material 3 scaffold, and the pinned Rust core loads on
Android and passes an instrumented codec/identity smoke test. There is **no device list,
connection UI, pairing UI, or remote session yet**, and no authenticated session with a real
PinnaceHost has been demonstrated. Claims stay at that level until they are true.

Verified on 2026-12-07:

- Upstream pinned to `v0.1.5` (`c8f41be...`), protocol v1, Apache-2.0.
- `pinnace-ffi` cross-compiled for `arm64-v8a` and `x86_64` with NDK r30; every `.so` is 16 KB
  aligned.
- Host tests: `cargo test` (97 tests) and the FFI protocol vectors (8 tests) pass.
- Debug APK builds with AGP 9.4.1, Gradle 9.8.1, Kotlin 2.5.0, Compose BOM 2026.12.00 against
  API 37.1.
- Instrumented smoke test passes 4/4 on an API 37 ARM64 emulator with 16 KB page size.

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
