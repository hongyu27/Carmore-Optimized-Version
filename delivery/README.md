# 下载 CarMore V1.2 R9（123）

[最新发布页](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R9) · [图文教程](../INSTALL.md) · [问题与解决办法](../KNOWN_ISSUES.md) · [开发交接](../项目交接单.md)

| 文件 | 用途 |
| --- | --- |
| [CarMore-V1.2-R9-Release.apk](V1.2-R9/CarMore-V1.2-R9-Release.apk) | 车主只需下载这一项。请使用安卓 7.0 及以上车机，停车后安装和测试。 |
| [CarMore-engine-source-V1.2-R9.zip](V1.2-R9/CarMore-engine-source-V1.2-R9.zip) | 完整的 V1.2 R9 引擎工程、合包脚本及测试，不含原车机外壳与 CarLife 的完整源码。 |
| [SHA256SUMS.txt](V1.2-R9/SHA256SUMS.txt) | 在本目录下进入 V1.2-R9 子目录运行 `sha256sum -c SHA256SUMS.txt`，或在 Windows 用 `Get-FileHash` 比对对应文件。 |

GitHub 发布页附带的 APK 和引擎源码包与本目录中 V1.2-R9 版本的文件一致。GitHub 自动生成的 Source code 附件是仓库快照。只取引擎时选上面的 engine-source 包，需要合包时保留 103 的安装包和参考源码。查看每一版的改动可直接读[代码补丁](../src/README.md)。

[从源码复现 123 并与正式包对照](../docs/V1.2-R9/BUILD.md) · [本版更新说明](../docs/V1.2-R9/RELEASE.md)

## 116 历史版本与构建底包

[发布说明](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R2) · [安装包](V1.2-R2/CarMore-V1.2-R2-Release.apk) · [引擎源码](V1.2-R2/CarMore-engine-source-V1.2-R2.zip) · [校验表](V1.2-R2/SHA256SUMS.txt)

## 115 历史版本

[发布说明](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R1) · [安装包](V1.2-R1/CarMore-V1.2-R1-Release.apk) · [引擎源码](V1.2-R1/CarMore-engine-source-V1.2-R1.zip) · [校验表](V1.2-R1/SHA256SUMS.txt)

## 114 历史版本

[发布说明](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R43) · [安装包](R43/CarMore-v1.1-R43-Release.apk) · [完整源码](R43/CarMore-engine-source-R43.zip) · [三页离线指南](R43/CarMore-114-CarPlay.pdf) · [本目录校验表](R43/SHA256SUMS.txt)

114 发布页的引擎源码包经过精简，请使用下载来源对应的校验表。

## 109 历史版本

[发布说明](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R38) · [安装包](R38/CarMore-v1.1-R38-Release.apk) · [源码](R38/CarMore-engine-source-R38.zip) · [校验表](R38/SHA256SUMS.txt)

## 106 历史版本

[发布说明](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R35) · [安装包](R35/CarMore-v1.1-R35-Release.apk) · [源码](R35/CarMore-engine-source-R35.zip) · [校验表](R35/SHA256SUMS.txt)

## R32 原始基线与历史文件

[打开 GitHub 发布页](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R32)，点击正文中的文件链接。只安装车机应用时下载第一项即可。

| 文件 | 给谁用 | 用法 |
| --- | --- | --- |
| [CarMore-v1.1-R32-Release.apk](CarMore-v1.1-R32-Release.apk) | 车主 | 已用原证书签名，复制到车机直接安装。[查看步骤](../INSTALL.md) |
| [CarMore-R32-download.zip](CarMore-R32-download.zip) | 需要整套保存或交接的人 | [仓库备份](CarMore-R32-download.zip)。解压得到 APK、已签名交付包、停车复测清单和验证报告。内外两份 APK 相同。 |
| [CarMore-engine-source-R32.zip](CarMore-engine-source-R32.zip) | 继续开发的人 | 解压得到 DiPlay-engine 工程、合包脚本和改动记录。引擎已经是 R32，不要重复打补丁。 |
| [SHA256SUMS.txt](SHA256SUMS.txt) | 需要确认下载完整的人 | Windows 在下载目录打开 PowerShell，运行 `Get-FileHash .\CarMore-v1.1-R32-Release.apk`，对比对应行，大小写无关。 |
| Source code (zip / tar.gz) | 需要整个仓库快照的人 | GitHub 自动生成。单独获取引擎工程请选上面的 engine-source 文件。 |

整套压缩包内的「已签名交付包」还含引擎源码、构建说明、交接单和校验文件。压缩包保留打包时的文档，新的云窗口请优先看[主分支交接单](../项目交接单.md)。仅复现历史 103 整包时需另备 101 底包，签名密钥和口令不随包提供。
