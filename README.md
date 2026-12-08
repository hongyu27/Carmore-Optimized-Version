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

