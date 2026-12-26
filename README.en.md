# PlainSIP

[![Release](https://img.shields.io/github/v/release/mfreceiver/PlainSIP)](https://github.com/mfreceiver/PlainSIP/releases/latest)

[简体中文](README.md) · [Download](https://github.com/mfreceiver/PlainSIP/releases/latest) · [Privacy](PRIVACY.md) · [Changelog](CHANGELOG.md) · [Roadmap](ROADMAP.md) · [Tasks](TODO.md)

A lightweight Android SIP phone for outgoing calls and manual pickup on a trusted PBX. Registers one account in the foreground and unregisters when idle in the background; optional persistent mode is off by default and keeps registration active with an ongoing connection status notification. Answer incoming calls from notifications, the lock screen, or a floating overlay; background reception requires persistent mode.

Android 15+ · ARM64 · English / Simplified Chinese · Dark mode · `cn.vectory.plainsip`

## Features

- **Three tabs**: Contacts, Calls with integrated history and a floating glass dialpad, and Settings; T9 pinyin search is supported.
- **Single account & failover**: Supports IPv4 or hostnames (default UDP 5060). Falls back to an optional backup address for the same account when the primary is unreachable (not on authentication rejection).
- **Dialing & pickup**: The dial pad dials input verbatim. Favorites stay pinned in Contacts, with category prefixes for contacts and widgets, Direct feature codes (including `*`/`#` for pickup), and 1×1 speed dial widgets.
- **Calls & notes**: Audio device selection, mute, DTMF, multiline notes, and recording (manual per call, auto-recording off by default; 72-hour retention unless favorited).
- **Manual updates**: Contacts GitHub Releases only on manual check, verifies SHA-256, package name, version, and signing certificate, then opens the system installer.

## Build

Requires JDK 25, Android SDK 37.2, and Build Tools 37.0.0 (Gradle 9.9.4 / AGP 9.5.3 / Kotlin 2.5.0 / Linphone Minimal SDK 5.5.52).

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./scripts/build-release.sh
```

The signing script reads Git config `plainsip.signingFile` or `PLAINSIP_SIGNING_FILE`, pointing to a properties file outside the repo (`storeFile`, `storePassword`, `keyAlias`, and optional `keyPassword`). Draft releases are created locally via `./scripts/publish-release.sh vX.Y.Z`.

## License

Original code is licensed under [AGPL-3.0-only](LICENSE). See [THIRD_PARTY.md](THIRD_PARTY.md) for third-party notices and corresponding source.
