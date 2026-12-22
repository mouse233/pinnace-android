#!/usr/bin/env bash
# Generates Markdown release notes for the rolling GitHub Beta pre-release.
#
# Includes:
#   - Current Beta version, commit SHA (linked), and versionCode values
#   - Fixed Beta download filenames
#   - Main commits since the latest reachable stable release tag with PR links
#   - Full GitHub Compare link
#   - English and Chinese notices about untested Beta builds and downgrade limits
set -euo pipefail

VERSION=""
COMMIT="HEAD"
REPO="${GITHUB_REPOSITORY:-mouse233/pinnace-android}"
BASE_TAG=""
VERSION_CODE=""
MAX_COMMITS=50
OUTPUT_FILE=""

usage() {
    cat <<'EOF' >&2
Usage: scripts/generate-beta-notes.sh --version <versionName> [options]

Options:
  --version <name>      Beta versionName (required, e.g. 0.1.2-12-gabcdef1)
  --commit <ref>        Target commit/ref (default: HEAD)
  --repo <owner/repo>   GitHub repository slug (default: GITHUB_REPOSITORY or mouse233/pinnace-android)
  --base-tag <tag>      Previous stable release tag (default: latest reachable v[0-9]* tag)
  --version-code <code> Base versionCode (optional; displays universal/arm64-v8a/x86_64 codes)
  --max-commits <n>     Maximum commits to list inline (default: 50)
  --output <path>       Write notes to file instead of stdout
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --version)
            [[ $# -ge 2 ]] || { echo "error: --version requires a value" >&2; exit 1; }
            VERSION="$2"
            shift 2
            ;;
        --commit)
            [[ $# -ge 2 ]] || { echo "error: --commit requires a value" >&2; exit 1; }
            COMMIT="$2"
            shift 2
            ;;
        --repo)
            [[ $# -ge 2 ]] || { echo "error: --repo requires a value" >&2; exit 1; }
            REPO="$2"
            shift 2
            ;;
        --base-tag)
            [[ $# -ge 2 ]] || { echo "error: --base-tag requires a value" >&2; exit 1; }
            BASE_TAG="$2"
            shift 2
            ;;
        --version-code)
            [[ $# -ge 2 ]] || { echo "error: --version-code requires a value" >&2; exit 1; }
            VERSION_CODE="$2"
            shift 2
            ;;
        --max-commits)
            [[ $# -ge 2 ]] || { echo "error: --max-commits requires a value" >&2; exit 1; }
            MAX_COMMITS="$2"
            shift 2
            ;;
        --output)
            [[ $# -ge 2 ]] || { echo "error: --output requires a value" >&2; exit 1; }
            OUTPUT_FILE="$2"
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

if [[ -z "$VERSION" ]]; then
    echo "error: --version is required" >&2
    exit 1
fi

if ! [[ "$MAX_COMMITS" =~ ^[0-9]+$ ]] || [[ "$MAX_COMMITS" -lt 1 ]]; then
    echo "error: --max-commits must be a positive integer (got: '$MAX_COMMITS')" >&2
    exit 1
fi

if [[ -n "$VERSION_CODE" ]] && { ! [[ "$VERSION_CODE" =~ ^[0-9]+$ ]] || [[ "$VERSION_CODE" -lt 1 ]]; }; then
    echo "error: --version-code must be a positive integer (got: '$VERSION_CODE')" >&2
    exit 1
fi

COMMIT_SHA="$(git rev-parse --verify "${COMMIT}^{commit}")"
SHORT_SHA="$(git rev-parse --short=7 "$COMMIT_SHA")"

if [[ -z "$BASE_TAG" ]]; then
    BASE_TAG="$(git describe --tags --abbrev=0 --match 'v[0-9]*' "$COMMIT_SHA" 2>/dev/null || true)"
fi

NOTES="$(python3 - "$VERSION" "$COMMIT_SHA" "$SHORT_SHA" "$REPO" "$BASE_TAG" "$VERSION_CODE" "$MAX_COMMITS" <<'PY'
import re
import subprocess
import sys

version, commit_sha, short_sha, repo, base_tag, version_code, max_commits_str = sys.argv[1:8]
max_commits = int(max_commits_str)

repo_url = f"https://github.com/{repo}"
commit_url = f"{repo_url}/commit/{commit_sha}"
compare_url = f"{repo_url}/compare/{base_tag}...{commit_sha}" if base_tag else ""

def link_prs(subject: str) -> str:
    # Link standalone #123 / (#123) references without touching URLs or existing markdown links.
    return re.sub(
        r"(?<![A-Za-z0-9/\[])#([0-9]+)\b",
        lambda m: f"[#{m.group(1)}]({repo_url}/pull/{m.group(1)})",
        subject,
    )

def load_commits() -> tuple[list[tuple[str, str]], int]:
    range_spec = f"{base_tag}..{commit_sha}" if base_tag else commit_sha
    out = subprocess.check_output(
        ["git", "log", "--no-merges", "--format=%h%x1f%s", range_spec],
        text=True,
    )
    items = []
    for line in out.splitlines():
        if "\x1f" not in line:
            continue
        sha, subject = line.split("\x1f", 1)
        items.append((sha.strip(), subject.strip()))
    return items, len(items)

commits, total = load_commits()

lines = [
    f"**Version:** `{version}` · **Commit:** [`{short_sha}`]({commit_url}) (`{commit_sha}`)",
]

if version_code:
    base = int(version_code)
    lines.append(
        f"**versionCode:** universal `{base * 10}` · arm64-v8a `{base * 10 + 1}` · x86_64 `{base * 10 + 2}`"
    )

lines += [
    "",
    "> [!WARNING]",
    "> This rolling **Beta** is built automatically from every update to `main` and has **not** gone through full stable release testing. Bugs or regressions are expected.",
    ">",
    "> It uses the same package name (`io.github.mouse233.pinnace`) and signing key as Stable, so it installs over Stable while preserving app data, device pairings, and settings. Android does not allow installing a lower `versionCode` over a higher one: **after stopping or opting out of Beta, you cannot immediately downgrade to an older Stable release** without uninstalling (which erases app data). Stay on this build until a newer Stable release ships with a higher `versionCode`.",
    "",
    "## Download",
    "",
    "| File | For |",
    "| --- | --- |",
    f"| [`pinnace-beta-arm64-v8a.apk`]({repo_url}/releases/download/beta/pinnace-beta-arm64-v8a.apk) | ARM64 phones and tablets |",
    f"| [`pinnace-beta-x86_64.apk`]({repo_url}/releases/download/beta/pinnace-beta-x86_64.apk) | Emulators and x86_64 devices |",
    f"| [`pinnace-beta-universal.apk`]({repo_url}/releases/download/beta/pinnace-beta-universal.apk) | Both supported ABIs in a single APK |",
    "",
    f"All APKs are R8-minified and signed with the release key. Verify downloads using [`SHA256SUMS.txt`]({repo_url}/releases/download/beta/SHA256SUMS.txt).",
    "",
]

if base_tag:
    lines.append(f"## Changes since `{base_tag}`")
else:
    lines.append("## Recent commits")
lines.append("")

if commits:
    for sha, subject in commits[:max_commits]:
        lines.append(f"- {link_prs(subject)} ([`{sha}`]({repo_url}/commit/{sha}))")
    if total > max_commits:
        remaining = total - max_commits
        if compare_url:
            lines.append(f"- … ({remaining} more commits — [view full compare]({compare_url}))")
        else:
            lines.append(f"- … ({remaining} more commits)")
else:
    if base_tag:
        lines.append(f"No new commits since `{base_tag}`.")
    else:
        lines.append("No commits found.")

if compare_url:
    lines += [
        "",
        f"**Full changelog:** [`{base_tag}...{short_sha}`]({compare_url})",
    ]

lines += [
    "",
    "---",
    "",
    f"本滚动 **Beta** 版本由 `main` 分支每次更新自动构建，**未经完整正式版发布测试**，可能包含已知或未知问题。",
    "",
    "Beta 与正式版使用相同的包名（`io.github.mouse233.pinnace`）和 Release 签名密钥，可直接覆盖安装正式版并保留应用数据、设备配对记录与设置。由于 Android 不允许低 `versionCode` 覆盖高 `versionCode`，**关闭或停止使用 Beta 渠道后无法立即降级回旧的正式版**（除非卸载重装并清除应用数据）；请继续留在当前版本直至下一个 `versionCode` 更高的正式版发布。",
]

if compare_url:
    lines += [
        "",
        f"**完整变更对比：** [`{base_tag}...{short_sha}`]({compare_url})",
    ]

print("\n".join(lines))
PY
)"

if [[ -n "$OUTPUT_FILE" ]]; then
    printf '%s\n' "$NOTES" > "$OUTPUT_FILE"
else
    printf '%s\n' "$NOTES"
fi
