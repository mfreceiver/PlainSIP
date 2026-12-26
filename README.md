# PlainSIP

[English](README.en.md) · [下载 v0.6.0](https://github.com/mfreceiver/PlainSIP/releases/tag/v0.6.0) · [隐私说明](PRIVACY.md) · [更新记录](CHANGELOG.md)

面向可信局域网 PBX 的轻量 Android SIP 电话。单账号，前台注册，主动外呼或通过交换机功能码抢接。应用不在后台等待来电。要求 Android 15 或更高版本，公开 APK 仅提供 ARM64。包名为 `cn.vectory.plainsip`，与旧包名的开发版数据隔离。

**版本区别**　v0.6.0 主要为中文界面，在「设置 → 拨号规则」中填写抢接号码，留空禁用。下文介绍主分支 0.6.1-dev，支持简体中文和英文，跟随系统语言。

## 快速开始

1. 在拨号盘点「设置 SIP 服务器」，填写服务器 IP 或域名、端口（默认 UDP 5060）和账号。昵称和密码可选。「测试连接」只临时注册，不发起呼叫。保存后回到拨号盘。
2. 「设置 → 拨号规则」可分别设置内部、外部分机的位数和前缀。默认 3 位和 4 位，位数须不同，前缀留空直拨。数字键盘按位数匹配，含 * 或 # 的号码直拨。通讯录始终使用联系人的类别。
3. 需要抢接时，在通讯录点 ＋，名称可填「抢接」，类别选「直拨」，号码填交换机指定的功能码。勾选「固定到拨号盘」可将最多三位联系人放在拨号盘底部，长按可查看详情。升级时旧抢接码会转成固定的直拨联系人。
4. 添加 1×1「快捷拨号」桌面组件，选择联系人。此后点按即拨号。每个组件独立选择，联系人删除后需重选。组件会显示联系人姓名。
5. 自动录音默认关闭，启用前请取得授权。通话记录支持播放、收藏、备注、分享和删除。通话中可通过通知或可选悬浮窗返回。

仅在 ARM64 版的「设置 → 检查更新」点按后访问 GitHub。阅读说明后选择下载，应用核对 SHA-256、包名、版本名、递增版本号及签名证书。用户确认后打开系统安装器。没有自动检查、静默安装或自动降级。

## 本地构建与发布

JDK 25、Gradle Wrapper 9.9.4、AGP 9.5.3、Kotlin 2.5.0、Android SDK 37.2、Build Tools 37.0.0。原生 View，Linphone Minimal SDK 5.5.52。支持 G.711 PCMU / PCMA。

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
./scripts/build-release.sh
```

本地签名脚本读取 Git 本地配置 `plainsip.signingFile` 或环境变量 `PLAINSIP_SIGNING_FILE`，指向仓库外的 properties 文件，包含 storeFile 绝对路径、storePassword、keyAlias 和可选 keyPassword。勿提交密钥或密码。产物在 `app/build/outputs/apk/release/`，x86_64 仅用于模拟器。

发布前核对 [第三方声明和源码](THIRD_PARTY.md)，更新版本、变更记录和源码链接，在本地测试。推送对应提交和标签后运行 `./scripts/publish-release.sh vX.Y.Z` 创建草稿，审核通过后手动发布。仅上传 ARM64 APK 和 SHA256SUMS。不使用云端 CI。

原始代码按 [AGPL-3.0-only](LICENSE) 授权。
