# Release preparation (M6) and launcher extension (M7)

This document records what is ready to install, what CI guarantees, what the security review
found, and what remains **Not tested** because no unmodified PinnaceHost was reachable from the
Android build. Nothing here upgrades an unverified claim into a verified one. M7 adds the
launcher and display-correctness work; it changes no build inputs, permissions or signing.

## Release channels

| Channel | Trigger | Git tag / Release | `applicationId` | Build type & signing | Asset filenames |
| --- | --- | --- | --- | --- | --- |
| **Stable** | Push `v*` tag | Immutable `v*` tag, Latest Release | `io.github.mouse233.pinnace` | `release` (R8, resource shrinking, Release key) | `pinnace-v<ver>-{arm64-v8a,x86_64,universal}.apk`, `SHA256SUMS.txt` |
| **Beta** | Push to `main` (or manual dispatch on `main` with `publish_beta=true`) | Rolling `beta` tag, Pre-release (`latest=false`), moved on each successful build | `io.github.mouse233.pinnace` | `release` (R8, resource shrinking, Release key) | `pinnace-beta-{arm64-v8a,x86_64,universal}.apk`, `SHA256SUMS.txt` |
| **Debug** | Push, PR, or manual dispatch in `ci.yml`; local `assembleDebug` | Actions artifact only (`pinnace-debug-apk`) | `io.github.mouse233.pinnace.debug` | `debug` (debuggable, debug key, `Debug` label) | `app-debug.apk` |

- **Stable and Beta share the same `applicationId` and Release signing key**, so Beta installs
  directly over Stable (and vice versa when the target `versionCode` is higher) while preserving
  app data, device pairings, and settings.
- **Debug is isolated** with `.debug`, `-debug`, and a `Debug`-suffixed launcher label, so it
  installs and runs side by side with Stable or Beta in its own sandbox and Keystore.
- **Beta downgrade note:** Android does not allow installing a lower `versionCode` over a higher
  one. Once Beta is installed, stopping or opting out of Beta will **not** let you immediately
  downgrade to an older Stable release without uninstalling (which erases app data). Stay on Beta
  until a newer Stable release built from the same or a later commit ships with a higher
  `versionCode`.
- Beta Pre-release titles follow `Pinnace Beta <versionName>` (for example,
  `Pinnace Beta 0.1.2-12-gabcdef1`), and the notes are generated automatically by
  [`scripts/generate-beta-notes.sh`](../scripts/generate-beta-notes.sh) covering commits from the
  latest reachable `v*` tag to the Beta commit, PR links, a full GitHub Compare link, and bilingual
  warnings about untested builds and downgrades.

## Versioning

Version names and codes are computed deterministically by
[`scripts/resolve-version.sh`](../scripts/resolve-version.sh) from full git history (no
timestamps, random numbers, or CI run numbers):

- **Post-migration formula** (all Beta builds and all new `v*` releases after `v0.1.2`):

  ```text
  base_version_code = 1000 + commit_count * 2 + channel_offset
  ```

  where `commit_count = git rev-list --count <ref>` and `channel_offset` is `0` for Beta and `1`
  for Stable. The split APK offsets in `app/build.gradle.kts` stay unchanged:
  `universal = base * 10 + 0`, `arm64-v8a = base * 10 + 1`, `x86_64 = base * 10 + 2`.

  This guarantees:
  - Every new Beta overrides all legacy Stable releases (starting at `1318`, split
    `13180`/`13181`/`13182`, well above `v0.1.2`'s `5` / `50`/`51`/`52`).
  - On the same commit, Stable is always higher than Beta across every ABI
    (`(base + 1) * 10 > base * 10 + 2`).
  - Any future Stable release from a later commit overrides every earlier Beta.
  - Rebuilding the same commit and channel always yields the same `versionCode`.
  - Shallow clones are rejected so `commit_count` can never silently drift.

- **Legacy compatibility:** Already-published tags keep their exact shipped `versionCode` values
  if their release workflow is ever re-run:

  | Tag | Commit | Base `versionCode` | Split (`universal` / `arm64-v8a` / `x86_64`) |
  | --- | --- | --- | --- |
  | `v0.1.0` | `c7e7d45` | `3` | `30` / `31` / `32` |
  | `v0.1.1` | `8b195a1` | `4` | `40` / `41` / `42` |
  | `v0.1.2` | `6bb6625` | `5` | `50` / `51` / `52` |

- **`versionName`:**
  - Stable uses the tag name without the leading `v` (for example, `0.1.3`).
  - Beta uses `git describe --tags --long --match 'v[0-9]*' --abbrev=7` without the leading `v`
    (for example, `0.1.2-12-gabcdef1`, or `0.1.2-0-g6bb6625` when built directly on a release tag).
- Manual `workflow_dispatch` runs accept optional `channel`, `version_name`, `version_code`, and
  `publish_beta` inputs. By default `publish_beta` is `false`, so manual test runs upload artifacts
  without touching the rolling `beta` tag.

## Installable artifact

- `./gradlew :app:assembleDebug` produces `app/build/outputs/apk/debug/app-debug.apk`.
- It is installable on Android 12 (API 31) and later, `arm64-v8a` first; `x86_64` exists for the
  emulator. There is no 32-bit ABI.
- It is debuggable and signed with the local debug key, as every debug build is. It is not a store
  release.
- `assembleRelease` builds an **unsigned** release APK by default with R8 code minification and
  resource shrinking enabled (`isMinifyEnabled = true`, `isShrinkResources = true`). Passing
  `-PsplitAbi=true` emits three separate APKs (`arm64-v8a`, `x86_64`, and `universal`) with
  per-ABI `versionCode` offsets (`base*10 + 0/1/2`). Release signing is kept out of the repository
  and is read from an untracked local `keystore.properties` (`storeFile`, `storePassword`,
  `keyAlias`, `keyPassword`) or CI `PINNACE_KEYSTORE_*` environment variables.
- CI (`.github/workflows/ci.yml`) uploads the debug APK and test/lint reports for every push and
  pull request.
- Release & Beta (`.github/workflows/release.yml`) uses a **Build → Artifact → Publish** pipeline:
  1. `build` (`permissions: contents: read`) resolves the channel and version, restores the Rust and
     WireGuard caches (matching `ci.yml`'s keys), keeps Go/gomobile available so Gradle's R8
     provider graph stays intact, runs unit tests, lint, and `:app:assembleRelease -PsplitAbi=true`
     once, verifies ABI layout, package ID (`io.github.mouse233.pinnace`), non-debuggable status,
     16 KB `zipalign`, `versionCode`/`versionName`, `apksigner` signature (when signed), and
     `SHA256SUMS.txt`, then uploads a single Actions artifact (`pinnace-release-apks` or
     `pinnace-beta-apks`).
  2. `publish-stable` (`permissions: contents: write`) runs only on `push` to `refs/tags/v*` when
     `build` succeeded with `signed=true`, downloads the artifact, re-verifies checksums, and
     creates or updates the tag's GitHub Release as Latest.
  3. `publish-beta` (`permissions: contents: write`) runs only on `main` (`push`, or
     `workflow_dispatch` with `publish_beta=true`) when `build` succeeded with `signed=true`,
     downloads the artifact, verifies the four expected Beta assets and checksums, checks that the
     commit is not older than the current `beta` tag, generates release notes, uploads assets with
     `--clobber` first, moves the `beta` tag, and updates the Pre-release (`--prerelease
     --latest=false`).
  - Concurrency is serialized per ref (`group: release-${{ github.ref }}`,
    `cancel-in-progress: false`) so caches save cleanly and an older `main` build cannot overwrite
    a newer Beta. Missing signing secrets fail `v*` tag builds and skip Beta publishing (partial
    secrets always fail); pull requests and forks never enter the publish jobs.

First run:

1. Run PinnaceHost v0.1.7 on a Mac, grant Screen Recording (and Audio Recording for sound),
   grant Accessibility if you want the launcher to list windows and apps, and open its pairing
   window.
2. Add the Mac's IP and port (default `5988`) in the app. IPv4 and IPv6 literals are accepted;
   host names are not resolved.
3. Connect and type the six-digit code the Mac shows. A Mac login password is asked only if the
   host requires one; optionally tick “Save password for biometric unlock”. After admission the
   host key is saved and later connections are pinned to it.

## CI

`.github/workflows/ci.yml` runs on Ubuntu and rebuilds the native libraries from the pinned
submodule (cached by revision); it does not use developer paths:

1. checkout with recursive submodules;
2. JDK 21, Android SDK platform `android-37.2`, build tools `36.0.0`, NDK `30.0.16248370`;
3. Go `1.27.3` with pinned `gomobile`/`gobind` (when the WireGuard AAR cache misses);
4. Rust `1.98.1` with the two Android targets, `cargo-ndk` `4.1.2` (when the Rust cache misses);
5. upstream core tests, FFI protocol vectors, and FFI bindings tests (with the two documented
   Linux CI test workarounds in `.github/workflows/ci.yml`), plus `scripts/build-native.sh release`
   (16 KB `LOAD` alignment checked);
6. `go test ./... -count=1` in `native/wireguard` and `scripts/build-wireguard.sh` (16 KB `LOAD`
   alignment checked);
7. `:app:testDebugUnitTest :core:wireguard:testDebugUnitTest :app:lintDebug :app:assembleDebug`
   and APK `zipalign -c -P 16 4` + ABI verification (`arm64-v8a` and `x86_64`).

Instrumented tests need an ARM64 API 37 emulator with 16 KB pages. They are run on the development
host and reported separately (see [testing.md](testing.md)); CI does not claim them. A green CI
run proves the repeatable build, JVM unit tests, Go loopback tests, lint, and APK packaging, not
host interoperability.

### Clean checkout

Verified at commit `52c9318` by cloning the repository (with submodules) into an empty directory
and running exactly:

```sh
scripts/build-native.sh release
JAVA_HOME=<jdk21> ./gradlew clean :app:testDebugUnitTest :app:lintDebug :app:assembleDebug \
  --no-build-cache
```

The native build compiled the Rust core from scratch (48 s) and the Gradle build completed from
scratch without a build cache (1 m 20 s), producing the debug APK.

The generated UniFFI bindings are committed so the build needs no binding generator. The native
`.so` files are not committed; `scripts/build-native.sh` is the required step.

## Security review

| Area | Finding |
| --- | --- |
| Transport | Rust core performs TLS 1.3 with ALPN `pinnace/1` and certificate pinning; Kotlin never implements or weakens TLS. |
| Host identity | A saved host key is checked explicitly and by `PathGroup`; a mismatch is refused, never silently re-paired. The key is saved only after a proven pairing. |
| Device identity | P-256 private key DER is encrypted with an AES-256-GCM key in Android Keystore, stored in app-private files. The Rust key is not hardware-backed; this is documented in `IdentityStorage`. |
| Saved Mac password | Only stored with explicit opt-in at the admission prompt. Encrypted with a non-exportable Android Keystore AES-GCM key in app-private storage, excluded from backup, never logged, deleted with its host profile. It is released only after the platform biometric/device-credential prompt; that prompt is an app-level gate because device-credential prompts cannot reliably authorize an auth-bound cipher. A password the host rejects is deleted. |
| Backups | `allowBackup=false` plus `data_extraction_rules.xml` exclude every app domain from cloud backup and device transfer. |
| Cleartext | `android:usesCleartextTraffic="false"`; the app makes no HTTP requests and contains no WebView. |
| Secrets | Pairing codes are never logged or persisted; Mac passwords are never logged and are persisted only with explicit opt-in (see the row above). No telemetry, analytics, ads or developer service. |
| WireGuard keys | The private key and any preshared keys live only in a Keystore-sealed (AES-256-GCM, non-exportable key) app-private document; DataStore keeps only id, name and timestamp. Secrets are redacted from model `toString`, never logged, and deleted with the tunnel. Imported `.conf` plaintext is not retained. |
| WireGuard transport | Official wireguard-go + gVisor in the app process; no `VpnService`, system TUN device, root or system route. The loopback forwarder binds only `127.0.0.1` on a random port and dials one fixed target inside `AllowedIPs`; it is not a general proxy. Another local app that discovers the port can reach the same target but cannot bypass Pinnace admission or host-key pinning. |
| Permissions | `INTERNET`, Android 17's runtime `ACCESS_LOCAL_NETWORK` (required for a direct LAN socket when targeting 37), the normal `ACCESS_NETWORK_STATE` permission for the network-change callback, and the normal `USE_BIOMETRIC` permission used by the optional unlock prompt. No VPN, overlay, notification, storage or location permission. A WireGuard route needs neither LAN nor VPN permission. The local-network prompt appears only when directly connecting to or testing a host. |
| Exported components | Only `MainActivity` with the launcher intent; no other exported receiver, service or provider. |
| Native memory | UniFFI/JNA objects are `Disposable`; `ConnectedHost.close()` and `RemoteSession.stop()` release connection, path group and identity, and are idempotent. MediaCodec and AudioTrack are released on stop. |
| 16 KB pages | Every packaged `.so`, including JNA's and `libgojni.so`, is checked for `0x4000` `LOAD` alignment (`scripts/build-native.sh`, `scripts/build-wireguard.sh`); CI also runs `zipalign -c -P 16 4` on the APK. The emulator used for tests is a 16 KB image. |
| Debuggability | `debuggable` only in the debug build; release builds are not debuggable. |
| Logging | Production code uses no `Log` calls for protocol, identity or media data. |

Open items before a signed public release: release signing configuration kept outside the repo,
and signing/verifying the R8 release APK on a real device (transitive dependency licenses are
generated in `THIRD_PARTY_NOTICES.md` and bundled into Settings → About).

## Test matrix status

| Area | Status | Evidence / reason |
| --- | --- | --- |
| Rust core tests and protocol vectors | Verified | `cargo test` and `cargo test -p pinnace-ffi --test vectors` pass at the pinned commit. |
| Rust Android cross-compile, 16 KB alignment | Verified | `scripts/build-native.sh release` for `arm64-v8a` and `x86_64`. |
| FFI load and codec/identity smoke | Verified (emulator) | `NativeCoreSmokeTest`, 4 tests. |
| Admission and pairing state machine | Verified against a fake host | `AdmissionClientTest`, 4 tests, using the real control codec and upstream passkey functions. TLS/QUIC are not involved. |
| Real pairing with PinnaceHost | **Blocked** | No reachable Mac. Cannot claim first pairing, password, stale code, identity change or no-common-codec against a stock host. |
| Video packet validation and decoder | Verified locally | `VideoPacketTest` (5) and `VideoDecoderTest` (1, H.264 encoded on device, 6/6 frames decoded). HEVC on a real host **Not tested**. |
| Audio path | Partly verified | `AudioEldSupportTest`: the device decoder accepts the AAC-ELD configuration. The session offers AAC-ELD and Opus, and `AudioCodecs.available()` keeps only the codecs whose decoder this device can create and configure; `HostFeature.AUDIO` plus `HostProfile.audioEnabled` gate the request and the sound item. Real host packets, playback, mute and unlock **Not tested**. |
| Input mapping | Verified (JVM) | `KeySymsTest`; pointer/scroll/magnify encoding is upstream code. End-to-end clicks on a Mac **Not tested**. |
| UI startup, add, settings | Verified (emulator) | `AppUiSmokeTest` plus manual walkthrough of empty state, add/edit, saved card, connect failure and settings. |
| Android 17 local-network permission | Verified (emulator) | The connect flow shows the system prompt, denial renders the explanation and an app-settings action, and granting starts the connection. Returning from settings with the permission enabled starts it automatically. Whether a stock host is reachable over a real LAN still depends on the unverified host tests below. |
| Remote screen against a host | **Not tested** | The remote screen, bottom bar, stats and IME have not received video from a real host. No screenshot is used as evidence. |
| Launcher rendering (synthetic snapshot) | Verified (emulator) | `LauncherContentTest` (5 tests): sections render, search filters, cards keep each window's shape, the drawer opens compact and expands/collapses. `LauncherLayoutTest` (5) and `TwoFingerIntentTrackerTest` (5) cover the layout math and gesture classification. No host content or blobs. |
| Launcher against a real host | **Not tested** | `FetchLauncher`, `LauncherContents`, icon/thumbnail blobs, `OpenApp`/`ShowWindow`, `CloseWindow`, menu bar/menu and Dock menu have not run against PinnaceHost. Accessibility/Screen Recording notices are untested. |
| Display resize / aspect fit | Implemented, **Not tested** | `ResizeDisplay` is sent for the viewport (safe area above the bar) and on rotation; `fitAspect` is unit-tested. No host acknowledged a resize or streamed at the new size. |
| Preview, bitrate, unlock, close control | Implemented, **Not tested** | `FetchPreview`/`Blob.Preview` (in-memory cache and starting overlay), `SetMaxBitrate` presets, `Unlock` with the platform biometric prompt and optional Keystore-encrypted password, and the two-step `CloseButton` control. `CloseControlTest` (8) covers the rectangle mapping and `PreviewCacheTest` (5) the memory-only cache. No host sent any of these messages yet. |
| Rotation / Surface rebuild | Implemented, **Not tested** | `configChanges` keeps the activity alive; `RemoteSession.updateSurface` rebuilds the decoder and forces a keyframe, but no host stream exercised it. |
| Picture-in-picture | Implemented, **Not tested** | `MainActivity` enables automatic PiP entry with a source-rect hint and aspect ratio while a display streams; the system animates the home gesture into the window, input is off and the viewport is held. `PipTest` (6) covers aspect capping. No device ran a live session into PiP. |
| Controller ownership, IME positioning, network recovery (M9) | Implemented, **Not tested** | `Controller.Other`/`Controller.Nobody` show a banner with take-control; `textInputFocus`/`textInputMoved` place the IME row and caret, with `ImePlacementTest` (8) covering the pure placement; a debounced `ConnectivityManager` callback calls `PathGroup.networkChanged`. No host sent these states during a real session. |
| Display preference, role, capability flags (M10) | Implemented, **Not tested** | More → Layout sends `SetFitsContent`; a per-host "watch only" setting starts `SessionRole.OBSERVE`; `fullChroma`/`hdr` are advertised only when an HEVC decoder reports 4:4:4/HDR, with `CodecCapabilitiesTest` (4) covering the decision; the Keyboard item is hidden without `HostFeature.TEXT_INPUT`; `captureWanted` is declined with `captureFailed(off)`. No host exercised any of this, and no HDR display was available. |
| Protocol fields and failure copy | Implemented, **Not tested** | `HostInfo.platform` names the host as a Mac, Windows PC or Linux machine, `MacUser.picture` draws the account picture in the unlock and password prompts, and `Controller.showsWindow` appears in statistics. Every protocol `Failure` case has localized copy. No host produced these fields. |
| Connection settings and metered limits (M11) | Implemented, **Not tested** | The per-host Edit page (from the Devices menu and, as an overlay, from a live session's More sheet) sets sound, automatic/custom performance, maximum frame rate (host/30/60/120), maximum bitrate (3–100 Mbit/s) and HDR. Automatic mode keys off `NET_CAPABILITY_NOT_METERED` and re-sends `SetMaxBitrate` when the network changes; `StreamLimitsTest` (6) covers the selection and clamping. No host stream exercised the chosen limits. |
| Background/foreground, network change, TCP fallback | **Not tested** | No real session to interrupt. |
| TalkBack, font scale, tablet and landscape layouts | **Not tested** | Layouts are adaptive Compose; accessibility labels exist for the main actions, but no TalkBack pass was done. |
| App restart / trusted reconnect | Implemented, **Not tested** | Host key is persisted and pinned; no host to reconnect to. |
| DNS-SD discovery | Implemented, **Not tested** | The device list's search action browses `_pinnace._tcp` with `NsdManager` and offers the TXT `host`/`key` as an address and key hint; `NearbyDiscoveryTest` (4) covers TXT parsing and fallbacks. No real host advertised during a test. |
| Saved-host status | Implemented, **Not tested** | Each saved host is probed on the device list: a paired host confirms its key through `PathGroup.confirmed` and reports the best path, an unpaired one only proves TCP reachability. `HostProbe` distinguishes unreachable, reachable, identity-changed and failure states. No host was probed over a real network. |
| Core log bridge and path diagnostics | Implemented, **Not tested** | `setLogSink` feeds a redacted 200-entry in-memory ring shown in Settings (`CoreLogTest`, 4); the statistics sheet reads `PathGroup.best/active/refresh/settled` and `Connection.peerIp`. No host stream produced log entries or a second path. |
| Automatic reconnect after a drop | Implemented, **Not tested** | `ReconnectPolicy` retries a failed transport five times with 0.5–8 s backoff and re-admits the host on the same profile; `ReconnectPolicyTest` covers the schedule and retry decision. No real network interruption was exercised. |
| Performance (1080p60, 30-minute run, p95 latency) | **Not tested** | Requires a real Mac and network; no numbers are claimed. |
| Build size | Measured | `libgojni.so`: 6.52 MB (arm64-v8a), 6.95 MB (x86_64), stripped. The debug APK (both ABIs, unstripped dex) measures ~116 MB; it grew by roughly the two native libraries. These are debug/unminified artifacts, not a store-size claim. |
| WireGuard data path (TCP/UDP, IPv4/IPv6, handshake, forwarder) | Automated, **not remote interop** | Go tests start two real wireguard-go devices over loopback and pass a real handshake, TCP/UDP on both families, the shared-port forwarder, `AllowedIPs` enforcement, status and cleanup. No remote peer, Android device or real Mac was available. |
| Android instrumented suite | Passed on an emulator | 39 tests, 0 failures, on Android 37 arm64 16 KB (`Pixel_10_Pro`), including five WireGuard native tests, four transport tests against the real Rust core, and the Keystore storage round trip. |
| QUIC/TCP fallback | Passed on an emulator and in upstream Rust tests | `PathGroupTransportTest`: TLS/TCP with UDP blocked, finite failure with neither, cancellation, TCP-only `HostProbe` online. Upstream `cargo test -p pinnace-core transport::tests`: 20 passed, covering QUIC-only, TCP-only and both. The in-process Android host/client QUIC harness can stall in UniFFI's native poll and is not in the stable suite; a real host is a separate process. |
| WireGuard remote probe | Passed in Go and on an emulator | A real `netstack.DialContextTCP` distinguishes reachable/refused/timeout; a live local forwarder with a dead remote target is not reachable. |
| WireGuard Android library load/parse/start | Passed on an emulator | `WireGuardNativeTest` ran on Android 37 arm64 16 KB (`Pixel_10_Pro`): 4 tests, 0 failures; it loads the Go library, parses, rejects unsupported directives, starts/stops a userspace tunnel, and binds the loopback forwarder. |
| Real WireGuard peer/Mac session | **Not tested** | The route hands the Rust core a loopback address; admission, pairing and media over that path still need a real PinnaceHost reachable through a real tunnel. |
| WireGuard performance/power/handover | **Not tested** | No hardware measurement; the extra loopback hop and userspace stack cost are not quantified. |
| Tailscale client route | Implemented, **not remote interop** | `TailnetManager` resumes/signs in one embedded node and `Tailnet.join` adds a way to the host's `PathGroup`; state and machine key are Keystore-sealed. Building and JVM tests pass. A real Tailnet/Headscale sign-in, peer discovery, pairing and media are **Not tested**. |
| Cloudflare OAuth / PKCE | Verified (JVM) | `CloudflarePkceTest` covers the RFC 7636 vector and verifier shape. A real Cloudflare OAuth client, loopback redirect, token refresh and revocation are **Not tested**. |
| Cloudflare mailbox / ICE | Implemented, **not remote interop** | `CloudflareManager` reads the D1 `host` row, sends one punch attempt and one TURN attempt, validates the answer, and calls `IceAgent.join`. `SignalCodecTest` covers signal JSON and rejection. A real D1 mailbox, STUN/TURN allocation, punch, relay and Mac admission are **Not tested**. |

## Known limitations

- **No real-host interoperability claim.** The MVP has not established an authenticated session
  with an unmodified PinnaceHost or rendered its remote desktop. That remains the gate for calling
  the client interoperable.
- PinnaceHost v0.1.7 refuses `beginSession` unless HEVC is offered and AAC-ELD is listed, and only
  encodes those. A device without an HEVC decoder receives `unsupportedCodecs` from a stock host.
  The client advertises only decoders it can use: HEVC/H.264 video and AAC-ELD audio.
- **PinnaceHost v0.1.7 only.** Upstream renumbered protocol v1's control messages in v0.1.7
  without changing the protocol version, so a Mac on v0.1.6 or earlier is not reported as
  outdated: its `hello` does not decode, and the person sees "The host and this app disagree about
  the protocol". A preamble naming another protocol version does say which end to update.
- Not yet taken from v0.1.7: clipboard sync (`setPasteboard`/`pasteboard`), updating the host from
  the phone (the version-0 update stream), and the developer-tools device bridge
  (`bridgeDevice`/`tunnel`). Their messages are ignored, never answered wrongly.
- A changed host key over a TCP-only path is still rejected by pinned TLS, but the pinned core
  exposes it as a network failure rather than `refusedKey`, so the UI may say unreachable instead
  of "different device". No connection is accepted. This is an upstream API limitation.
- Embedded WireGuard is implemented as a userspace route (ADR 0005). It does not use
  `VpnService`, does not capture other apps' traffic and does not resolve host names; the
  PinnaceHost address inside the tunnel must be an IP literal covered by `AllowedIPs`.
  `PostUp`/`PostDown`/`Table` and similar directives are rejected. QR import decodes an image
  chosen from the photo picker (ZXing, on device); there is no live camera scanner and no camera
  permission. WireGuard identity is separate from Pinnace identity and host-key pinning.
- Tailscale and Cloudflare remote routes are implemented (ADR 0006). Tailscale runs an embedded
  userspace node; Cloudflare uses OAuth/PKCE, the D1 mailbox and Realtime TURN in the person's own
  account. Neither uses `VpnService`, a system VPN slot or a Pinnace-operated relay. The vendored
  ICE supports only `turn:` over UDP, so Cloudflare cannot relay on a UDP-blocked network. The
  client does not poll the mailbox in the background, and the device list does not probe remote
  routes on every foreground visit. Real Tailnet/Cloudflare interoperability is **Not tested**.
- Single session. A streaming display can continue in a native PiP window, but there is no
  background service or persistent notification; leaving without PiP is left to the OS.
- The remote screen requests the safe viewport size and sends `resizeDisplay` when it changes
  (rotation, entering/leaving the remote view); the IME does not trigger a resize. Whether the
  pinned host applies every requested size promptly is **Not tested**.
- The launcher is an M7 extension beyond the whitepaper's MVP list. It depends on the host's
  Accessibility permission for windows/apps and Screen Recording for thumbnails; without them the
  launcher shows the host's notice and may be empty.
- Host names are not resolved; only IPv4/IPv6 literals are accepted.
- Start/stop of a session is not restored across process death; the app returns to the device
  list.
