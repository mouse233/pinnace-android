# Testing and local setup

## Prerequisites (verified versions)

- macOS on Apple Silicon (current development host), Linux should work for the Rust and Gradle
  parts.
- JDK 21 for Gradle (`JAVA_HOME`). The machine default JDK 27 is not used.
- Android SDK platform `android-37.2`, Build Tools 36.0.0.
- Android NDK r30 `30.0.16248370`, located via `ANDROID_NDK_HOME` or one of the fallback paths in
  `scripts/build-native.sh`.
- Rust 1.98.1 with `aarch64-linux-android` and `x86_64-linux-android` targets (`rust-toolchain.toml`).
- `cargo-ndk` 4.1.2.
- Go 1.27.3, with `gomobile` and `gobind` `v0.0.0-20261202152028-1141fba19917` on `PATH`
  (`$(go env GOPATH)/bin`). The versions are pinned in `native/wireguard/go.mod` and the CI.
- Emulator: an API 37 ARM64 image with 16 KB page size (`google_apis_ps16k`). The `Pixel_10_Pro`
  AVD on this machine uses `android-37.1/google_apis_ps16k/arm64-v8a`.

This host keeps Gradle 9.8.1 and NDK r30 outside the home SDK directory because the home volume
has little free space:

```text
/Volumes/External/android-sdk-tools/gradle-9.8.1
/Volumes/External/android-sdk-tools/ndk/30.0.16248370
```

`ANDROID_NDK_HOME` or `PINNACE_NDK_VERSION` selects the NDK. The Gradle wrapper does not need the
NDK because it does not compile Rust.

## Commands

Normal Android builds use the committed prebuilt `libpinnace_ffi.so` for
`arm64-v8a` and `x86_64`, so they do not need the submodule. Initialize it and
rebuild the libraries only when bumping `native/PinnaceHost` or the native
toolchain; commit the refreshed `.so` files together with the regenerated
bindings.

```sh
git submodule update --init --recursive

# Rust core: upstream tests and shared protocol vectors
scripts/verify-native.sh

# Android native library (arm64-v8a + x86_64, 16 KB alignment checked)
scripts/build-native.sh release

# Userspace WireGuard: real two-device loopback tests, then the AAR
(cd native/wireguard && go test ./...)
scripts/build-wireguard.sh

# Install the pinned gomobile toolchain once
go install golang.org/x/mobile/cmd/gomobile@v0.0.0-20261202152028-1141fba19917
go install golang.org/x/mobile/cmd/gobind@v0.0.0-20261202152028-1141fba19917

# Kotlin bindings from the pinned crate (commit the result)
scripts/generate-bindings.sh

# APK
JAVA_HOME=... ./gradlew :app:assembleDebug

# JVM tests and lint (includes core:wireguard's manager tests)
JAVA_HOME=... ./gradlew :app:testDebugUnitTest :core:wireguard:testDebugUnitTest :app:lintDebug

# Instrumented tests (requires a device/emulator)
JAVA_HOME=... ./gradlew :app:connectedDebugAndroidTest
```

## Launcher frame times

The launcher is measured with the platform's own frame stats, not a benchmark dependency. A debug
build installs as `io.github.mouse233.pinnace.debug`: the debug build type carries that suffix
(`app/build.gradle.kts`), so it sits beside the release app with data of its own instead of
replacing it.

```sh
adb shell dumpsys gfxinfo io.github.mouse233.pinnace.debug reset
# drag the bottom bar to the compact detent, then up to the expanded one; fling the app grid
adb shell dumpsys gfxinfo io.github.mouse233.pinnace.debug
adb shell dumpsys gfxinfo io.github.mouse233.pinnace.debug framestats
```

Read `Janky frames`, the 90th/95th/99th percentiles and the slow-frame stages in `framestats`
(`PerformTraversalsStart` to `SyncQueued` is the draw recording; `IntendedVsync` to
`FrameCompleted` is the frame). The debug build is much slower than release, so compare like with
like. Reference points from a Xiaomi 13 (1080x2400, 420 dpi, debug build): the compact-to-expanded
release cost 95-122 ms when its first frame composed the expanded stage, while the same animation
with every section filtered empty cost 28.8 ms; the two-layer launcher is expected to stay near
that empty-content figure. Scrolling back over rows the LazyGrid had disposed cost 9.05% janky
frames (p99 105 ms) when every re-entry decoded its icon again; the shared decode cache targets
under 1-2%. Both figures still need to be re-measured on the two-layer build.

The full `connectedDebugAndroidTest` suite (39 tests, including five WireGuard native tests,
four transport tests against the real Rust core, and one Keystore storage test) passed on
2026-12-09 on the Android 37 arm64 16 KB emulator image (`Pixel_10_Pro`).

On 2026-12-13, for the PinnaceHost v0.1.7 sync, the suite had grown to 47 tests and passed 47/47
on that emulator. Its first run on a Xiaomi 13 (Android 17, system language Simplified Chinese)
passed 40/47, because seven UI tests looked their screens up by English text; with them reading
the app's own strings (Known test gaps) it passed 47/47 there as well, including the protocol
vectors, the native library, the transport tests against the real core and the decoder. The Go
loopback tests and the upstream Rust tests (106 unit, 3 and 5 integration, 8 vectors, 5 bindings)
passed the same day.

## Known test gaps

- In `v0.1.6` and `v0.1.7`, `Core/ffi/tests/bindings.rs` builds and runs (unlike `v0.1.5`). On Linux CI runners,
  `a_session_pings_after_two_idle_seconds` (timer-phase race under load),
  `ice_selects_a_loopback_pair_and_quic_runs_over_it` (multi-NIC `docker0`/`eth0` `PathKind`
  label) and, since v0.1.7, `reads_back_the_link_a_socket_is_scoped_to` (it looks up `lo0` and
  socket options that only macOS and iOS have) require special handling as documented in
  `.github/workflows/ci.yml`. The upstream submodule is not patched; all of them pass on macOS,
  where `scripts/verify-native.sh` runs them unskipped.
- The instrumented smoke test proves the Rust library loads and the codec matches selected
  protocol vectors, among them the messages PinnaceHost v0.1.7 reshaped. It does not prove host
  interoperability.
- `AppUiSmokeTest` and `LauncherContentTest` look their screens up by `appString`, the app's own
  wording in whatever language the device shows it, so they hold on a phone set to another
  language; only text of the test's own and the notices document's heading stays literal.
  `searchFiltersTheAppGrid` checks that the grid holds the filtered app with `assertExists()`
  rather than `assertIsDisplayed()`: typing focuses the search field, and the test's host
  activity, unlike the edge-to-edge `MainActivity`, is panned up by the soft keyboard's height,
  which takes the grid off the screen.
- `connectedDebugAndroidTest` installs the debug build as `io.github.mouse233.pinnace.debug`, runs
  the tests and uninstalls it again, so a release app already on the phone is left alone.
  `AppUiSmokeTest` grants itself the local network permission first: Add device asks for it as it
  opens, the system's dialog then hides the app from the test, and a fresh package has no earlier
  answer to reuse.
- `WireGuardNativeTest` (instrumented) proves the gomobile library loads on the device ABI, the Go
  wg-quick parser is reachable, unsupported directives are refused, and a userspace tunnel starts,
  reports a listen port and stops, and that the loopback forwarder binds one port. It was run on
  the Android 37 arm64 16 KB emulator image (`Pixel_10_Pro`): 4 tests, 0 failures. It does not
  reach a peer. `WireGuardStorageTest` round-trips a tunnel document through the real Android
  Keystore envelope and the DataStore summary, then verifies deletion removes both.
  `remoteProbeDoesNotTrustTheLocalForwarder` verifies that a healthy loopback forwarder does not
  make an unreachable remote target report reachable.
- `PathGroupTransportTest` (instrumented) uses the real pinned Rust core: a real `Listener` with
  TLS 1.3 and pinned keys, plus a controllable TCP-only forwarder. It covers TLS/TCP fallback with
  UDP blocked, finite failure with neither carrier, cancellation of `connect()`, and `HostProbe`
  reporting a TCP-only host online. The core is not modified.
  - The QUIC-only and both-carrier variants of this in-process harness were exercised but are not
    kept in the stable suite: when the Rust host `Listener` and client `PathGroup` share one
    process, UniFFI's native future poll intermittently stalls, a harness/FFI interaction rather
    than the app's remote-host path. QUIC-only and QUIC-preference are covered by the upstream
    `cargo test -p pinnace-core transport::tests` suite (real Listener, 20 tests) and were also
    observed working through this harness before the stall.
  - A changed host key is rejected by pinned TLS in all carriers; upstream TLS tests cover
    pinning. Over a TCP-only path the pinned core reports it as a network error, so the "different
    device" UI diagnosis is only guaranteed when the QUIC probe can observe the refusal.
- `native/wireguard/probe_test.go` covers the remote probe: a real listener, an unreachable peer
  while the local forwarder is healthy, a closed remote port (`refused`), timeout, cancellation,
  target validation and closed-tunnel refusal.
- Upstream `cargo test -p pinnace-core transport::tests` (20 tests) also passes; the submodule was
  not changed.
- The Go tests in `native/wireguard` start two real wireguard-go devices over loopback UDP and
  exchange a real WireGuard handshake. They cover IPv4 and IPv6 TCP and UDP, the loopback
  forwarder (shared TCP/UDP port, datagram sessions), target enforcement against `AllowedIPs`,
  status counters, refresh, idempotent close, and manager reference counting. This is real
  wireguard-go interop between two userspace devices; it is **not** a test against a remote
  WireGuard peer, a real network path, an Android device, or a real Mac.
- `WireGuardRoutesTest` covers IPv4/IPv6 CIDR containment used by the editor and route provider.
- Not measured in this environment: real-device CPU, power, latency and throughput of the extra
  loopback hop, Wi-Fi/cellular handover on hardware, coexistence with a system VPN, long video
  sessions, and NAT/firewall behaviour of a real peer.
- `AdmissionClientTest` drives the client state machine against a fake host built from the
  upstream passkey functions and the real control codec (encoding and decoding every message). It
  covers pairing, password entry, retry after a wrong code or password, pairing an unexpectedly
  known client, and refusal of a changed pinned key. It does **not** exercise TLS, QUIC/TCP, or a
  real PinnaceHost.
- `VideoPacketTest` checks the section 7 packet rules (header, non-empty units, exact fill).
- `VideoDecoderTest` encodes six H.264 frames with the device's `MediaCodec` encoder, wraps them
  in the protocol packet layout, parses them, and requires the `VideoDecoder` to output all six.
  It proves the NAL walk, `csd` configuration and decoder wiring; it says nothing about HEVC or a
  real host's stream.
- `AudioEldSupportTest` checks that the device AAC decoder accepts the ELD configuration
  `AudioPlayer` builds. It does not decode a real host packet or prove that sound reaches the
  speaker.
- `KeySymsTest` covers the Android → X11 keysym mapping; `AacEldConfigTest` pins the
  AudioSpecificConfig bytes.
- `LauncherTest` covers launcher search (localized name, English `fileName`, window titles) and
  index paths for nested menus including separators. `VideoFitTest` covers aspect-fit and
  letterbox math, including missing or invalid aspect ratios.
- `LauncherContentTest` renders the launcher with a synthetic snapshot on the device: it asserts
  the window/Dock/all-apps sections, that search filters the app grid, that each window card
  keeps its own aspect ratio at a shared row height, and that the drawer opens compact, expands
  to the app library on a swipe up and steps back down and closes on swipes down. It proves
  layout, gesture wiring and semantics only; it does not decode host icons/thumbnails or send
  launcher messages. `LauncherLayoutTest` covers the card-size and compact-height math, and
  `TwoFingerIntentTrackerTest` covers the pan/pinch classification.
- `AppUiSmokeTest` launches the real `MainActivity` and asserts the device list, add-device and
  settings screens. It needs no host and does not depend on saved profiles.
- The product UI was exercised on the emulator by hand: empty devices, add/edit a host, saved
  grid card, a connect attempt to `127.0.0.1:5988` with no host (identity creation, native
  connector, failure rendering, retry), and settings. The remote screen itself has only been
  reached with a fake `ConnectedHost`, never with a host that streams video.
- The launcher has not been reached through a real session. Its snapshot, window/aspect cards,
  Dock row, app grid, search, notice/problem cards and action sheets were rendered from synthetic
  data in `LauncherContentTest`, and its drawer stages and gestures in the same file; the remote
  bottom bar was checked by compiling the real `RemoteScreen` but was not rendered without a
  host.
  Real `LauncherContents`, `.icns`/PNG icon blobs, JPEG thumbnails, `OpenApp`/`ShowWindow`
  results, menu fetching and display resizing are **Not tested**.
- No real PinnaceHost session has been established from Android yet. Until that happens,
  milestone claims stay "not tested".

## Device/emulator notes

- `adb` comes from `$ANDROID_HOME/platform-tools`.
- Use a 16 KB page-size image; all packaged `.so` files, including JNA's `libjnidispatch.so`, are
  checked for `0x4000` `LOAD` alignment.
- Emulator startup used during M0:

```sh
emulator -avd Pixel_10_Pro -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect
```

## Measured userspace cost (host loopback, not Android)

Measured on 2026-12-09 on an Apple M1 development host with `go test -bench . -benchmem
-benchtime=3s` in `native/wireguard`. Both ends are wireguard-go devices over host loopback; this
includes the real WireGuard handshake and encryption but **not** a real network, a real peer, an
Android CPU or a video encoder/decoder.

| Path | Throughput | Per-op |
| --- | --- | --- |
| `BenchmarkTunnelTCP` (wireguard-go + gVisor) | 20.6 MB/s | 3.18 ms / 64 KiB |
| `BenchmarkForwarderTCP` (adds the loopback forwarder) | 18.8 MB/s | 3.49 ms / 64 KiB |
| `BenchmarkForwarderUDP` (1200-byte datagrams, one in flight) | 7.8 MB/s | 154 µs RTT |
| `BenchmarkLoopbackTCPBaseline` (plain host loopback) | 972 MB/s | 67 µs / 64 KiB |

The forwarder costs roughly 9% of the tunnel's TCP throughput in this microbenchmark; the 64 KiB
copy is the dominant cost. These numbers are a sanity check for the userspace path, not a claim
about device performance or Pinnace video bitrates.

At measured build time the AAR was 5.6 MB compressed; `libgojni.so` was 6,518,688 bytes for
arm64-v8a and 6,950,400 bytes for x86_64 (stripped with `-s -w`).
