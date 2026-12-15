# 从源码核对 CarMore 123

后续开发从 `v1.2-R9` 开始。**116 是构建输入**，其 SHA-256 由构建脚本锁定。直接把 123 当作底包会重复应用修改，脚本会拒绝。历史 117 不参与构建。

## 准备文件

检出 `v1.2-R9` 或解压 GitHub 为此标签生成的全仓库快照。若只下载了 [123 对应源码包](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-engine-source-V1.2-R9.zip)，请另将 [116 APK](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R2/CarMore-V1.2-R2-Release.apk) 和 [123 APK](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-V1.2-R9-Release.apk) 放到下列路径。仓库快照已经包含这两份文件。

| 路径 | SHA-256 |
| --- | --- |
| `delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk` | `e3891d07fd23d8a277e0129693e0a7ff19e24199cca0b6b291a4694f8584f9b6` |
| `delivery/V1.2-R9/CarMore-V1.2-R9-Release.apk` | `fa5f4f95d2ec9af66f967a2badb71247f1bcf4ae5218ae771796a4cc00567356` |

使用 Linux、Python 3.12、JDK 25、Android SDK 37.0、Build Tools 36.0.0 和 NDK 28.2.13676358。设置 `JAVA_HOME`、`ANDROID_HOME`，将 JDK bin 和 SDK build-tools/36.0.0 加入 PATH。工程包含 Gradle 9.5.0 wrapper。

## 复现和检查

在解压根目录运行。请使用新的输出目录，首次构建会下载依赖。

```bash
set -eu
ROOT="$PWD"
export BASE="$ROOT/delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk"
export SIGNED="$ROOT/delivery/V1.2-R9/CarMore-V1.2-R9-Release.apk"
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
python3 -B build.py "$BASE" "$ENTRY" tools out/CarMore-123.unsigned
python3 -B - <<'PY'
import os
from pathlib import Path
from zipfile import ZipFile
import build
with ZipFile("out/CarMore-123.unsigned") as out, ZipFile(os.environ["SIGNED"]) as release:
    assert build.paths(out) == build.paths(release)
    assert all(out.read(n) == release.read(n) for n in build.paths(out))
    build.verify_apk(Path(os.environ["BASE"]), Path(os.environ["SIGNED"]),
                     build.digest(out.read("classes.dex")), True)
PY
```

若只核对主程序，可跳过 Gradle，在运行 `build.py` 前使用 `export ENTRY="$SIGNED"`。此路径只提取已发布的入口 DEX，不验证入口源码的独立编译。

123 主 DEX 校验值为 `feecded1b411fa97a93fa1c55dc69e5eea242e00c079ce60e216621faee46ac1`。入口 DEX 校验值为 `ab816e1bd2667e16e40a2e5a852f86bcf9259663c14f2fdd08358ac445a840a9`。相比正式 116，1,273 个非签名条目中只有清单版本、主 DEX 和入口 DEX 改动。与 122 相比，入口 DEX 未变。

验签使用公开证书。原签名私钥和密码不在源码中，构建出的未签名包不能直接覆盖已安装版本。CarMore 外壳和 CarLife 的完整原工程未提供。详见[工具说明](../../source/carlife-phase2/README.md)和[声明](../../NOTICE.md)。
