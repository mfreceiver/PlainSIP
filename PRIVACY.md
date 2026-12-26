# 隐私说明 / Privacy

## 简体中文

- PlainSIP 向你配置的 SIP 服务器注册、拨号和传输通话相关数据。连接测试也会临时注册。如配置了备选地址，主地址无法连接时会使用同一账号向备选地址注册。请仅填写可信地址。当前使用 UDP，请在可信网络使用，不保证信令或语音加密。
- 可选持久模式通过静默状态通知保持后台注册，通知显示注册状态和账号用户 ID；通知标记为私密（VISIBILITY_PRIVATE），Android 根据设备设置在锁屏上隐藏敏感内容；通知不显示密码、服务器原始地址或拨打的号码。
- 麦克风用于通话。Android 17 起，局域网权限用于连接本地交换机，系统可能将其显示为「附近的设备」。通知用于通话控制。授予系统悬浮窗权限后，通话退到后台会自动显示计时窗，可在系统设置中撤销权限。通讯录独立于系统通讯录，桌面组件会向桌面应用显示所选联系人姓名和图标。自选图片由系统文件选择器提供，应用保存最长边不超过 128 像素的本地缩略图，删除组件时移除。蓝牙连接权限用于选择通话耳机。
- 来电通知可显示来电者及接听、拒接操作；锁屏公开内容使用通用来电提示。通话历史记录来电方向及结果。
- 账号、设置、联系人、历史、备注和录音存于应用私有空间。非空密码由 Android Keystore 管理的密钥加密，其他数据没有额外的应用层加密。未集成广告或分析服务。
- 自动录音默认关闭。支持单次通话手动录音，通话中发送的拨号盘按键不写入通话记录，多行笔记与记录一同保存在本机。启用前请告知通话各方并取得必要许可。临时 WAV 转为 AAC/M4A，失败时保留原文件待重试。默认清理超过 72 小时的录音，总容量上限固定为 100 MB。收藏录音计入容量但免于自动清理。手动分享产生的外部副本不受应用控制。
- 仅手动检查更新时请求 GitHub Releases，下载时访问 GitHub 及其文件分发服务。对方可收到 IP 地址和请求信息。更新请求不附带 SIP 账号、联系人或录音。安装权限用于用户确认后的系统安装流程。关于页项目链接会在外部应用打开。
- 可在应用中删除联系人。录音仅按清理策略自动删除，保留记录与备注。清除应用数据或卸载会移除本地数据，不会删除交换机日志和已分享副本。

## English

- Registration, testing and calling contact your configured SIP server. If the primary address is unreachable, registration uses the same account on the optional backup. Use trusted addresses and networks. SIP uses UDP and there is no guarantee of encrypted signaling or audio.
- Optional persistent mode keeps registration active in the background via a silent notification displaying registration status and the account user ID. The notification is marked private (VISIBILITY_PRIVATE), and Android redacts its lock-screen content according to device settings. It omits the password, raw server host, and dialed numbers.
- Calls use the microphone. Android 17+ requires local network access to contact a local PBX. The system may label this permission Nearby devices. Notifications provide call controls. Granting overlay access automatically shows a timer when a call moves to the background. You can revoke access in system settings. Contacts are separate from the system address book. Widgets expose the chosen display name and icon to the home screen app. For a custom image, the system picker provides the selected file. PlainSIP stores a local thumbnail up to 128 pixels per side and removes it when the widget is deleted. Bluetooth connection permission is used for call headsets.
- Incoming call notifications may show the caller and answer or decline actions; their public lock-screen content is a generic call alert. Call history stores incoming direction and outcomes.
- Settings, contacts, history, notes and recordings stay in private app storage. A key managed by Android Keystore encrypts nonempty passwords. Other data has no additional app-level encryption. No ads or analytics SDKs.
- Automatic recording is off by default. Manual recording is available. In-call keypad input is not saved in history. Multiline notes are stored with call entries on this device. Inform everyone and obtain any necessary consent. Temporary WAV files are converted to AAC/M4A and retained for retry if conversion fails. Default retention is 72 hours with a fixed 100 MB cap. Favorites count toward the cap but are exempt from automatic deletion. Shared copies are outside the app’s control.
- Manual update checks contact GitHub Releases. Downloads use GitHub and its delivery infrastructure, which may receive your IP address and request information. Update requests do not include SIP credentials, contacts or recordings. Installation permission is for the user-confirmed system installer. The About link opens an external app.
- Contacts can be deleted in the app. Recordings are removed through automatic cleanup. Call history and notes are retained. Clearing storage or uninstalling removes local data, excluding copies already shared and logs on your PBX.
