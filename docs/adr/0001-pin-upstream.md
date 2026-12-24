# ADR 0001: Pin PinnaceHost v0.1.5 as a submodule

- Status: accepted
- Date: 2026-12-07

## Context

The Android client must speak the untouched Pinnace protocol v1 through upstream's Rust core.
Upstream changes its wire format without negotiation, so an unpinned branch would silently break
compatibility and make test results unreproducible.

## Decision

- Vendor https://github.com/hiouttime/PinnaceHost as the git submodule `native/PinnaceHost`.
- Pin tag `v0.1.5`, commit `c8f41be784d338c547e313b4865409e49b37b8b5` (published 2026-12-06).
- Keep upstream's `Core/vendor` patches and the `Cargo.lock` intact. Do not upgrade Quinn,
  Rustls, Tokio, ring, UniFFI or WebRTC-ICE independently.
- Pin the Rust toolchain to 1.98.1 in `rust-toolchain.toml`.

## Consequences

- Builds and protocol vectors are reproducible.
- Moving to a new upstream release is a deliberate change: update the submodule, regenerate
  bindings, rerun host tests and vectors, and record the new commit in
  `docs/protocol-compatibility.md`.
- If an upstream fix is required, it is proposed upstream or carried as a separate, documented
  patch; the app does not fork the protocol core.

## Updates

- **2026-12-11:** Bumped the `native/PinnaceHost` submodule pin from `v0.1.5` (`c8f41be784d338c547e313b4865409e49b37b8b5`) to `v0.1.6` (`2b4509259e35fcd6956c77fc695ad7811b90b22f`) and regenerated UniFFI Kotlin bindings. See [docs/protocol-compatibility.md](../protocol-compatibility.md) and [docs/protocol-usage-audit.md](../protocol-usage-audit.md).
- **2026-12-13:** Bumped the pin from `v0.1.6` (`2b4509259e35fcd6956c77fc695ad7811b90b22f`) to `v0.1.7` (`b2e9efe605baa52b8d747315b766ffb44ebd322e`), rebuilt both ABI libraries and regenerated the bindings. Upstream renumbered protocol v1's control messages in this release without raising the protocol version, so the two layouts do not detect each other: a `v0.1.7` client and a `v0.1.6` host both fail at `hello`, which neither can decode. This is why the pin stays exact and is never a range. See [docs/protocol-compatibility.md](../protocol-compatibility.md) and [docs/protocol-usage-audit.md](../protocol-usage-audit.md).
- **2026-12-24:** Bumped the pin from `v0.1.7` (`b2e9efe605baa52b8d747315b766ffb44ebd322e`) to upstream `main` commit `30ab51e0a77094a164ed68e807c1bbcb82765c99` (no newer release tag yet), rebuilt both ABI libraries and regenerated the bindings. Upstream reshaped and renumbered control requests again without bumping protocol version 1 (`DisplayRequest`, `SetStream`, `TouchBarItem`, `CaptureSource`, `HostPlatform.Android`, `HostFeature.Files`/`Microphone`, `Blob.Cursor`, `Channel.File`, `Frame.lost`, `Connection.pathQueueMs`), and added `[bindings.kotlin]` rules to `Core/ffi/uniffi.toml` mapping `Integer` to `Int` and renaming `*.close` to `*.shutdown`. See [docs/protocol-compatibility.md](../protocol-compatibility.md) and [docs/protocol-usage-audit.md](../protocol-usage-audit.md).
