# Third-party notices

This project reuses the Pinnace protocol core from PinnaceHost.

## PinnaceHost

- Source: https://github.com/hiouttime/PinnaceHost
- Pinned: `v0.1.5`, commit `c8f41be784d338c547e313b4865409e49b37b8b5`
- License: Apache License 2.0 (`native/PinnaceHost/LICENSE`)
- The repository contains no `NOTICE` file at this commit.

## Vendored crates inside PinnaceHost

- `Core/vendor/nix`: MIT (`native/PinnaceHost/Core/vendor/nix/LICENSE`)
- `Core/vendor/webrtc-ice`: MIT OR Apache-2.0
  (`native/PinnaceHost/Core/vendor/webrtc-ice/LICENSE-MIT`, `LICENSE-APACHE`)

## Runtime libraries

- JNA (Kotlin/Android FFI runtime): Apache-2.0 / LGPL-2.1 dual license, as published by the JNA
  project. The Android AAR is used at runtime.
- UniFFI-generated Kotlin code: MPL-2.0 header retained in the generated file.

## Android dependencies

Direct dependencies, all under the Apache License 2.0 unless noted:

| Artifact | Version | License |
| --- | --- | --- |
| AndroidX Core KTX | 1.19.1 | Apache-2.0 |
| AndroidX Activity Compose | 1.13.0 | Apache-2.0 |
| AndroidX Lifecycle (runtime, viewmodel-compose) | 2.11.1 | Apache-2.0 |
| AndroidX DataStore Preferences | 1.3.0 | Apache-2.0 |
| Jetpack Compose (BOM, UI, Material 3, Material Icons) | 2026.12.00 / Material3 1.5.0 | Apache-2.0 |
| Kotlin standard library and kotlinx.coroutines | 2.5.0 / 1.11.0 | Apache-2.0 |
| kotlinx.serialization | 1.13.0 | Apache-2.0 |
| JNA | 5.19.1 | Apache-2.0 or LGPL-2.1 |
| JUnit 4 (test only) | 4.13.2 | Eclipse Public License 1.0 |
| AndroidX Test (test only) | 1.3.0 / 1.7.0 | Apache-2.0 |

The Rust dependency graph is pinned by `native/PinnaceHost/Core/Cargo.lock`; each crate keeps its
own license inside the upstream repository and in the Cargo registry. This notice lists direct
dependencies and the upstream core, not every transitive Rust crate: a machine-generated SPDX
dependency report remains a release task before any store distribution. The debug APK is not a
store release.

No code from the PinnaceHost macOS app (Swift) or its assets is included in the APK; only the
Apache-2.0 Rust `pinnace-ffi` crate is linked.
