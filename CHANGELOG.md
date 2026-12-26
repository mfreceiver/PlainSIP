# v0.6.0

PlainSIP 首个公开版，要求 Android 15 或以上。仅提供 arm64-v8a 安装包。包名更改为 cn.vectory.plainsip，旧开发版数据不会自动迁移。

- 单账号前台 SIP 电话、通讯录、拨号前缀、通话记录、手动抢接和桌面组件。
- 可选本地 AAC 录音（默认关闭）、通话通知及悬浮窗。
- 仅在设置中手动检查 GitHub 更新。下载后校验 SHA-256、包名、版本和签名，由用户确认安装。

First public release for Android 15+, with a Simplified Chinese interface. The APK supports ARM64 phones only. The package change creates a separate installation.

- Single foreground SIP account, contacts, prefixes, history, pickup and home screen widget.
- Optional local AAC recording (off by default), notification and overlay.
- Manual GitHub updates only. APK integrity, package, version and signing certificate are checked before installer confirmation.

### Source and notices / 对应源码与声明

[PlainSIP source](https://github.com/mfreceiver/PlainSIP/tree/v0.6.0) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [Build instructions and licenses](https://github.com/mfreceiver/PlainSIP/blob/main/THIRD_PARTY.md) · [Notices and dependencies](https://github.com/mfreceiver/PlainSIP/tree/main/licenses/5.5.52)

获取完整 SDK 源码及子模块 / Fetch SDK sources including submodules

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```
