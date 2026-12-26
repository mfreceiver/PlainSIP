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
apk="$dir/app-arm64-v8a-release.apk"
"$tools/apksigner" verify --print-certs "$apk" | grep -F 'certificate SHA-256 digest: a29cedb9af4ff4bbb80704cf60f476539281a3aeb30d3aa2adbcd660a83b0498'
info=$("$tools/aapt" dump badging "$apk")
grep -F "package: name='cn.vectory.plainsip'" <<<"$info" | grep -F "versionName='${tag#v}'"
grep -Fx "native-code: 'arm64-v8a'" <<<"$info"
git ls-remote --exit-code https://gitlab.linphone.org/BC/public/linphone-sdk.git 'refs/tags/5.5.52^{}' | grep '^40a0da77344ad3a25e2d71dd72154239ba4cb4fe'
notes=$(mktemp)
trap 'rm -f "$notes"' EXIT
awk -v tag="$tag" '/^# / {active = ($2 == tag)} active' CHANGELOG.md > "$notes"
[[ -s "$notes" ]]
gh release create "$tag" --repo mfreceiver/PlainSIP --verify-tag --draft --title "PlainSIP $tag" \
    --notes-file "$notes" "$dir/app-arm64-v8a-release.apk" "$dir/SHA256SUMS"
if [[ ${2:-} == --publish ]]; then
    gh release edit "$tag" --repo mfreceiver/PlainSIP --draft=false --latest
fi
