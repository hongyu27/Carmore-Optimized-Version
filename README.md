# CarMore 车机互联

让安卓车机接上 iPhone 用 CarPlay，也能让安卓手机继续用 CarLife。iPhone 可以插 USB 数据线，或用车机热点和 Wi-Fi 直连无线投屏。车机识别到插线的 iPhone 时优先走 USB。

**v1.1-R38（109） · 2026-12-13 · 停车测试版**

[**下载 109 车机安装包 APK**](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R38/CarMore-v1.1-R38-Release.apk)　｜　[发布页](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R38)　｜　[图文教程](INSTALL.md)　｜　[已知问题](KNOWN_ISSUES.md)　｜　[历次更新](CHANGELOG.md)

> 建议使用 Android 7.0 及以上车机。停车后安装，与原版签名一致的旧版可尝试直接更新。遇到签名冲突请先停下，保留原有安装和配对。**109 仍需实车验证**，尤其是无线音乐、Wi-Fi 直连和 USB 不拔线重连。

## 第一次连接

| 手机和连接方式 | 在车机上怎么做 |
| --- | --- |
| iPhone · USB | 解锁 iPhone，用能传数据的线接车机 USB 数据口，点「苹果手机」。[有线连接步骤](INSTALL.md#有线-carplay) |
| iPhone · 车机热点 | 先配对蓝牙，在「设置 → 无线 CarPlay」选「车机热点」，按提示确认热点信息。 |
| iPhone · Wi-Fi 直连 | 配对蓝牙后选「Wi-Fi 直连」，按提示打开 Wi-Fi 并授予所需权限。[两种无线方式](INSTALL.md#无线-carplay) |
| 安卓手机 · CarLife | 在手机上打开 CarLife，在车机点「安卓手机」，按两边的提示操作。[连接说明](INSTALL.md#安卓手机与-carlife) |

## 从 106 升到 109，有哪些变化

- **返回首页**　想暂时离开投屏，按返回选「后台保持」。最长保留约 10 分钟，点「苹果手机」可以回来。换了手机、连接方式或声音选项后，再进入时会用新设置连接。想结束连接就选「彻底断开」。
- **无线音乐**　默认用「CarPlay 增强」。若播放键很快跳回暂停，先看 iPhone 控制中心勾选的声音输出。原车蓝牙有声时，音乐可能由蓝牙传输。109 分开记录两条通道，方便排查。[声音选项](INSTALL.md#无线声音输出)
- **Wi-Fi 直连**　车机 Wi-Fi 正在开启时会稍等。重新建网前会核对上次连接，旧连接结束时也会检查当前投屏是否还在使用。
- **不拔线重连**　「彻底断开」后保持 USB 线插着，再点「苹果手机」。应用会等手机重新响应，部分车机仍可能需要拔插一次。

「设置 → 启动时进入」可以选择首页、苹果手机或安卓手机，下次启动时生效。画质和显示比例可分开调节。

![启动时进入有三个选项，当前选择 CarMore 首页](docs/R38-startup.png)

上图为启动选项模拟截图。图中「等待 USB 连接」对应无线 CarPlay 关闭的情况。

## 测试与反馈

108 版已有车主确认「后台保持」能留在首页，也反馈过音乐一播就停和直连失败。109 针对这些情形调整了连接和声音处理。请按[停车复测清单](docs/R38停车测试.md)记录操作顺序、屏幕提示和手机音源。公开反馈前请隐去个人信息，勿上传整份原始日志。

## 源码和许可

车主只需要 APK。开发者可下载 [109 引擎源码及合包脚本](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R38/CarMore-engine-source-R38.zip)，也可从 [delivery/R38](delivery/R38) 取文件。[校验与旧版下载](delivery/README.md) · [项目交接与构建](项目交接单.md) · [逐版代码改动](src/README.md)

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，沿用 GPL-3.0。原车机外壳和 CarLife SDK 归各自权利人所有，源码包不含它们的完整工程。仅供获授权的设备与场景使用。项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属关系。[声明与许可](NOTICE.md)
