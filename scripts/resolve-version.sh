#!/usr/bin/env bash
# Deterministic versionName and versionCode resolver for Pinnace Android releases.
#
# Post-migration scheme (all new beta and stable builds):
#   base_version_code = MIGRATION_BASE_CODE + commit_count * 2 + channel_offset
#     - MIGRATION_BASE_CODE = 1000 (keeps new codes far above legacy 3/4/5)
#     - commit_count        = git rev-list --count <ref> (requires full history)
#     - channel_offset      = 0 for beta, 1 for stable
#   split APK versionCodes (applied by app/build.gradle.kts):
#     - universal = base_version_code * 10 + 0
#     - arm64-v8a = base_version_code * 10 + 1
#     - x86_64    = base_version_code * 10 + 2
#
# This guarantees:
#   - Every new Beta overrides all legacy stable releases (1318+ > 5; split 13180+ > 52).
#   - On the same commit, Stable overrides Beta across every ABI (base+1)*10 > base*10+2.
#   - A future Stable at a later commit always overrides any earlier Beta.
#   - Rebuilding the same commit and channel always produces the same versionCode.
#   - No timestamps, random numbers, or CI run numbers are involved.
#
# Already-published legacy tags keep their exact shipped versionCodes so re-running
# an old release tag never changes its versionCode:
#   v0.1.0 -> 3 (split 30/31/32)
#   v0.1.1 -> 4 (split 40/41/42)
#   v0.1.2 -> 5 (split 50/51/52)
set -euo pipefail

MIGRATION_BASE_CODE=1000
MAX_BASE_VERSION_CODE=214748364

CHANNEL=""
REF="HEAD"
TAG_NAME=""
OVERRIDE_VERSION_NAME=""
OVERRIDE_VERSION_CODE=""
GITHUB_OUTPUT_FILE=""

usage() {
    cat <<'EOF' >&2
Usage: scripts/resolve-version.sh --channel <beta|stable> [options]

Options:
  --channel <beta|stable>   Release channel (required)
  --ref <git-ref>           Commit/ref to inspect (default: HEAD)
  --tag <tag-name>          Git tag name for stable releases (e.g. v0.1.3)
  --version-name <name>     Manual versionName override (leading 'v' stripped)
  --version-code <code>     Manual base versionCode override (1..214748364)
  --github-output <path>    Also append key=value outputs to this file
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --channel)
            [[ $# -ge 2 ]] || { echo "error: --channel requires a value" >&2; exit 1; }
            CHANNEL="$2"
            shift 2
            ;;
        --ref)
            [[ $# -ge 2 ]] || { echo "error: --ref requires a value" >&2; exit 1; }
            REF="$2"
            shift 2
            ;;
        --tag)
            [[ $# -ge 2 ]] || { echo "error: --tag requires a value" >&2; exit 1; }
            TAG_NAME="$2"
            shift 2
            ;;
        --version-name)
            [[ $# -ge 2 ]] || { echo "error: --version-name requires a value" >&2; exit 1; }
            OVERRIDE_VERSION_NAME="$2"
            shift 2
            ;;
        --version-code)
            [[ $# -ge 2 ]] || { echo "error: --version-code requires a value" >&2; exit 1; }
            OVERRIDE_VERSION_CODE="$2"
            shift 2
            ;;
        --github-output)
            [[ $# -ge 2 ]] || { echo "error: --github-output requires a value" >&2; exit 1; }
            GITHUB_OUTPUT_FILE="$2"
            shift 2
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "error: unknown option: $1" >&2
            usage
            exit 1
            ;;
    esac
done

case "$CHANNEL" in
    beta)   CHANNEL_OFFSET=0 ;;
    stable) CHANNEL_OFFSET=1 ;;
    *)
        echo "error: --channel must be 'beta' or 'stable' (got: '$CHANNEL')" >&2
        exit 1
        ;;
esac

if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    echo "error: must run inside a git repository" >&2
    exit 1
fi

if [[ "$(git rev-parse --is-shallow-repository)" == "true" ]]; then
    echo "error: shallow clone detected; full history (fetch-depth: 0) is required to compute versionCode" >&2
    exit 1
fi

COMMIT_SHA="$(git rev-parse --verify "${REF}^{commit}")"
SHORT_SHA="$(git rev-parse --short=7 "$COMMIT_SHA")"
COMMIT_COUNT="$(git rev-list --count "$COMMIT_SHA")"

if ! [[ "$COMMIT_COUNT" =~ ^[0-9]+$ ]]; then
    echo "error: invalid commit count: '$COMMIT_COUNT'" >&2
    exit 1
fi

BASE_TAG="$(git describe --tags --abbrev=0 --match 'v[0-9]*' "$COMMIT_SHA" 2>/dev/null || true)"

LEGACY="false"
LEGACY_CODE=""
if [[ "$CHANNEL" == "stable" && -n "$TAG_NAME" ]]; then
    case "${TAG_NAME}:${COMMIT_SHA}" in
        v0.1.0:c7e7d453e9813c902604e68de3ce66fbd81344f0) LEGACY_CODE=3; LEGACY="true" ;;
        v0.1.1:8b195a1758c8bdddf50d537430b3b0753295002c) LEGACY_CODE=4; LEGACY="true" ;;
        v0.1.2:6bb66255abb7d6c851184c115ee21dd8c1d3e05e) LEGACY_CODE=5; LEGACY="true" ;;
    esac
fi

if [[ -n "$OVERRIDE_VERSION_NAME" ]]; then
    VERSION_NAME="${OVERRIDE_VERSION_NAME#v}"
elif [[ "$CHANNEL" == "stable" ]]; then
    if [[ -n "$TAG_NAME" ]]; then
        VERSION_NAME="${TAG_NAME#v}"
    elif [[ -n "$BASE_TAG" ]]; then
        VERSION_NAME="${BASE_TAG#v}"
    else
        echo "error: stable channel requires --tag or --version-name when no v* tag is reachable" >&2
        exit 1
    fi
else
    # Use --long so even a beta built directly on a release tag gets -0-g<hash>
    # and stays visually distinct from the stable release.
    DESCRIBED="$(git describe --tags --long --match 'v[0-9]*' --abbrev=7 "$COMMIT_SHA" 2>/dev/null || true)"
    if [[ -n "$DESCRIBED" ]]; then
        VERSION_NAME="${DESCRIBED#v}"
    else
        VERSION_NAME="0.0.0-${COMMIT_COUNT}-g${SHORT_SHA}"
    fi
fi

if [[ -z "$VERSION_NAME" ]]; then
    echo "error: resolved versionName is empty" >&2
    exit 1
fi

if [[ -n "$OVERRIDE_VERSION_CODE" ]]; then
    if ! [[ "$OVERRIDE_VERSION_CODE" =~ ^[0-9]+$ ]] || [[ "$OVERRIDE_VERSION_CODE" -lt 1 ]]; then
        echo "error: version_code override must be a positive integer (got: '$OVERRIDE_VERSION_CODE')" >&2
        exit 1
    fi
    VERSION_CODE=$((10#$OVERRIDE_VERSION_CODE))
elif [[ "$LEGACY" == "true" ]]; then
    VERSION_CODE="$LEGACY_CODE"
else
    VERSION_CODE=$((MIGRATION_BASE_CODE + COMMIT_COUNT * 2 + CHANNEL_OFFSET))
fi

if [[ "$VERSION_CODE" -lt 1 || "$VERSION_CODE" -gt "$MAX_BASE_VERSION_CODE" ]]; then
    echo "error: base versionCode $VERSION_CODE out of valid range 1..$MAX_BASE_VERSION_CODE" >&2
    exit 1
fi

UNIVERSAL_CODE=$((VERSION_CODE * 10))
ARM64_CODE=$((VERSION_CODE * 10 + 1))
X86_64_CODE=$((VERSION_CODE * 10 + 2))

emit() {
    local line="$1"
    printf '%s\n' "$line"
    if [[ -n "$GITHUB_OUTPUT_FILE" ]]; then
        printf '%s\n' "$line" >> "$GITHUB_OUTPUT_FILE"
    fi
}

emit "channel=$CHANNEL"
emit "version_name=$VERSION_NAME"
emit "version_code=$VERSION_CODE"
emit "universal_code=$UNIVERSAL_CODE"
emit "arm64_code=$ARM64_CODE"
emit "x86_64_code=$X86_64_CODE"
emit "commit_sha=$COMMIT_SHA"
emit "short_sha=$SHORT_SHA"
emit "commit_count=$COMMIT_COUNT"
emit "base_tag=$BASE_TAG"
emit "legacy=$LEGACY"
