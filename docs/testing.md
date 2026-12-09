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

```sh
git submodule update --init --recursive

# Rust core: upstream tests and shared protocol vectors
scripts/verify-native.sh

# Android native library (arm64-v8a + x86_64, 16 KB alignment checked)
scripts/build-native.sh release

# Kotlin bindings from the pinned crate (commit the result)
scripts/generate-bindings.sh

# APK
JAVA_HOME=... ./gradlew :app:assembleDebug

# JVM tests and lint
JAVA_HOME=... ./gradlew :app:testDebugUnitTest :app:lintDebug

# Instrumented tests (requires a device/emulator)
JAVA_HOME=... ./gradlew :app:connectedDebugAndroidTest
```

## Launcher frame times

The launcher is measured with the platform's own frame stats, not a benchmark dependency:

```sh
adb shell dumpsys gfxinfo app.pinnace.android reset
# drag the bottom bar to the compact detent, then up to the expanded one; fling the app grid
adb shell dumpsys gfxinfo app.pinnace.android
adb shell dumpsys gfxinfo app.pinnace.android framestats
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

## Known test gaps

- `cargo test --workspace` fails upstream at v0.1.5 because
  `Core/ffi/tests/bindings.rs` still imports the removed `connect` function. Use `cargo test`
  (root package) plus `cargo test -p pinnace-ffi --test vectors`, as `scripts/verify-native.sh`
  does. The upstream file is not patched.
- The instrumented smoke test proves the Rust library loads and the codec matches selected
  protocol vectors. It does not prove host interoperability.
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
