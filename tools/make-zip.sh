#!/usr/bin/env bash
# Builds a versioned source ZIP from the COMMITTED tree (git archive), so the archive always matches a commit.
# Name:  PatronHubDevsFileManager-v<APP_VERSION_NAME>-b<APP_VERSION_CODE>-<shortcommit>-source.zip
# The version comes from gradle.properties (the single place to bump). Refuses to run on a dirty tree.
# Usage: tools/make-zip.sh [output-dir]      (default: parent of the project)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
prop() { grep -E "^$1=" gradle.properties | head -1 | cut -d= -f2- | tr -d '\r '; }
NAME="$(prop APP_VERSION_NAME)"; CODE="$(prop APP_VERSION_CODE)"
[[ -n "$NAME" && -n "$CODE" ]] || { echo "APP_VERSION_NAME / APP_VERSION_CODE missing in gradle.properties" >&2; exit 1; }
if [[ -n "$(git status --porcelain)" ]]; then echo "Working tree has uncommitted changes; commit first." >&2; exit 1; fi
SHA="$(git rev-parse --short HEAD)"
OUT_DIR="${1:-$ROOT/..}"
FILE="PatronHubDevsFileManager-v${NAME}-b${CODE}-${SHA}-source.zip"
git archive --format=zip --prefix=PatronHubFileManager/ -o "$OUT_DIR/$FILE" HEAD
(cd "$OUT_DIR" && sha256sum "$FILE" > "$FILE.sha256")
echo "$OUT_DIR/$FILE"
