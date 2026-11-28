#!/usr/bin/env bash
# CI gate: distributionSha256Sum must exist and equal the official value from services.gradle.org.
set -euo pipefail
cd "$(dirname "$0")/.."
P=gradle/wrapper/gradle-wrapper.properties
V="$(sed -n 's#^distributionUrl=.*/gradle-\(.*\)-bin\.zip#\1#p' $P)"
PIN="$(sed -n 's/^distributionSha256Sum=//p' $P | tr -d '[:space:]')"
[[ -n "$PIN" ]] || { echo "::error::distributionSha256Sum is missing in $P. Run tools/pin-gradle-distribution.sh and commit." ; exit 1; }
OFFICIAL="$(curl -fsSL -m 30 "https://services.gradle.org/distributions/gradle-$V-bin.zip.sha256" | tr -d '[:space:]')"
[[ "$OFFICIAL" =~ ^[0-9a-f]{64}$ ]] || { echo "::error::could not fetch the official checksum"; exit 1; }
[[ "$PIN" == "$OFFICIAL" ]] || { echo "::error::pinned checksum $PIN differs from official $OFFICIAL"; exit 1; }
echo "distributionSha256Sum matches the official checksum for Gradle $V"
