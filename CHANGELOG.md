# 0.8.1-dev · 未发布 / Unreleased

- 主备地址支持主机或主机加端口，默认 UDP 5060。主地址连接失败后尝试备选地址。
- 收藏联系人置顶，号码类别改为彩色标签。移除拨号盘收藏栏。
- 记录详情改用弹窗，关闭时保存备注。回拨、播放和分享改为一排图标，移除手动删除记录和录音的入口。
- Support a backup address for the same SIP account. Both addresses default to UDP 5060.
- Show favorites first in Contacts with colored category tags. Remove dial pad favorites.
- History dialogs save notes on dismissal and group call, playback and sharing icons. Manual history and recording deletion is removed.
- 本地发布脚本和应用内下载统一使用 `PlainSIP-X.Y.Z.apk`。
- Release packaging and in-app downloads now use `PlainSIP-X.Y.Z.apk`.

# v0.8.0

Android 15+ · ARM64

**手动升级提示**　请下载 `PlainSIP-0.8.0.apk` 覆盖安装。v0.8.0 及更早版本的应用内下载只识别旧文件名。新版更新器发布后，请从 [GitHub Releases](https://github.com/mfreceiver/PlainSIP/releases/latest) 手动安装一次含新版更新器的 APK，即可恢复应用内下载。

**Manual upgrade**  Download `PlainSIP-0.8.0.apk` to install this release. Versions through v0.8.0 expect the old APK filename. Once the updated downloader ships, install that release manually from [GitHub Releases](https://github.com/mfreceiver/PlainSIP/releases/latest) to resume in-app downloads.

- 简化设置列表和关于弹窗，手动检查更新移至「设置 → 关于」。授予系统悬浮窗权限后，通话退到后台自动显示计时窗。
- 通讯录改为紧凑卡片，本机号码和服务器名称移至注册状态下方。收藏联系人显示在数字键上方，输入时隐藏。空号码时隐藏删除键。
- 记录时间靠右居中，录音图标紧邻时长。展开记录后可回拨或播放。空拨号盘点拨号键回填上次号码，再点拨出。
- 保留一键免提，新增音频设备选择和蓝牙连接授权。
- 跟随系统深色模式，适配小屏、横屏和大字体。组件可从内置图标和本机图片中选择。
- 录音支持拖动、前后跳 10 秒、暂停和倍速。新增权限用途说明与注册诊断。

- Contacts use compact cards. The dial pad shows your account and server below the registration status.
- Settings use single-line labels. Check for updates under Settings → About. The call timer follows system overlay permission. Dial pad favorites disappear while typing.
- Expand a history entry to play a recording or call back, or recall the last number on an empty dial pad. Choose call audio devices and customize widget icons.
- System dark mode, adaptive layouts, recording seek and speed controls, permission explanations and SIP diagnostics.

### Source and notices / 对应源码与声明

[PlainSIP source](https://github.com/mfreceiver/PlainSIP/tree/v0.8.0) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [Build instructions and licenses](https://github.com/mfreceiver/PlainSIP/blob/v0.8.0/THIRD_PARTY.md) · [Notices and dependencies](https://github.com/mfreceiver/PlainSIP/tree/v0.8.0/licenses/5.5.52)

获取完整 SDK 源码及子模块 / Fetch SDK sources including submodules

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```

# v0.7.0

Android 15+ · ARM64

**升级提醒**　拨号盘按输入原样拨出。外线需要前缀 9 时，请直接输入 9 和分机号。通讯录、固定栏和桌面组件仍按联系人类别加前缀。

- 旧抢接码自动转为固定的直拨联系人。拨号盘最多固定三人，每个桌面组件可单独选择联系人。
- 新增市话类别，前缀默认 99。可在「设置 → 联系人前缀」中修改。
- 支持简体中文和英文，新增首次配置引导、横向滑动换页及权限检查。Android 17 的局域网授权可能显示为「附近的设备」。
- 通话记录增加彩色状态图标，点开即可收藏、编辑备注或删除。手动检查更新时同时显示当前版本和最新稳定版。

**Upgrade note**  The dial pad sends exactly what you type. Enter any required prefix yourself. Contacts, pins and widgets continue to use category prefixes.

- Existing pickup codes become pinned direct contacts. Pin up to three contacts and choose each widget independently.
- New Local category with a configurable prefix, initially 99.
- English and Simplified Chinese UI, setup guidance, swipe navigation and permission review. Android 17 may label local network access as Nearby devices.
- Compact history with colored status icons and inline editing. Manual update checks show both installed and latest stable versions.

### Source and notices / 对应源码与声明

[PlainSIP source](https://github.com/mfreceiver/PlainSIP/tree/v0.7.0) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [Build instructions and licenses](https://github.com/mfreceiver/PlainSIP/blob/v0.7.0/THIRD_PARTY.md) · [Notices and dependencies](https://github.com/mfreceiver/PlainSIP/tree/v0.7.0/licenses/5.5.52)

获取完整 SDK 源码及子模块 / Fetch SDK sources including submodules

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```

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
