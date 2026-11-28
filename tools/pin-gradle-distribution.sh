#!/usr/bin/env bash
# Writes distributionSha256Sum into gradle/wrapper/gradle-wrapper.properties using the OFFICIAL checksum published at
# services.gradle.org. Refuses to write anything that is not a 64-hex value fetched from that source.
set -euo pipefail
cd "$(dirname "$0")/.."
P=gradle/wrapper/gradle-wrapper.properties
V="$(sed -n 's#^distributionUrl=.*/gradle-\(.*\)-bin\.zip#\1#p' $P)"
[[ -n "$V" ]] || { echo "only -bin distributions are supported by this script" >&2; exit 2; }
SUM="$(curl -fsSL -m 30 "https://services.gradle.org/distributions/gradle-$V-bin.zip.sha256" | tr -d '[:space:]')"
[[ "$SUM" =~ ^[0-9a-f]{64}$ ]] || { echo "did not receive a valid sha256 from services.gradle.org" >&2; exit 1; }
if grep -q '^distributionSha256Sum=' $P; then sed -i "s/^distributionSha256Sum=.*/distributionSha256Sum=$SUM/" $P
else sed -i "/^distributionUrl=/a distributionSha256Sum=$SUM" $P; fi
echo "pinned gradle-$V-bin.zip sha256 = $SUM"
