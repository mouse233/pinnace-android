# <img src="docs/assets/store-icon-512.png" width="40" height="40" align="absmiddle" alt="Pinnace (Unofficial) icon"> Pinnace for Android

[![CI](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml/badge.svg)](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
![Android 12+](https://img.shields.io/badge/Android-12%2B%20(API%2031%2B)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-7F52FF?logo=kotlin&logoColor=white)
![PinnaceHost v0.1.7](https://img.shields.io/badge/PinnaceHost-v0.1.7%20(Protocol%20v1)-555)

English | [简体中文](docs/README.zh-CN.md)

Unofficial Android client for Pinnace. Not affiliated with or endorsed by the original developer.

A native Android remote desktop client for macOS hosts, built on the upstream
[PinnaceHost](https://github.com/hiouttime/PinnaceHost) Rust protocol core. Kotlin, Jetpack
Compose, and Material 3 Expressive — no WebView, no cross-platform UI framework, no reimplemented
wire protocol.

> [!IMPORTANT]
> - This is an early alpha release and may still contain many bugs. [Issues](https://github.com/mouse233/pinnace-android/issues) and [Pull Requests](https://github.com/mouse233/pinnace-android/pulls) are welcome.
> - Prebuilt releases do not currently configure a Cloudflare OAuth client; built-in Cloudflare support is still under evaluation.

![Pinnace for Android device list, remote desktop, app launcher, data usage, connection settings, and app settings](docs/assets/screenshots.jpg)

## Status

Built against `PinnaceHost v0.1.7` (`b2e9efe`, protocol v1). Upstream Rust core and vector tests,
Go userspace WireGuard loopback tests, JVM unit tests, Android lint, and API 37 emulator
instrumented tests pass. v0.1.7 renumbered the protocol's messages without changing its version, so
this build connects to PinnaceHost `v0.1.7` only; clipboard sync, updating the host from the phone,
and the developer-tools device bridge are not taken from it yet. See
[docs/protocol-compatibility.md](docs/protocol-compatibility.md)
and [docs/release.md](docs/release.md) for compatibility notes and release packaging details.

## Features

- **Connection & discovery:** Direct IPv4/IPv6 connections (QUIC with TLS 1.3/TCP fallback,
  default port `5988`), DNS-SD discovery (`_pinnace._tcp`) for hosts with their pairing window
  open, per-host address testing and authenticated probes, network-change path re-racing, and
  automatic reconnect with backoff.
- **Embedded WireGuard route:** Optional per-device userspace tunnel (`wireguard-go` + gVisor)
  without `VpnService`, root, or taking the system VPN slot. Supports `.conf` import, on-device QR
  image decoding, manual entry, Keystore-sealed tunnel keys, and strict **Use WireGuard only**
  isolation.
- **Remote routes:** Optional **Tailscale** (including custom control server / auth key for
  Headscale) and **Cloudflare** routes for connecting from outside the local network. Tailscale
  runs an embedded userspace Tailnet node (no `VpnService`, no system VPN slot); Cloudflare uses the
  person's own account for the D1 ICE mailbox and Realtime TURN relay. Both still use pinned-key TLS
  and the normal pairing/password admission, and race automatically alongside direct addresses unless
  the host is pinned to WireGuard only.
- **Identity & pairing:** Keystore-wrapped P-256 device identity, 6-digit pairing verification
  with pinned host keys, Mac login password prompts,
  and optional biometric/device-credential unlock for locked Macs and macOS auth prompts.
- **Video & audio:** Hardware-accelerated (`MediaCodec`) HEVC/H.264 decoding onto `SurfaceView`,
  capability-gated HDR and 4:4:4, 48 kHz stereo AAC-ELD/Opus audio (probed from `MediaCodec`),
  metered-network bitrate capping and custom FPS/bitrate settings, logical desktop sizing
  (`Native` / `1:1` / `Large`), fitted/original-size layout switching, and native Picture-in-Picture.
- **Input & Mac controls:** Direct tap, phased trackpad scroll with momentum, long-press or
  two-finger tap right-click, two-finger pan/pinch-to-zoom, physical mouse and keyboard (X11
  keysyms), direct IME input with optional auto-keyboard and remote caret indicator,
  control-ownership banner (with **Take control**), and two-step traffic-light window close
  control.
- **Launcher & UI:** Material 3 launcher drawer for Mac windows, Dock, and installed apps (with
  search), menu bar actions, Touch Bar controls, live statistics overlay, redacted core transport
  logs, adaptive phone/tablet/foldable layouts, System/Light/Dark themes with Dynamic Color,
  optional pure-black OLED remote skin, and English / Simplified Chinese localization.

## Requirements

- PinnaceHost `v0.1.7` running on a Mac (macOS 15+); default port `5988` for direct and WireGuard
  connections.
- Android 12 (API 31) or later; `arm64-v8a` as the shipping ABI (`x86_64` is packaged for
  emulators; no 32-bit ABIs).
- Direct connections by IP literal, DNS-SD advertisement, the embedded WireGuard route, or an
  optional Tailscale/Cloudflare remote route. Direct and WireGuard need no account; Tailscale
  needs a tailnet (or Headscale server), and Cloudflare needs an OAuth client ID in the build plus
  the person's own Cloudflare account. No developer-operated relay or account is used.

## First connection

1. Run `PinnaceHost v0.1.7` on the Mac, grant **Screen Recording** (and **Audio Recording** for
   sound, plus **Accessibility** for the launcher, menu bar, Touch Bar, and input), and open its
   pairing window.
2. Download an APK from [GitHub Releases](https://github.com/mouse233/pinnace-android/releases) or
   grab `pinnace-debug-apk` from a successful
   [GitHub Actions CI](https://github.com/mouse233/pinnace-android/actions/workflows/ci.yml) run,
   or build from source. Release builds in CI are unsigned unless signing secrets are configured;
   see [docs/release.md](docs/release.md).
3. Tap **Add device** (or **Add your Mac**) to automatically scan **Nearby devices** advertising
   `_pinnace._tcp`, or choose **Add manually** to enter the Mac's IPv4/IPv6 address and port
   (`5988`). On Android 17+, allow local network access when prompted (direct connections need it).
4. Connect and enter the 6-digit pairing code; enter a Mac login password if the host asks for one.
5. To connect over WireGuard instead, import a `.conf` or QR image in **Settings → WireGuard
   tunnels**, then open the device's **Edit** page, tap **Configure** under **WireGuard**, select
   the tunnel, and enter the **Host address in tunnel** and port (enable **Use WireGuard only** to
   prevent direct or remote fallback). The tunnel starts on demand and stops after an idle minute
   without capturing other apps' traffic.
6. For a remote route, sign in under **Settings → Tailscale** and add a Mac from the peer list (or
   from **Tailnet hosts** on the **Add device** page), or follow the
   [Cloudflare setup](#cloudflare-setup). The first connection uses the same pairing flow as a direct
   connection.

## Troubleshooting

- **"No answer from the host"**: Check the IP address, port (`5988`), that both devices are on the
  same network (or reachable over the tunnel), and that the host's pairing window is open. For an
  unpaired host, **Test connection** only proves reachability; it does not verify host identity
  until you pair.
- **"Different device"**: The saved host key no longer matches (for example, after reinstalling
  PinnaceHost or switching Macs). Open **Edit**, forget the pairing, and pair again.
- **Missing screen or empty launcher**: Grant **Screen Recording** and **Accessibility** to
  PinnaceHost in macOS System Settings and restart PinnaceHost.
- **Codec mismatch**: `PinnaceHost v0.1.7` requires HEVC and AAC-ELD support from the client;
  devices missing one of those decoders will mute audio or fail session negotiation.
- **"The host and this app disagree about the protocol"**: v0.1.7 renumbered the protocol's control
  messages without changing the protocol version, so this build connects only to PinnaceHost
  `v0.1.7`. A Mac still on `v0.1.6` or earlier fails this way; update PinnaceHost on the Mac.
  A host that names another protocol version in its preamble says which end to update instead.

## Building and tests

Release channels (**Stable** from `v*` tags, rolling **Beta** pre-releases from `main`, and
side-by-side **Debug** builds from CI) and the deterministic `versionCode` scheme are documented in
[docs/release.md](docs/release.md). Prerequisites and exact pinned versions are in
[docs/testing.md](docs/testing.md).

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

The embedded Tailscale node signs in at runtime. To enable Cloudflare in your own build, follow the
[Cloudflare setup](#cloudflare-setup).

Tests:

```sh
scripts/verify-native.sh
(cd native/wireguard && go test ./... -count=1)
JAVA_HOME=/path/to/jdk21 ./gradlew :app:testDebugUnitTest :core:wireguard:testDebugUnitTest :app:lintDebug
JAVA_HOME=/path/to/jdk21 ./gradlew :app:connectedDebugAndroidTest
```

## Cloudflare setup

Creating an OAuth client is a one-time step for the APK builder. Prebuilt releases do not currently
include a Cloudflare OAuth Client ID, so **Settings → Cloudflare** shows **Not configured** unless
you build with your own Client ID. If your APK already has Cloudflare enabled, start at
[Sign in and add your Mac](#3-sign-in-and-add-your-mac).

### 1. Create a Cloudflare OAuth client

Select your account in the Cloudflare dashboard and open **Manage Account → OAuth clients →
Create client**. Creating an OAuth client requires the **Super Administrator**, **Administrator**,
or **OAuth Client Write** role on that account. [Cloudflare OAuth client guide](https://developers.cloudflare.com/fundamentals/oauth/create-an-oauth-client/)

| Setting | Value |
| --- | --- |
| Client name | Any name, for example `Pinnace Android` |
| Response type | `code` |
| Grant types | `authorization_code` and `refresh_token` |
| Token authentication method | `none`. Pinnace uses PKCE (`S256`). |
| Redirect URL | `http://127.0.0.1` |

Enter the redirect URL exactly as shown, with no port, path, or trailing slash. Android opens
Cloudflare in a Custom Tab, then receives the callback on a temporary loopback port on the phone.

Select these required scopes.

- `account-settings.read` to list the Cloudflare accounts available to the sign-in.
- `d1.read` and `d1.write` to find the Mac and exchange offers and answers through D1.
- `offline_access` to refresh the session. Cloudflare adds it when you enable `refresh_token`.

The Android app reads the short-lived TURN credentials published by the Mac in D1. [Cloudflare scope and grant reference](https://developers.cloudflare.com/api/iam/oauth-clients/methods/create/)

Keep **Private** for yourself or members of the account that owns the OAuth client. This setup can
leave **Client URL** empty and needs no domain. To distribute an APK that users from other Cloudflare
accounts can authorize, make the OAuth client **Public** after verifying the **Client URL** domain.
The loopback redirect still uses the value in the table. [Cloudflare visibility and domain verification](https://developers.cloudflare.com/fundamentals/oauth/create-an-oauth-client/#client-url-domain-ownership-verification)

### 2. Build with the Client ID

Complete the native build steps under [Building and tests](#building-and-tests), then pass the OAuth
**Client ID** to Gradle. This is a public identifier that is embedded in the APK.

```sh
JAVA_HOME=/path/to/jdk21 PINNACE_CLOUDFLARE_CLIENT_ID='your-client-id' \
  ./gradlew :app:assembleDebug
```

You can also pass `-PpinnaceCloudflareClientId=your-client-id` to Gradle. Supply the ID to the
release build as well if you distribute an APK with Cloudflare enabled.

### 3. Sign in and add your Mac

1. On the Mac, enable Cloudflare remote access in Pinnace Host. The Host sets up the `pinnace`
   D1 database and publishes the Mac and its TURN credentials there.
2. On Android, open **Settings → Cloudflare → Sign in** and authorize access to the same
   **Cloudflare account** that holds the Mac's `pinnace` database. Close the browser page when
   prompted to return to Pinnace.
3. Select the Mac from the Cloudflare host list, connect, and pair when prompted. Both apps can use
   different OAuth Client IDs.

If the Mac is missing and you manage several Cloudflare accounts, check which account was authorized.
The Android app looks for `pinnace` in the first account returned by the Cloudflare API.

## Out of scope

- Developer-operated relays, accounts, telemetry, or ads. Tailscale and Cloudflare are optional
  routes over resources the person owns; ICE/STUN/TURN is used only inside the Cloudflare route and
  never through a Pinnace service.
- Active network scanning. Discovery only listens for `_pinnace._tcp` DNS-SD advertisements
  published while a host's pairing window is open.
- Phone-to-Mac camera capture (`captureWanted` is answered with `captureFailed(off)`) and the
  `Agent*` thread protocol (`fetchThreads`, `thread`, `fetchModels`).

## Documents

- [docs/README.zh-CN.md](docs/README.zh-CN.md) — Simplified Chinese README.
- [docs/architecture.md](docs/architecture.md) — module boundaries, session flow, media/input,
  launcher, and Direct/WireGuard/Tailscale/Cloudflare routes.
- [docs/adr/0006-remote-routes.md](docs/adr/0006-remote-routes.md) — why the remote routes use the
  upstream Tailnet and ICE APIs rather than a VPN service or a WebRTC stack.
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
