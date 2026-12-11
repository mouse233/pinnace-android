<img src="docs/assets/store-icon-512.png" width="72" height="72" alt="Pinnace (Unofficial) icon">

# Pinnace for Android

[![CI](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml/badge.svg)](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
![Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)
![PinnaceHost v0.1.6](https://img.shields.io/badge/PinnaceHost-v0.1.6%20(Protocol%20v1)-555)

English | [简体中文](README.zh-CN.md)

Unofficial Android client for Pinnace. Not affiliated with or endorsed by the original developer.

A native Android remote desktop client for macOS hosts, built on the upstream
[PinnaceHost](https://github.com/hiouttime/PinnaceHost) Rust protocol core. Kotlin, Jetpack
Compose, and Material 3 Expressive — no WebView, no cross-platform UI framework, no reimplemented
wire protocol.

## Status

Built against `PinnaceHost v0.1.6` (`2b45092`, protocol v1). Upstream Rust core and vector tests,
Go userspace WireGuard loopback tests, JVM unit tests, Android lint, and API 37 emulator
instrumented tests pass, **but nothing has been verified against a real, unmodified PinnaceHost on
a Mac yet** because no reachable Mac was available during development. Pairing, live video/audio
decoding, launcher thumbnails/menus, Picture-in-Picture, and network recovery against a real host
all remain untested end to end. See [docs/protocol-compatibility.md](docs/protocol-compatibility.md)
and [docs/release.md](docs/release.md) for the test matrix and open items.

## Features

- **Connection & discovery:** Direct IPv4/IPv6 connections (QUIC with TLS 1.3/TCP fallback,
  default port `5988`), DNS-SD discovery (`_pinnace._tcp`) for hosts with their pairing window
  open, per-host address testing and authenticated probes, network-change path re-racing, and
  automatic reconnect with backoff.
- **Embedded WireGuard route:** Optional per-device userspace tunnel (`wireguard-go` + gVisor)
  without `VpnService`, root, or taking the system VPN slot. Supports `.conf` import, on-device QR
  image decoding, manual entry, and Keystore-sealed tunnel keys.
- **Identity & pairing:** Keystore-wrapped P-256 device identity with passphrase-protected
  backup/restore, 6-digit pairing verification with pinned host keys, Mac login password prompts,
  and optional biometric/device-credential unlock for locked Macs and macOS auth prompts.
- **Video & audio:** Hardware HEVC/H.264 decoding onto `SurfaceView`, capability-gated HDR and
  4:4:4, 48 kHz stereo AAC-ELD/Opus audio (probed from `MediaCodec`), metered-network bitrate
  capping and custom FPS/bitrate settings, fitted/original-size layout switching, and native
  Picture-in-Picture.
- **Input & Mac controls:** Direct tap, phased trackpad scroll with momentum, two-finger
  right-click, pan/pinch-to-zoom, physical mouse and keyboard (X11 keysyms), caret-following IME
  row, control-ownership banner (`Control` / `Watch only`), and two-step traffic-light window
  close control.
- **Launcher & UI:** Material 3 launcher drawer for Mac windows, Dock, and installed apps (with
  search), menu bar actions, Touch Bar controls, live statistics overlay, redacted core transport
  logs, adaptive phone/tablet/foldable layouts, System/Light/Dark themes with Dynamic Color, and
  English / Simplified Chinese localization.

## Requirements

- PinnaceHost `v0.1.6` running on a Mac (macOS 15+) reachable by IP address (default port `5988`).
- Android 12 (API 31) or later; `arm64-v8a` as the shipping ABI (`x86_64` is packaged for
  emulators; no 32-bit ABIs).
- Direct connections by IP literal, DNS-SD advertisement, or the embedded WireGuard route. No
  system VPN, relay, NAT traversal, or accounts are required.

## First connection

1. Run `PinnaceHost v0.1.6` on the Mac, grant **Screen Recording** (and **Audio Recording** for
   sound, plus **Accessibility** for the launcher, menu bar, Touch Bar, and input), and open its
   pairing window.
2. Build the debug APK or grab `pinnace-debug-apk` from a successful
   [GitHub Actions CI](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml) run.
   Release builds are currently unsigned; see [docs/release.md](docs/release.md).
3. Add the Mac's IPv4/IPv6 address and port (`5988`) in the app, or use **Find nearby hosts** to
   pick up a host advertising `_pinnace._tcp`. On Android 17+, allow local network access when
   prompted (direct connections need it).
4. Connect and enter the 6-digit pairing code; enter a Mac login password if the host asks for one.
5. To connect over WireGuard instead, import a `.conf` or QR image in **Settings → WireGuard
   tunnels**, then set the device's **Connection route** to **WireGuard** and enter the
   PinnaceHost IP and port inside that tunnel. The tunnel starts on demand and stops after an idle
   minute without capturing other apps' traffic.

## Troubleshooting

- **"No answer from the host"**: Check the IP address, port (`5988`), that both devices are on the
  same network (or reachable over the tunnel), and that the host's pairing window is open.
  **Test connection** only proves the TCP port answers; it does not verify host identity.
- **"Different device"**: The saved host key no longer matches (for example, after reinstalling
  PinnaceHost or switching Macs). Open **Edit**, forget the pairing, and pair again.
- **Missing screen or empty launcher**: Grant **Screen Recording** and **Accessibility** to
  PinnaceHost in macOS System Settings and restart PinnaceHost.
- **Codec mismatch**: `PinnaceHost v0.1.6` requires HEVC and AAC-ELD support from the client;
  devices missing one of those decoders will mute audio or fail session negotiation.

## Building and tests

Prerequisites and exact pinned versions are in [docs/testing.md](docs/testing.md).

```sh
git submodule update --init --recursive

scripts/build-native.sh release       # arm64-v8a + x86_64 Rust core, 16 KB aligned
scripts/build-wireguard.sh            # wireguard-go + gVisor library, 16 KB aligned
JAVA_HOME=/path/to/jdk21 ./gradlew :app:assembleDebug
# Or build R8-minified split release APKs (arm64-v8a, x86_64, universal):
JAVA_HOME=/path/to/jdk21 ./gradlew :app:assembleRelease -PsplitAbi=true
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. UniFFI Kotlin bindings in
`core/protocol/` are committed; only run `scripts/generate-bindings.sh` after updating
`native/PinnaceHost`.

Tests:

```sh
scripts/verify-native.sh
(cd native/wireguard && go test ./... -count=1)
JAVA_HOME=/path/to/jdk21 ./gradlew :app:testDebugUnitTest :core:wireguard:testDebugUnitTest :app:lintDebug
JAVA_HOME=/path/to/jdk21 ./gradlew :app:connectedDebugAndroidTest
```

## Out of scope

- Tailscale, Cloudflare, ICE/STUN/TURN, and relays. (The embedded WireGuard route is a userspace
  extension; it does not use `VpnService` or capture other apps.)
- Active network scanning. Discovery only listens for `_pinnace._tcp` DNS-SD advertisements
  published while a host's pairing window is open.
- Accounts, telemetry, ads, or developer-operated services.
- Phone-to-Mac camera capture (`captureWanted` is answered with `captureFailed(off)`) and the
  `v0.1.6` `Agent*` thread protocol.

## Documents

- [docs/architecture.md](docs/architecture.md) — module boundaries, session flow, media/input,
  launcher, and WireGuard route.
- [docs/protocol-compatibility.md](docs/protocol-compatibility.md) — upstream pin, FFI audit,
  toolchain choices, and open questions.
- [docs/protocol-usage-audit.md](docs/protocol-usage-audit.md) — message-by-message audit of
  Pinnace protocol v1 usage.
- [docs/testing.md](docs/testing.md) — local setup, commands, benchmarks, and known test gaps.
- [docs/release.md](docs/release.md) — APK packaging, CI workflow, security review, test matrix,
  and known limitations.
- [docs/adr/](docs/adr/) — architecture decision records.
- [docs/whitepaper.md](docs/whitepaper.md) — original engineering specification (Chinese).
- [CONTRIBUTING.md](CONTRIBUTING.md) — contribution guidelines.

## License

[Apache License 2.0](LICENSE). Upstream and third-party code remains under its own license; see
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
