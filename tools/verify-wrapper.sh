#!/usr/bin/env bash
# Verifies gradle/wrapper/gradle-wrapper.jar. Never guesses a checksum: every comparison value is fetched from a Gradle-owned source,
# and an unreachable source is reported as UNVERIFIED (non-zero exit), not as success.
#   1. SHA-256 of the project jar
#   2. the jar published in github.com/gradle/gradle at the release tag (raw.githubusercontent.com)
#   3. the official wrapper checksum advertised by services.gradle.org/versions/all (wrapperChecksumUrl)
set -uo pipefail
cd "$(dirname "$0")/.."
V="$(sed -n 's#^distributionUrl=.*/gradle-\(.*\)-\(bin\|all\)\.zip#\1#p' gradle/wrapper/gradle-wrapper.properties)"
[[ -n "$V" ]] || { echo "cannot read Gradle version from gradle-wrapper.properties" >&2; exit 2; }
LOCAL="$(sha256sum gradle/wrapper/gradle-wrapper.jar | cut -d' ' -f1)"
echo "Gradle $V; project wrapper jar sha256: $LOCAL"
rc=0
TMP="$(mktemp)"; trap 'rm -f "$TMP"' EXIT
if curl -fsSL -m 30 -o "$TMP" "https://raw.githubusercontent.com/gradle/gradle/v$V/gradle/wrapper/gradle-wrapper.jar"; then
  REF="$(sha256sum "$TMP" | cut -d' ' -f1)"
  [[ "$REF" == "$LOCAL" ]] && echo "OK   matches gradle/gradle@v$V gradle-wrapper.jar" || { echo "FAIL differs from gradle/gradle@v$V ($REF)"; rc=1; }
else echo "UNVERIFIED gradle/gradle@v$V jar not reachable"; rc=3; fi
URL="$(curl -fsSL -m 30 https://services.gradle.org/versions/all 2>/dev/null | python3 -c "import sys,json
v='$V'
for e in json.load(sys.stdin):
    if e.get('version')==v: print(e.get('wrapperChecksumUrl','')); break" 2>/dev/null)"
if [[ -n "$URL" ]] && OFFICIAL="$(curl -fsSL -m 30 "$URL" 2>/dev/null | tr -d '[:space:]')" && [[ ${#OFFICIAL} -eq 64 ]]; then
  [[ "$OFFICIAL" == "$LOCAL" ]] && echo "OK   matches official wrapper checksum ($URL)" || { echo "FAIL official wrapper checksum is $OFFICIAL"; rc=1; }
else echo "UNVERIFIED official wrapper checksum not reachable (services.gradle.org)"; [[ $rc -eq 0 ]] && rc=3; fi
exit $rc
