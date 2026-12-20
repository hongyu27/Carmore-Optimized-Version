# 从源码核对 CarMore V1.3（124）

## 准备

使用 [v1.3 仓库快照](https://github.com/hongyu27/Carmore-Optimized-Version/tree/v1.3)，或解压发布页的 CarMore-engine-source-V1.3.zip。单独下载源码包时，另取两份已签名 APK，按下表放在解压根目录。仓库快照已经包含两份。116 为构建底包，124 用于核对产物。117 已撤回，不能作为输入。

| 文件 | SHA-256 |
| --- | --- |
| [delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R2/CarMore-V1.2-R2-Release.apk) | `e3891d07fd23d8a277e0129693e0a7ff19e24199cca0b6b291a4694f8584f9b6` |
| [delivery/V1.3/CarMore-V1.3-Release.apk](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-V1.3-Release.apk) | `51215cd0400708a702d9ac530b0bd77f805dc1a250c98049984b4c82e5992fea` |

使用 Linux、Python 3.12、JDK 25、Android SDK 37.0、Build Tools 36.0.0 和 NDK 28.2.13676358。设置 `JAVA_HOME`、`ANDROID_HOME`，将 JDK bin 和 SDK build-tools/36.0.0 加入 PATH。工程包含 Gradle 9.5.0 wrapper。

## 复现和检查

在解压根目录运行。请使用新的输出目录，首次构建会下载依赖。

```bash
set -eu
ROOT="$PWD"
export BASE="$ROOT/delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk"
export SIGNED="$ROOT/delivery/V1.3/CarMore-V1.3-Release.apk"
cd "$ROOT/source/DiPlay-engine"
bash gradlew :enginehost:testDebugUnitTest :enginehost:assembleRelease --no-configuration-cache
export ENTRY="$PWD/enginehost/build/outputs/apk/release/enginehost-release-unsigned.apk"
cd "$ROOT/source/carlife-phase2"
mkdir -p tools out
while read -r sha artifact; do
  jar="tools/${artifact##*/}"
  if [ ! -f "$jar" ]; then
    curl -fsSL "https://repo.maven.apache.org/maven2/$artifact" -o "$jar"
  fi
  printf '%s  %s\n' "$sha" "$jar" | sha256sum -c -
done < tools.lock
bash test.sh
python3 -B build.py --v13 "$BASE" "$ENTRY" tools out/CarMore-124.unsigned
python3 -B - <<'PY'
import os
from pathlib import Path
from zipfile import ZipFile
import build
with ZipFile("out/CarMore-124.unsigned") as out, ZipFile(os.environ["SIGNED"]) as release:
    assert build.paths(out) == build.paths(release)
    assert all(out.read(n) == release.read(n) for n in build.paths(out))
    build.verify_apk(Path(os.environ["BASE"]), Path(os.environ["SIGNED"]),
                     build.digest(out.read("classes.dex")), signed=True, v13=True)
PY
```

若只核对主程序，可跳过 Gradle，在运行 `build.py` 前使用 `export ENTRY="$SIGNED"`。此路径只提取已发布的入口 DEX，不验证入口源码的独立编译。

## 合包核对

- APK 为 `com.unifiedconnect.app`，versionCode 124，versionName V1.3。8 个页面保持横屏，无新增权限。
- V1.3 主 DEX 的 SHA-256 为 `a693f53eeff232c6df5198b6844d50889aa3948bfaccf92469ccc9ba65105ff7`。入口 DEX 的 SHA-256 为 `e7914817d0de99e2b95a1e7e1652b53dd03990352ad2f65b347477adbb279dec`。原签公开证书 SHA-256 为 `f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535`。
- 与正式 116 比较，1,273 个非签名条目中只有 AndroidManifest.xml、classes.dex 和 classes3.dex 有变化。主 DEX 保留原 4,528 个类。52 个原类允许修改，附加类仅限合包工具包名。
- 独立车机入口仍使用 targetSdk 28，单独跑 enginehost 的 lint 会报目标版本过旧。此项影响商店合规，不能用调整旧车机系统行为来掩盖。完整应用仍以原 116 的安装清单为准。只建议在获得授权的兼容车机使用。
- `test-display.sh` 使用本地 Gradle 与 Robolectric 缓存。需先编译 debug 入口并准备脚本列出的 Android 测试库。编译出的引擎 APK 不能直接替代车机安装包。
- 签名密钥和密码不随包分发。自行编译的未签名 APK 不可直接覆盖正式版。完整车机外壳和原 CarLife SDK 工程未提供，详见[许可说明](../../NOTICE.md)。
