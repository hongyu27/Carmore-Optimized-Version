# CarMore 车机互联

在安卓车机上使用 iPhone 的 CarPlay 和安卓手机的 CarLife。iPhone 可以插 USB 数据线，也可以通过车机热点或 Wi-Fi 直连无线投屏。

**v1.1-R43（114）正式版 · 2026-12-13**

[**下载车机安装包 APK**](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R43/CarMore-v1.1-R43-Release.apk)　｜　[发布页](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R43)　｜　[图文教程](INSTALL.md)　｜　[已解决与待验证问题](KNOWN_ISSUES.md)　｜　[更新记录](CHANGELOG.md)

> **无线 CarPlay 音乐和音量已在反馈车辆上恢复正常。** 之前点播放就暂停，切到原车蓝牙音乐后音量又偏小。升级到 114 后，蓝牙只负责启动无线连接，音乐直接通过 CarPlay 传到车机。

车主只需下载 APK，建议使用 Android 7.0 及以上车机。停车后安装，同签名旧版可以尝试直接更新。遇到签名冲突，请保留旧应用和配对，先不要卸载。

## 升级后，怎样让音乐走 CarPlay

覆盖安装会保留旧设置。以前用原车蓝牙听歌的车主，请先检查这两项。

1. 在「设置 → 无线 CarPlay → 音乐播放」里，把「声音输出」选为 **CarPlay 增强**。
2. 关闭 **用原车蓝牙播放**。保留车机和 iPhone 的蓝牙配对。「隔离车机蓝牙媒体」已停用，显示灰色是正常的。
3. 拔掉 USB 线。如果正在投屏，按返回选「彻底断开」，再点「苹果手机」重新连接。画面出现后手动点播放。

![无线设置示意，右侧音乐播放已选 CarPlay 增强，用原车蓝牙播放处于关闭状态](docs/R43/audio-car.png)

想确认声音走哪条路，可在「设置 → 诊断与日志」打开「会话日志」，重连并播放一首歌。按返回选「后台保持」，再进「诊断与日志 → 车机配置检查」。这里能分别看到 CarPlay 有没有收到音乐、原车蓝牙有没有播放信号，还能对比系统音量。**蓝牙连着也可以用 CarPlay 听歌。**

[查看检查步骤与示例](INSTALL.md#车机配置检查) · [下载三页离线指南 PDF](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R43/CarMore-114-CarPlay.pdf) · [其他车机仍然无声时怎么办](KNOWN_ISSUES.md#升级后如何确认音乐走-carplay)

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

[在线查看 114 引擎源码](source/DiPlay-engine) · [合包工具](source/src/scripts) · [下载源码 ZIP](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R43/CarMore-engine-source-R43.zip) · [版本补丁](src/README.md) · [构建说明](项目交接单.md) · [校验与旧版下载](delivery/README.md)

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，沿用 GPL-3.0。原车机外壳和 CarLife SDK 归各自权利人所有，源码包不含它们的完整工程。仅供获授权的设备与场景使用。项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属关系。[声明与许可](NOTICE.md)
