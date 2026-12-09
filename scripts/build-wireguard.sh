#!/usr/bin/env bash
# Builds the pinned wireguard-go + gVisor userspace tunnel for Android and unpacks
# gomobile's AAR into the layout core/wireguard consumes:
#
#   core/wireguard/build/generated/wireguard/classes.jar
#   core/wireguard/build/generated/wireguard/jniLibs/<abi>/libgojni.so
#
# The AAR itself, classes.jar and the shared libraries are build products and are
# never committed. Rebuilds are skipped when the Go sources and toolchain stamp
# are unchanged; pass --force to rebuild unconditionally.
#
# Usage: scripts/build-wireguard.sh [--force]
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MODULE="$ROOT/native/wireguard"
OUT="$ROOT/core/wireguard/build/generated/wireguard"
JNI_OUT="$ROOT/core/wireguard/src/main/jniLibs"
AAR="$OUT/wireguard.aar"
STAMP="$OUT/.stamp"
NDK_VERSION="${PINNACE_NDK_VERSION:-30.0.16248370}"
FORCE=0

if [[ "${1:-}" == "--force" ]]; then
    FORCE=1
elif [[ -n "${1:-}" ]]; then
    echo "error: unknown argument $1" >&2
    exit 1
fi

hash_stdin() {
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum | awk '{print $1}'
    else
        shasum -a 256 | awk '{print $1}'
    fi
}

stamp_input() {
    (
        cd "$MODULE"
        go version
        gomobile version 2>/dev/null || true
        go env GOFLAGS GOEXPERIMENT CGO_ENABLED
        # Tests and benchmarks do not change the library, so they must not
        # trigger a rebuild.
        sources="$(ls ./*.go | grep -v '_test\.go$' | tr '\n' ' ')"
        if command -v sha256sum >/dev/null 2>&1; then
            sha256sum go.mod go.sum $sources
        else
            shasum -a 256 go.mod go.sum $sources
        fi
    ) | hash_stdin
}

find_ndk() {
    if [[ -n "${ANDROID_NDK_HOME:-}" && -d "${ANDROID_NDK_HOME}" ]]; then
        printf '%s\n' "$ANDROID_NDK_HOME"
        return 0
    fi
    local candidate
    for candidate in \
        "$HOME/Library/Android/sdk/ndk/$NDK_VERSION" \
        "/Volumes/External/android-sdk-tools/ndk/$NDK_VERSION" \
        "${ANDROID_HOME:-}/ndk/$NDK_VERSION"; do
        if [[ -n "$candidate" && -d "$candidate" ]]; then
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

if ! command -v go >/dev/null 2>&1; then
    echo "error: Go is required. Install the version in native/wireguard/go.mod." >&2
    exit 1
fi
PATH="$PATH:$(go env GOPATH)/bin"
export PATH

if ! command -v gomobile >/dev/null 2>&1; then
    echo "error: gomobile is required." >&2
    echo "Install the pinned version:" >&2
    echo "  go install golang.org/x/mobile/cmd/gomobile@v0.0.0-20261202152028-1141fba19917" >&2
    echo "  go install golang.org/x/mobile/cmd/gobind@v0.0.0-20261202152028-1141fba19917" >&2
    exit 1
fi
if ! command -v gobind >/dev/null 2>&1; then
    echo "error: gobind is required; install it from golang.org/x/mobile/cmd/gobind." >&2
    exit 1
fi

if [[ ! -f "$MODULE/go.mod" ]]; then
    echo "error: native/wireguard/go.mod is missing" >&2
    exit 1
fi

# The stamp covers everything that changes the native output. Go's own build
# cache handles incremental compilation inside a run; this avoids invoking
# gomobile at all when nothing relevant changed.
if [[ "$FORCE" -eq 0 && -f "$STAMP" && -f "$OUT/classes.jar" && -d "$JNI_OUT" ]]; then
    expected="$(stamp_input)"
    if [[ "$(cat "$STAMP" 2>/dev/null)" == "$expected" ]]; then
        echo "WireGuard native output is up to date ($OUT)."
        exit 0
    fi
fi

mkdir -p "$OUT"
TEMP="$OUT/tmp"
rm -rf "$TEMP"
mkdir -p "$TEMP"

echo "Building wireguard-go + gVisor for arm64-v8a and x86_64 with NDK $NDK_VERSION"
(
    cd "$MODULE"
    go mod verify
)
(

    cd "$MODULE"
    # The AAR's JNI libraries must not be stale if the module's cached build
    # output is reused; Go itself decides what to recompile.
    gomobile bind \
        -target=android/arm64,android/amd64 \
        -androidapi 31 \
        -javapkg=app.pinnace.wireguard \
        -trimpath \
        -ldflags='-s -w -extldflags=-Wl,-z,max-page-size=16384' \
        -o "$TEMP/wireguard.aar" \
        .
)

unzip -q "$TEMP/wireguard.aar" -d "$TEMP/aar"

# Only the two ABIs the app ships. This also catches a gomobile invocation that
# silently fell back to a host target.
ABIS="$(find "$TEMP/aar/jni" -mindepth 1 -maxdepth 1 -type d -exec basename {} \; | sort | tr '\n' ' ' | sed 's/ $//')"
if [[ "$ABIS" != "arm64-v8a x86_64" ]]; then
    echo "error: the AAR carries unexpected ABIs: $ABIS" >&2
    exit 1
fi

READELF="$(find "$NDK/toolchains/llvm/prebuilt" -maxdepth 3 -name llvm-readelf | head -1)"
if [[ -z "$READELF" ]]; then
    echo "error: llvm-readelf not found under $NDK" >&2
    exit 1
fi

failed=0
for lib in "$TEMP"/aar/jni/*/*.so; do
    [[ -f "$lib" ]] || continue
    aligns="$("$READELF" -l "$lib" | awk '/LOAD/ { print $NF }' | sort -u | tr '\n' ' ')"
    if [[ "$aligns" != "0x4000 " ]]; then
        echo "error: $lib is not 16 KB aligned (LOAD aligns: $aligns)" >&2
        failed=1
    fi
done
if [[ "$failed" -ne 0 ]]; then
    exit 1
fi

mkdir -p "$JNI_OUT"
rm -rf "$JNI_OUT"
mv "$TEMP/aar/jni" "$JNI_OUT"
mv "$TEMP/aar/classes.jar" "$OUT/classes.jar"
cp "$TEMP/wireguard.aar" "$AAR"
rm -rf "$TEMP"

echo "Native libraries:"
find "$JNI_OUT" -name '*.so' -exec sh -c 'printf "  %8s bytes  %s\n" "$(wc -c < "$1" | tr -d " ")" "$1"' _ {} \;
echo "Java classes: $(wc -c < "$OUT/classes.jar" | tr -d ' ') bytes"
echo "AAR: $(wc -c < "$AAR" | tr -d ' ') bytes"

expected="$(stamp_input)"
printf '%s\n' "$expected" > "$STAMP"
echo "WireGuard native output written to $OUT"
