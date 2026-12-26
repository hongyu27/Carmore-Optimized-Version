# 声明与第三方许可

V1.4（144）沿用 V1.3（124）的[修改版 DiPlay 引擎工程](source/DiPlay-engine)，本版的[连接代码、引擎补丁、构建脚本及测试](source/carmore-v14/README.md)和[构建说明](docs/V1.4/BUILD.md)随应用提供。开发者也可下载 [V1.4 引擎源码与工具](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.4/CarMore-engine-source-V1.4.zip)。DiPlay 引擎及其衍生修改沿用 GPL-3.0，适用范围包括补丁中的引擎修改。CarMore 外壳与 CarLife 的权利归属见下文。独立编写的项目文档与工具适用仓库 LICENSE。

R32 的修改版 DiPlay 引擎源码随 [R32 交付包](https://github.com/hongyu27/Carmore-Optimized-Version/tree/v1.2-R2/delivery) 分发，沿用 GPL-3.0。下文的 apk 目录和 0.2.22 修改记录对应历史 v1.0。

124 还提供[原包修改工具及测试](source/carlife-phase2)。原车机外壳和 CarLife SDK 的完整原工程未提供。请仅在获授权的设备与场景中使用。

## 1. 历史 v1.0 内容

- `src/`、`docs/`、`README.md`、`INSTALL.md` 等由本项目作者编写，采用 MIT 许可（见 LICENSE）。
- `apk/` 下的二进制由原始 CarMore 0.2.10 APK 与 DiPlay 0.2.22 引擎修改/重打包得到。

## 2. CarMore（com.unifiedconnect.app）

CarMore 原始应用及其包含的 CarLife SDK 版权归其原作者/发行方所有。本仓库不包含 CarMore 的完整反编译源码，
仅包含在原始 APK 基础上修改得到的二进制，供已获得授权使用的设备与场景使用。
CarMore 中的 CarPlay 相关组件已停用，但仍保留在包内（删除会破坏混淆引用）。

## 3. DiPlay（CarPlay 引擎）

- 上游项目：https://github.com/shihabal3amri/DiPlay
- 版本：0.2.22（官方 Release APK）
- 许可：**GNU General Public License v3.0**（全文见 LICENSES/GPL-3.0.txt）
- 本仓库对 DiPlay 的修改：
  1. 移除 `DiPlayActivity` 的 `android.intent.action.MAIN` / `android.intent.category.LAUNCHER` 启动项（桌面不显示图标，仅由 CarMore 启动）；
  2. 使用本项目证书重新签名（仅签名变化）。
  修改脚本见 `src/scripts/axml_remove_launcher.py`。
- GPL 源码提供：`third_party/DiPlay-0.2.22-source.zip` 为上游 0.2.22 源码归档，配合上述修改脚本即可得到对应的修改后源码。
- MFi/配对的二进制材料由上游仓库/发行包提供，其使用受 Apple MFi 相关条款约束，项目作者不为其合规性负责。

## 4. 其他

- 本项目与 Apple、百度（Baidu）、比亚迪（BYD）、DiPlay 官方均无隶属或背书关系。
- 使用本仓库产物造成的任何后果由使用者自行承担；请遵守所在地区法律及车辆/设备厂商的条款。
