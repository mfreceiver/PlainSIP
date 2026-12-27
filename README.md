# PlainSIP

[![Release](https://img.shields.io/github/v/release/mfreceiver/PlainSIP)](https://github.com/mfreceiver/PlainSIP/releases/latest)

[English](README.en.md) · [下载](https://github.com/mfreceiver/PlainSIP/releases/latest) · [隐私说明](PRIVACY.md) · [更新记录](CHANGELOG.md)

为可信网络上的 PBX 提供 Android SIP 拨号与接听。Android 15+、ARM64。下载后配置单账号即可拨号；需要在后台接听时，请开启持久模式。

Android 15+ · ARM64 · 简体中文 / 英文 · 深色模式 · `cn.vectory.plainsip`

## 第一次使用

1. 从 [Releases](https://github.com/mfreceiver/PlainSIP/releases/latest) 下载并安装 APK。
2. 打开应用，在设置中配置 SIP 服务器和单账号，然后完成注册。
3. 在通话页输入号码拨号；需要后台接听时，在连接状态中开启持久模式。

## 特性

- **注册行为**：默认只在前台注册，空闲退到后台即注销。持久模式默认关闭，开启后保持后台注册并显示持续连接状态通知；来电可通过通知、锁屏或悬浮窗接听。

- **三标签导航**：通讯录、整合通话记录与悬浮玻璃拨号盘的通话页、设置；支持 T9 拼音搜索。
- **单账号与主备切换**：支持 IPv4 或域名（默认 UDP 5060），主地址不可达时自动尝试同账号备选地址（认证失败不切换）。
- **拨号与抢接**：拨号盘原样拨出；通讯录收藏置顶，支持分类前缀（仅作用于通讯录和组件）、直拨功能码（如 `*`/`#` 抢接码）和 1×1 桌面快捷拨号组件。
- **通话与记录**：支持音频设备切换、静音、DTMF、多行备注及录音（手动录音，默认关闭自动录音；默认保留 72 小时，收藏免清理）。
- **手动更新**：仅在手动检查时访问 GitHub Releases，校验 SHA-256、包名、版本和签名证书后交由系统安装器确认。

## 构建

需要 JDK 25、Android SDK 37.2、Build Tools 37.0.0（Gradle 9.9.4 / AGP 9.5.3 / Kotlin 2.5.0 / Linphone Minimal SDK 5.5.52）。

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./scripts/build-release.sh
```

签名脚本读取 Git 本地配置 `plainsip.signingFile` 或环境变量 `PLAINSIP_SIGNING_FILE`，指向仓库外的 properties 文件（包含 `storeFile`、`storePassword`、`keyAlias` 及可选的 `keyPassword`）。发布草稿由 `./scripts/publish-release.sh vX.Y.Z` 在本地创建。

## 维护

[路线图](ROADMAP.md) · [待办](TODO.md)

## 许可

原始代码按 [AGPL-3.0-only](LICENSE) 授权，第三方声明与源码见 [THIRD_PARTY.md](THIRD_PARTY.md)。
