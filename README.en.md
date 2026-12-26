# PlainSIP

[简体中文](README.md) · [Download v0.9.0](https://github.com/mfreceiver/PlainSIP/releases/tag/v0.9.0) · [Privacy](PRIVACY.md) · [Changes](CHANGELOG.md) · [Roadmap](ROADMAP.md) · [Tasks](TODO.md)

PlainSIP is a lightweight SIP phone for outgoing calls and manual pickup on a trusted PBX. It registers one account while in the foreground and unregisters in the background when no call is active. It declines incoming calls.

Android 15+ · ARM64 · English and Simplified Chinese · System dark mode · Portrait on phones · `cn.vectory.plainsip`

**Upgrading from v0.8.0 or earlier**  Older downloaders expect the old filename. Install [PlainSIP-0.9.0.apk](https://github.com/mfreceiver/PlainSIP/releases/download/v0.9.0/PlainSIP-0.9.0.apk) manually over the existing app once. For future updates use Settings → About → Check for updates. Development builds with a different package name use separate storage.

## Set up and dial

1. Review permissions under Settings → Permission check. In Settings → SIP server, enter a primary server and account. Nickname, password and backup address are optional. Use IPv4 or a hostname such as `pbx.example.org` or `pbx.example.org:5070`. The default is UDP 5060. Re-enter your password after changing the account or either address.
2. Tap the pulse icon at the bottom left to test registration without dialing. If the primary connection fails or times out after about five seconds, PlainSIP tries the backup. Authentication rejection does not trigger failover. You can use a reachable Tailscale IPv4 address for the same PBX. Both addresses use the same account, so use only trusted servers.
3. Save the settings. Your account and server name appear beside the status badge. “Online (backup)” indicates that the backup is active. Tap the badge to troubleshoot or retry the primary. Switching addresses never redials a call.
4. Enter the entire number, including any required prefix. For example, enter `94567` for extension 4567 if the PBX requires 9. On an empty dial pad tap Call to recall the last number and tap again to dial. Swipe between tabs.

## Contacts and pickup

- Favorites appear first without a limit. Colored tags identify contact categories. Settings → Contact prefixes applies to contacts and widgets only. Internal and external prefixes default to blank. Local calls default to 99. Direct numbers never get a prefix.
- For pickup, add a Direct contact named Pickup with the feature code from your PBX. Direct numbers support `*` and `#`. Existing favorites are preserved. Legacy pickup codes become Direct contacts.
- Each 1×1 speed dial widget calls one selected contact. Choose a built-in icon or local image. If a contact is deleted, select another one for the widget.

## Calls and recordings

Long-press any call control for its name.

| Row | Left | Center | Right |
| --- | --- | --- | --- |
| Top | Mute | Record | Notes |
| Bottom | Audio devices, including speakerphone | Hang up | Keypad |

- Choose an available earpiece, speakerphone or headset. The keypad sends DTMF to the current call without saving digits. Return via the notification or grant overlay permission to show a floating timer during background calls.
- Automatic recording is off by default. Obtain consent before recording. You can manually start one recording per connected call. Recordings expire after 72 hours by default. An optional size limit is available. Favorites are exempt from cleanup.
- In-call notes and history share the same multiline text. Tap an entry to read beyond the two-line preview, edit notes, favorite, call back the original number, or play, pause and share a recording. Tap outside to save and dismiss. Individual recordings and entries cannot be deleted manually.

## Updates

Only a manual check contacts GitHub Releases for updates. The dialog shows both installed and latest stable versions. After you choose to download, PlainSIP verifies SHA-256, the package name, version and signing certificate. You confirm before the system installer opens. No silent installs or downgrades.

## Local builds

Use JDK 25, Android SDK 37.2 and Build Tools 37.0.0. The wrapper uses Gradle 9.9.4, AGP 9.5.3 and Kotlin 2.5.0. Native Android Views and Linphone Minimal 5.5.52, G.711 PCMU / PCMA.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./scripts/build-release.sh
```

Set the local Git key `plainsip.signingFile` or environment variable `PLAINSIP_SIGNING_FILE` to a private properties file outside the repository with absolute storeFile, storePassword, keyAlias and optional keyPassword. Never commit credentials. Outputs are under `app/build/outputs/apk/release/`. Use x86_64 only for local emulation.

Review [notices and corresponding source](THIRD_PARTY.md), version, changelog and source links. Test locally. After pushing the release commit and tag, run `./scripts/publish-release.sh vX.Y.Z` to create a draft with the ARM64 APK `PlainSIP-X.Y.Z.apk` and `SHA256SUMS`. Publish manually after review. No cloud CI.

Original code is [AGPL-3.0-only](LICENSE).
