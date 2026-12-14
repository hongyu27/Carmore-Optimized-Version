# 从源码复现 CarMore V1.2 R2（116）

车主安装请用 [116 原签名 APK](../../delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk)。本页供开发者核对构建结果。

## 获取材料

下载 [v1.2-R2 的完整仓库快照](https://github.com/hongyu27/Carmore-Optimized-Version/archive/refs/tags/v1.2-R2.zip) 并解压，或在已有仓库中检出该标签。只下载 engine-source 包可以读代码和编译引擎，复现整包还需要原 103 底包和参考引擎。脚本使用下面四份文件，保留相对目录即可。

| 文件 | 用途 |
| --- | --- |
| [delivery/CarMore-v1.1-R32-Release.apk](../../delivery/CarMore-v1.1-R32-Release.apk) | 原 103 底包，保留车机外壳、CarLife、资源和原生库 |
| [delivery/CarMore-engine-source-R32.zip](../../delivery/CarMore-engine-source-R32.zip) | 编译参考引擎，对照原 103 |
| [delivery/V1.2-R2/CarMore-engine-source-V1.2-R2.zip](../../delivery/V1.2-R2/CarMore-engine-source-V1.2-R2.zip) | 实测 116 的引擎、测试、合包工具，含 1,633 个文件和内部校验表 |
| [delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk](../../delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk) | 实测 116，供构建结束后对照 |

## 运行

建议使用 Linux、Bash、Python 3.11 或更新版本、unzip、GNU sha256sum、Temurin JDK 25、工程自带的 Gradle Wrapper 9.5.0、Android SDK 37、Build Tools 36.0.0 和 NDK 28.2.13676358。设置 `JAVA_HOME` 与 `ANDROID_HOME`。首次编译需要下载 Gradle 及依赖，完整离线缓存已就绪时可以在脚本命令后加 `--offline`。

在仓库根目录运行下面的命令。脚本把文件解压到新建的临时目录，不会更改工作区或给设备安装应用。

```bash
(cd delivery/V1.2-R2 && sha256sum -c SHA256SUMS.txt)
bash docs/V1.2-R2/rebuild.sh
```

[复现脚本](rebuild.sh)先核验四份输入文件和两份源码包的校验表，再把两个版本分别放到同一个绝对路径干净编译。部分原生库记录编译路径，两个目录不同会影响校验。脚本随后用 116 的 `src/scripts/update_r32_engine.py` 核对底包、参考引擎与原生库，生成未签名的整包，检查文件对齐、正式包签名，并逐个对照文件。

成功时最后会显示 `Verified all 1273 non-signature entries.` 和未签名文件的路径。未签名产物只能用于核对。整包的 SHA-256 包含签名，不能拿未签名包的哈希与正式 APK 的哈希直接比较。对原签名应用进行覆盖安装需要持有人在私有环境里用原证书签名。仓库与附件不含 APK 签名私钥和密码。

## 进一步开发

直接从 [source/DiPlay-engine](../../source/DiPlay-engine) 和 [source/src/scripts](../../source/src/scripts) 开始，阅读[项目交接单](../../项目交接单.md)。原 116 的复现脚本固定读取发行时的 ZIP，修改工作区后请按交接单中的开发构建步骤编译。原车机外壳及 CarLife 的完整 Java 源码不在仓库内。请保留[许可说明](../../NOTICE.md)。
