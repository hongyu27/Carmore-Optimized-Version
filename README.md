# CarMore 车机互联

**在安卓车机上用 iPhone 导航、听歌，也能让安卓手机继续用 CarLife。** 打开 CarMore，首页只有两个手机入口。iPhone 可以插线，也能通过车机热点或 Wi-Fi 直连投屏。车机识别到插线的 iPhone 时优先走 USB。

**v1.1-R35（106） · 2026-12-12 · 停车测试版**

[**下载车机安装包 APK**](https://github.com/hongyu27/Carmore-Optimized-Version/raw/refs/tags/v1.1-R35/delivery/R35/CarMore-v1.1-R35-Release.apk)　｜　[发布页](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R35)　｜　[图文教程](INSTALL.md)　｜　[已知问题](KNOWN_ISSUES.md)　｜　[优化记录](CHANGELOG.md)

> **升级前请看**　建议使用 Android 7.0 及以上车机。B9560 上的 104、105 已能通过两种无线方式出画面。105 仍出现音乐一播就停、USB 彻底断开后需要拔插。106 针对这两个问题做了调整，效果待实车确认。停车时安装和设置，保留原来可用的安装包。

## 选一条适合你的连接方式

| 你想怎么用 | 从哪里开始 |
| --- | --- |
| iPhone 插线，第一次先试通 | 解锁手机，用能传数据的线接车机 USB 数据口，点「苹果手机」。[连接步骤](INSTALL.md#有线-carplay) |
| iPhone 不插线，车机有热点 | 在车机蓝牙配对后，进入「设置 → 无线 CarPlay」选「车机热点」。[无线设置](INSTALL.md#无线-carplay) |
| iPhone 不插线，想用 Wi-Fi 直连 | 在同一页选「Wi-Fi 直连」，按提示开 Wi-Fi 和定位权限。无需填写热点密码。 |
| 安卓手机 | 在手机上打开 CarLife，在车机点「安卓手机」，按两边提示操作。[CarLife 说明](INSTALL.md#安卓手机与-carlife) |

## 106 值得试的三个地方

- **插线重进**　选「彻底断开」后保留数据线，再点「苹果手机」。程序会尝试重新识别刚才那部手机，遇到同样的投屏超时会提示下一步。
- **无线声音**　先用默认的「CarPlay 增强」。可以切回「CarPlay 标准」，也可以让原车蓝牙负责播放。切换前请看[三种输出方式](INSTALL.md#无线声音输出)。
- **地图和字体**　路名模糊可以换画质，图标太小可以调显示比例。两个选项分开保存，低配置车机可以优先选流畅。

| 主设置 | 画质调节 |
| --- | --- |
| ![设置中有独立的无线 CarPlay、显示比例和画质调节](docs/R34界面/settings-1024.png) | ![五档画质，从自动到超清](docs/R34界面/quality-1024.png) |

上图为 105 模拟车机大字体截图，106 沿用这两页布局。无线声音输出在「无线 CarPlay」里面。

## 下载和继续开发

车主只需安装一个已签名的 APK。开发者可下载 [106 引擎源码和合包脚本](https://github.com/hongyu27/Carmore-Optimized-Version/raw/refs/tags/v1.1-R35/delivery/R35/CarMore-engine-source-R35.zip)，或从仓库的 [delivery/R35](delivery/R35) 直接取文件。[文件与校验说明](delivery/README.md) · [项目交接单](项目交接单.md) · [停车测试与构建](docs/R35停车测试.md)

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，沿用 GPL-3.0。原车机外壳和 CarLife SDK 归各自权利人所有，源码包不含它们的完整工程。仅供获授权的设备与场景使用。项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属关系。[声明与许可](NOTICE.md)
