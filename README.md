# CarMore 优化版

CarMore 是安卓车机上的双入口投屏应用。iPhone 使用 CarPlay，安卓手机从 CarLife 入口连接。本项目在原 CarMore 车机外壳中集成 DiPlay 引擎，重点优化连接、重连和低配置车机上的运行体验。

## 版本与下载

| 版本 | 状态 | 下载 |
| --- | --- | --- |
| v1.1（101） | R30 P5–P7 车机测试候选版，适用于 Android 7.0 及以上的 CarPlay 测试 | 仓库维护者登录 GitHub 后，在 [Releases](https://github.com/hongyu27/Carmore-Optimized-Version/releases) 查看 `v1.1-rc.1` 草稿。 |
| v1.0（100） | 已发布版本，侧重有线 CarPlay | [v1.0 Release](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.0) · [v1.0 安装说明](INSTALL.md) |

v1.1 包名为 `com.unifiedconnect.app`。本版增加了无线 CarPlay 开关、手动热点配置和连接日志导出，支持车机热点与 Wi-Fi Direct 两种无线模式。接入 iPhone USB 时优先使用有线连接。断开有线后，应用会根据当前设置恢复无线连接或等待。自动开启车机热点与蓝牙媒体隔离默认关闭，支持情况取决于车机固件。

## 安装 v1.1 候选版

1. 只试装时下载 `CarMore-v1.1-P57-RC-USB-Test.zip`。需要源码、原始基线 APK 和构建脚本时下载 `CarMore-v1.1-P57-RC.zip`。
2. 把 ZIP 解压到 Windows 电脑，在解压出的 `CarMore-v1.1-P57-RC` 目录打开 PowerShell。使用原 CarMore R18 JKS 签名，密码在电脑本地输入。将命令中的 SDK 版本和 JKS 路径改成实际值。

   ```powershell
   .\Sign-CarMore-R18.ps1 -ApkSigner "$env:LOCALAPPDATA\Android\Sdk\build-tools\36.0.0\apksigner.bat" -Keystore "C:\你的目录\carmore-release.jks"
   ```

3. 脚本核对证书后生成 `CarMore-v1.1-P57-RC-Release.apk`。把这个 APK 复制到 U 盘，在车机文件管理器中打开安装。覆盖旧版时使用相同证书，安装后确认设置仍可读取。

原 R18 证书 SHA-256 为 `f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535`。外壳启动时会核对证书，新装与覆盖安装均需要原证书。两个 ZIP 中的 APK 均为待签名文件。

## 首次连接

| 方式 | 步骤 |
| --- | --- |
| iPhone 有线 CarPlay | 用支持数据传输的线连接车机 USB 数据口。选择「苹果手机」，按提示允许 USB、CarPlay 和有线 VPN。 |
| iPhone 无线 CarPlay · 车机热点 | 开启车机热点及 iPhone 的蓝牙和 Wi-Fi，先在车机系统中配对。打开「设置 → 无线 CarPlay」开关，选择「车机热点」，拔掉 USB，再从首页进入「苹果手机」。 |
| iPhone 无线 CarPlay · Wi-Fi Direct | 在支持 Wi-Fi Direct 的车机上切换无线模式，按系统提示授权附近设备或定位。连接失败时可切回车机热点。 |
| 安卓手机 · CarLife | 从首页进入「安卓手机」，按车机提示进行有线或无线连接。先确认你的车机和手机支持所选连接方式。 |

车机读不到热点配置时，在无线设置手动填写**已开启的车机热点**名称、安全类型和密码。需要保留会话时用「后台保持」，想结束连接和等待中的重试时用「彻底断开」。

## 日志与实车测试

发生断连、卡顿或蓝牙抢音时，打开「设置 → 诊断与日志」里的会话日志，复现后导出。反馈时带上车机和手机型号、系统版本、连接方式、发生时间和导出的日志。

v1.1 Release 引擎已构建，80 项定向测试通过。Android 7.0 模拟器确认原证书签名的 R30 基线可以启动。v1.1 原证书签名后的启动与覆盖安装、无线投屏、音频路由和 4 小时长稳仍待实车验证。全量 Gradle CI 受测试依赖下载限制。Android 4.4.4 的 CarPlay 兼容性尚未验证。

试装 ZIP 内含 22 项《车机功能测试清单》。停车后先测启动、覆盖、有线、无线开关、车机热点和 CarLife，再测断线重连、音频与长时间使用。

## 源码与许可

完整包包含 Gradle Wrapper、Release 引擎源码、合包脚本和构建说明。CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)。CarMore 外壳、CarLife SDK 及第三方资料归各自权利人所有。许可证和致谢见交付包 `许可/` 目录及仓库 [NOTICE.md](NOTICE.md)。

<details>
<summary>查看 v1.0 版本的介绍与历史记录</summary>

# CarMore 优化版 · v1.0（CarPlay 引擎替换为 DiPlay 0.2.22）

CarMore（`com.unifiedconnect.app`）是运行在安卓车机上的"双入口投屏"应用：**苹果手机走 CarPlay，安卓手机走 CarLife**。
原版的 CarPlay 是自研用户态网络栈实现（`liblwip_ncm_relay.so`），在部分车机上会出现"进入 CarPlay 画面后马上卡死、随后提示重连"。

**本版把 CarPlay 实现替换为公开项目 [DiPlay 0.2.22](https://github.com/shihabal3amri/DiPlay) 的 CarPlay 引擎**（同一台车机真机实测正常），
CarLife 与 CarMore 的首页界面保持不变，并把版本号改为 **v1.0**。

## 功能

| 入口 | 行为 |
|---|---|
| 🍎 苹果手机 | 启动 DiPlay 0.2.22 引擎 → 有线 CarPlay（USB NCM，内置 MFi 身份） |
| 🤖 安卓手机 | 启动 CarLife（Baidu 车机投屏），与 CarMore 原版一致 |

- **界面**：沿用 CarMore 原首页（两张卡片、中文、CarMore 配色与图标）
- **单文件安装**：CarPlay 引擎已内置在 APK 的 `assets` 中，首次点击"苹果手机"自动释放并引导安装，用户只需安装一个 APK
- **不互相抢 USB**：CarMore 旧的 CarPlay 组件在启动时自动禁用，插拔 USB 不会再拉起旧 CarPlay
- 已实测：Xiaomi 25113PN0EC（Android 17 / API 37）+ iPhone 15 Pro（iOS 26.5.2）有线 CarPlay 显示与点击正常，CarLife 入口保留

## 版本信息

| 项 | 值 |
|---|---|
| 应用包名 | `com.unifiedconnect.app` |
| 版本名 / 版本号 | **v1.0 / 100** |
| 签名 | `CN=CarMore R18`，证书 SHA-256 `f2a67a4e…a535` |
| 基线 | CarMore 0.2.10 + DiPlay 0.2.22 CarPlay 引擎 |
| 最低 Android | CarPlay：Android 7.0（API 24）；CarMore 外壳：API 19 |
| 测试机型 | Xiaomi 25113PN0EC（Android 17） |

## 下载

- **GitHub Releases（推荐）**：https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.0
- 或直接使用本仓库 `apk/` 目录下的文件：

| 文件 | 说明 |
|---|---|
| `CarMore-v1.0-DiPlay-bundled.apk` | **推荐**：单文件版，引擎内置，装一个即可 |
| `CarMore-v1.0-shell.apk` | 两文件版外壳（先装引擎再装它），便于单独替换引擎 |
| `CarMore-CarPlayEngine-minimal.apk` | 配套 CarPlay 引擎（DiPlay 0.2.22，桌面无图标，与外壳同签名同包名） |

校验值见 `apk/SHA256SUMS.txt`。

## 安装

详见 [INSTALL.md](INSTALL.md)。

## 实现与构建

- 技术方案：[docs/技术方案.md](docs/技术方案.md)
- 构建复现：[docs/构建复现.md](docs/构建复现.md)
- 补丁与脚本：[src/](src/)

## 许可与声明

- 本仓库中的构建脚本与文档由本项目作者以 MIT 许可发布。
- CarMore 原始应用及其中的 CarLife SDK 版权归各自权利人所有；本仓库仅分发在原始 APK 基础上修改的二进制，用于已获授权的设备与场景。
- CarPlay 引擎来自 **DiPlay**（GPL-3.0）。本仓库随附上游源码归档（`third_party/DiPlay-0.2.22-source.zip`）及本次修改说明，以符合 GPL 要求；详见 [NOTICE.md](NOTICE.md)。
- 本项目与 Apple、百度、比亚迪（BYD）、DiPlay 官方均无隶属关系；MFi 身份等材料的使用由使用者自行承担合规责任。

## 项目历史

- R14/R15 阶段的工作记录见 [docs/历史记录-R14-R15.md](docs/历史记录-R14-R15.md)。

</details>
