# ADR 0003: UniFFI Kotlin bindings and the AutoCloseable workaround

- Status: accepted
- Date: 2026-12-07

## Context

`pinnace-ffi` exposes the core through UniFFI 0.33.0 proc macros. UniFFI must stay at exactly the
version the pinned crate uses. The Kotlin backend emits JNA-based bindings with
`kotlinx.coroutines` suspend functions.

Two issues surfaced when compiling the generated Kotlin:

1. UniFFI 0.33.0 generates `open class X : Disposable, AutoCloseable, XInterface` for every
   object and adds `override fun close() { destroy() }`. The Rust API also exports `close()` on
   `Connection`, `Listener`, `IceAgent` and `Tailnet`. Kotlin rejects the duplicate JVM signature
   `close()`.
2. The project needs a stable package name (`app.pinnace.core.ffi`) and library name
   (`pinnace_ffi`), while upstream's `uniffi.toml` only configures Swift.

## Decision

- Generate Kotlin with a global config, `native/uniffi-kotlin.toml`:
  `[defaults.bindings.kotlin] package_name = "app.pinnace.core.ffi"`, `cdylib_name = "pinnace_ffi"`.
- `scripts/generate-bindings.sh` post-processes the generated file deterministically: it removes
  `, AutoCloseable` from class headers and the generated `@Synchronized override fun close()`
  block. The Rust `close()` methods and `Disposable.destroy()` remain.
- Commit the generated `core/protocol/src/main/java/app/pinnace/core/ffi/pinnace_ffi.kt` so the
  Android build does not require a host Rust toolchain. It must only be produced by the script,
  never hand-edited.
- Use `net.java.dev.jna:jna:5.19.1@aar` and `kotlinx-coroutines-core`.

## Consequences

- The workaround is narrow and documented; `close()` on a connection still reaches Rust.
- Regenerating after an upstream bump reruns the same transformation. If a later UniFFI version
  fixes the collision, remove the transformation and record it here.
- `scripts/verify-native.sh` and the instrumented smoke test exercise the generated binding.
