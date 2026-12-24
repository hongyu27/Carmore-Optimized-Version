# 从 carlife/u011 构建 CarMore V1.3（124）测试版

本分支含 U011。正式版 `v1.3` 仍停在 U010。请在本分支的干净检出目录运行。仓库包含[原签 116](../../delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk)和[正式版 124](../../delivery/V1.3/CarMore-V1.3-Release.apk)。只用 116 合包，保留原外壳和 CarLife SDK。124 供资源与版本对照。完整原厂工程未提供，见[许可说明](../../NOTICE.md)。

使用 Linux、Python 3.12、JDK 25、Android SDK 37.0、Build Tools 36.0.0 和 NDK 28.2.13676358。设置 `JAVA_HOME`、`ANDROID_HOME`，将 JDK bin 和 SDK build-tools/36.0.0 加入 PATH。工程包含 Gradle 9.5.0 wrapper。

## 编译与复现

在仓库根目录运行。首次构建需要下载依赖。已有完整 Gradle 缓存时可以给 Gradle 加 `--offline`，11 个合包工具仍需按 `tools.lock` 准备并校验。命令会创建新的输出目录。

```bash
set -eu
ROOT="$PWD"
BASE="$ROOT/delivery/V1.2-R2/CarMore-V1.2-R2-Release.apk"
cd "$ROOT/source/DiPlay-engine"
bash gradlew --no-configuration-cache --build-cache --max-workers=3 :enginehost:assembleRelease
ENTRY="$PWD/enginehost/build/outputs/apk/release/enginehost-release-unsigned.apk"
cd "$ROOT/source/carlife-phase2"
mkdir -p tools out
while read -r sha artifact; do
  jar="tools/${artifact##*/}"
  if [ ! -f "$jar" ]; then
    curl -fsSL "https://repo.maven.apache.org/maven2/$artifact" -o "$jar"
  fi
  printf '%s  %s\n' "$sha" "$jar" | sha256sum -c -
done < tools.lock
OUT="$(mktemp -d "$PWD/out/U011-XXXXXXXX")"
python3 -B build.py --u011 "$BASE" "$ENTRY" tools "$OUT/U011.unsigned.apk"
echo "a139dc8acba1fbc43fc1266707d07bd039589ffd58e8ddff7fcf84e849a6ae96  $OUT/U011.unsigned.apk" | sha256sum -c -
```

上面校验的是本次 U011 **未签名**样本。打包环境为 Linux x86_64、JDK 25.0.5.1、Python 3.12.14、zlib 1.3.2。已签名的测试包文件名、校验值和两份 DEX 的摘要见 [U011 记录](CarMore-U011.md)。未签名结果不能直接覆盖安装。私钥、密码、测试 APK 和车主原始日志不随本分支提交。

## 下一轮 CarLife 从哪里改

| 要处理的功能 | 优先查看 |
| --- | --- |
| 合包顺序、引擎指纹、原类改动范围 | [build.py](../../source/carlife-phase2/build.py) 中的 `MODULES`、`DEVELOPMENT`、`V13_MODULES`、`U011_MODULES` |
| 按下、移动、松手和双指 | [input_u011.py](../../source/carlife-phase2/input_u011.py) 和 [输入测试](../../source/carlife-phase2/tests/InputU011Test.py) |
| 解码等待、切屏和旧线程 | [decoder_u011.py](../../source/carlife-phase2/decoder_u011.py)、[解码测试](../../source/carlife-phase2/tests/DecoderT2Test.py) 和 [显示测试](../../source/carlife-phase2/tests/DisplayU011Test.py) |
| 有线留线、无线请求及主动退出保护 | [wireless_v13.py](../../source/carlife-phase2/wireless_v13.py) 与 [java-v13](../../source/carlife-phase2/java-v13/) 下的四个覆盖类 |
| 连接页、菜单、手势、音视频辅助类 | [Java 辅助类](../../source/carlife-phase2/java/com/carmore/carlife/) 和 [合包说明](../../source/carlife-phase2/README.md) |

新增编号从 **U012** 起。按 [U005](../V1.2-R9/CarMore-116-CarLife-Tracker.md) 优先保护中低配车机的投屏、触控和后台稳定。明确退出后不要自动重连，手机请求须经车机确认。后续改动应单独核验新版本指纹，保留本次 U011 基准值。

在 `source/carlife-phase2` 执行 `bash test.sh`。引擎测试在 `source/DiPlay-engine` 运行 `bash gradlew :enginehost:testDebugUnitTest :shared:testDebugUnitTest :common:testDebugUnitTest`。界面检查另需本地 Robolectric 与 Gradle 测试缓存，详见 [test-display.sh](../../source/carlife-phase2/test-display.sh)。实际投屏按[六项停车复测](CarMore-U011-Test.md)和[原功能回归](CarMore-124-Test.md)分别记录。
