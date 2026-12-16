<p align="center">
  <img src="docs/V1.2-R9/icon.png" width="88" height="88" alt="CarMore 应用图标">
</p>

<h1 align="center">CarMore 车机互联</h1>

<p align="center">
  <strong>为老款安卓车机优化的手机投屏应用</strong><br>
  iPhone 用 CarPlay，安卓手机用 CarLife。在车机大屏上看导航、听音乐，随时切换手机。
</p>

<p align="center">
  <strong>V1.2 R9（123）</strong>　·　建议车机使用安卓 7.0 及以上系统　·　免费使用
</p>

<p align="center">
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-V1.2-R9-Release.apk"><strong>下载车机安装包 APK</strong></a>　·　
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R9">版本更新</a>　·　
  <a href="INSTALL.md">图文教程</a>　·　
  <a href="KNOWN_ISSUES.md">排查手册</a>
</p>

[老车机优化](#为老车机做了哪些优化) · [安装与连接](#安装与连接) · [手机车联对照表](#安卓手机车联应用对照表) · [日常使用](#日常使用) · [常见问题](#常见问题排查) · [测试进度](#测试进度与待测问题)

## 为老车机做了哪些优化

- **精简 DiPlay 菜单。** 保留 DiPlay 的 CarPlay 连接引擎，去掉独立启动入口和原版菜单。车机只装 CarMore，选手机、调画质、改声音都在一个应用里完成。
- **画质和显示比例分开调。** CarPlay 可按车机能力自动选择画质。老车机拖地图卡顿时可改用「流畅」，最高 960 × 540。小屏上看不清路名，可以单独调大显示比例。
- **提前准备连接，减少等待。** 启动时可直接进入常用手机页面。识别到有线 iPhone 时优先走 USB。启用无线 CarPlay 后，停留在空闲首页时，应用会按上次选择尝试打开热点或 Wi-Fi。
- **减少断线后反复跳页。** CarLife 意外断线时会尝试恢复，主动退出后则等你手动重连。新连接开始后，上一轮的超时处理会被拦下，减少刚连上又断开的情况。
- **拖动地图更跟手。** CarLife 在触控消息积压时合并多余的移动操作，保留按下、双指变化和松手动作。

| 首页直接选手机 | 安卓手机留线重连 |
| :---: | :---: |
| ![CarMore 首页的苹果手机和安卓手机入口](docs/V1.2-R9/home.png) | ![安卓有线页左下角的有线重连按钮](docs/V1.2-R9/wired.png) |

## 安装与连接

**停车后，把 APK 装到安卓车机上。** 下载后拷到 U 盘，用车机的文件管理器打开。123 沿用原签名，可尝试直接更新同签名旧版。若提示签名冲突，请保留原应用、配对和车辆记录。[查看老车机安装条件](KNOWN_ISSUES.md#老车机能不能装)

### iPhone 连接 CarPlay

- **[插线连接](INSTALL.md#有线-carplay)**　解锁 iPhone，用能传数据的线接车机 USB 数据口。点「苹果手机」，按两边提示允许连接。
- **[无线连接](INSTALL.md#无线-carplay)**　拔掉数据线，打开 iPhone 蓝牙和 Wi-Fi。在车机「设置 → 无线 CarPlay」启用无线连接，配对蓝牙并选好「首选 iPhone」。选择「车机热点」或「Wi-Fi 直连」，回首页点「苹果手机」。

### 安卓手机连接 CarLife

- **[插线连接](INSTALL.md#carlife-有线直连)**　手机打开 CarLife 或兼容的车联应用，车机点「安卓手机 → 有线」。接上 USB 数据线，按手机和车机提示授权。
- **[热点连接](INSTALL.md#carlife-热点)**　车机点「安卓手机 → 热点」。让手机和车机连到同一个网络，例如让手机加入车机热点，再从手机端发起 CarLife 连接。

## 安卓手机车联应用对照表

**用 CarMore 请先看「百度 CarLife / CarLife+」这一列。** 比如小米、REDMI 用户，可以先在手机上找到 CarWith。表中列的是手机端的车联能力，CarMore 的安卓入口使用 CarLife，其他协议仅供对照。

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
| 打开就进入常用手机 | 「设置 → 启动时进入」选择苹果或安卓，下次完全退出再打开时生效。 |
| 暂时离开 CarPlay | 按返回，选「后台保持」，连接最多保留约 10 分钟。连接还在且设置没变时，再点「苹果手机」就能回到原画面。 |
| [换另一部手机](INSTALL.md#两部手机怎么切换) | 苹果在后台保持时，点「安卓手机」会先询问，确认才切换。从安卓换回苹果，点「切换手机」回首页，再点「苹果手机」。 |
| [退出 CarLife，线还插着](KNOWN_ISSUES.md#carlife-退出后怎样恢复) | 按车机返回键并确认退出，手机也应结束投屏。进设置不会主动重连。想继续用，点有线页左下角「有线重连」。 |
| 导航时调低音乐 | [CarPlay](INSTALL.md#导航播报时压低音乐) 在「设置 → 导航播报时压低音乐」选六档之一。[CarLife](INSTALL.md#carlife-导航音量) 在「安卓手机 → Help → 语音与音频」调节，双音轨下有五档。 |

## 常见问题排查

**安卓手机只充电，或重新插线后一直等连接**

1. 解锁手机，在 USB 通知里试选「文件传输」，再看两边有没有授权提示。
2. 车机点「安卓手机 → Help → USB 设备 → 扫描」。没看到手机时，换能传数据的线或另一个 USB 数据口。
3. 回首页打开「设置 → 诊断与日志 → CarLife 连接检查」，插线前后各点一次「重新检查」，对比设备和授权状态。[继续排查 USB](KNOWN_ISSUES.md#carlife-一直等-usb-连接)

**iPhone 蓝牙已连上，仍没进入无线 CarPlay**

先确认已选好「首选 iPhone」。想让蓝牙重连时自动进入，打开「首页蓝牙自动连接」，让 CarMore 首页停在最前面。蓝牙已经连着时，直接点「苹果手机」即可。[查看自动连接条件](INSTALL.md#蓝牙连上后自动进入)

**老车机拖地图卡，或者字太小**

CarPlay 先试「设置 → 画质调节 → 流畅」。想放大文字，到「设置 → 显示比例」试 110% 或 120%。改完选「彻底断开」再连一次。[查看画质设置](INSTALL.md#画质与大小)

<details>
<summary><strong>无线 CarPlay 有画面，音乐没声音怎么办？</strong></summary>

打开「设置 → 无线 CarPlay → 音乐播放」，将「声音输出」选为「CarPlay 增强」，关闭「用原车蓝牙播放」。保留蓝牙连接，选「彻底断开」结束投屏再连一次，出画面后手动点播放。习惯用原车蓝牙听歌的车主，可按原来的声音来源选择。

![无线音乐设置，已选 CarPlay 增强](docs/R43/audio-car.png)

[无线音乐设置](INSTALL.md#无线音乐设置) · [检查声音走哪条通道](INSTALL.md#怎样确认音乐走哪条通道) · [无线音乐指南 PDF](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.1-R43/CarMore-114-CarPlay.pdf)

</details>

仍有问题时，先到「设置 → 诊断与日志 → 车机配置检查」查看系统、解码、声音和 USB 信息。反馈时请写明车机型号、手机系统、连接方式、操作步骤和屏幕提示。原始日志保留在本机，公开截图请遮住个人信息。[如何保存日志](INSTALL.md#遇到问题怎样反馈) · [反馈模板](KNOWN_ISSUES.md#反馈时可以直接复制)

## 测试进度与待测问题

**123 本轮用安卓手机模拟车机接收端。** CarLife 有线短测 5 项通过，记录约 20 分钟，退出后再连 **5 次都成功**。不同车机的 USB 供电和授权方式可能影响结果。

- **CarLife 无线**　热点连接、地图触控、断网恢复和长时间投屏还需实测。
- **有线与重连**　部分快速拔插后仍需手动选「文件传输」。还需在不同车机上验证 iPhone 留线重连、蓝牙重连和休眠唤醒。
- **长时间使用与声音**　继续观察连续投屏 30 分钟以上的表现、拔线后音轨是否释放，以及导航第一句偶发的短暂卡顿。
- **小屏显示**　800 × 480 模拟器上出现过热点说明和状态文字重叠，实际车机待确认。

[测试明细](docs/V1.2-R9/TESTING.md) · [优化清单](docs/V1.2-R9/CarMore-116-CarLife-Tracker.md) · [历次更新](CHANGELOG.md) · [历史下载与校验值](delivery/README.md)

## 项目声明与许可

当前开发基线为 [V1.2 R9（123）](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R9)，合包使用原签名的 116 安装包。开发资料包括 [Android 工程](source/DiPlay-engine)、[CarLife 修改工具与测试](source/carlife-phase2)、[构建步骤](docs/V1.2-R9/BUILD.md)和 [123 引擎源码包](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-engine-source-V1.2-R9.zip)。

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，引擎及衍生修改沿用 [GPL-3.0](LICENSES/GPL-3.0.txt)。独立编写的文档和工具适用[仓库许可](LICENSE)。原车机外壳和 CarLife SDK 归各自权利人所有，未提供完整原工程。

请仅在获授权的设备与场景使用。本项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属或背书关系。[完整声明与第三方许可](NOTICE.md)
