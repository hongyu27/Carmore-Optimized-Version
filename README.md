<p align="center">
  <img src="docs/V1.2-R9/icon.png" width="88" height="88" alt="CarMore 应用图标">
</p>

<h1 align="center">CarMore 车机互联</h1>

<p align="center">
  <strong>专为中低配和老款安卓车机优化</strong><br>
  精简多余功能，简化连接步骤，优先保证投屏稳定、操作跟手。<br>
  iPhone 用 CarPlay，安卓手机用 CarLife。
</p>

<p align="center">
  <strong>V1.3（124）· U011 开发分支</strong>　·　建议车机使用安卓 7.0 及以上系统　·　免费使用
</p>

<p align="center">
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-V1.3-Release.apk"><strong>下载正式版 APK（不含 U011）</strong></a>　·
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.3">版本更新</a>　·
  <a href="INSTALL.md">图文教程</a>　·
  <a href="KNOWN_ISSUES.md">排查手册</a>
</p>

**CarLife 后续开发从这里开始**　`carlife/u011` 包含双投屏触控和画面恢复优化。沿用 124，已完成 R18 测试包签名，实车待测。上方正式版下载和 v1.3 标签保持不变。

[项目交接单](项目交接单.md) · [按分支构建](docs/V1.3/BUILD.md) · [CarLife 源码入口](source/carlife-phase2/) · [U011 改动与校验值](docs/V1.3/CarMore-U011.md) · [六项复测](docs/V1.3/CarMore-U011-Test.md)

[老车机优化](#为老车机做了哪些优化) · [安装与连接](#安装与连接) · [CarLife 手机支持表](#carlife-手机支持表) · [日常使用](#日常使用) · [常见问题](#常见问题排查)

## 为老车机做了哪些优化

- **精简多余功能。** 去掉 DiPlay 单独的启动入口和原版菜单，保留 CarPlay 连接引擎。重复的车机检测也合到了一处。车机只装一个 CarMore 就能连两种手机。
- **简化连接步骤。** 设好启动页，打开 CarMore 就能直接进入常用手机的连接页。iPhone 插线优先走 USB，无线记住上次选的接法。安卓手机退出投屏后，线不用拔，点「有线重连」即可。
- **减轻老车机负担。** 不主动分屏，不加耗性能的背景特效。CarPlay 默认 30 帧，画质可按车机能力自动选。CarLife 拖地图时会合并积压的移动指令，保留按下、双指变化和松手动作。
- **减少断音和意外断连。** CarPlay 用 Wi-Fi 直连听歌，遇到音乐数据跟不上播放速度时，会多缓冲一小段。CarLife 投屏时暂停苹果端的自动切网，重连后拦住上一轮的超时任务，减少刚连上又断开的情况。

| 首页选手机 | 线不拔，点「有线重连」 |
| :---: | :---: |
| ![CarMore 首页的苹果手机和安卓手机入口](docs/V1.2-R9/home.png) | ![安卓有线页左下角的有线重连按钮](docs/V1.2-R9/wired.png) |

<sub>上图为 V1.2 R9 操作示意，方便对照按钮位置。</sub>

## 安装与连接

**停车后，把 APK 装到安卓车机上。** 用 U 盘把安装包拷到车机，打开文件管理器，点安装包。已装同签名旧版可直接选「更新」，保留配对和设置。[查看安装条件](KNOWN_ISSUES.md#老车机能不能装)

### iPhone 连接 CarPlay

- **[插线连接](INSTALL.md#有线-carplay)**　解锁 iPhone，用数据线接车机 USB 数据口。点「苹果手机」，按两边的提示允许连接。
- **[无线连接](INSTALL.md#无线-carplay)**　拔掉数据线，打开 iPhone 蓝牙和 Wi-Fi。车机进入「设置 → 无线 CarPlay」，启用无线连接，配对蓝牙并选好「首选 iPhone」。选择「车机热点」或「Wi-Fi 直连」，回首页点「苹果手机」。

### 安卓手机连接 CarLife

- **[插线连接](INSTALL.md#carlife-有线直连)**　打开手机上的 CarLife 或兼容的车联应用。车机点「安卓手机 → 有线」，接上 USB 数据线，按提示授权。
- **[热点连接](INSTALL.md#carlife-热点)**　车机点「安卓手机 → 热点」。打开车机热点，让手机加入，再从手机上的 CarLife 或 CarWith 发起连接。

**车机开热点还是开 Wi-Fi？** 用 CarLife 热点或 CarPlay「车机热点」时，车机开热点。选 CarPlay「Wi-Fi 直连」时，车机开 Wi-Fi。换连接方式前先结束当前投屏，避免中途断网。

<a name="安卓手机车联应用对照表"></a>

## CarLife 手机支持表

**用 CarMore 请看「百度 CarLife / CarLife+」这一列。** 先找到手机品牌，再到手机上打开对应的车联应用。其他协议仅供对照。

| 手机厂商 | 车联应用 | ICCOA Carlink | **百度 CarLife / CarLife+** | 亿连 CarbitLink | ICCE / HiCar |
| --- | --- | :---: | :---: | :---: | :---: |
| 华为 | HUAWEI HiCar | — | — | — | ✅ |
| 小米、REDMI | CarWith | ✅ | ✅ | ✅ | — |
| OPPO、一加、真我 | Car+ 车联 | ✅ | ✅ | ✅ | — |
| vivo、iQOO | Jovi InCar 智能车载 | ✅ | ✅ | ✅ | — |
| 荣耀 | 荣耀车联 | — | ✅ | — | ⚠️ |
| 魅族 | 车载互联、Flyme Link | ✅ | — | — | — |
| 中兴努比亚 | 星云车机互联 | ✅ | ✅ | — | — |
| 红魔 | 星云车机互联 | ✅ | — | — | — |
| 联想 moto、拯救者 | Moto Auto | ✅ | — | — | — |

✅ 支持　·　— 未列为支持　·　⚠️ 需核对具体机型。实际可用功能以手机型号、系统版本和车联应用为准。

## 日常使用

| 想做什么 | 在车机上怎么操作 |
| --- | --- |
| [打开就进常用手机页](INSTALL.md#启动和返回首页) | 在「设置 → 启动时进入」选苹果或安卓。下次完全退出再打开时生效。车机通电是否自动打开应用由系统决定。 |
| 暂时离开 CarPlay | 按返回选「后台保持」，先回 CarMore 首页，连接最多保留约 10 分钟。再从车机桌面打开 CarMore 时，会尝试回到仍连接的原画面。 |
| [换另一部手机](INSTALL.md#两部手机怎么切换) | 苹果在后台保持时，点「安卓手机」并确认切换。从安卓换回苹果，在 CarLife 点「切换手机」，再点「苹果手机」。 |
| [退出 CarLife 后再连](KNOWN_ISSUES.md#carlife-退出后怎样恢复) | 主动退出后停在连接页，插线或手机反复找车都不会自动投屏。想继续用，点「有线重连」或「无线重连」。手机发来请求时，点「确认连接」才会连接。 |
| [导航时调低音乐](INSTALL.md#导航播报时压低音乐) | CarPlay 在「设置 → 导航播报时压低音乐」选六档之一。[CarLife](INSTALL.md#carlife-导航音量) 在「安卓手机 → Help → 语音与音频」调节，双音轨下有五档。 |

## 常见问题排查

**老车机拖地图卡，或者字太小**

CarPlay 先用「自动」画质和 30 帧。仍然卡就改「流畅」，最高 960 × 540。看不清路名时，单独把「显示比例」调到 110% 或 120%，不用提高画质。想试 60 帧，可先看「设置 → 诊断与日志 → 车机配置检查」。更改画质或帧率后，选「彻底断开」再连。[查看画质设置](INSTALL.md#画质与大小)

**安卓手机插上只充电**

解锁手机，在 USB 通知里试选「文件传输」。车机点「安卓手机 → Help → USB 设备 → 扫描」。仍看不到手机时，换能传数据的线或另一个 USB 数据口。[继续排查 USB](KNOWN_ISSUES.md#carlife-一直等-usb-连接)

**iPhone 蓝牙连上了，没进入 CarPlay**

确认已经选好「首选 iPhone」。想在蓝牙重连时自动进入，打开「首页蓝牙自动连接」，让 CarMore 首页停在最前面。蓝牙已经连着时，直接点「苹果手机」即可。[查看自动连接条件](INSTALL.md#蓝牙连上后自动进入)

**CarLife 无线退出后，手机还连着热点**

手机仍在等连接时，退出后约两分钟内可点「无线重连」。手机已取消 CarWith 时，请从手机重新发起。「恢复手机请求」只恢复提示。车机热点没有外网时，可在手机上选择使用移动数据，或断开该热点。[无线重连说明](INSTALL.md#carlife-热点)

<details>
<summary><strong>无线 CarPlay 有画面，音乐没声音</strong></summary>

打开「设置 → 无线 CarPlay → 音乐播放」，将「声音输出」选为「CarPlay 增强」，关闭「用原车蓝牙播放」。保留蓝牙连接，选「彻底断开」结束投屏再连一次，出画面后手动点播放。习惯用原车蓝牙听歌的车主，可按原来的声音来源选择。

![无线音乐设置，已选 CarPlay 增强](docs/R43/audio-car.png)

[无线音乐设置](INSTALL.md#无线音乐设置) · [检查声音走哪条通道](INSTALL.md#怎样确认音乐走哪条通道)

</details>

## 测试进度与待测项目

V1.3 已完成电脑端构建、签名和界面检查。以下项目还需实车确认，上一版的实测记录仅供对照。

- **CarPlay**　对照 Wi-Fi 直连、车机热点和 USB 的音乐表现。重点看直连是否还断音、切歌是否延迟，以及 B9560 上 60 帧拖图是否流畅、画面上下是否还有黑边。
- **CarLife**　从车机和手机分别主动退出，再试留线、换 USB 口、手机重复找车和重开应用，确认没有手动点击就不恢复投屏。
- **长时间使用**　有线、无线分开连续投屏至少 60 分钟，检查切回前台、触控、断开后的声音和后台稳定性。

[分支优化清单](docs/V1.2-R9/CarMore-116-CarLife-Tracker.md) · [15 项停车测试](docs/V1.3/CarMore-124-Test.md) · [手机填写版](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-124-Reply.txt) · [如何保存日志](INSTALL.md#遇到问题怎样反馈)

## 项目声明与许可

当前发布版为 [V1.3（124）](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.3)，沿用原包名和 R18 签名。合包使用原签名的 V1.2 R2（116）。

[构建与核验](docs/V1.3/BUILD.md) · [Android 工程](source/DiPlay-engine) · [CarLife 合包工具](source/carlife-phase2) · [原正式版源码 ZIP](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-engine-source-V1.3.zip) · [SHA-256](delivery/V1.3/SHA256SUMS.txt) · [历次更新](CHANGELOG.md) · [历史下载](delivery/README.md)

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，引擎及衍生修改沿用 [GPL-3.0](LICENSES/GPL-3.0.txt)。独立编写的文档和工具适用[仓库许可](LICENSE)。原车机外壳和 CarLife SDK 归各自权利人所有，未提供完整原工程。

请仅在获授权的设备与场景使用。本项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属或背书关系。[完整声明与第三方许可](NOTICE.md)
