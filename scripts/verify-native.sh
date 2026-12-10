#!/usr/bin/env bash
# Verifies the pinned Rust core the way this project consumes it: upstream tests,
# protocol vectors, a release Android build, and 16 KB page alignment.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CORE="$ROOT/native/PinnaceHost/Core"

if [[ ! -f "$CORE/Cargo.toml" ]]; then
    echo "error: upstream submodule missing; run: git submodule update --init --recursive" >&2
    exit 1
fi

cd "$CORE"
echo "== upstream core tests (root package) =="
cargo test

echo "== upstream codec vectors =="
cargo test -p pinnace-ffi --test vectors

echo "== upstream FFI bindings =="
cargo test -p pinnace-ffi --test bindings

echo "== Android release build and alignment =="
"$ROOT/scripts/build-native.sh" release
