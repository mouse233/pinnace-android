# Contributing to Pinnace for Android

Thanks for helping improve Pinnace for Android! Bug reports, real-Mac interoperability test
results, and pull requests are all welcome.

## Before you start

1. **Keep the upstream protocol boundary intact.** This client speaks Pinnace protocol v1 strictly
   through the pinned [`native/PinnaceHost`](native/PinnaceHost) submodule (`pinnace-ffi`). Do not
   reimplement CBOR framing, TLS/QUIC transport, pairing math, or WireGuard cryptography in Kotlin.
2. **Respect platform & UI boundaries.** UI uses Kotlin, Jetpack Compose, and Material 3 Expressive.
   Avoid WebViews, cross-platform wrappers, or copying proprietary Pinnace iOS/macOS assets.
3. **Never commit secrets or real-host data.** Do not commit keystores, signing passwords,
   `keystore.properties`, WireGuard `.conf` files, or screenshots/IPs/passwords from personal Macs.
4. **Stay honest about verification.** Any claim of real-Mac interoperability must note the Mac
   model, macOS version, `PinnaceHost` tag/commit, and Android device used. Do not mark unit or
   emulator tests as real-host verification.

## Development setup

The FFI libraries for both ABIs are committed, so a normal Android build does
not need the submodule. Initialize it and rebuild them only when bumping the
core or toolchain, as documented in [docs/testing.md](docs/testing.md):

```sh
git submodule update --init --recursive
scripts/build-native.sh release
scripts/build-wireguard.sh
```

When you rebuild `libpinnace_ffi.so`, commit both ABI files together with the
regenerated bindings so a fresh checkout keeps working.

- Do not hand-edit `core/protocol/src/main/java/app/pinnace/core/ffi/pinnace_ffi.kt`. If you bump
  the `native/PinnaceHost` submodule, regenerate bindings with `scripts/generate-bindings.sh`,
  update [docs/protocol-compatibility.md](docs/protocol-compatibility.md) and
  [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), and record an update in
  [docs/adr/0001-pin-upstream.md](docs/adr/0001-pin-upstream.md).
- Keep all packaged `.so` files 16 KB page-aligned (`scripts/build-native.sh` and
  `scripts/build-wireguard.sh` check `0x4000` ELF `LOAD` alignment automatically).
- Keep English (`app/src/main/res/values/strings.xml`) and Simplified Chinese
  (`app/src/main/res/values-zh-rCN/strings.xml`) string resources in sync for user-facing copy.

## Checks before opening a PR

Run the checks that apply to your changes:

```sh
# If native/PinnaceHost or Rust glue changed:
scripts/verify-native.sh

# If native/wireguard changed:
(cd native/wireguard && go test ./... -count=1)
scripts/build-wireguard.sh

# Kotlin / Android checks:
JAVA_HOME=/path/to/jdk21 ./gradlew :app:testDebugUnitTest :core:wireguard:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

If you are changing UI, media, input, or native code and have an API 37 ARM64 16 KB emulator or
Android device available, also run:

```sh
JAVA_HOME=/path/to/jdk21 ./gradlew :app:connectedDebugAndroidTest
```

## Pull requests

- Open an [issue](https://github.com/mouse233/pinnace-android/issues) before making a large
  architectural change, adding a new permission, or bumping pinned toolchain versions
  ([ADR 0002](docs/adr/0002-toolchain.md)).
- Keep pull requests focused and include the exact verification commands you ran and what was
  tested (or not tested).
