#!/usr/bin/env bash
# Regenerates the UniFFI Kotlin bindings from the pinned upstream crate. The generated
# file is committed so the Android build does not require a Rust host toolchain, but it
# must only ever be produced by this script.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE="$ROOT/native/PinnaceHost/Core"
OUT="$ROOT/core/protocol/src/main/java"
CONFIG="$ROOT/native/uniffi-kotlin.toml"

if [[ ! -f "$CORE/Cargo.toml" ]]; then
    echo "error: upstream submodule missing; run: git submodule update --init --recursive" >&2
    exit 1
fi

cd "$CORE"
echo "Building pinnace-ffi for the host (bindgen reads the interface from the dynamic library)"
cargo build -p pinnace-ffi

case "$(uname -s)" in
    Darwin) LIB="$CORE/target/debug/libpinnace_ffi.dylib" ;;
    Linux) LIB="$CORE/target/debug/libpinnace_ffi.so" ;;
    *) echo "error: unsupported host; run this on macOS or Linux" >&2; exit 1 ;;
esac

if [[ ! -f "$LIB" ]]; then
    echo "error: host library not found at $LIB" >&2
    exit 1
fi

mkdir -p "$OUT"
rm -rf "$OUT/app/pinnace/core/ffi"

"$CORE/target/debug/uniffi-bindgen" generate \
    --library "$LIB" \
    --language kotlin \
    --out-dir "$OUT" \
    --config "$CONFIG" \
    -n

GENERATED="$OUT/app/pinnace/core/ffi/pinnace_ffi.kt"

# UniFFI 0.33 emits `AutoCloseable` on every object and also exposes each Rust object's
# own `close` method, which the Kotlin compiler rejects as a conflicting JVM signature.
# The Rust `close` is part of the protocol API, so drop only the generated AutoCloseable
# plumbing; `Disposable`/`destroy()` still provide the cleanup path.
python3 - "$GENERATED" <<'PY'
import sys

path = sys.argv[1]
with open(path, encoding="utf-8") as handle:
    text = handle.read()

text = text.replace(", AutoCloseable", "")
text = text.replace(
    "    @Synchronized\n    override fun close() {\n        this.destroy()\n    }\n",
    "",
)

with open(path, "w", encoding="utf-8") as handle:
    handle.write(text)
PY

echo "Generated $GENERATED (with documented AutoCloseable workaround)"
