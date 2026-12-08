# ADR 0002: Android toolchain — AGP 9.4.1, Gradle 9.8.1, Kotlin 2.5.0

- Status: accepted
- Date: 2026-12-07

## Context

The whitepaper prefers AGP 9.5.3, Kotlin 2.5.0, JDK 25, NDK r30 and Compose BOM 2026.12.00, but
requires the versions to be verified against the official compatibility matrices and actual
builds. Verified facts on 2026-12-07:

- Kotlin 2.5.0 documents full support for Gradle 8.14–9.8.1 and AGP 8.8.2–9.4.1.
- AGP 9.5.3 embeds KGP 2.2.10 and requires Gradle ≥ 9.6.0. Kotlin 2.4.20/2.4.21 support AGP only
  through 9.3.1; Kotlin 2.5.0 through 9.4.1. No supported KGP version documents AGP 9.5.3.
- Compose BOM 2026.12.00 resolves Compose UI 1.13.1, whose AAR requires compiling against API
  37.1, not 37.0. Material 3 `1.6.0-alpha02` (see ADR 0004) raises the requirement to API 37.2.
- The latest stable Gradle is 9.9.3, but that is outside Kotlin 2.5.0's supported range.
- NDK r30 exists as `30.0.16248370`; AGP 9.4.1 defaults to NDK 28.2.13676358, but Gradle does not
  compile the Rust core.

## Decision

| Component | Version | Rationale |
| --- | --- | --- |
| AGP | 9.4.1 | Newest stable AGP inside Kotlin 2.5.0's matrix |
| Gradle | 9.8.1 (wrapper) | Newest stable inside Kotlin 2.5.0's matrix; ≥ AGP minimum 9.6.0 |
| Kotlin / KGP | 2.5.0 | Compose compiler plugin declares it; AGP built-in Kotlin aligns KGP to it |
| Compose BOM | 2026.12.00 | Whitepaper target, verified to exist |
| compileSdk | 37 + minor 2 | Required by Material 3 1.6.0-alpha02 (navigation presets) |
| targetSdk | 37 | Whitepaper target |
| minSdk | 31 | Whitepaper baseline |
| Build Tools | 36.0.0 | AGP default, installed |
| JDK | 21.0.11 for Gradle | AGP minimum is 17; 21 is installed and LTS |
| NDK | r30 `30.0.16248370` | Whitepaper target; cross-compilation verified |
| cargo-ndk | 4.1.2 | Verified with NDK r30 |
| Rust | 1.98.1 | Upstream edition 2024; host and Android builds verified |

The APK is restricted to `arm64-v8a` (shipping) and `x86_64` (emulator).

## Consequences

- The toolchain is newer than the whitepaper's first choices only where the compatibility matrix
  requires it. Revisit when Kotlin documents support for AGP 9.5/9.6.
- The SDK platform `platforms;android-37.2` must be installed; APIs targeting only 37.0/37.1 are
  not enough for the current Material 3 artifact.
- Gradle is invoked with JDK 21 in this repository's documentation; the machine default (JDK 27)
  is not used because Gradle's supported-JDK range is narrower.
