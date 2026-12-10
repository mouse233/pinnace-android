# Third-party notices

This project reuses the Pinnace protocol core from PinnaceHost.

## PinnaceHost

- Source: https://github.com/hiouttime/PinnaceHost
- Pinned: `v0.1.6`, commit `2b4509259e35fcd6956c77fc695ad7811b90b22f`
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

## Embedded WireGuard native library

The userspace tunnel is compiled from these Go modules into `libgojni.so`. Versions are pinned in
`native/wireguard/go.mod` and `go.sum`; the toolchain is listed for build reproducibility.

| Module | Version | License |
| --- | --- | --- |
| `golang.zx2c4.com/wireguard` (wireguard-go) | `v0.0.0-20261024220952-b3bc704ef0ee` | MIT |
| `gvisor.dev/gvisor` | `v0.0.0-20250503011706-39ed1f5ac29c` | Apache-2.0 |
| `golang.zx2c4.com/wintun` (Windows-only transitive) | `v0.0.0-20230126152724-0fa3db229ce2` | MIT |
| `github.com/google/btree` (transitive) | 1.1.2 | Apache-2.0 |
| `golang.org/x/crypto`, `x/net`, `x/sys`, `x/time`, `x/sync` (transitive) | pinned in `go.mod` | BSD-3-Clause |
| Go standard library | Go 1.27.3 | BSD-3-Clause |
| `golang.org/x/mobile` (gomobile/gobind, build only) | `v0.0.0-20261202152028-1141fba19917` | BSD-3-Clause |
| `golang.org/x/mod`, `x/tools` (gobind, build only) | pinned in `go.mod` | BSD-3-Clause |

No WireGuard cryptography is implemented by Pinnace: key handling, Noise handshake and packet
encryption are wireguard-go's; the TCP/IP stack is gVisor's.

## Android dependencies

Direct dependencies, all under the Apache License 2.0 unless noted:

| Artifact | Version | License |
| --- | --- | --- |
| AndroidX Core KTX | 1.19.1 | Apache-2.0 |
| AndroidX Activity Compose | 1.13.0 | Apache-2.0 |
| AndroidX Concurrent Futures | 1.2.0 | Apache-2.0 |
| AndroidX Lifecycle (runtime, viewmodel-compose, viewmodel-navigation3) | 2.11.1 | Apache-2.0 |
| AndroidX Navigation 3 (runtime, ui) | 1.3.0-alpha06 | Apache-2.0 |
| AndroidX DataStore Preferences | 1.3.0 | Apache-2.0 |
| Jetpack Compose (BOM, UI, Material 3, Material Icons) | 2026.12.00 / Material3 1.6.0-alpha02 | Apache-2.0 |
| Kotlin standard library and kotlinx.coroutines | 2.5.0 / 1.11.0 | Apache-2.0 |
| kotlinx.serialization | 1.13.0 | Apache-2.0 |
| JNA | 5.19.1 | Apache-2.0 or LGPL-2.1 |
| JUnit 4 (test only) | 4.13.2 | Eclipse Public License 1.0 |
| AndroidX Test (test only) | 1.3.0 / 1.7.0 | Apache-2.0 |
| ZXing core (QR decoding) | 3.5.4 | Apache-2.0 |

The Rust dependency graph is pinned by `native/PinnaceHost/Core/Cargo.lock`; each crate keeps its
own license inside the upstream repository and in the Cargo registry. This notice lists direct
dependencies and the upstream core, not every transitive Rust crate: a machine-generated SPDX
dependency report remains a release task before any store distribution. The debug APK is not a
store release.

No code from the PinnaceHost macOS app (Swift) or its assets is included in the APK; only the
Apache-2.0 Rust `pinnace-ffi` crate is linked. WireGuard tunnel configuration is handled by the
MIT-licensed wireguard-go project and the Apache-2.0 gVisor stack; ZXing (Apache-2.0) decodes
imported QR images entirely on the device.
