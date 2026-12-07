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

Other transitive Rust and AndroidX dependencies carry their own licenses; a full generated
dependency notice is a release-milestone task.
