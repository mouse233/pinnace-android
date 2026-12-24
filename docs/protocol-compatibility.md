# Protocol and upstream compatibility (M0)

Status as of 2026-12-24 (updated for PinnaceHost `30ab51e`). This document records what was actually inspected and verified for
milestone M0 and subsequent protocol updates. It is evidence, not a claim that the Android client already interoperates with a
host: no authenticated session has been established from this app yet.

## 1. Pinned upstream

| Item | Value |
| --- | --- |
| Repository | https://github.com/hiouttime/PinnaceHost |
| Tag / commit | `30ab51e0a77094a164ed68e807c1bbcb82765c99` (post-`v0.1.7` upstream `main`, exact pin) |
| Commit | `30ab51e0a77094a164ed68e807c1bbcb82765c99` |
| Protocol | Pinnace protocol v1 (`Protocol/v1.md`), no version negotiation |
| License | Apache-2.0; no `NOTICE` file in the repository at this commit |
| Vendored crates | `Core/vendor/nix` (MIT), `Core/vendor/webrtc-ice` (MIT / Apache-2.0) |
| FFI crate | `pinnace-ffi` 0.1.0, UniFFI 0.33.0, crate types `lib`, `staticlib`, `cdylib` |
| Rust edition | 2024; no `rust-toolchain.toml` or declared MSRV upstream |

The submodule lives at `native/PinnaceHost` and is pinned to the commit above. It must not track
upstream `main`. See `docs/adr/0001-pin-upstream.md`.

## 2. Client-relevant protocol surface

The client speaks the protocol only through `pinnace-core`/`pinnace-ffi`. The core owns TLS 1.3
with ALPN `pinnace/1`, the hybrid `X25519MLKEM768` key exchange, P-256 device identities, the
preamble, framing, deflate, the QUIC/TCP carrier race and liveness. Kotlin must not reimplement
any of that.

What the client app owns:

- Admission state machine and user prompts (`pairingRequired`, `enterCode`, `passwordRequired`,
  `hello`).
- Pairing arithmetic wiring (the six-digit code, 20 commitment/reveal rounds) using the codec's
  exported helpers.
- `Connection.shutdown()` (renamed from `close()` by upstream `Core/ffi/uniffi.toml`), `Connection.pathQueueMs()` (added post-`v0.1.7`), `Frame.lost` (added post-`v0.1.7`).
- `ControlRequest.SetStream(StreamOptions)` replaces `SetMaxBitrate`, `SetFitsContent` and `SetAudio`; `ResizeDisplay` and `SessionOptions.display` carry `DisplayRequest(size, mode, scale)` (`mode` stays `DisplayMode.WINDOWED`, `scale` reports screen pixels per point).
- `ControlRequest.TouchBarItem(pid, path, TouchBarAction)` replaces `PressTouchBarItem` and `SetTouchBarValue`.
- `ControlRequest.CaptureFailed(source, reason)` and `ControlResponse.CaptureWanted(camera?, microphone)` cover microphone capture too; this client answers both camera and microphone requests with `CaptureFailure.OFF`.
- `HostPlatform.ANDROID`, `HostFeature.FILES`, `HostFeature.MICROPHONE`, `Channel.FILE` and `Blob.Cursor` exist in the bindings. File transfers, microphone capture and local cursor drawing are not implemented yet (`Blob.Cursor` is received and ignored).
- Upstream `Core/ffi/uniffi.toml` now defines `[bindings.kotlin]` with `android = true`, maps `Integer` to `Int` (requiring `androidx.annotation:annotation` for `@RequiresApi` on `AndroidSystemCleaner`), and renames `close` to `shutdown` on `Connection`, `Listener`, `PairingGate`, `RelayClient`, `Tailnet` and `UpdateStream`.
- `beginSession` options (display request, stream options, codecs) and media lifecycle.
- Media packet handling: video header parsing, NAL-unit validation, keyframe recovery,
  `report` frames; audio packets; blob/preview handling.
- Preview, bitrate, unlock, auth prompt, deliberate leave and close-control messages (M8, reshaped
  in v0.1.7): `FetchPreview`/`Blob.Preview`,
  `SetMaxBitrate(bitrate, maxFps, frameSpread)`,
  `Unlock(password, target)`/`ScreenLock(user?)`/`UnlockFailed`,
  `AuthPrompt` (Touch ID, Safari AutoFill and Passwords lock prompts answered with `UnlockTarget.PROMPT`),
  `Leave` (deliberate exit without holding the stage for 60 s), and `CloseButton` driving the
  two-step close control. See section 3b.
- Display preference, role and codec capability flags (M10): `SetFitsContent` /
  `SessionOptions.fitsContent`, `SessionRole.OBSERVE`, `fullChroma`/`hdr` from the decoder's
  reported capabilities, and the `HostFeature.TEXT_INPUT` gate. See section 3c.
- Input encoding and coordinate mapping; IME/key handling; control ownership UI.
- Launcher flow (M7 extension): `FetchLauncher`, `OpenApp`/`ShowWindow`, `CloseWindow`,
  `FetchMenuBar`, and `FetchMenu`/`PressMenuItem` naming their menu through `MenuSource.Bar` or
  `MenuSource.Dock` (v0.1.7 folded the Dock menu into them), and
  `Blob.AppIcon`/`Blob.WindowThumbnail` decoding. This is beyond the whitepaper's MVP list but
  uses only existing protocol messages; see section 3a.
- Persistence of identity, trusted peer keys, host profiles and preferences.
- UI and Android lifecycle.

The client now uses `Tailnet`, `TailnetLogin` and `IceAgent` for the optional Tailscale and
Cloudflare routes (ADR 0006). `Listener`, `AnswerOutcome` and `attachListener` remain host-side.
The `Tailnet` code is compiled unconditionally into the shared library because upstream exposes no
Cargo feature gate; it starts only when the person signs in, and it never requests VPN permissions
or occupies the system VPN slot. `IceAgent` is used as the controlling agent for Cloudflare punching
and relaying attempts.

## 3. FFI audit (pinnace-ffi v0.1.7)

### Client path

| API | Use in this app |
| --- | --- |
| `Identity.generate()` / `fromDer(certificate, privateKey)` / `key()` / `certificate()` / `privateKey()` | Generate once, persist protected by an Android Keystore-wrapped AES-GCM key (M2). |
| `PathGroup(identity, hostKeys)` | One group per host. `hostKeys = nil` only during first pairing; otherwise the pinned host key. |
| `PathGroup.addAddress(host, port)` / `keepAddresses` | Direct IP addresses, plus the addresses a Cloudflare `host` row advertises. Direct profiles validate IPv4/IPv6 literals in Kotlin; a listing may also name a host, which the core resolves. |
| `PathGroup.confirmed(withinMs)` / `connect()` / `settled()` / `refresh()` / `networkChanged()` / `best()` / `active()` / `refusedKey()` | Connection racing, user-visible diagnostics, reconnect. `refusedKey` distinguishes a changed host identity from an unreachable host. |
| `Tailnet.resume` / `Tailnet.join` / `Tailnet.status` / `nextStatus` / `peers` / `stateJson` / `logout` / `close` | One process-wide embedded Tailnet node; `join` adds a way to the host's `PathGroup`. State is Keystore-sealed. |
| `TailnetLogin.start` / `authUrl` / `waitAuthorized`, `tailnetLoginWithAuthKey`, `tailnetGenerateMachineKey` | Browser or auth-key sign-in, including a custom control URL for Headscale. |
| `IceAgent.gather` / `candidates` / `credentials` / `mapping` / `addRemote` / `join` / `cancel` | Cloudflare punching and relaying attempts; `join` adds the selected pair to the host's `PathGroup`. |
| `Mapping` / `IceServer` | NAT mapping and STUN/TURN entries; the client reads TURN credentials from the host's D1 row rather than creating a key. |
| `Connection.send(Frame)` / `recv()` | All protocol traffic. `recv` answers pings internally; the first frame is the host's `bottle`, then admission. |
| `Connection.carrier()` / `pathKind()` / `rttMs()` / `peerKey()` / `peerIp()` / `videoBacklog()` | Diagnostics; `peerKey` is the host key used by pairing commitments. |
| `Connection.admit()` | Host side only; not called by the client. |
| `Connection.enterSession()` | Call after `sessionReady`, when the session phase begins, as the spec requires. |
| `Connection.close()` | Idempotent teardown. |
| `setLogSink` | Optional bridge for core/ICE logs; must be sanitized. |
| `PinnaceError` | Kinds: `VersionMismatch` (v0.1.7: the peer's preamble names another protocol version), `Protocol`, `Dead`, `Closed`, `Network`, `Identity`, `Tailnet`. Map to app error categories; never show raw `detail` to the user. |

### Codec functions

Since v0.1.7 each type encodes itself: `ControlRequest.encode()`, `InputEvent.encode()`,
`ReceiverReport.encode()`, `VideoHeader.encode()` and `Blob.encode()`, in place of the `encode*`
functions v0.1.6 exported. Decoding stays in free functions: `decodeResponse` for control messages,
`decodeInput` (18-byte fixed layouts), `decodeBlob`, `decodeVideoHeader` (only the 13-byte header;
the app validates NAL units itself), `decodeReceiverReport`, and the pairing helpers
`pairingCode`, `passkeyBit`, `passkeyCommitment`, `passkeyOpens`, `deviceName`. `decode*` returns
`null` for a payload the spec does not allow; treat that as a protocol error.

The generated Kotlin types map `Integer` to `Long`, `CgRect` to `WireRect`, and enums to sealed
classes / enum classes as documented in the generated file. Message fields keep protocol order.

### Frames and phases

- Client → host channels: `control` (CBOR), `input`, `video` (camera only, not in MVP), `ping`,
  `pong`, `report`, `bottle`, `videoPart` (stream carrier framing handled by core).
- Host → client: `control`, `video`, `audio`, `blob`, `ping`, `pong`, `bottle`, `videoPart`.
- `tunnel` (`0x0A`, v0.1.7) is never sent or expected: it follows `bridgeDevice`, which this
  client does not send. An update stream (preamble version 0) is likewise never opened.
- `beginSession` is sent in `admitted`; `sessionReady` moves the connection to `session`.
  Input/report before `sessionReady` is a protocol error.
- Control payloads ≥ 256 bytes may be deflated by the core; Kotlin only ever sees inflated
  payloads.

### 3a. Launcher surface used by M7

The pinned FFI since v0.1.5 already exposes the whole launcher flow, so no upstream change was made:

| Message / API | Use |
| --- | --- |
| `ControlRequest.FetchLauncher(cachedIcons)` | Request windows, Dock, apps, notice; cached icon keys avoid re-sending unchanged icons. |
| `ControlResponse.Launcher(LauncherContents)` | `windows`, `dock`, `apps`, `notice`. |
| `LauncherWindow(id, pid, title, appName, appPath, width, height)` | Window cards; `width`/`height` drive the card aspect. |
| `DockApp(path, name, isRunning, badge)` / `LauncherApp(path, name, fileName)` | Dock row and app grid; `fileName` is used for English-name search. |
| `Blob.AppIcon(path, png)` / `Blob.WindowThumbnail(id, jpeg)` | Decoded off the main thread and cached. |
| `ControlRequest.OpenApp(path)` / `ShowWindow(id)` | Launch from the Dock/app grid or a window card. |
| `Launched` / `LaunchFailed` / `AwaitingWindow` / `NoWindowOpened` | Drive the launch overlay and switch to the display on `Launched`. |
| `ControlRequest.CloseWindow(id?)` | From the window sheet or the remote More sheet; `WindowClosed` refreshes the launcher. |
| `FetchMenuBar` / `MenuBar(pid, appName, titles)` / `FetchMenu(MenuSource.Bar(pid, index))` / `Menu(source, items)` / `PressMenuItem(MenuSource.Bar(pid, index), item)` | The remote bottom bar's Actions sheet. Since v0.1.7 one `fetchMenu` answers every menu and its reply says which was asked for; item paths are index paths within that menu, separators keeping their index. |
| `FetchMenu(MenuSource.Dock(path))` / `PressMenuItem(MenuSource.Dock(path), item)` | Dock long-press menu, through the same two messages since v0.1.7 (`fetchDockMenu` and `dockMenu` are gone). |
| `HostFeature.LAUNCHER` / `MENU_BAR` | Gate the launcher and the Actions sheet. `Controller.You` gates launch/close/menu actions. |

`LauncherContents.notice` maps to Accessibility/Screen-Recording guidance. The UI does not
invent content when the host sends none. All of this is **Not tested** against a real host.

### 3b. Preview, bitrate, unlock and the two-step close control (M8)

| Message / API | Use |
| --- | --- |
| `ControlRequest.FetchPreview` / `Blob.Preview(jpeg)` | Sent in `admitted` just before `beginSession`. The JPEG is decoded for the starting overlay and the device cards, and kept only in memory by `PreviewCache`; an empty capture never replaces a picture and nothing is written to disk. |
| `ControlRequest.SetMaxBitrate(bitrate, maxFps?, frameSpread)` | Session-only. More → Stream quality and the per-host maximum bitrate both offer 3/5/10/20/50/100 Mbit/s and clamp to 0.5–100 Mbit/s; the value also seeds `SessionOptions.maxBitrate`. In automatic performance mode a metered network re-sends 5 Mbit/s when the network changes. `frameSpread` (v0.1.7) is always 1, here and in `SessionOptions`: one frame interval at most per picture, so a sudden scroll stays on time and blurs rather than arriving late. Changing it replaces the host's encoder. |
| `HostInfo.locked`, `HostFeature.UNLOCK`, `ControlRequest.Unlock(password, target)`, `ControlResponse.ScreenLock(user?)` / `UnlockFailed` / `AuthPrompt` | A locked Mac covers the session with an unlock overlay (`UnlockTarget.SCREEN`), and Mac authentication prompts (Touch ID / password dialogs, Safari AutoFill, Passwords lock page) open an authorization dialog (`UnlockTarget.PROMPT`). Since v0.1.7 one `screenLock` says whether the screen is locked and whose password unlocks it, with `user` absent once it is not; it replaced `screenLocked` and `screenUnlocked`. A Mac login password saved at admission with explicit opt-in (AES-GCM under a non-exportable Android Keystore key) is released only after the platform `BiometricPrompt` with `BIOMETRIC_STRONG or DEVICE_CREDENTIAL`; otherwise the person types it. A saved password rejected as `WRONG_PASSWORD` is deleted instead of being offered again; `PROMPT_GONE` dismisses the prompt without touching the saved credential. |
| `ControlRequest.Leave` | Sent before closing on a deliberate disconnect so a previously locked Mac restores windows and re-locks immediately instead of holding the stage for 60 s. |
| `ControlResponse.CloseButton(rect)` / `ControlRequest.CloseWindow(id?)` | The host sends the active window's normalized traffic-light cluster only to the controlling session. The client blocks that area, and tapping it opens a 56 dp client-drawn close button; a second tap sends `CloseWindow` (nil id = the active window on the display), a tap elsewhere or a 4 s timeout dismisses it. The cluster itself is never sent as pointer input; the host already keeps every window button clear of pointer moves and clicks. |

The biometric step is an app-level gate, not a Keystore auth-bound cipher: on current Android
releases a device-credential prompt cannot reliably authorize an auth-bound key. The wrapping key
itself is non-exportable and app-bound, and the credential files are app-private and excluded from
backup. All of this is **Not tested** against a real host.

### 3c. Display, role and capabilities (M10)

| Message / API | Use |
| --- | --- |
| `ControlRequest.SetFitsContent(fits)` / `SessionOptions.fitsContent` | More → Layout offers "Fit to screen" and "Original size"; the choice is sent while the session runs and followed by `requestKeyframe`. The per-host profile supplies the starting value (`HostProfile.fitsContent`) instead of a hard-coded `true`. |
| `SessionRole.OBSERVE` | A per-host "Watch only by default" setting (`HostProfile.observeOnly`) makes `beginSession` ask for `OBSERVE`. The host keeps this session out of the operating role; `takeControl` moves it in. |
| `SessionOptions.fullChroma` / `hdr` | `CodecCapabilities` queries the device's HEVC decoders for 4:4:4 color formats/profiles and HDR10/HDR10+ profiles, and each flag is set only when a decoder reports it. HDR additionally needs the profile's `hdrEnabled`, and automatic performance mode turns it off on a metered network. H.264-only offers keep both off. Splitting the decision from `MediaCodecList` made it JVM-testable. Since v0.1.7 the host's HDR stream declares BT.2020 primaries but no transfer function, which the protocol says to take as HLG, so `VideoDecoder` reads the bit depth from the stream's SPS (`HevcSps`) when it configures the codec and declares BT.2020 with the HLG transfer for a 10-bit one; an 8-bit stream keeps what its parameter set says. |
| `HostFeature.TEXT_INPUT` | The More sheet's Keyboard item (and therefore the IME row) appears only when the host advertises the feature. |

Full camera capture is deliberately out of scope by product decision (2026-12-08). The client
offers no camera UI; instead it answers `captureWanted` with `CaptureFailed(OFF)` and consumes
`requestCameraKeyframe` without a reply, since it never sends a camera `video` frame.
`HostFeature.CAMERA` therefore has nothing to gate. All of the above is **Not tested** against a
real host or an HDR display.

## 4. Android integration findings

- **Cross-compilation works.** `pinnace-ffi` builds for `arm64-v8a` and `x86_64` with NDK r30
  (`30.0.16248370`) and `cargo-ndk` 4.1.2. All produced `.so` files have `LOAD` alignment
  `0x4000` (16 KB). The debug and release builds both succeeded.
- **One platform-specific path, and it is a no-op here.** Until v0.1.6 `Core/src` held no
  `cfg(target_os = ...)`; v0.1.7 adds `transport/link.rs`, whose `bind_interface` and
  `bound_interface` scope a socket to a physical link with `IP_BOUND_IF` / `IPV6_BOUND_IF` on
  macOS and iOS only. On Android they answer `Ok` and `None`, so the fix that keeps STUN and hole
  punching off a Clash or Surge `utun` while it holds the default route does not apply to this
  client; enumerating physical links and dropping `198.18.0.0/15` Fake-IP answers still do. The
  Apple-only `nix` and `webrtc-ice` vendored patches do not prevent Android builds.
- **UniFFI Kotlin bindings compile** against Android with JNA (`net.java.dev.jna:jna:5.19.1@aar`)
  and kotlinx-coroutines. JNA's `libjnidispatch.so` is 16 KB aligned for all ABIs.
- **Codegen defect.** UniFFI 0.33.0 emits `AutoCloseable` on every object while the Rust API also
  exports `close()`, producing duplicate JVM `close()` signatures. `scripts/generate-bindings.sh`
  removes only the generated `AutoCloseable` plumbing after generation; `Disposable`/`destroy()`
  remain. This is documented in `docs/adr/0003-uniffi-kotlin.md`.
- **Compile SDK.** Compose BOM `2026.12.00` resolves Compose UI `1.13.1`, which requires
  `compileSdk 37.1`; the explicitly overridden Material 3 `1.6.0-alpha02` requires `37.2`. The
  project sets `compileSdk = 37`, `compileSdkMinor = 2`; `targetSdk` stays 37.
- **ABI packaging.** The APK is restricted to `arm64-v8a` and `x86_64`; JNA's 32-bit dispatch
  libraries are filtered out.
- **Runtime load verified.** An instrumented test on an API 37 ARM64 emulator with 16 KB page
  size loads `libpinnace_ffi.so`, generates an identity, round-trips control/input payloads and
  exercises the pairing helpers: all 6 of its tests pass, on the API 37 ARM64 16 KB emulator and
  on a Xiaomi 13 (Android 17). For v0.1.7 it also checks the reshaped messages against upstream's
  bytes, decodes the `hello` that carries the host app's version, and confirms that a `v0.1.6`
  `hello` does not decode.

## 5. Toolchain verified

| Component | Pinned | Evidence |
| --- | --- | --- |
| Android SDK platform | API 37.2 (`platforms;android-37.2`, revision 2) | installed and used by assembleDebug |
| Build Tools | 36.0.0 | AGP 9.4.1 default; installed |
| AGP | 9.4.1 | build succeeds; Kotlin 2.5.0 supports AGP ≤ 9.4.1 |
| Gradle | 9.8.1 (wrapper) | Kotlin 2.5.0 supports Gradle ≤ 9.8.1; AGP requires ≥ 9.6.0 |
| Kotlin / KGP | 2.5.0 (via Compose compiler plugin; AGP built-in Kotlin aligns KGP) | assembleDebug succeeds |
| JDK | 21.0.11 for Gradle | AGP minimum 17; JDK 21 LTS is installed |
| NDK | r30 `30.0.16248370` | cross-compile verified |
| cargo-ndk | 4.1.2 | cross-compile verified |
| Rust | 1.98.1 stable, edition 2024 | host tests + Android cross-compile |
| UniFFI | 0.33.0 (must match upstream) | Kotlin bindings generated |

AGP 9.5.3 was the whitepaper's first choice but is outside Kotlin 2.5.0's supported AGP range.
Neither AGP 9.5.3 nor 9.6.0 has a KGP version that Kotlin documents as supporting it. The chosen
combination is the newest officially supported one. See `docs/adr/0002-toolchain.md`.

## 6. Upstream defects and deviations

1. **No feature gating for Tailnet/ICE.** `pinnace-core` compiles the Tailnet, STUN, TURN and
   WebRTC-ICE modules into the Android library unconditionally. The MVP does not call them and
   requests no VPN permission. Residual binary size and dependency surface are documented.
   (Note: the stale `Core/ffi/tests/bindings.rs` test from v0.1.5 was fixed upstream in v0.1.6.)
3. **An Apple-only test with no `cfg` of its own.** v0.1.7's
   `transport::link::tests::reads_back_the_link_a_socket_is_scoped_to` looks up `lo0` and the
   socket options that only macOS and iOS have, so it fails on Linux with `ENODEV`. CI skips it
   (`.github/workflows/ci.yml`) rather than patch the submodule; on macOS, where
   `scripts/verify-native.sh` runs, it passes. It has not been reported upstream.
2. **NDK documentation drift.** The whitepaper lists NDK r30; it exists and is now pinned. AGP
   9.4.1's default NDK is 28.2.13676358, which is irrelevant because Gradle does not drive the
   Rust build.

## 7. Open questions (must be resolved with a real host)

- Actual video/audio capability negotiation on representative devices (HEVC Main SDR, H.264,
  AAC-ELD, Opus) via `MediaCodecList`. The client offers AAC-ELD and Opus, but only those whose
  decoder it can create, configure and start; `OpusConfigTest` checks the OpusHead bytes, not
  playback from a real host.
- Host-side behaviour for a first-time Android client: exact pairing window, password prompt,
  identity persistence and reconnect after app restart.
- TCP fallback timing and QUIC behaviour on Android emulators and real networks.
- `ACCESS_LOCAL_NETWORK` runtime behaviour on Android 17 / target 37: the manifest entry, prompt,
  denial UI and app-settings path are implemented and the prompt was verified on an API 37
  emulator. Whether the OS actually blocks the Rust core's LAN sockets without the grant, and
  whether a real host is reachable with it, is not tested.
- Keystore lifecycle — the identity is wrapped by a Keystore AES-GCM key. Losing or invalidating
  that entry makes the saved identity unreadable; the app reports the failure and the person must
  clear app data and pair again. This path has not been exercised on a device whose Keystore
  entry was actually lost.
- 30-minute session stability, memory, thermals and end-to-end latency — not yet measured.

## 8. Verification commands used

```sh
# upstream (v0.1.7, 2026-12-13)
cd native/PinnaceHost/Core
cargo test                                  # 106 unit tests, 3 and 5 integration tests pass (root package)
cargo test -p pinnace-ffi --test vectors    # 8 vector tests pass
cargo test -p pinnace-ffi --test bindings   # 5 binding tests pass

# Android cross-compilation
scripts/build-native.sh release             # arm64-v8a + x86_64, 16 KB aligned

# bindings
scripts/generate-bindings.sh                # Kotlin bindings into core/protocol

# Android build
JAVA_HOME=<jdk21> ./gradlew :app:assembleDebug

# On-device tests (API 37 ARM64, 16 KB page size)
JAVA_HOME=<jdk21> ./gradlew :app:connectedDebugAndroidTest   # 47/47 pass on the API 37 16 KB emulator, 2026-12-13
```
