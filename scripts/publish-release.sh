#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tag=${1:?Usage: publish-release.sh vX.Y.Z [--publish]}
[[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ && -z "$(git status --porcelain)" ]]
[[ "$(git rev-list -1 "$tag")" == "$(git rev-parse HEAD)" ]]
tools="${ANDROID_HOME:?}/build-tools/37.0.0"
./scripts/build-release.sh
dir=app/build/outputs/apk/release
(cd "$dir" && sha256sum -c SHA256SUMS)
cert=''
for abi in arm64-v8a; do
    apk="$dir/app-$abi-release.apk"
    digest=$("$tools/apksigner" verify --print-certs "$apk" | awk '/certificate SHA-256 digest/ {print $NF}')
    [[ -n "$digest" && "${cert:-$digest}" == "$digest" ]]
    cert=$digest
    info=$("$tools/aapt" dump badging "$apk")
    grep -F "package: name='cn.vectory.plainsip'" <<<"$info" | grep -F "versionName='${tag#v}'"
    grep -F "native-code: '$abi'" <<<"$info"
done
git ls-remote --exit-code https://gitlab.linphone.org/BC/public/linphone-sdk.git 'refs/tags/5.5.52^{}' | grep '^40a0da77344ad3a25e2d71dd72154239ba4cb4fe'
gh release create "$tag" --repo mfreceiver/PlainSIP --verify-tag --draft --title "PlainSIP $tag" \
    --notes-file CHANGELOG.md "$dir/app-arm64-v8a-release.apk" "$dir/SHA256SUMS"
if [[ ${2:-} == --publish ]]; then
    gh release edit "$tag" --repo mfreceiver/PlainSIP --draft=false --latest
fi
