# v1.4.1

- 修复来电回调可能长期持有已关闭页面的问题。
- 拨号盘有号码时返回清空号码，号码为空时由系统处理返回手势。
- 更新本地录音状态读取方式，清理未使用的界面资源。

[应用源码](https://github.com/mfreceiver/PlainSIP/tree/v1.4.1) · [Linphone SDK 5.5.52 源码](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [第三方许可与构建说明](https://github.com/mfreceiver/PlainSIP/blob/v1.4.1/THIRD_PARTY.md)

# v1.4.0

- 账号配置完成后，未注册、离线、注册失败或超时时，可在连接状态旁点击「重试」。
- 加宽拨号盘，拨号和通话中的数字键改为圆形，保留原有点击范围。
- 降低快速滑动时的加速幅度，让列表更容易停在目标位置。

# v1.3.1

- 修复底部导航栏三个 Tab 按钮叠加多余玻璃底框与描边导致粘连的问题，改为纯透明圆角水波纹并恢复滑动胶囊指示器层次。
- 新增 `MomentumScrollView` 列表滚动惯性优化，降低阻尼摩擦并为快速轻扫提供渐进初速度加速（慢速拖拽保持 1:1，触碰即停，隐藏竖直滚动条）。

# v1.3.0

- 建立统一动效体系（阻尼弹簧、Motion Tokens 与系统动画开关/倍率兼容），保持接听、拒接、挂断、拨号与 T9 直拨零人为延迟。
- 优化导航与底栏：横滑页面与胶囊指示器实时跟手（帧内仅更新位移并平滑过渡图标颜色），消除重复动画；底栏右侧按钮支持 `+` ↔ 拨号盘双图层形变过渡。
- 重做拨号盘与 T9 交互：解耦拨盘展开/收起弹簧动画与数字输入，按联系人 ID 复用匹配行并在淡出时立即禁用点击/焦点，增加按键回弹与数字微过渡，背景模糊捕获改为跳过子树并保留滚动偏移、透明度和 `clipToPadding` 裁剪。
- 完善来电与通话中动效：同通话保留容器切换控制组（避免拒接闪现六键界面），新增振铃呼吸光环、状态/计时器交叉淡化、录音呼吸红点、备注圆点弹入与收藏星标回弹。
- 悬浮窗支持同通话无缝切换形态、释放自动吸附左右边缘与安全区对齐；统一弹窗玻璃进退场样式，连接状态指示灯按生命周期与状态变更控制动画，环境光场支持多方独立暂停并从原相位续接。

# v1.2.1

- 修复连接状态注册耗时在周期续期时偶发显示约 100 秒的问题（`Ok` / `Failed` / 停止核心后清零计时起点）。
- 通讯录添加按钮移至底栏右侧与通话页同位；新建联系人移除收藏选项，编辑联系人改为标题行右上角星标；详情分类改用左对齐彩色标签；条目高度与间距对齐通话记录。
- 通话中左下角设备切换按钮固定使用扬声器图标；通话记录副标题移除首段号码。
- 隐藏通话页、搜索结果、通讯录、设置及通话中界面的竖直滚动条，并整体精简中英文说明文案。

# v1.2.0

- 新增来电识别与接听，复用现有通话架构、通话界面、悬浮窗与前台服务，并支持通讯录来电身份匹配。
- 新增高优先级来电通知与锁屏全屏接听界面，提供接听与拒接操作，并由通知渠道统一控制铃声与振动。
- 通话记录区分呼入、呼出、已接、未接与已拒接，来电初始记录为未接，接通后同步持久化为已接通。
- 修复前台服务启动与销毁竞态、接听权限恢复门控及后台结束拨盘通话后的号码清空。

# v1.1.2

Android 15+ · ARM64 · `cn.vectory.plainsip`

- 通话页拨号盘按钮移至底栏同行右端（独立小圆按钮，切页占位不跳动），移除重拨按钮；无号码时显示灰色禁用拨号与删除按钮，滑动背景通话记录自动收起拨盘（兼容触控与滚轮）。
- 恢复 3 Tab 滑入淡入切换动画，修复深色模式拨号图标对比度。
- 权限检查将授权用途拆至每行名称右侧的 `i` 图标弹窗（窄屏名称自动换行），并修正通知与悬浮窗用途文案。
- SIP 服务器「测试连接」改回文本按钮，移除联系人前缀底部说明，精简连接状态弹窗字段标题与持久模式说明。

### 对应源码与声明

[源码](https://github.com/mfreceiver/PlainSIP/tree/v1.1.2) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [构建说明与许可](https://github.com/mfreceiver/PlainSIP/blob/v1.1.2/THIRD_PARTY.md) · [声明与依赖](https://github.com/mfreceiver/PlainSIP/tree/v1.1.2/licenses/5.5.52)

# v1.1.1

Android 15+ · ARM64 · `cn.vectory.plainsip`

- 重做通话页液态玻璃拨号盘：注册胶囊左侧增加指示灯、移除顶部向下折角并改用矢量图标；采用圆形/胶囊玻璃按键与立体渐变拨出/重拨主按钮；输入数字时整块背景切换为 T9 检索结果列表（横屏至少保留一条结果，修复带数字恢复的滚动锚点暂存）。
- 精简通讯录弹窗：详情仅显示「拨号类型 · 号码」及编辑/拨号双圆形图标（移除关闭与删除），删除按钮移入编辑弹窗并保留桌面组件失效提醒。
- 优化连接状态弹窗：仅在失败/重试/耗尽/退避等待时显示失败卡片；重新连接按钮移至状态右侧并移除底部全部按钮；可靠性指标改为 2×2 网格，持久模式开关实时同步通知栏关闭状态。
- 重做权限检查弹窗为带前置功能图标与右侧圆形状态徽章的圆角玻璃卡片行；移除设置页「降低透明度」开关及 SIP 服务器弹窗中的「持久模式」开关（持久模式统一由连接状态弹窗管理）。

- Redesigned the Calls liquid-glass dialpad: added a leading status dot to the registration pill, removed the top chevron handle, replaced raw emojis with vector icons, introduced pill/circular glass keys with a gradient Call button and glass Redial button, and switched the full background to T9 search results while dialing (preserving at least one visible row in landscape and deferring history anchor restore until visible).
- Streamlined Contacts dialogs: detail shows only `<category> · <number>` with Edit and Dial circular icons (no Close or Delete); Delete moved into the edit dialog with the existing confirmation and widget warning.
- Refined Connection Status dialog: hides the failure card unless failing/retrying/exhausted/backing off, moves Reconnect beside the status header and removes all bottom buttons, arranges reliability metrics in a 2×2 grid, and syncs the Persistent Mode switch with notification stops.
- Redesigned Permission check with rounded glass card rows featuring leading icon badges and trailing circular status badges; removed the Reduce transparency switch from Settings and moved Persistent Mode out of the SIP Server dialog (managed exclusively from Connection Status).

### Source and notices / 对应源码与声明

[PlainSIP source](https://github.com/mfreceiver/PlainSIP/tree/v1.1.1) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [Build instructions and licenses](https://github.com/mfreceiver/PlainSIP/blob/v1.1.1/THIRD_PARTY.md) · [Notices and dependencies](https://github.com/mfreceiver/PlainSIP/tree/v1.1.1/licenses/5.5.52)

获取完整 SDK 源码及子模块 / Fetch SDK sources including submodules

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```

# v1.1.0

Android 15+ · ARM64 · `cn.vectory.plainsip`

- 参考 x-liker 全面改造液态玻璃视觉（纯原生 Android Views，零新增依赖）：引入动态环境光场、弹窗 `FLAG_BLUR_BEHIND` 玻璃效果、悬浮底栏与悬浮拨盘背景实时模糊采样（含防自模糊与节流补帧），并在设置中新增「降低透明度」开关。
- 精简为 3 个 Tab（通讯录 / 通话 / 设置）与悬浮玻璃胶囊底栏；「通话」页默认以通话记录打底、悬浮拨盘展开覆盖（可收起为 FAB），拨号时输入区与匹配栏向上展开遮蔽。
- 接入 Android 内置 ICU `Han-Latin/Names` 实现零依赖 T9 号码及中文全拼/简拼模糊匹配（支持代理对字符、直拨 `*`/`#` 抢接码、匹配高亮），点行直接拨出；重拨/恢复/粘贴保留超过 20 位的完整前缀号码。
- 设置页移除右上角注册状态角标；持久模式通知副标题改为 `<状态> · <用户ID>`（标记 `VISIBILITY_PRIVATE`）；通话页右上角状态按钮点击弹出液态玻璃连接状态窗（主/备地址、连接时长、真实可靠性指标、重连/重试主地址及持久模式开关）。
- 新增 3 分钟总预算的指数退避自动重试（`2s → 4s → 8s → 16s → 32s → 64s`，超时暂停原生刷新并锁定失败态，认证错误 `401/403/407` 不自动重试，等待呼叫时保留主备切换）。
- 精简权限检查弹窗（仅显示名称与状态图标）、清理时限改为 `24 / 48 / 72 / 永不`（标题标明小时）、备注框改为无下划线圆角底框，通话记录播放新增可拖拽 `SeekBar` 进度条（支持键盘/无障碍调节）。

- Complete Liquid Glass visual redesign inspired by x-liker using pure native Android Views (no new dependencies): animated ambient glow field, `FLAG_BLUR_BEHIND` modal glass, live API 35 backdrop blur on the floating navigation capsule and dialpad (excluding self-draw with trailing capture), and a Reduce transparency setting.
- Streamlined to 3 tabs (Contacts / Calls / Settings) with a floating glass capsule navigation bar. Calls displays history underneath a default-expanded floating glass dialpad (collapsible to a FAB), expanding the input and match sheet upward while dialing.
- Zero-dependency T9 matching over phone numbers and Chinese full pinyin / initials via platform ICU `Han-Latin/Names` (supporting supplementary code points, Direct `*`/`#` codes, and match highlights). Tapping a match row dials directly; redial, restore, and paste preserve full prefixed numbers longer than 20 digits.
- Removed the Settings registration badge; updated persistent notification subtitle to `<status> · <userId>` (`VISIBILITY_PRIVATE`); tapping the Calls status pill opens a Liquid Glass connection status dialog with active endpoint, uptime, real event-derived reliability metrics, reconnect / retry primary actions, and a live Persistent Mode toggle.
- Added exponential backoff registration retry (`2s → 4s → 8s → 16s → 32s → 64s`) capped at a 3-minute outage budget (pausing native refreshes on exhaustion and never retrying `401/403/407` auth failures), while preserving primary-to-backup failover for pending outgoing calls.
- Simplified Permission check rows to name + status icon only, updated retention choices to `24 / 48 / 72 / Never` with hours in the header, switched the note editor to a borderless rounded box, and added a scrubbable playback `SeekBar` (supporting touch, keyboard, and accessibility seeking).

### Source and notices / 对应源码与声明

[PlainSIP source](https://github.com/mfreceiver/PlainSIP/tree/v1.1.0) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [Build instructions and licenses](https://github.com/mfreceiver/PlainSIP/blob/v1.1.0/THIRD_PARTY.md) · [Notices and dependencies](https://github.com/mfreceiver/PlainSIP/tree/v1.1.0/licenses/5.5.52)

获取完整 SDK 源码及子模块 / Fetch SDK sources including submodules

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```

# v1.0.0

Android 15+ · ARM64 · `cn.vectory.plainsip`

- 新增可选的「持久模式」：开启后通过独立低打扰前台服务与常驻通知保持 SIP 后台注册（支持重连/关闭，通知不暴露账号、密码或号码）。
- 桌面抢接及未连接拨号在单/双服务器下均等待注册就绪后再发起呼叫（主 5 秒 / 备 10 秒），取消或失败时正确透传诊断信息；网络恢复后不再卡在旧离线状态。
- 自动录音容量上限固定为 100 MB，精简设置说明；通话中增加常驻录音指示、备注提示点，区分听筒/免提/蓝牙/有线音频路由图标及激活态；录音分享改为不可变缓存快照，避免转码竞态与旧录音被误清理。
- 全面优化 UI/UX 与安全性：统一主题有界波纹与间距、修复「测试连接」按钮波纹、补齐字段级校验与密码清空提示、测试中断与切后台不残留草稿凭据；修复 `CallService` 前台启动/推广竞态及 `PendingIntent` 哈希碰撞；更新下载增加可取消进度条并在取消/来电时清理确认框与缓存安装包；精简中英文 README 并加入 Release badge；细化 SIP `401`/VPN 诊断信息。

- Added optional Persistent Mode using a separate low-importance `specialUse` foreground service and ongoing privacy-safe notification (reconnect / turn off controls; no account, password, or number exposed).
- Widget pickup and disconnected dialing now wait for registration readiness on both single- and backup-server setups (5 s primary / 10 s backup), surface specific failure diagnostics, handle cancellation cleanly, and recover from stale offline states once connectivity returns.
- Fixed automatic recording storage limit at 100 MB with concise copy; added persistent in-call recording indicator, note dot, distinct earpiece/speaker/Bluetooth/wired audio icons and active state, and immutable recording share snapshots.
- Broad UI/UX and reliability polish: theme-aware bounded ripples, standardized spacing/radii, 48 dp circular Test connection button ripple, field-level SIP validation with sticky password-cleared warning, draft credential cleanup on backgrounding, `CallService` foreground-promotion safety and UUID intent data, cancellable update progress and verified APK cleanup, concise bilingual READMEs with release badge, and sanitized SIP `401`/VPN diagnostics.

### Source and notices / 对应源码与声明

[PlainSIP source](https://github.com/mfreceiver/PlainSIP/tree/v1.0.0) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [Build instructions and licenses](https://github.com/mfreceiver/PlainSIP/blob/v1.0.0/THIRD_PARTY.md) · [Notices and dependencies](https://github.com/mfreceiver/PlainSIP/tree/v1.0.0/licenses/5.5.52)

获取完整 SDK 源码及子模块 / Fetch SDK sources including submodules

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```

# v0.9.0

Android 15+ · ARM64 · `cn.vectory.plainsip`

**升级提示**　从 v0.8.0 或更早版本升级，请在本页下载 `PlainSIP-0.9.0.apk` 覆盖安装一次。旧版无法识别新文件名。以后可在「设置 → 关于」手动更新。

**Upgrade notice**  For v0.8.0 and earlier, install `PlainSIP-0.9.0.apk` manually once. Older downloaders expect a different filename. Future updates are available under Settings → About.

- 简化应用图标，手机界面锁定竖屏。通话控制改为两行六个纯图标按钮，设备列表包含免提。支持手动录音、通话中发送按键音和编辑多行笔记，笔记同步到通话记录。
- 主备地址支持主机或主机加端口，默认 UDP 5060。主地址连接失败或 5 秒无响应时尝试备选地址。测试连接移至左下角图标。
- 本机号和服务器昵称移至注册标签左侧，权限检查移至关于上方并用图标显示状态。
- 收藏联系人置顶，号码类别改为彩色标签。移除拨号盘收藏栏。
- 记录详情改用弹窗，点外部关闭并保存备注。播放和暂停共用一个图标。回拨、播放和分享改为一排图标，移除手动删除记录和录音的入口。
- 本地发布脚本和应用内下载统一使用 `PlainSIP-X.Y.Z.apk`。

- A simpler launcher icon, portrait orientation on phones and two rows of icon-only call controls. Choose speakerphone from the device list, record manually, send DTMF and edit multiline notes shared with call history.
- Support a backup address for the same SIP account. Both addresses default to UDP 5060. Try the backup after five seconds without a response. Test registration using the pulse icon.
- Account details sit beside registration status. Permission check shows status icons above About.
- Show favorites first in Contacts with colored category tags. Remove dial pad favorites.
- History dialogs save notes on dismissal and group call, playback and sharing icons. Tap outside to dismiss. Use the same button to play and pause. Manual history and recording deletion is removed.
- Release packaging and in-app downloads now use `PlainSIP-X.Y.Z.apk`.

### Source and notices / 对应源码与声明

[PlainSIP source](https://github.com/mfreceiver/PlainSIP/tree/v0.9.0) · [Linphone Minimal SDK 5.5.52](https://gitlab.linphone.org/BC/public/linphone-sdk/-/tree/5.5.52) · [Build instructions and licenses](https://github.com/mfreceiver/PlainSIP/blob/v0.9.0/THIRD_PARTY.md) · [Notices and dependencies](https://github.com/mfreceiver/PlainSIP/tree/v0.9.0/licenses/5.5.52)

获取完整 SDK 源码及子模块 / Fetch SDK sources including submodules

```sh
git clone --branch 5.5.52 --recurse-submodules https://gitlab.linphone.org/BC/public/linphone-sdk.git
```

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
