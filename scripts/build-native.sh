#!/usr/bin/env bash
# Cross-compiles the pinned PinnaceHost FFI crate for Android and copies the shared
# libraries into core/protocol/src/main/jniLibs. Fails unless every .so is 16 KB aligned.
#
# Usage: scripts/build-native.sh [debug|release]   (default: release)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PROFILE="${1:-release}"
NDK_VERSION="${PINNACE_NDK_VERSION:-30.0.16248370}"

find_ndk() {
    if [[ -n "${ANDROID_NDK_HOME:-}" && -d "${ANDROID_NDK_HOME}" ]]; then
        printf '%s\n' "$ANDROID_NDK_HOME"
        return 0
    fi
    local candidate
    for candidate in \
        "$HOME/Library/Android/sdk/ndk/$NDK_VERSION" \
        "/Volumes/External/android-sdk-tools/ndk/$NDK_VERSION"; do
        if [[ -d "$candidate" ]]; then
            printf '%s\n' "$candidate"
            return 0
        fi
    done
    return 1
}

NDK="$(find_ndk)" || {
    echo "error: Android NDK $NDK_VERSION not found." >&2
    echo "Install it or set ANDROID_NDK_HOME. See docs/testing.md." >&2
    exit 1
}
export ANDROID_NDK_HOME="$NDK"
export ANDROID_NDK_ROOT="$NDK"

if ! command -v cargo-ndk >/dev/null 2>&1; then
    echo "error: cargo-ndk is required (cargo install cargo-ndk --version 4.1.2 --locked)." >&2
    exit 1
fi

CORE="$ROOT/native/PinnaceHost/Core"
OUT="$ROOT/core/protocol/src/main/jniLibs"

if [[ ! -f "$CORE/Cargo.toml" ]]; then
    echo "error: upstream submodule missing; run: git submodule update --init --recursive" >&2
    exit 1
fi

args=(build -p pinnace-ffi)
if [[ "$PROFILE" == "release" ]]; then
    args+=(--release)
elif [[ "$PROFILE" != "debug" ]]; then
    echo "error: profile must be debug or release" >&2
    exit 1
fi

cd "$CORE"
echo "Building pinnace-ffi ($PROFILE) for arm64-v8a and x86_64 with NDK $NDK_VERSION"
cargo ndk -t arm64-v8a -t x86_64 -o "$OUT" "${args[@]}"

READELF="$(find "$NDK/toolchains/llvm/prebuilt" -maxdepth 3 -name llvm-readelf | head -1)"
if [[ -z "$READELF" ]]; then
    echo "error: llvm-readelf not found under $NDK" >&2
    exit 1
fi

failed=0
for lib in "$OUT"/*/libpinnace_ffi.so; do
    [[ -f "$lib" ]] || continue
    aligns="$("$READELF" -l "$lib" | awk '/LOAD/ { print $NF }' | sort -u | tr '\n' ' ')"
    if [[ "$aligns" != "0x4000 " ]]; then
        echo "error: $lib is not 16 KB aligned (LOAD aligns: $aligns)" >&2
        failed=1
    fi
    printf '  %s bytes  %s\n' "$(wc -c < "$lib" | tr -d ' ')" "$lib"
done

if [[ "$failed" -ne 0 ]]; then
    exit 1
fi
echo "Native libraries written to $OUT"
echo "Run scripts/build-wireguard.sh for the embedded userspace WireGuard library."
