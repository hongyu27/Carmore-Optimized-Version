# CarMore V1.2 R9（123） · 从正式 116 构建和核验

只接受车主实测过的 116 原包，以及包含 U002 诊断和 A2 切换确认的 123 入口程序（入口 DEX 与 122 相同）。输入校验值见 `build.py`，清单文件的版本和校验值见 `version118.py`。原版 CarLife 的完整原工程没有随交接包提供。这里保留自己编写的修改脚本、Java 源码和测试，构建时从原包读出对应程序。工作目录里不用存放任何签名材料。

## 123 的改动和顺序

- `build.py` 继续按顺序应用两阶段和 U001、U002 的修改。`usb_io.py` 把读写线程绑定到创建时的 USB 连接。`usb118.py` 接入拔插、断开、退出与重新选择。`UsbCycle.java` 负责短连接计数和暂停自动重试。基础改动见 [118 开发记录](../../docs/V1.2-R9/RELEASE.md)。
- `version118.py` 只接受指定的正式 116 清单，改版本名和版本号，另同步关于页和安卓日志标题。不要将 117、118、119、120、121、122 或 123 APK 作为 BASE，也不要把 116 旧合包工具的输出直接签发。
- `enginehost/build.gradle.kts` 与安装包均用 versionCode 123 和 versionName V1.2 R9。入口 DEX 加入苹果后台保持切换确认，不能使用 121 及更早的入口。

- 119 在上面各项之后应用 `pipe119.py` 和 `phone119.py`。前者把每个附件连接绑定到 `UsbPipe.java`，保留 118 的线程保护和原来的发送锁。后者标记手机协议回复、设备信息已解析、视频参数回复和解码器就绪。详见 [119 记录](../../docs/V1.2-R9/RELEASE.md)。
- 120 接着应用 `link120.py` 和 `wired120.py`。前者接入握手检查、主动退出和后台清理，后者复用有线按钮。检查 `UsbPipe`、`UsbCycle`、`UsbRearm`、`UsbExit` 及 [120 记录](../../docs/V1.2-R9/RELEASE.md) 可了解处理边界。
- 121 追加 `pause121.py`、`enum121.py`、`video121.py`、`gesture121.py`。分别处理主动断开、附件模式切换等待、画面诊断和触控清理。首包超时判断在 `UsbPipe.java`。见 [121 记录](../../docs/V1.2-R9/RELEASE.md)。
- 122 新增 `route122.py`、`prompt122.py`，依次记录音轨信息和处理双轨导航的短写。`LinkTiming.java` 由 `UsbPipe.java` 接入，按轮统计 USB 握手和视频耗时。见 [122 记录](../../docs/V1.2-R9/RELEASE.md)。
- 123 依次应用 `bridge123.py`、`codec123.py`、`move123.py`、`repair123.py`、`deadline123.py`、`watch123.py`，处理 USB 本地连接、解码器清理、触控合并、无线修复、共用超时和资源记录。详见 [123 记录](../../docs/V1.2-R9/RELEASE.md)。
- 文件名 `version118.py` 和 `Version118Test.py` 继续沿用。实际版本以文件里的常量和入口 Gradle 为准。BASE 必须是原签名正式 116。

## 新增 CarLife 选项的长期要求

每个新增文字选项或状态提示都使用独立的细边框圆角矩形，以 116 原菜单的「语音唤醒」和「麦克风」为准。优先复用原菜单背景 `bg_setting_card`，1dp 细边、20dp 圆角。标题、辅助文字和当前值分清主次，保持左右对齐。长文字自动换行，框高随内容增加。只有可操作项才显示箭头或按钮。交付前按长期进度清单检查日间、夜间、小屏、大字、返回和重复刷新。

本次 U001 位于 `RoutePanel.java`、`AudioOptions.java`、`RouteStatus.java` 和 `route.py`。刷新按钮只调用原页面读设置的 Y 方法。原麦克风、音频通道等选项仍用原点击处理。资源编号只适用于已核对的 116 布局。

U002 在 `route.py` 和 `SettingsMenu.java` 中处理 116 两套布局。先让原设置页添加「保存日志」，再把带手动输入的蓝牙名称卡移到「连接」，移除重复菜单及详情。其余分类序号不变。找不到必要控件时保留原菜单。完整检查由 enginehost 下的 `DecoderInventory.kt`、`HeadUnitCheck.kt` 和 `CarLifeCheck.kt` 提供。

## 构建条件

- 本次用 Linux、Python 3.12、JDK 25、Android SDK 37.0、Build Tools 36.0.0。把 `JAVA_HOME/bin`、`ANDROID_HOME/build-tools/36.0.0` 加进 PATH，并设置 `ANDROID_HOME`。整个项目编译沿用 Gradle 9.5.0 和 NDK 28.2.13676358。
- 在 `source/DiPlay-engine` 用 `bash gradlew :enginehost:assembleRelease --no-configuration-cache` 重编入口。进入 `source/carlife-phase2`，保留相邻的 `../src/scripts/pack_apk.py`。设置 BASE 指向正式 `CarMore-V1.2-R2-Release.apk`。设置 ENTRY 指向 `../DiPlay-engine/enginehost/build/outputs/apk/release/enginehost-release-unsigned.apk`，也可以指向本次交付的 `CarMore-V1.2-R9-Release.apk`。两种输入只提取入口 DEX。
- 第一阶段及 U001 旧入口缺少新检查。入口指纹不一致时先查明原因，避免把别的版本混进 123。

```bash
set -eu
export BASE ENTRY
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
```

要求输出路径不存在。不要用 Python 的优化模式。工具锁定 smali 和 baksmali 2.5.2 及依赖。保留 DEX 035，新增 Java 代码用 `--release 8`，D8 和 smali 以 API 23 转换。应用最低版本仍是 19。低于 23 的系统不注册渲染监听，实机兼容性还要复测。组装使用单线程以固定数据段顺序。

先检查 116 整包、证书、入口及主 DEX 的校验值，再核对每个改动位置。只改 `targets.txt` 列出的原类，新增代码只从 `java/` 读入。把生成的 DEX 再拆一次，逐类检查。对比正式 116 的 1,273 项，去掉签名后仅允许 `classes.dex`、`classes3.dex` 和 `AndroidManifest.xml` 变化。清单只有版本字段的两个字节不同。123 的入口沿用 122 的切换确认，指纹以本目录 build.py 为准。不要再套用只替换入口的旧合包步骤。

## 签名与核对

仅由密钥持有人在自己的本地环境执行。采用交接包原工具使用的 apksigner，原 R18 证书，保留 v1、v2、v3，关闭 v4。工具会提示输入密码，密码不要写进脚本、命令参数或项目。使用一个新的输出文件名。

```bash
apksigner sign --ks "$LOCAL_R18" --v1-signing-enabled true --v2-signing-enabled true \
  --v3-signing-enabled true --v4-signing-enabled false \
  --out out/phase2.apk out/CarMore-123.unsigned
python3 -B - "$BASE" <<'PY'
import build, sys
from pathlib import Path
from zipfile import ZipFile
with ZipFile("out/CarMore-123.unsigned") as unsigned:
    main = build.digest(unsigned.read("classes.dex"))
build.verify_apk(Path(sys.argv[1]), Path("out/phase2.apk"), main, True)
PY
```

还可以在原 R18 工具目录用 `java -cp tools SignCarMore --verify 成品绝对路径` 复查证书及安卓 8.1 验签。不要把原版或第一阶段目录的待签文件当作第二阶段文件。

## 测试

- `bash test.sh` 在电脑上测音量、触摸、设置提示、首帧生命周期、USB 短连接和版本保护。模拟音轨及安卓接口仅供测试。
- `tests/AudioUi/AudioMenuTest.java` 与音频页面的三个 Java 类可在 JUnit 4 和 Robolectric 中运行。独立测试环境不带原包资源，验证备用边框、页面刷新、长值、麦克风说明和原点击处理。真实背景和配色还要在安装包验证。
- `tests/AudioUi/SettingsMenuTest.java` 配合 SettingsMenu 和 AudioOptions 在 API 24、27、34 下检查移除菜单、保留日志和手机名称、重复初始化、缺项回退、长文字和按钮尺寸。
- 在下述 API 24 模拟器装好 123 后，运行 `bash tests/emulator/check.sh ui /tmp/carmore-ui-screens`，从已安装的程序加载状态框和原版主题。测试使用模拟音轨状态生成日间、夜间、未连接和窄屏大字样例，检查刷新、文字截断和重复插入。截图目录可省略。
- `tests/TouchAndroid/TouchMotionTest.java` 可与 TouchGuard 放入配置了 JUnit 4 和 Robolectric 的测试模块。分别用 API 24、27、34，覆盖有偏移的触摸区域、多指、滑出和取消。
- `tests/emulator/check.sh` 专用于隔离的 Android 7.0 API 24 模拟器，依赖 adb、ffmpeg、libx264。先把 ANDROID_SERIAL 指向该模拟器。安装原 116 时运行 `bash tests/emulator/check.sh original`，覆盖安装 123 后运行 `bash tests/emulator/check.sh patched`。只读已安装 APK，在单独的测试进程执行，使用临时目录。只把探针本身打入测试 jar，测试替身和正式程序均不打入此 jar。
- 取内存中的设置和测试音轨调用原包的两个焦点入口，记录实际音量写入。触控调用原包的坐标换算和触摸监听。首帧用模拟器系统解码一帧 64×64 H.264，检查收到图像且就绪只通知一次。该测试允许兼容路径触发，不能单凭通知时间认定收到渲染回调。
- `python3 -B tests/UsbIoTest.py "$SMALI_116" tools` 在指定的原始 116 主 DEX 反汇编目录上验证读写保护，使用临时副本。构建脚本同时在重新拆出的主 DEX 上运行 `tests/Release118Test.py`。
- `Usb118Probe` 在隔离的安卓模拟器进程内检查实际 APK 的退出、旧线程拦截、未建齐的通道、重试间隔和暂停恢复。使用内存里的模拟连接对象，不操作真手机或申请权限。
- `tests/UsbPipeTest.java` 使用单独的安卓 USB 模拟接口测试 16 KiB 读块、短返回、断开、超时与日志。仅在测试构建引入这些接口。`build.py` 对最终拆包结果再运行 `Usb119Test.py` 和 `Phone119Test.py`。
- 120 增加 `UsbSessionTest`、`UsbRearmTest` 和 `UsbExitTest`。组装后执行 `Link120Test.py` 与 `Wired120Test.py`，确认读写、监控、按钮和退出位置。模拟器探针使用原包的版本回复解析器。
- 121 在 `test.sh` 增加暂停保存、首次请求超时、USB 设备变化、视频诊断等检查。重新拆包后自动检查四个 121 脚本的实际接入点。模拟器增加 `UsbStop121Probe` 和 `CmProbe` 断线测试，后者在内存中切换两个触控通道并验证只有当前通道能写出数据。
- 122 运行 `LinkTimingTest`、`AudioRouteLogTest`、`PromptAudioTest` 及三组拆包检查。模拟器在已安装的两个双轨播放器里用模拟音轨检查失焦、短写和语音隔离。界面检查额外使用测试对话框调用安装包的实际按钮样式，白天和夜间各渲染一张。确认流程的行为由入口工程的 `AppleHandoffTest` 和 `AndroidStartGenerationTest` 检查。
- 123 新增 `HealthTest` 模拟时钟和资源读取，打包后检查 6 组补丁。模拟器从最终 APK 读取原类，用内存套接字和假定时回调复测超时、快速关闭、触控消息和资源回收。
- 电脑上运行 `python3 -B health_report.py "安卓日志.txt"`，按进程和连接模式比较每轮收尾读数。仅分析单份 123 导出日志，工具不打入 APK。
- 本轮测试范围见[验证记录](../../docs/V1.2-R9/TESTING.md)，后续项目见[优化清单](../../docs/V1.2-R9/CarMore-116-CarLife-Tracker.md)。
