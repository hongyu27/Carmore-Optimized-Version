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
  <strong>V1.4（144）</strong>　·　建议车机使用安卓 7.0 及以上系统　·　免费使用
</p>

<p align="center">
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.4/CarMore-V1.4-Release.apk"><strong>下载车机安装包 APK</strong></a>　·
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.4">版本更新</a>　·
  <a href="INSTALL.md">图文教程</a>　·
  <a href="KNOWN_ISSUES.md">排查手册</a>
</p>

[老车机优化](#为老车机做了哪些优化) · [安装与连接](#安装与连接) · [CarLife 手机支持表](#carlife-手机支持表) · [日常使用](#日常使用) · [常见问题](#常见问题排查)

## V1.4 有哪些变化

**安卓手机新增 [CarLife Wi-Fi 直连](INSTALL.md#carlife-wi-fi-直连)。** 手机和车机都支持时，先配对蓝牙，再从车机选手机。投屏数据走 Wi-Fi，无需手动加入热点。有线和热点接法都保留。

| 场景 | 这一版能做什么 |
| --- | --- |
| 常用一部安卓手机 | 选机时勾选「成功后记住，首页优先连接」，出画面后记住手机。把默认连接方式设为直连，下次从首页点「安卓手机」时优先尝试这部手机。 |
| 直连慢或中途换手机 | 蓝牙服务明确拒绝时按条件提前重试。手机暂时没拿到地址时分次查询。发现连接组已经更换就停止本轮。可在「最近记录」查看卡在哪一步。 |
| 使用 CarLife 热点 | 可以选择「开启车机热点」或「使用当前网络」。在车机能明确认出上次成功手机的情况下，可减少重复确认。 |
| iPhone 插拔数据线 | 优先尝试 USB。可以设置拔线后尝试无线 CarPlay，或返回首页。还调整了直连音乐起播和中断后的缓冲，并补充诊断信息。 |

[查看完整优化说明](docs/V1.4/CarMore-144-Optimizations.md) · [停车测试清单](docs/V1.4/CarMore-144-Test.md)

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

**停车后，把 APK 装到安卓车机上。** 用 U 盘把安装包拷到车机，打开文件管理器，点安装包。已经安装同包名、同签名的 V1.3 正式版时，选择「更新」。独立测试应用 CarM-P1 的设置不会迁入正式版。[查看安装条件](INSTALL.md#把应用装到车机)

### iPhone 连接 CarPlay

- **[插线连接](INSTALL.md#有线-carplay)**　解锁 iPhone，用数据线接车机 USB 数据口。点「苹果手机」，按两边的提示允许连接。
- **[无线连接](INSTALL.md#无线-carplay)**　拔掉数据线，打开 iPhone 蓝牙和 Wi-Fi。车机进入「设置 → 无线 CarPlay」，启用无线连接，配对蓝牙并选好「首选 iPhone」。选择「车机热点」或「Wi-Fi 直连」，回首页点「苹果手机」。

### 安卓手机连接 CarLife

- **[Wi-Fi 直连](INSTALL.md#carlife-wi-fi-直连)**　先在系统蓝牙里配对。手机打开车联应用的 CarLife 无线连接页，车机点「安卓手机 → Wi-Fi 直连」，选手机后点「开始直连」。在手机上选择本车，按提示确认。
- **[插线连接](INSTALL.md#carlife-有线直连)**　打开手机上的 CarLife 或兼容的车联应用。车机点「安卓手机 → 有线」，接上 USB 数据线，按提示授权。
- **[热点连接](INSTALL.md#carlife-热点)**　车机点「安卓手机 → 热点」。打开车机热点，让手机加入，或让两端使用当前同一网络，再从手机上的 CarLife 或 CarWith 发起连接。

**车机开热点还是开 Wi-Fi？** CarLife 和 CarPlay 选「Wi-Fi 直连」时，车机都需要开启 Wi-Fi。选择车机热点时才需打开热点。换接法前先结束当前投屏，切换到直连可能让其他设备断开车机热点。

<a name="安卓手机车联应用对照表"></a>

## CarLife 手机支持表

**用 CarMore 请看「百度 CarLife / CarLife+」这一列。** 表中标记只表示车联应用的协议支持情况。V1.4 的无线直连重点适配小米 CarWith、OPPO Car+ 和 vivo Jovi InCar 中的 CarLife 入口。能否直连、能否从后台回连，还取决于机型、系统授权和车联组件版本。连不上可先试热点或 USB。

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
| [退出 CarLife 后再连](KNOWN_ISSUES.md#carlife-退出后怎样恢复) | 主动退出后回到连接页。有线点「有线重连」，热点按提示重连或确认，直连点「Wi-Fi 直连」重新选机。 |
| [导航时调低音乐](INSTALL.md#导航播报时压低音乐) | CarPlay 在「设置 → 导航播报时压低音乐」选六档之一。[CarLife](INSTALL.md#carlife-导航音量) 在「安卓手机 → Help → 语音与音频」调节，双音轨下有五档。 |

## 常见问题排查

**老车机拖地图卡，或者字太小**

CarPlay 先用「自动」画质和 30 帧。仍然卡就改「流畅」，最高 960 × 540。看不清路名时，单独把「显示比例」调到 110% 或 120%，不用提高画质。想试 60 帧，可先看「设置 → 诊断与日志 → 车机配置检查」。更改画质或帧率后，选「彻底断开」再连。[查看画质设置](INSTALL.md#画质与大小)

**安卓手机插上只充电**

解锁手机，在 USB 通知里试选「文件传输」。车机点「安卓手机 → Help → USB 设备 → 扫描」。仍看不到手机时，换能传数据的线或另一个 USB 数据口。[继续排查 USB](KNOWN_ISSUES.md#carlife-一直等-usb-连接)

**安卓手机已配对，直连仍没出画面**

先在手机上打开 CarLife 无线连接页，确认车机 Wi-Fi、定位和附近设备权限已按提示开启。车机出现「直连未完成」时，记下「上一步」，再看[分阶段排查](KNOWN_ISSUES.md#carlife-wi-fi-直连未完成)。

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

V1.4 的连接成功率和从点击到出画面的时间还需实车验证。请将首次授权和已配对回连分开记录。旧版实测仅供对照。

- **CarPlay**　对照 Wi-Fi 直连、车机热点和 USB 的音乐表现。重点看直连是否还断音、切歌是否延迟，以及 B9560 上 60 帧拖图是否流畅、画面上下是否还有黑边。
- **CarLife**　分别试首次直连、回连、取消和两部手机交替连接。对照有线、热点和直连，记录主动退出后是否仍然连错手机或意外恢复投屏。
- **长时间使用**　有线、无线分开连续投屏至少 60 分钟，检查切回前台、触控、断开后的声音和后台稳定性。

[版本说明](docs/V1.4/RELEASE.md) · [停车测试](docs/V1.4/CarMore-144-Test.md) · [反馈模板](KNOWN_ISSUES.md#反馈时可以直接复制) · [如何保存日志](INSTALL.md#遇到问题怎样反馈)

## 项目声明与许可

当前发布版为 [V1.4（144）](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.4)，沿用主线包名 `com.unifiedconnect.app` 和 R18 签名，以 V1.3（124）正式包为构建输入。

[构建与核验](docs/V1.4/BUILD.md) · [V1.4 源码、补丁和测试](source/carmore-v14/README.md) · [基础引擎工程](source/DiPlay-engine) · [源码 ZIP](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.4/CarMore-engine-source-V1.4.zip) · [SHA-256](delivery/V1.4/SHA256SUMS.txt) · [历次更新](CHANGELOG.md) · [历史下载](delivery/README.md)

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，引擎及衍生修改沿用 [GPL-3.0](LICENSES/GPL-3.0.txt)。独立编写的文档和工具适用[仓库许可](LICENSE)。原车机外壳和 CarLife SDK 归各自权利人所有，未提供完整原工程。

请仅在获授权的设备与场景使用。本项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属或背书关系。[完整声明与第三方许可](NOTICE.md)
