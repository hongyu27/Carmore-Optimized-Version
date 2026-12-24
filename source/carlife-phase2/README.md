# CarMore V1.3（124）合包工具

[构建与验证](../../docs/V1.3/BUILD.md) · [测试](../../docs/V1.3/CarMore-U011-Test.md) · [项目清单](../../docs/V1.2-R9/CarMore-116-CarLife-Tracker.md)

**当前分支 U011**　[双投屏优化和离线检查](../../docs/V1.3/CarMore-U011.md) · [停车复测](../../docs/V1.3/CarMore-U011-Test.md)。当前源码编译出的引擎只配 `--u011`。它在 V1.3 完成后单独加载 `input_u011.py` 和 `decoder_u011.py`，原类改动限于 qb2、pb2、a70、b70、k。发布包中尚无这些改动。以下保留原版复建说明。

- 原版 v1.3 标签下复建时执行 `python3 -B build.py --v13 "$BASE" "$ENTRY" tools out/CarMore-124.unsigned`。始终使用原签 116 作为 BASE，ENTRY 是本版引擎。不要把调试版或上一版引擎用作 V1.3 输入。
- V1.3 在 123 和 T2 脚本之后加载 version124.py、wireless_v13.py，替换 java-v13 中的四个同名类。三份 targets 文件列出允许修改的原类。每次合包后反解主 DEX 校验内容。
- 不带版本选项时使用 123 正式引擎，`--development` 对应 123 T2 双投屏引擎。这两条路径只用于核对历史版本。
- 执行 `bash test.sh` 检查主机逻辑。准备对应的本地 Robolectric 测试依赖后，设置 DISPLAY_APK 为本版签名 APK 的绝对路径，执行 `bash test-display.sh` 检查签名清单和资源以及当前界面逻辑。

## 旧版 123 的处理顺序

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

## 版本和工具

- V1.3 采用 52 个原类的修改白名单，只有本版加载 targets-v13.txt。使用 Linux、JDK 25、Android SDK 37、Build Tools 36.0.0 与 Python 3.12。tools.lock 固定依赖校验值。
- 按[本版构建步骤](../../docs/V1.3/BUILD.md)准备工具，核对 APK 和原签证书。旧 123 构建步骤请在原标签代码下使用。
- V1.3 的 WirelessV13Test.py 检查手动退出、重复广播、提示超时、重启、跨接法和旧连接回调。合包后读回 DEX 再核对。电脑测试不能代替手机或实车验证。
