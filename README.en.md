# PlainSIP

[简体中文](README.md) · [Download v0.6.0](https://github.com/mfreceiver/PlainSIP/releases/tag/v0.6.0) · [Privacy](PRIVACY.md) · [Changes](CHANGELOG.md)

A small SIP phone for a single PBX account on a trusted network. It registers in the foreground for outgoing calls and manual pickup. It declines incoming calls. Requires Android 15+. Public APKs support ARM64 only. Package `cn.vectory.plainsip` has separate storage from earlier development packages.

**Versions**  The published v0.6.0 interface is primarily Chinese. Set a pickup code under 设置 → 拨号规则, or leave it blank to disable pickup. The instructions below describe 0.6.1-dev, which follows the system language (English or Simplified Chinese).

## Getting started

1. Tap **Set up SIP server**. Enter a host, port (UDP 5060 by default) and account. Nickname and password are optional. Test connection temporarily registers the account without dialing.
2. Enter the entire number on the dial pad, including any required prefix. Swipe horizontally between tabs. Settings → Contact prefixes applies only to contacts, pins and widgets. Internal and external prefixes default to blank. Local calls default to 99. Direct contacts never add a prefix.
3. For pickup, add a contact named Pickup, select Direct and enter your PBX feature code. Direct numbers support * and #. Pin up to three contacts below the dial pad. Long-press a pin for details. Upgrading converts the previous pickup code to a pinned direct contact.
4. Add a 1×1 Speed dial widget and choose a contact. Tapping the widget calls that contact. Each widget displays a name and retains its own selection. Deleting a contact requires choosing again.
5. Optional local recording is off by default. Obtain consent before enabling it. Play, favorite, annotate, share or delete recordings from History. Return to a call via the notification or optional overlay.

On first launch, PlainSIP requests microphone and notification access, plus local network permission on Android 17+. Review access under Settings → Permission check. Only tapping Check for updates contacts GitHub for updates. Both the installed and latest stable versions are shown. ARM64 users can download updates. The app checks SHA-256, package, version and signer before asking to open the system installer.

## Local builds

Use JDK 25, Android SDK 37.2 and Build Tools 37.0.0. The wrapper uses Gradle 9.9.4, AGP 9.5.3 and Kotlin 2.5.0. Native Android Views and Linphone Minimal 5.5.52, G.711 PCMU / PCMA.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./scripts/build-release.sh
```

Set the local Git key `plainsip.signingFile` or environment variable `PLAINSIP_SIGNING_FILE` to a private properties file outside the repository with absolute storeFile, storePassword, keyAlias and optional keyPassword. Never commit credentials. Outputs are under `app/build/outputs/apk/release/`. Use x86_64 only for local emulation.

Review [notices and corresponding source](THIRD_PARTY.md), version, changelog and source links. Test locally. After pushing the release commit and tag, run `./scripts/publish-release.sh vX.Y.Z` to create a draft with the ARM64 APK and SHA256SUMS. Publish manually after review. No cloud CI.

Original code is [AGPL-3.0-only](LICENSE).
