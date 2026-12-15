# V1.2 R9（123）源码入口

[Android 工程](../source/DiPlay-engine) · [CarLife 修改工具](../source/carlife-phase2) · [构建和校验](../docs/V1.2-R9/BUILD.md) · [123 对应源码](../delivery/V1.2-R9/CarMore-engine-source-V1.2-R9.zip)

当前入口为 `source/carlife-phase2/build.py`。使用原签名 116 为底包，读取 123 的入口 DEX，应用各阶段改动后核对完整程序。无需叠加旧补丁。

## 历史版本 116

[从两份源码包复现 116](../docs/V1.2-R2/BUILD.md)

## 小文件查看改动

116 已包含下列修改。如需从旧源码对照，请从起点那一行开始，顺序应用到 116。已有 [115 源码](../delivery/V1.2-R1/CarMore-engine-source-V1.2-R1.zip)只需最后一个补丁，已有 [114 源码](../delivery/R43/CarMore-engine-source-R43.zip)需要最后两个补丁。在源码解压根目录依次运行 `git apply --check` 和 `git apply`，每次指定对应补丁的绝对路径。补丁只更新引擎、测试和构建脚本，校验表请使用新版源码包中的文件。

| 起点 | 目标 | 补丁 |
| --- | --- | --- |
| 106 | 107 | [USB 保持插线重进](patches/CarMore-R36-from-R35.patch) |
| 107 | 108 | [启动时进入与后台保持](patches/CarMore-R37-from-R36.patch) |
| 108 | 109 | [无线投屏和音乐状态](patches/CarMore-R38-from-R37.patch) |
| 109 | 110 | [启动准备网络与蓝牙播放测试](patches/CarMore-R39-from-R38.patch) |
| 110 | 111 | [首选手机与原车蓝牙音乐选项](patches/CarMore-R40-from-R39.patch) |
| 111 | 112 | [蓝牙媒体隔离实验与检查](patches/CarMore-R41-from-R40.patch) |
| 112 | 113 | [暂停隔离、声音选择框与无线音乐](patches/CarMore-R42-from-R41.patch) |
| 113 | 114 | [语音格式协商与车机配置检查](patches/CarMore-R43-from-R42.patch) |
| 114 | 115 | [V1.2 R1 语音打断、导航压低音乐与版本更新](patches/CarMore-V1.2-R1-from-R43.patch) |
| 115 | 116 | [V1.2 R2 启动记忆、安卓与苹果入口协调和回归测试](patches/CarMore-V1.2-R2-from-R1.patch) |

[R35 累积补丁](patches/CarMore-R35-from-R32.patch) 单独用于从 103 恢复到 106。R33、R34 和 R35 累积补丁各自以 103 为起点，不能叠加。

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
