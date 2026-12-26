# PlainSIP

[简体中文](README.md) · [Download v0.8.0](https://github.com/mfreceiver/PlainSIP/releases/tag/v0.8.0) · [Privacy](PRIVACY.md) · [Changes](CHANGELOG.md)

A small SIP phone for a single PBX account on a trusted network. It registers in the foreground for outgoing calls and manual pickup. It declines incoming calls. Requires Android 15+. Public APKs support ARM64 only. Package `cn.vectory.plainsip` has separate storage from earlier development packages.

**Manual upgrade**  Versions through v0.8.0 expect the old APK filename. Download `PlainSIP-0.8.0.apk` manually from GitHub. When the updated downloader ships, install that release manually once to resume in-app downloads.

**Upgrading from v0.6.0**  Enter the full number on the dial pad. Length-based prefixes have been removed. Existing pickup codes become favorite direct contacts. The interface follows the system language (English or Simplified Chinese).

## Development changes (0.8.1-dev)

- Settings → SIP server accepts a primary and an optional backup address. Use an IPv4 address or hostname, optionally followed by a port, such as `pbx.example.org:5070`. The default is UDP 5060. A Tailscale IPv4 address for the same PBX works as a backup when the phone has access to that network.
- Registration and connection tests try the backup with the same account on a connection failure or after about 10 seconds without a response. Authentication rejection does not trigger failover. Calls use the registered address. No call is automatically redialed. Reopen the app or tap the status to retry the primary.
- Favorites move to the top of Contacts without a limit. Colored tags beside numbers show the category. The dial pad no longer displays favorites.
- Tap a history entry to call back, favorite, play or share available audio. Closing the dialog saves notes. Manual deletion of entries and recordings is removed. Automatic recording cleanup remains available.

## Getting started (v0.8.0)

1. Tap **Set up SIP server**. Enter a host, port (UDP 5060 by default) and account. Nickname and password are optional. Test connection temporarily registers the account without dialing.
2. Enter the entire number on the dial pad, including any required prefix. Swipe horizontally between tabs. Settings → Contact prefixes applies only to contacts, favorites and widgets. Internal and external prefixes default to blank. Local calls default to 99. Direct contacts never add a prefix.
3. For pickup, add a contact named Pickup, select Direct and enter your PBX feature code. Direct numbers support * and #. Up to three favorites appear above the keypad until you enter a number. Tap to dial or hold for details. Clear the number to show favorites again. Upgrading converts the previous pickup code to a favorite direct contact.
4. Add a 1×1 Speed dial widget and choose a contact. Tapping the widget calls that contact. Each widget displays a name and retains its own selection. Deleting a contact requires choosing again.
5. Optional local recording is off by default. Obtain consent before enabling it. Play, favorite, annotate, share or delete recordings from History. Return to a call via the notification. With system overlay permission, a floating timer automatically appears when you leave an active call. Tap it to return.

On first launch, PlainSIP requests microphone and notification access, plus local network permission on Android 17+. Review access under Settings → Permission check. Only tapping Settings → About → Check for updates contacts GitHub for updates. Both the installed and latest stable versions are shown. ARM64 users can download updates. The app checks SHA-256, package, version and signer before asking to open the system installer.

## What’s new in v0.8.0

- An icon beside the duration indicates a recording. Expand a history entry to play it or call back the original number. On an empty dial pad, tap Call once to recall the latest number and again to dial.
- Use the headset button to choose a call audio device. Speaker remains a separate toggle. Bluetooth access is optional. Tap a failed registration badge for troubleshooting. See Permission check for access details.
- The app follows system dark mode and splits the dial pad in landscape. Pick a built-in widget icon or an image via the system picker.
- During playback, use the controls to pause, seek, skip 10 seconds in either direction or choose 0.75× to 2× playback. Leaving History or backgrounding the app stops playback.

## Local builds

Use JDK 25, Android SDK 37.2 and Build Tools 37.0.0. The wrapper uses Gradle 9.9.4, AGP 9.5.3 and Kotlin 2.5.0. Native Android Views and Linphone Minimal 5.5.52, G.711 PCMU / PCMA.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./scripts/build-release.sh
```

Set the local Git key `plainsip.signingFile` or environment variable `PLAINSIP_SIGNING_FILE` to a private properties file outside the repository with absolute storeFile, storePassword, keyAlias and optional keyPassword. Never commit credentials. Outputs are under `app/build/outputs/apk/release/`. Use x86_64 only for local emulation.

Review [notices and corresponding source](THIRD_PARTY.md), version, changelog and source links. Test locally. After pushing the release commit and tag, run `./scripts/publish-release.sh vX.Y.Z` to create a draft with the ARM64 APK `PlainSIP-X.Y.Z.apk` and `SHA256SUMS`. Publish manually after review. No cloud CI.

Original code is [AGPL-3.0-only](LICENSE).
