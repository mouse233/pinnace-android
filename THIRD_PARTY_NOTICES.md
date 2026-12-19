# Third-party notices

This project reuses the Pinnace protocol core from PinnaceHost.

## PinnaceHost

- Source: https://github.com/hiouttime/PinnaceHost
- Pinned: `v0.1.7`, commit `b2e9efe605baa52b8d747315b766ffb44ebd322e`
- License: Apache License 2.0 (`native/PinnaceHost/LICENSE`)
- The repository contains no `NOTICE` file at this commit.

## Vendored crates inside PinnaceHost

- `Core/vendor/nix`: MIT (`native/PinnaceHost/Core/vendor/nix/LICENSE`)
- `Core/vendor/webrtc-ice`: MIT OR Apache-2.0
  (`native/PinnaceHost/Core/vendor/webrtc-ice/LICENSE-MIT`, `LICENSE-APACHE`)

## Material Symbols

- Source: [Google Material Symbols Android drawables](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/symbols/android)
- License: Apache License 2.0
- The 24 dp Outlined-family drawables and the device page's Rounded-family action icons use the
  filled variant. Compose supplies the tint, and directional icons follow the app's existing RTL
  mirroring.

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
| AndroidX Browser | 1.10.0 | Apache-2.0 |
| AndroidX Concurrent Futures | 1.2.0 | Apache-2.0 |
| AndroidX Lifecycle (runtime, viewmodel-compose, viewmodel-navigation3) | 2.11.1 | Apache-2.0 |
| AndroidX Navigation 3 (runtime, ui) | 1.3.0-alpha06 | Apache-2.0 |
| AndroidX DataStore Preferences | 1.3.0 | Apache-2.0 |
| Jetpack Compose (BOM, UI, Material 3) | 2026.12.00 / Material3 1.6.0-alpha02 | Apache-2.0 |
| Vico (Compose Material 3 charts) | 2.5.2 | Apache-2.0 |
| Kotlin standard library and kotlinx.coroutines | 2.5.0 / 1.11.0 | Apache-2.0 |
| kotlinx.serialization | 1.13.0 | Apache-2.0 |
| JNA | 5.19.1 | Apache-2.0 or LGPL-2.1 |
| JUnit 4 (test only) | 4.13.2 | Eclipse Public License 1.0 |
| AndroidX Test (test only) | 1.3.0 / 1.7.0 | Apache-2.0 |
| ZXing core (QR decoding) | 3.5.4 | Apache-2.0 |

No code from the PinnaceHost macOS app (Swift) or its assets is included in the APK; only the
Apache-2.0 Rust `pinnace-ffi` crate is linked. WireGuard tunnel configuration is handled by the
MIT-licensed wireguard-go project and the Apache-2.0 gVisor stack; ZXing (Apache-2.0) decodes
imported QR images entirely on the device.

## Transitive dependencies

Generated from `native/PinnaceHost/Core/Cargo.lock` (`pinnace-ffi`, `aarch64-linux-android`),
`native/wireguard/go.mod` (`android/arm64`), and Gradle `releaseRuntimeClasspath`.

### Rust (`pinnace-ffi`, 240 crates)

- `adler2` 2.0.1 — 0BSD OR MIT OR Apache-2.0
- `aho-corasick` 1.1.5 — Unlicense OR MIT
- `anyhow` 1.0.105 — MIT OR Apache-2.0
- `arc-swap` 1.9.5 — MIT OR Apache-2.0
- `askama` 0.16.1 — MIT OR Apache-2.0
- `askama_derive` 0.16.1 — MIT OR Apache-2.0
- `askama_macros` 0.16.1 — MIT OR Apache-2.0
- `askama_parser` 0.16.1 — MIT OR Apache-2.0
- `asn1-rs` 0.7.2 — MIT OR Apache-2.0
- `asn1-rs-derive` 0.6.0 — MIT OR Apache-2.0
- `asn1-rs-impl` 0.2.0 — MIT/Apache-2.0
- `async-trait` 0.1.92 — MIT OR Apache-2.0
- `atomic-waker` 1.1.2 — Apache-2.0 OR MIT
- `autocfg` 1.5.1 — Apache-2.0 OR MIT
- `base64` 0.22.1 — MIT OR Apache-2.0
- `base64` 0.23.1 — MIT OR Apache-2.0
- `basic-toml` 0.1.10 — MIT OR Apache-2.0
- `bit-vec` 0.9.1 — Apache-2.0 OR MIT
- `bitflags` 1.3.2 — MIT/Apache-2.0
- `bitflags` 2.13.2 — MIT OR Apache-2.0
- `blake2` 0.10.6 — MIT OR Apache-2.0
- `block-buffer` 0.10.4 — MIT OR Apache-2.0
- `bytes` 1.12.2 — MIT
- `camino` 1.2.6 — MIT OR Apache-2.0
- `cargo-platform` 0.3.3 — MIT OR Apache-2.0
- `cargo_metadata` 0.23.1 — MIT
- `cc` 1.12.0 — MIT OR Apache-2.0
- `cfg-if` 1.0.5 — MIT OR Apache-2.0
- `cfg_aliases` 0.2.2 — MIT
- `chacha20` 0.10.2 — MIT OR Apache-2.0
- `codespan-reporting` 0.13.1 — Apache-2.0
- `crc` 3.4.0 — MIT OR Apache-2.0
- `crc-catalog` 2.5.0 — MIT OR Apache-2.0
- `crc32fast` 1.5.6 — MIT OR Apache-2.0
- `crypto-common` 0.1.7 — MIT OR Apache-2.0
- `curve25519-dalek` 4.1.3 — BSD-3-Clause
- `data-encoding` 2.11.1 — MIT
- `der-parser` 10.0.0 — MIT OR Apache-2.0
- `deranged` 0.5.9 — MIT OR Apache-2.0
- `digest` 0.10.7 — MIT OR Apache-2.0
- `displaydoc` 0.2.7 — MIT OR Apache-2.0
- `equivalent` 1.0.3 — Apache-2.0 OR MIT
- `errno` 0.3.15 — MIT OR Apache-2.0
- `fastrand` 2.5.0 — Apache-2.0 OR MIT
- `find-msvc-tools` 0.1.16 — MIT OR Apache-2.0
- `flate2` 1.1.11 — MIT OR Apache-2.0
- `fnv` 1.0.7 — Apache-2.0 / MIT
- `form_urlencoded` 1.2.3 — MIT OR Apache-2.0
- `fs-err` 3.3.2 — MIT OR Apache-2.0
- `futures` 0.3.34 — MIT OR Apache-2.0
- `futures-channel` 0.3.34 — MIT OR Apache-2.0
- `futures-core` 0.3.34 — MIT OR Apache-2.0
- `futures-executor` 0.3.34 — MIT OR Apache-2.0
- `futures-io` 0.3.34 — MIT OR Apache-2.0
- `futures-macro` 0.3.34 — MIT OR Apache-2.0
- `futures-sink` 0.3.34 — MIT OR Apache-2.0
- `futures-task` 0.3.34 — MIT OR Apache-2.0
- `futures-util` 0.3.34 — MIT OR Apache-2.0
- `generic-array` 0.14.7 — MIT
- `getrandom` 0.2.17 — MIT OR Apache-2.0
- `getrandom` 0.3.4 — MIT OR Apache-2.0
- `getrandom` 0.4.3 — MIT OR Apache-2.0
- `glob` 0.3.4 — MIT OR Apache-2.0
- `goblin` 0.8.2 — MIT
- `h2` 0.4.21 — MIT
- `hashbrown` 0.17.2 — MIT OR Apache-2.0
- `heck` 0.5.0 — MIT OR Apache-2.0
- `hex` 0.4.3 — MIT OR Apache-2.0
- `http` 1.6.0 — MIT OR Apache-2.0
- `icu_collections` 2.4.0 — Unicode-3.0
- `icu_locale_core` 2.4.0 — Unicode-3.0
- `icu_normalizer` 2.4.0 — Unicode-3.0
- `icu_normalizer_data` 2.4.0 — Unicode-3.0
- `icu_properties` 2.4.0 — Unicode-3.0
- `icu_properties_data` 2.4.0 — Unicode-3.0
- `icu_provider` 2.4.0 — Unicode-3.0
- `idna` 1.1.0 — MIT OR Apache-2.0
- `idna_adapter` 1.2.2 — Apache-2.0 OR MIT
- `indexmap` 2.14.2 — Apache-2.0 OR MIT
- `ipnet` 2.12.3 — MIT OR Apache-2.0
- `itoa` 1.0.19 — MIT OR Apache-2.0
- `lazy_static` 1.5.1 — MIT OR Apache-2.0
- `libc` 0.2.191 — MIT OR Apache-2.0
- `linux-raw-sys` 0.12.1 — Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT
- `litemap` 0.8.3 — Unicode-3.0
- `lock_api` 0.4.14 — MIT OR Apache-2.0
- `log` 0.4.35 — MIT OR Apache-2.0
- `lru-slab` 0.1.3 — MIT OR Apache-2.0 OR Zlib
- `md-5` 0.10.6 — MIT OR Apache-2.0
- `memchr` 2.8.3 — Unlicense OR MIT
- `memoffset` 0.7.1 — MIT
- `minimal-lexical` 0.2.1 — MIT/Apache-2.0
- `miniz_oxide` 0.9.1 — MIT OR Zlib OR Apache-2.0
- `mio` 1.2.5 — MIT
- `nix` 0.26.4 — MIT
- `nom` 7.1.3 — MIT
- `num-bigint` 0.4.8 — MIT OR Apache-2.0
- `num-conv` 0.2.2 — MIT OR Apache-2.0
- `num-integer` 0.1.47 — MIT OR Apache-2.0
- `num-traits` 0.2.19 — MIT OR Apache-2.0
- `oid-registry` 0.8.1 — MIT OR Apache-2.0
- `once_cell` 1.21.4 — MIT OR Apache-2.0
- `opaque-debug` 0.3.1 — MIT OR Apache-2.0
- `parking_lot` 0.12.5 — MIT OR Apache-2.0
- `parking_lot_core` 0.9.12 — MIT OR Apache-2.0
- `pem` 4.0.0 — MIT
- `percent-encoding` 2.3.2 — MIT OR Apache-2.0
- `pin-project-lite` 0.2.18 — Apache-2.0 OR MIT
- `pin-utils` 0.1.1 — MIT OR Apache-2.0
- `plain` 0.2.3 — MIT/Apache-2.0
- `poly1305` 0.8.0 — Apache-2.0 OR MIT
- `portable-atomic` 1.15.0 — Apache-2.0 OR MIT
- `potential_utf` 0.1.6 — Unicode-3.0
- `powerfmt` 0.2.1 — MIT OR Apache-2.0
- `ppv-lite86` 0.2.21 — MIT OR Apache-2.0
- `precis-core` 0.1.11 — MIT/Apache-2.0
- `precis-profiles` 0.1.13 — MIT/Apache-2.0
- `precis-tools` 0.1.10 — MIT/Apache-2.0
- `proc-macro2` 1.0.107 — MIT OR Apache-2.0
- `quinn` 0.11.12 — MIT OR Apache-2.0
- `quinn-proto` 0.11.19 — MIT OR Apache-2.0
- `quinn-udp` 0.5.16 — MIT OR Apache-2.0
- `quote` 1.0.47 — MIT OR Apache-2.0
- `rand` 0.10.4 — MIT OR Apache-2.0
- `rand` 0.9.5 — MIT OR Apache-2.0
- `rand_chacha` 0.9.0 — MIT OR Apache-2.0
- `rand_core` 0.10.1 — MIT OR Apache-2.0
- `rand_core` 0.6.4 — MIT OR Apache-2.0
- `rand_core` 0.9.5 — MIT OR Apache-2.0
- `rand_pcg` 0.10.3 — MIT OR Apache-2.0
- `rcgen` 0.14.10 — MIT OR Apache-2.0
- `regex` 1.13.2 — MIT OR Apache-2.0
- `regex-automata` 0.4.19 — MIT OR Apache-2.0
- `regex-lite` 0.1.9 — MIT OR Apache-2.0
- `regex-syntax` 0.8.12 — MIT OR Apache-2.0
- `ring` 0.17.14 — Apache-2.0 AND ISC
- `rustc-hash` 2.1.3 — Apache-2.0 OR MIT
- `rustc_version` 0.4.1 — MIT OR Apache-2.0
- `rusticata-macros` 4.1.0 — MIT/Apache-2.0
- `rustix` 1.1.6 — Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT
- `rustls` 0.23.46 — Apache-2.0 OR ISC OR MIT
- `rustls-pki-types` 1.16.0 — MIT OR Apache-2.0
- `rustls-webpki` 0.103.17 — ISC
- `rustversion` 1.0.23 — MIT OR Apache-2.0
- `scopeguard` 1.2.0 — MIT OR Apache-2.0
- `scroll` 0.12.0 — MIT
- `scroll_derive` 0.12.1 — MIT
- `semver` 1.0.28 — MIT OR Apache-2.0
- `serde` 1.0.229 — MIT OR Apache-2.0
- `serde_core` 1.0.229 — MIT OR Apache-2.0
- `serde_derive` 1.0.229 — MIT OR Apache-2.0
- `serde_json` 1.0.154 — MIT OR Apache-2.0
- `serde_spanned` 1.1.3 — MIT OR Apache-2.0
- `shlex` 2.0.1 — MIT OR Apache-2.0
- `signal-hook-registry` 1.4.8 — MIT OR Apache-2.0
- `simd-adler32` 0.3.10 — MIT
- `siphasher` 1.0.4 — MIT OR Apache-2.0
- `slab` 0.4.12 — MIT
- `smallvec` 1.16.6 — MIT OR Apache-2.0
- `smawk` 0.3.3 — MIT
- `socket2` 0.5.10 — MIT OR Apache-2.0
- `socket2` 0.6.5 — MIT OR Apache-2.0
- `stable_deref_trait` 1.2.1 — MIT OR Apache-2.0
- `static_assertions` 1.1.0 — MIT OR Apache-2.0
- `stun` 0.17.3 — MIT/Apache-2.0
- `subtle` 2.6.1 — BSD-3-Clause
- `syn` 2.0.119 — MIT OR Apache-2.0
- `syn` 3.0.10 — MIT OR Apache-2.0
- `synstructure` 0.13.2 — MIT
- `synstructure` 0.14.0 — MIT
- `target-lexicon` 0.13.6 — Apache-2.0 WITH LLVM-exception
- `tempfile` 3.27.0 — MIT OR Apache-2.0
- `termcolor` 1.4.1 — Unlicense OR MIT
- `textwrap` 0.16.4 — MIT
- `thiserror` 1.0.69 — MIT OR Apache-2.0
- `thiserror` 2.0.21 — MIT OR Apache-2.0
- `thiserror-impl` 1.0.69 — MIT OR Apache-2.0
- `thiserror-impl` 2.0.21 — MIT OR Apache-2.0
- `time` 0.3.55 — MIT OR Apache-2.0
- `time-core` 0.1.9 — MIT OR Apache-2.0
- `time-macros` 0.2.32 — MIT OR Apache-2.0
- `tinystr` 0.8.5 — Unicode-3.0
- `tinyvec` 1.13.3 — Zlib OR Apache-2.0 OR MIT
- `tokio` 1.54.1 — MIT
- `tokio-macros` 2.7.2 — MIT
- `tokio-rustls` 0.26.6 — MIT OR Apache-2.0
- `tokio-util` 0.7.20 — MIT
- `toml` 1.2.3+spec-1.1.0 — MIT OR Apache-2.0
- `toml_datetime` 1.1.3+spec-1.1.0 — MIT OR Apache-2.0
- `toml_parser` 1.1.7+spec-1.1.0 — MIT OR Apache-2.0
- `toml_writer` 1.2.0+spec-1.1.0 — MIT OR Apache-2.0
- `tracing` 0.1.44 — MIT
- `tracing-core` 0.1.36 — MIT
- `turn` 0.17.3 — MIT/Apache-2.0
- `typenum` 1.20.1 — MIT OR Apache-2.0
- `ucd-parse` 0.1.14 — MIT OR Apache-2.0
- `unicode-ident` 1.0.27 — (MIT OR Apache-2.0) AND Unicode-3.0
- `unicode-normalization` 0.1.26 — (MIT OR Apache-2.0) AND Unicode-3.0
- `unicode-segmentation` 1.13.3 — MIT OR Apache-2.0
- `unicode-width` 0.2.3 — MIT OR Apache-2.0
- `uniffi` 0.33.0 — MPL-2.0
- `uniffi_bindgen` 0.33.0 — MPL-2.0
- `uniffi_core` 0.33.0 — MPL-2.0
- `uniffi_internal_macros` 0.33.0 — MPL-2.0
- `uniffi_macros` 0.33.0 — MPL-2.0
- `uniffi_meta` 0.33.0 — MPL-2.0
- `uniffi_parse_rs` 0.33.0 — MPL-2.0
- `uniffi_pipeline` 0.33.0 — MPL-2.0
- `uniffi_udl` 0.33.0 — MPL-2.0
- `universal-hash` 0.5.1 — MIT OR Apache-2.0
- `untrusted` 0.9.0 — ISC
- `url` 2.5.9 — MIT OR Apache-2.0
- `utf8_iter` 1.1.0 — Apache-2.0 OR MIT
- `utf_types` 1.0.0 — Apache-2.0 OR MIT
- `uuid` 1.29.3 — Apache-2.0 OR MIT
- `version_check` 0.9.5 — MIT/Apache-2.0
- `waitgroup` 0.1.2 — Apache-2.0
- `webpki-roots` 0.26.11 — CDLA-Permissive-2.0
- `webpki-roots` 1.0.12 — CDLA-Permissive-2.0
- `webrtc-ice` 0.17.3 — MIT/Apache-2.0
- `webrtc-mdns` 0.17.3 — MIT/Apache-2.0
- `webrtc-util` 0.17.3 — MIT/Apache-2.0
- `weedle2` 5.0.0 — MIT
- `winnow` 1.0.5 — MIT
- `writeable` 0.6.4 — Unicode-3.0
- `x25519-dalek` 2.0.1 — BSD-3-Clause
- `x509-parser` 0.18.1 — MIT OR Apache-2.0
- `yasna` 0.6.0 — MIT OR Apache-2.0
- `yoke` 0.8.4 — Unicode-3.0
- `yoke-derive` 0.8.4 — Unicode-3.0
- `zerocopy` 0.8.66 — BSD-2-Clause OR Apache-2.0 OR MIT
- `zerofrom` 0.1.8 — Unicode-3.0
- `zerofrom-derive` 0.1.8 — Unicode-3.0
- `zeroize` 1.9.2 — Apache-2.0 OR MIT
- `zeroize_derive` 1.5.0 — Apache-2.0 OR MIT
- `zerotrie` 0.2.5 — Unicode-3.0
- `zerovec` 0.11.9 — Unicode-3.0
- `zerovec-derive` 0.11.7 — Unicode-3.0
- `zlib-rs` 0.6.9 — Zlib
- `zmij` 1.0.23 — MIT

### Go (`libgojni.so`, 7 modules + Go 1.27.3 stdlib)

- `github.com/google/btree` v1.1.2 — Apache-2.0
- `golang.org/x/crypto` v0.59.0 — BSD-3-Clause
- `golang.org/x/net` v0.63.0 — BSD-3-Clause
- `golang.org/x/sys` v0.50.0 — BSD-3-Clause
- `golang.org/x/time` v0.7.0 — BSD-3-Clause
- `golang.zx2c4.com/wireguard` v0.0.0-20261024220952-b3bc704ef0ee — MIT
- `gvisor.dev/gvisor` v0.0.0-20250503011706-39ed1f5ac29c — Apache-2.0
- Go standard library 1.27.3 — BSD-3-Clause

### Android runtime (136 artifacts)

- `androidx.activity:activity` 1.13.0 — Apache-2.0
- `androidx.activity:activity-compose` 1.13.0 — Apache-2.0
- `androidx.activity:activity-ktx` 1.13.0 — Apache-2.0
- `androidx.annotation:annotation` 1.10.0 — Apache-2.0
- `androidx.annotation:annotation-experimental` 1.4.1 — Apache-2.0
- `androidx.annotation:annotation-jvm` 1.10.0 — Apache-2.0
- `androidx.arch.core:core-common` 2.2.0 — Apache-2.0
- `androidx.arch.core:core-runtime` 2.2.0 — Apache-2.0
- `androidx.autofill:autofill` 1.0.0 — Apache-2.0
- `androidx.browser:browser` 1.10.0 — Apache-2.0
- `androidx.collection:collection` 1.7.0 — Apache-2.0
- `androidx.collection:collection-jvm` 1.7.0 — Apache-2.0
- `androidx.collection:collection-ktx` 1.7.0 — Apache-2.0
- `androidx.compose:compose-bom` 2026.12.00 — Apache-2.0
- `androidx.compose.animation:animation` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.animation:animation-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.animation:animation-core` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.animation:animation-core-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.foundation:foundation` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.foundation:foundation-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.foundation:foundation-layout` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.foundation:foundation-layout-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.material:material-ripple` 1.13.1 — Apache-2.0
- `androidx.compose.material:material-ripple-android` 1.13.1 — Apache-2.0
- `androidx.compose.material3:material3` 1.6.0-alpha02 — Apache-2.0
- `androidx.compose.material3:material3-android` 1.6.0-alpha02 — Apache-2.0
- `androidx.compose.material3:material3-ripple` 1.6.0-alpha02 — Apache-2.0
- `androidx.compose.material3:material3-ripple-android` 1.6.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime-annotation` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime-annotation-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime-retain` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime-retain-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime-saveable` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.runtime:runtime-saveable-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-geometry` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-geometry-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-graphics` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-graphics-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-text` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-text-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-tooling-preview` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-tooling-preview-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-unit` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-unit-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-util` 1.14.0-alpha02 — Apache-2.0
- `androidx.compose.ui:ui-util-android` 1.14.0-alpha02 — Apache-2.0
- `androidx.concurrent:concurrent-futures` 1.2.0 — Apache-2.0
- `androidx.core:core` 1.20.0-alpha01 — Apache-2.0
- `androidx.core:core-ktx` 1.20.0-alpha01 — Apache-2.0
- `androidx.core:core-viewtree` 1.0.0 — Apache-2.0
- `androidx.customview:customview-poolingcontainer` 1.0.0 — Apache-2.0
- `androidx.datastore:datastore` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-android` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-core` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-core-android` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-core-okio` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-core-okio-jvm` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-preferences` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-preferences-android` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-preferences-core` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-preferences-core-android` 1.3.0 — Apache-2.0
- `androidx.datastore:datastore-preferences-external-protobuf` 1.3.0 — BSD-3-Clause
- `androidx.datastore:datastore-preferences-proto` 1.3.0 — Apache-2.0
- `androidx.emoji2:emoji2` 1.7.0 — Apache-2.0
- `androidx.graphics:graphics-path` 1.1.0 — Apache-2.0
- `androidx.graphics:graphics-shapes` 1.1.0 — Apache-2.0
- `androidx.graphics:graphics-shapes-android` 1.1.0 — Apache-2.0
- `androidx.interpolator:interpolator` 1.0.0 — Apache-2.0
- `androidx.lifecycle:lifecycle-common` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-common-java8` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-common-jvm` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-livedata-core` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-process` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-runtime` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-runtime-android` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-runtime-compose` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-runtime-compose-android` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-runtime-ktx` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-runtime-ktx-android` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-android` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-compose` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-compose-android` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-ktx` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-navigation3` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-navigation3-android` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-savedstate` 2.11.1 — Apache-2.0
- `androidx.lifecycle:lifecycle-viewmodel-savedstate-android` 2.11.1 — Apache-2.0
- `androidx.navigation3:navigation3-runtime` 1.3.0-alpha06 — Apache-2.0
- `androidx.navigation3:navigation3-runtime-android` 1.3.0-alpha06 — Apache-2.0
- `androidx.navigation3:navigation3-ui` 1.3.0-alpha06 — Apache-2.0
- `androidx.navigation3:navigation3-ui-android` 1.3.0-alpha06 — Apache-2.0
- `androidx.navigationevent:navigationevent` 1.2.0 — Apache-2.0
- `androidx.navigationevent:navigationevent-android` 1.2.0 — Apache-2.0
- `androidx.navigationevent:navigationevent-compose` 1.2.0 — Apache-2.0
- `androidx.navigationevent:navigationevent-compose-android` 1.2.0 — Apache-2.0
- `androidx.profileinstaller:profileinstaller` 1.4.0 — Apache-2.0
- `androidx.savedstate:savedstate` 1.6.0-alpha07 — Apache-2.0
- `androidx.savedstate:savedstate-android` 1.6.0-alpha07 — Apache-2.0
- `androidx.savedstate:savedstate-compose` 1.6.0-alpha07 — Apache-2.0
- `androidx.savedstate:savedstate-compose-android` 1.6.0-alpha07 — Apache-2.0
- `androidx.savedstate:savedstate-ktx` 1.6.0-alpha07 — Apache-2.0
- `androidx.startup:startup-runtime` 1.1.1 — Apache-2.0
- `androidx.tracing:tracing` 2.0.1 — Apache-2.0
- `androidx.tracing:tracing-android` 2.0.1 — Apache-2.0
- `androidx.versionedparcelable:versionedparcelable` 1.1.1 — Apache-2.0
- `androidx.window:window` 1.5.0 — Apache-2.0
- `androidx.window:window-core` 1.5.0 — Apache-2.0
- `androidx.window:window-core-android` 1.5.0 — Apache-2.0
- `com.google.guava:listenablefuture` 1.0 — Apache-2.0
- `com.google.zxing:core` 3.5.4 — Apache-2.0
- `com.squareup.okio:okio` 3.17.0 — Apache-2.0
- `com.squareup.okio:okio-jvm` 3.17.0 — Apache-2.0
- `net.java.dev.jna:jna` 5.19.1 — Apache-2.0 OR LGPL-2.1-or-later
- `org.jetbrains:annotations` 23.0.0 — Apache-2.0
- `org.jetbrains.kotlin:kotlin-stdlib` 2.5.0 — Apache-2.0
- `org.jetbrains.kotlin:kotlin-stdlib-common` 2.5.0 — Apache-2.0
- `org.jetbrains.kotlinx:atomicfu` 0.28.0 — Apache-2.0
- `org.jetbrains.kotlinx:atomicfu-jvm` 0.28.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-coroutines-android` 1.11.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-coroutines-bom` 1.11.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-coroutines-core` 1.11.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm` 1.11.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-serialization-bom` 1.13.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-serialization-core` 1.13.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm` 1.13.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-serialization-json` 1.13.0 — Apache-2.0
- `org.jetbrains.kotlinx:kotlinx-serialization-json-jvm` 1.13.0 — Apache-2.0
- `org.jspecify:jspecify` 1.0.0 — Apache-2.0
