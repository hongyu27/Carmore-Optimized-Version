<p align="center">
  <img src="docs/V1.2-R9/icon.png" width="88" height="88" alt="CarMore 应用图标">
</p>

<h1 align="center">CarMore 车机互联</h1>

<p align="center">
  在安卓车机上使用 iPhone 的 CarPlay 和安卓手机的 CarLife<br>
  <strong>V1.2 R9 · 123</strong>　｜　建议安卓 7.0 及以上　｜　免费使用
</p>

<p align="center">
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-V1.2-R9-Release.apk"><strong>下载 123 车机安装包 APK</strong></a>　·　
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R9">查看更新</a>　·　
  <a href="INSTALL.md">图文教程</a>　·　
  <a href="KNOWN_ISSUES.md">问题排查</a>
</p>

> **停车后安装。** 只需下载 APK，在车机上打开。沿用原签名，可尝试直接覆盖旧版。请先保留原应用、配对和车辆记录。已装 V1.2 R9（123）的用户无需重装。

| 选择手机 | 安卓手机留线重连 |
| :---: | :---: |
| ![CarMore 首页，苹果手机和安卓手机各有一个连接入口](docs/V1.2-R9/home.png) | ![安卓有线页，左下角有线重连，中间热点，右侧 Help](docs/V1.2-R9/wired.png) |

## 第一次连接

| 手机 | 使用数据线 | 使用无线 |
| --- | --- | --- |
| **iPhone** | 解锁手机，接车机 USB 数据口，点[苹果手机](INSTALL.md#有线-carplay)。识别到有线 iPhone 时优先走 USB。 | 先配对蓝牙，在「无线 CarPlay」选择[车机热点](INSTALL.md#车机热点)或 [Wi-Fi 直连](INSTALL.md#wi-fi-直连)。 |
| **安卓手机** | 打开手机端 CarLife 或兼容的互联功能，接 USB 数据口，点[安卓手机](INSTALL.md#安卓手机与-carlife)，按提示授权。 | 打开[热点页](INSTALL.md#carlife-热点)，让手机和车机接入同一网络，从手机端发起连接。123 本轮无线 CarLife 待测。 |

## 升级到 123，日常怎么用

**临时退出，线可以留着。** 在 CarLife 投屏时按返回并确认退出，手机也应结束投屏。进设置不会主动再连。想继续时点左下角「有线重连」。如果重新插线后手机只显示充电，先确认数据线和接口能传数据，再尝试切到「文件传输」。

**两部手机换着用。** 苹果在后台保持时，点安卓会先询问。取消就保留苹果连接，确认后再切换。下次打开想直接进入常用手机，可以在「设置 → 启动时进入」里选好。[查看切换步骤](INSTALL.md#两部手机怎么切换)

**地图和导航。** 连续拖动地图时合并来不及发出的多余移动，保留按下、双指变化和松手。CarLife 双音轨下可选五档导航压低音乐幅度，CarPlay 保留六档。[查看声音设置](INSTALL.md#导航播报时压低音乐)

<details>
<summary><strong>无线 CarPlay 有画面，音乐没声音怎么办？</strong></summary>

在无线设置里将「音乐播放」选为「CarPlay 增强」，关闭「用原车蓝牙播放」，保留蓝牙连接。彻底断开投屏再连一次，画面出来后点播放。若平时就是用原车蓝牙听歌，请按原来的声音来源选择。

![无线音乐设置示意，已选 CarPlay 增强](docs/R43/audio-car.png)

[完整音频设置](INSTALL.md#无线音乐设置) · [车机配置检查](INSTALL.md#车机配置检查) · [无线音乐指南 PDF](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R43/CarMore-114-CarPlay.pdf)
</details>

## 123 测试进度

| 已测范围 | 还需验证 |
| --- | --- |
| 手机作接收端，USB 有线短测 5 项通过。记录约 20 分钟，退出再连 **5/5**。 | 无线 CarLife、连续投屏 30 分钟以上、拔线后的音轨状态、不同车机的快速拔插和休眠唤醒。 |

部分设备重新插线时仍需切换文件传输。导航首句偶发卡顿继续观察。遇到问题，可先到「设置 → 诊断与日志 → CarLife 连接检查」看 USB、授权和画面条件。公开反馈请说明接法、步骤和现象，原始日志留在本机。

[本轮测试明细](docs/V1.2-R9/TESTING.md) · [47 项优化进度](docs/V1.2-R9/CarMore-116-CarLife-Tracker.md) · [历次更新](CHANGELOG.md) · [校验值与历史下载](delivery/README.md)

## 源码与许可

当前开发基线为 [`v1.2-R9`](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R9)，合包仍使用原签名 116。开发者可查看 [Android 工程](source/DiPlay-engine)、[CarLife 修改工具与测试](source/carlife-phase2)、[构建步骤](docs/V1.2-R9/BUILD.md)或直接[下载对应源码](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-engine-source-V1.2-R9.zip)。

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，衍生修改沿用 GPL-3.0。独立编写的文档和工具适用仓库 LICENSE。原车机外壳与 CarLife SDK 归各自权利人所有，未提供其完整原工程。仅供获授权的设备与场景使用。项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属关系。[声明与许可](NOTICE.md)
