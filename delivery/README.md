# 106 交付文件

[发布说明](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R35) · [使用教程](../INSTALL.md) · [开发交接](../项目交接单.md)

| 文件 | 用途 |
| --- | --- |
| [CarMore-v1.1-R35-Release.apk](R35/CarMore-v1.1-R35-Release.apk) | 车主下载这一项即可。已用原证书签名。 |
| [CarMore-engine-source-R35.zip](R35/CarMore-engine-source-R35.zip) | Android 引擎工程、合包脚本、测试和改动记录。已经包含 104–106 的修改。 |
| [SHA256SUMS.txt](R35/SHA256SUMS.txt) | 核对上述两份文件。进入 R35 目录运行 `sha256sum -c SHA256SUMS.txt`，或在 Windows 用 `Get-FileHash` 对比。 |

GitHub 自动生成的 Source code 压缩包是整个仓库的快照。要编译引擎，优先取单独的 engine-source 文件。源码包内的交接文字是打包时的记录，后续开发从仓库根目录的交接单开始。

---

## R32 原始基线与历史文件

[打开 GitHub 发布页](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R32)，点击正文中的文件链接。只安装车机应用时下载第一项即可。

| 文件 | 给谁用 | 用法 |
| --- | --- | --- |
| [CarMore-v1.1-R32-Release.apk](CarMore-v1.1-R32-Release.apk) | 车主 | 已用原证书签名，复制到车机直接安装。[查看步骤](../INSTALL.md) |
| [CarMore-R32-download.zip](CarMore-R32-download.zip) | 需要整套保存或交接的人 | [仓库备份](CarMore-R32-download.zip)。解压得到 APK、已签名交付包、停车复测清单和验证报告。内外两份 APK 相同。 |
| [CarMore-engine-source-R32.zip](CarMore-engine-source-R32.zip) | 继续开发的人 | 解压得到 DiPlay-engine 工程、合包脚本和改动记录。引擎已经是 R32，不要重复打补丁。 |
| [SHA256SUMS.txt](SHA256SUMS.txt) | 需要确认下载完整的人 | Windows 在下载目录打开 PowerShell，运行 `Get-FileHash .\CarMore-v1.1-R32-Release.apk`，对比对应行，大小写无关。 |
| Source code (zip / tar.gz) | 需要整个仓库快照的人 | GitHub 自动生成。单独获取引擎工程请选上面的 engine-source 文件。 |

整套压缩包内的「已签名交付包」还含引擎源码、构建说明、交接单和校验文件。压缩包保留打包时的文档，新的云窗口请优先看[主分支交接单](../项目交接单.md)。重新合包还需另备 101 底包，签名密钥和口令不随包提供。
