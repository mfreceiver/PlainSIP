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
for abi in arm64-v8a x86_64; do
    apk="$dir/app-$abi-release.apk"
    digest=$("$tools/apksigner" verify --print-certs "$apk" | awk '/certificate SHA-256 digest/ {print $NF}')
    [[ -n "$digest" && "${cert:-$digest}" == "$digest" ]]
    cert=$digest
    info=$("$tools/aapt" dump badging "$apk")
    grep -F "package: name='cn.vectory.plainsip'" <<<"$info" | grep -F "versionName='${tag#v}'"
    grep -F "native-code: '$abi'" <<<"$info"
done
sdk=build/dist/linphone-sdk
# Clone the upstream tag recursively into this directory before publishing.
[[ "$(git -C "$sdk" rev-parse HEAD)" == 40a0da77344ad3a25e2d71dd72154239ba4cb4fe ]]
[[ -z "$(git -C "$sdk" status --porcelain)" ]]
git -C "$sdk" submodule status --recursive > build/dist/submodules.txt
if grep '^[^ ]' build/dist/submodules.txt; then exit 1; fi
git -C "$sdk" ls-files -z --recurse-submodules | tar -C "$sdk" --null --no-recursion \
    --transform='flags=r;s|^|linphone-sdk-5.5.52/|' -T - -czf build/dist/linphone-sdk-5.5.52.tar.gz
./gradlew -q :app:dependencies --configuration releaseRuntimeClasspath > build/dist/dependencies.txt
cp "$ANDROID_HOME"/ndk/27.1.12297006/NOTICE build/dist/NDK-NOTICE.txt
gh release create "$tag" --repo mfreceiver/PlainSIP --verify-tag --draft --title "PlainSIP $tag" \
    --notes-file CHANGELOG.md "$dir"/app-{arm64-v8a,x86_64}-release.apk "$dir/SHA256SUMS" \
    build/dist/{linphone-sdk-5.5.52.tar.gz,dependencies.txt,submodules.txt,NDK-NOTICE.txt}
if [[ ${2:-} == --publish ]]; then
    gh release edit "$tag" --repo mfreceiver/PlainSIP --draft=false --latest
fi
