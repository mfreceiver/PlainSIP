#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
defaults=$(git config --local --get plainsip.signingFile || true)
export PLAINSIP_SIGNING_FILE="${PLAINSIP_SIGNING_FILE:-$defaults}"
if [[ ! -r "$PLAINSIP_SIGNING_FILE" || ! -f "$PLAINSIP_SIGNING_FILE" ]]; then
    echo "Set PLAINSIP_SIGNING_FILE to a local signing properties file." >&2
    exit 1
fi
./gradlew "-PreleaseSigningFile=$PLAINSIP_SIGNING_FILE" testDebugUnitTest assembleRelease "$@"
cd app/build/outputs/apk/release
sha256sum app-{arm64-v8a,x86_64}-release.apk > SHA256SUMS
cat SHA256SUMS
