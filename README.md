# CarMore 车机互联

在安卓车机上使用 iPhone 的 CarPlay 和安卓手机的 CarLife。iPhone 可以插 USB 数据线，也可以通过车机热点或 Wi-Fi 直连无线投屏。

**当前开发基线为 [V1.2 R2（116）](项目交接单.md)**。车主于 2026 年 12 月 14 日复测确认本版 CarLife USB 直连正常。

下方公开下载对应 V1.2 R1（115），包含 CarPlay 声音优化。

[**下载车机安装包 APK**](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R1/CarMore-V1.2-R1-Release.apk)　｜　[发布页](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R1)　｜　[图文教程](INSTALL.md)　｜　[问题排查](KNOWN_ISSUES.md)　｜　[更新记录](CHANGELOG.md)

**请使用安卓 7.0 及以上车机。** 模拟器实测安卓 4.3.1 无法安装，4.4.2 和 6.0 能装但会闪退，7.0 能进入首页。新版声音效果还需实车验证。

车主只需下载 APK。请停车后安装，沿用原签名，可尝试直接覆盖旧版。遇到签名冲突，请先保留原应用和配对。安卓系统通常不允许用旧版直接覆盖新版。[查看 114 版](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R43)

## 导航播报时压低音乐

到「设置 → 导航播报时压低音乐」选择降低比例。**默认降低 60%，音乐还剩 40%。** 可以从 0% 到 100% 选六档，播报时音乐逐渐变小，播完平滑恢复。选择「彻底断开」再重连生效。适用于有线和无线 CarPlay，原车蓝牙音乐不受此设置控制。

![导航播报时降低音乐的六个选项，默认降低 60%](docs/V1.2-R1/navigation.png)

通话和可识别的语音消息优先出声。车机暂时静音独立的导航播报，结束后恢复后续提示。车机暂停了正在播放的歌曲，且手机确认同一首歌仍暂停时，会尝试续播。原本手动暂停的歌保持暂停。微信等应用把语音和音乐混在一起时，车机可能无法单独暂停音乐。[了解适用情况和测试结果](docs/V1.2-R1/RELEASE.md)

## 升级后，怎样让音乐走 CarPlay

本版沿用 114 在反馈车辆上验证过的无线音乐通道和蓝牙重连方式。升级后请先检查原来的设置。

1. 在「设置 → 无线 CarPlay → 音乐播放」里，把「声音输出」选为 **CarPlay 增强**。
2. 关闭 **用原车蓝牙播放**。保留车机和 iPhone 的蓝牙配对。「隔离车机蓝牙媒体」已停用，显示灰色是正常的。
3. 拔掉 USB 线。如果正在投屏，按返回选「彻底断开」，再点「苹果手机」重新连接。画面出现后手动点播放。

![无线设置示意，右侧音乐播放已选 CarPlay 增强，用原车蓝牙播放处于关闭状态](docs/R43/audio-car.png)

想确认声音走哪条路，可在「设置 → 诊断与日志」打开「会话日志」，重连并播放一首歌。按返回选「后台保持」，再进「诊断与日志 → 车机配置检查」。这里能分别看到 CarPlay 有没有收到音乐、原车蓝牙有没有播放信号，还能对比系统音量。**蓝牙连着也可以用 CarPlay 听歌。**

[查看检查步骤与示例](INSTALL.md#车机配置检查) · [查看 114 版无线音乐指南 PDF](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R43/CarMore-114-CarPlay.pdf) · [其他车机仍然无声时怎么办](KNOWN_ISSUES.md#升级后如何确认音乐走-carplay)

## 第一次连接

| 手机和接法 | 在车机上怎么做 |
| --- | --- |
| [iPhone · USB](INSTALL.md#有线-carplay) | 解锁 iPhone，用数据线接车机 USB 数据口，点「苹果手机」。识别到插线的 iPhone 时优先使用 USB。 |
| [iPhone · 车机热点](INSTALL.md#车机热点) | 先配对蓝牙，在「无线 CarPlay」选「车机热点」，按提示确认车机的热点信息。 |
| [iPhone · Wi-Fi 直连](INSTALL.md#wi-fi-直连) | 先配对蓝牙，选「Wi-Fi 直连」，按提示打开 Wi-Fi 并授权。 |
| [安卓手机 · CarLife](INSTALL.md#安卓手机与-carlife) | 在手机上打开 CarLife，在车机点「安卓手机」，按两边的提示操作。 |

- **车机重启后**，打开 CarMore，应用会按上次选择尝试准备热点或 Wi-Fi。部分车机需要手动授权或切换。
- **启动和返回**，可以设置打开应用后进入首页、苹果手机或安卓手机。临时离开 CarPlay 时，选「后台保持」可回到首页，最长保留连接约 10 分钟。
- **屏幕显示**，画质与显示比例能分开调。画面卡顿时可以降低画质，字太小时可调整显示比例。

USB 彻底断开后不拔线重连、Wi-Fi 直连反复连接、Siri 和通话后音乐恢复仍需更多实车验证。请停车后操作，公开反馈请只写必要的现象，保留原始日志和配置报告在本地。

## 源码与许可

[查看 V1.2 R2 引擎源码](source/DiPlay-engine) · [合包工具](source/src/scripts) · [下载 V1.2 R1 源码 ZIP](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R1/CarMore-engine-source-V1.2-R1.zip) · [版本补丁](src/README.md) · [构建说明](项目交接单.md) · [校验与旧版下载](delivery/README.md)

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，沿用 GPL-3.0。原车机外壳和 CarLife SDK 归各自权利人所有，源码包不含它们的完整工程。仅供获授权的设备与场景使用。项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属关系。[声明与许可](NOTICE.md)
