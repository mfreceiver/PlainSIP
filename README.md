# PlainSIP

A small, foreground-only Android SIP dialer for a single PBX account. Supports call pickup from a home screen widget, local contacts, call history and optional recording. The current UI is in Simplified Chinese.

PlainSIP 是一款面向局域网交换机的轻量 Android 电话。打开应用时注册，支持主动外呼和手动抢接，不常驻等待来电。最低支持 Android 15。

## 快速配置

1. 在「设置 → SIP 服务器」填写地址、端口（默认 UDP 5060）和账号。昵称和密码可留空。测试连接只尝试注册，不拨号。
2. 在「拨号规则」填写交换机支持的抢接号码。留空时隐藏抢接键。可从桌面小组件列表添加 1×1 抢接按钮。
3. 拨号盘对三位、四位号码分别使用内部、外部分机前缀，默认均直拨。通讯录按联系人类别选择前缀。支持 G.711 PCMU 和 PCMA。

## 数据和权限

仅在可信网络使用。当前使用 SIP over UDP，未提供加密通话保证。通话需要麦克风，通话通知与悬浮窗用于返回通话。联系人、通话记录、备注及录音保存在应用私有目录或偏好设置中。非空密码用 Android Keystore 管理的密钥加密。

自动录音默认关闭。启用后，外呼和抢接均会录音，请先确认获得必要授权。通话后将临时 WAV 转为 AAC（M4A），转换失败时保留原文件待重试。默认清理超过 72 小时的录音，可另设容量上限。收藏录音计入容量但免于自动清理。分享给其他应用的副本不受此处的清理规则管理。

## Build

Use JDK 25 and Android SDK 37.2. Minimum runtime is Android 15. The Gradle wrapper resolves the Linphone Minimal SDK from the upstream Maven repository.

```sh
./gradlew testDebugUnitTest assembleDebug
```

For a signed local build, point to a private properties file outside the checkout with an absolute `storeFile`, `storePassword`, `keyAlias` and optional `keyPassword`. Never commit credentials or keystores.

```sh
git config --local plainsip.signingFile /absolute/path/to/signing.properties
./scripts/build-release.sh
```

Alternatively set `PLAINSIP_SIGNING_FILE`. The script builds both ABIs for local tests and produces ARM64-only SHA256SUMS in `app/build/outputs/apk/release/`. It does not upload files.

## Distribution and licensing

Build and sign locally. Before publishing a [GitHub Release](https://github.com/mfreceiver/PlainSIP/releases), verify the ARM64 APK with `apksigner verify --print-certs`, check the version and tag, and prepare the matching source and notices described in [Third-party software](THIRD_PARTY.md). Upload reviewed artifacts from the local machine.

Original PlainSIP code is licensed under [AGPL-3.0-only](LICENSE). Third-party components retain their own licenses.

## 更新 / Updates

设置中的「检查更新」仅在点按时访问 GitHub，显示最新稳定版说明。确认下载后按架构选择 APK，核对 SHA-256、包名、版本及签名，再由用户打开系统安装器。没有定时检查。新包名 cn.vectory.plainsip 与旧开发版独立，数据不自动迁移。

Tap Check for updates in Settings to contact GitHub. Review the notes and choose whether to download. PlainSIP verifies the checksum, package, version and signer before offering to open the system installer. There are no automatic checks.
