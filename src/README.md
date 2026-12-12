# 106 源码入口

开发当前版本请直接取 [R35 引擎源码](../delivery/R35/CarMore-engine-source-R35.zip)，并读[主交接单](../项目交接单.md)。解压后的 `DiPlay-engine/` 是 Android 工程，**解压后的** `src/scripts/` 才是当前合包脚本。仓库根目录的旧脚本供 v1.0 历史复现。

`patches/CarMore-R35-from-R32.patch` 是相对 103 的累积补丁，便于审阅或从 103 还原。已经拿到 106 源码时不再应用任何补丁。旧版 R33、R34 补丁分别独立相对 103，不能叠加。

## v1.0 历史源码与构建脚本

本目录包含把原版 CarMore 0.2.10 改造成 v1.0（苹果入口 → DiPlay 引擎）所需的补丁与脚本。
由于 CarMore 原始工程不是公开源码（仓库不包含其完整反编译源码），复现流程以"用户自备的 CarMore 基底 APK + 本目录补丁"为前提。

## 目录

| 路径 | 内容 |
|---|---|
| `patches/UnifiedMainActivity.diff` | CarMore 主 dex 中 `UnifiedMainActivity.smali` 的全部改动（苹果入口启动 DiPlay、自动安装引擎、禁用旧 CarPlay 组件、版本号字符串）。基线为 CarMore-R17 源码树（其 `zm1` 签名钉已改为 `f2a67a4e…`）。 |
| `scripts/patch_manifest_version.py` | 直接在二进制 AndroidManifest（AXML）中改 `versionName`/`versionCode`，不需要重建资源表。 |
| `scripts/axml_remove_launcher.py` | 对官方 DiPlay APK 做字节级修改：移除 `DiPlayActivity` 的 MAIN/LAUNCHER 启动项（其余条目逐字节不变）。 |
| `scripts/pack_apk.py` | 用"基底 APK + 新 classes.dex + 可选替换的 Manifest + 可选 asset"重新打包。 |
| `scripts/lib/axml.py` | 纯 Python 的 Android 二进制 XML / resources.arsc 解析工具（本项目自写，MIT）。 |
| `scripts/verify_release.py` | 产物自检：包名/版本/条目差异/引擎 asset 哈希/dex 版本字符串等。 |

## 复现概要

1. 准备：JDK 25、Apktool 3.0.3、Android Build-Tools（zipalign/apksigner/aapt/dexdump）、一份 CarMore-R17 的 apktool smali 源码树；
2. 应用 `patches/UnifiedMainActivity.diff`，用 apktool `b --no-apk` 重建 `classes.dex`；
3. 用 `scripts/patch_manifest_version.py` 生成 v1.0 的二进制 Manifest（`versionName=v1.0`、`versionCode=100`）；
4. 用 `scripts/axml_remove_launcher.py` 处理官方 DiPlay 0.2.22 APK，得到无桌面图标的引擎 APK，并用 apksigner 重新签名；
5. 用 `scripts/pack_apk.py` 以原始 CarMore APK 为基底替换 `classes.dex`/`AndroidManifest.xml` 并加入 `assets/CarMore-CarPlayEngine.apk`，zipalign + apksigner 签名（证书 SHA-256 必须等于 dex 内签名钉 `f2a67a4e…`）；
6. `scripts/verify_release.py` 自检后出包。

详见 `docs/构建复现.md`。
