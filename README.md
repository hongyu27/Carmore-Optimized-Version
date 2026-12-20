<p align="center">
  <img src="docs/V1.3/cover.svg" width="100%" alt="CarMore V1.3 · 安卓车机互联，支持 CarPlay 与 CarLife">
</p>

<h1 align="center">CarMore 车机互联</h1>

<p align="center">
  <strong>V1.3（124）</strong>　·　建议 Android 7.0 及以上　·　支持同签名覆盖升级
</p>

<p align="center">
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-V1.3-Release.apk"><strong>下载车机安装包 APK</strong></a>　 ·　
  <a href="https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.3">发布说明</a>　 ·　
  <a href="INSTALL.md">图文教程</a>　 ·　
  <a href="KNOWN_ISSUES.md">排查问题</a>
</p>

把手机上的导航和音乐带到安卓车机。停车后下载上方 APK，装在车机上。打开 CarMore，选「苹果手机」或「安卓手机」。已经装过旧版的车主可直接点「更新」，保留配对和设置。

## 选好接法，再出发

| 手机 | 插数据线 | 无线 |
| --- | --- | --- |
| iPhone · CarPlay | [USB 优先](INSTALL.md#有线-carplay)，连接后在手机确认 | 先配对蓝牙，再选[车机热点或 Wi-Fi 直连](INSTALL.md#无线-carplay) |
| 安卓 · CarLife | [USB 直连](INSTALL.md#carlife-有线直连)，允许车机访问设备 | [车机开热点](INSTALL.md#carlife-热点)，手机加入后从 CarLife 或 CarWith 发起 |

**车机开热点还是开 Wi-Fi？** CarLife 热点和 CarPlay 热点都用车机热点。CarPlay 直连用车机 Wi-Fi。只有一个无线网卡的车机通常需要二选一。换手机请先点「切换手机」，避免中途切掉正在用的网络。

## V1.3 重点改了什么

| 你会遇到的情况 | 这一版的处理 | 建议先试 |
| --- | --- | --- |
| 直连听歌时断时续 | 单独调整 Wi-Fi 直连音乐预存，发生断音风险后补足余量。记录来包间隔和迟到情况 | 先播本地歌曲，再一边听歌一边拖图。热点和 USB 可作对照 |
| 想让地图拖动更顺 | CarPlay 可选 30 或 60 帧，结合硬解和内存选尺寸。车机配置检查可看近期收到和提交的帧率 | 默认 30 帧。先试自动画质和 60 帧，彻底断开再连 |
| 启动后上下留黑边 | 首次连接时短暂等待系统栏收起，按可用窗口等比显示。保留固定栏，触控跟随画面 | 对照 USB 超清 60 帧和 30 帧，看四边和底栏 |
| 主动退出 CarLife 后又被拉起 | 有线、无线共同记住退出。手机找车只提示，点确认才连接 | 有线点「有线重连」，无线点「无线重连」或「确认连接」 |
| 从车机桌面回来还要多点一次 | 重新打开时检查仍在后台保持的苹果投屏，能接回原会话就直接返回 | 主动选后台保持后仍可留在首页操作 |

**实车验证进度**　上版 B9560 实测发现直连音乐卡顿，USB 60 帧一轮上下各留 24 像素。V1.3 的改动已做电脑检查，实际听感、连续帧率、黑边和退出后的长时间表现仍要上车确认。手机发来的帧数、车机解码能力和屏幕刷新率都会影响结果。

[查看全部优化项目](docs/V1.3/CarMore-124-Optimizations.md)　·　[15 项停车测试](docs/V1.3/CarMore-124-Test.md)　·　[下载手机填写版](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-124-Reply.txt)

## 常用操作

- **切歌或导航声音不对**　检查[无线音乐设置](INSTALL.md#无线音乐设置)。要听 CarPlay 自己的声音，关闭「用原车蓝牙播放」。导航压低音乐支持六档。
- **车机配置偏低**　选「设置 → 画质调节 → 自动」。若仍发热或拖图不顺，试流畅档和 30 帧。字太小可单独调显示比例。
- **手机连热点后无法上网**　车机没有外网时，请在手机选择继续使用移动数据，或在手机端断开该热点。车机无法替手机选上网线路。
- **暂停手机找车提醒**　点「暂不连接」。点「恢复手机请求」只恢复提示。手机已取消 CarWith 时，需从手机重新发起。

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

## 源码和版本

[构建与核验](docs/V1.3/BUILD.md) · [Android 工程](source/DiPlay-engine) · [CarLife 合包工具](source/carlife-phase2) · [源码 ZIP](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-engine-source-V1.3.zip) · [SHA-256](delivery/V1.3/SHA256SUMS.txt) · [历次更新](CHANGELOG.md) · [历史下载](delivery/README.md)

当前发布版为 V1.3（124），沿用 R18 证书及原包名。由 V1.2 R9（123）的双投屏测试版继续开发，合包只使用原签 116。历史版本和本轮实车验收分开记录。

CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)，引擎及衍生修改沿用 [GPL-3.0](LICENSES/GPL-3.0.txt)。独立编写的文档和工具适用[仓库许可](LICENSE)。原车机外壳和 CarLife SDK 归各自权利人所有，未提供完整原工程。

请仅在获授权的设备与场景使用。本项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属或背书关系。[完整声明与第三方许可](NOTICE.md)
