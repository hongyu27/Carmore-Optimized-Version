# CarMore V1.4（144）构建与核验

本版基于 V1.3（124）正式 APK 和独立直连开发线构建。原车机外壳与 CarLife SDK 未提供完整原工程。修改版 DiPlay 引擎及其修改按 GPL-3.0 提供，见 [NOTICE](../../NOTICE.md)。历史引擎、124 合包工具和 V1.4 增量代码分别位于 [DiPlay-engine](../../source/DiPlay-engine)、[carlife-phase2](../../source/carlife-phase2)、[carmore-v14](../../source/carmore-v14)。若需追溯 124，请参考 [V1.3 构建说明](../V1.3/BUILD.md)。

## 输入与环境

在仓库根目录执行。使用发布附件源码 ZIP 时，先将 [V1.3 原签安装包](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.3/CarMore-V1.3-Release.apk) 放到 `delivery/V1.3/CarMore-V1.3-Release.apk`。输入 SHA-256 必须为 `51215cd0400708a702d9ac530b0bd77f805dc1a250c98049984b4c82e5992fea`。无需 P1 测试包。

准备 Python 3.12 或更新版本、JDK 25、Android SDK Platform 37.0 和 Build Tools 36.0.0。使用 UTF-8，设置 `ANDROID_HOME` 及同一套 JDK 的 `java`、`javac`。保留 Python 断言。仅测试时可先执行以下命令。

```bash
python3 -B source/carmore-v14/scripts/build.py --test-only
```

完整构建需要 11 个锁定版本的 JAR。已有对应文件时可离线执行。

```bash
set -eu
cd source/carmore-v14
mkdir -p tools
while read -r digest artifact; do
  jar="tools/${artifact##*/}"
  if [ ! -f "$jar" ]; then
    curl -fsSL "https://repo.maven.apache.org/maven2/$artifact" -o "$jar.part"
    printf '%s  %s\n' "$digest" "$jar.part" | sha256sum -c -
    mv "$jar.part" "$jar"
  fi
  printf '%s  %s\n' "$digest" "$jar" | sha256sum -c -
done < ../carlife-phase2/tools.lock
python3 -B scripts/build.py
```

成功后生成 `source/carmore-v14/out/CarMore-V1.4-unsigned.apk`。构建过程不需要签名材料。未签名输出不能直接安装。用其他证书签名的安装包不能覆盖正式版。

Windows 可使用 `python -X utf8 -B`。除标准 SDK 目录外，也支持解包后的 `android-37.0/android.jar` 与 `android-16/lib/d8.jar` 布局。Windows 本地测试用独立 PeerStore142 副本模拟 Android 原子替换，应用仍编译原始代码。反汇编文本行尾统一为 LF 后计算校验值。

## 核验正式包

将下载的 APK 放在 `delivery/V1.4/CarMore-V1.4-Release.apk`。在仓库根目录运行以下命令。

```bash
python3 -B source/carmore-v14/scripts/verify_release.py delivery/V1.4/CarMore-V1.4-Release.apk
```

工具核对证书、版本、应用名、启动入口、应用清单、资源表、原生库、对齐、APK 条目与 DEX。仅当持有同一次构建的签名前文件时附加 `--unsigned 文件路径` 核对签名前后内容。多线程汇编可能改变 DEX 内部顺序，独立构建以路径排序后的逐类清单为准。

| 核验项 | 结果 |
| --- | --- |
| 版本 | CarMore V1.4（144），包名 `com.unifiedconnect.app` |
| 清单 | 对比 124 仅改版本名和版本号，权限、组件、开机动作均保留 |
| 资源 | 保留 CarMore 标签，修正关于页和 CarLife 版本前缀 |
| 主 DEX | 4771 个类，清单 SHA-256 为 `c1ac269914e27309436835855cbf5113165ce276d998afd92abda7df6a1c16c3` |
| CarPlay DEX | 6520 个类，清单 SHA-256 为 `7bebdf8c91e23a6d9d42348fded711dd3a5721053ee2b51fbe2ced00c172f247` |
| R18 公共证书 | SHA-256 为 `f2a67a4ef1298302c6a080773b66739b10291be2d949b7698c987af0a5f1a535` |
| 签名与内容 | v1、v2、v3 及 API 27 验签通过。1273 个非签名条目中，较 124 仅清单、资源表、主 DEX 与 CarPlay DEX 改变 |
| 验证边界 | 9 组 Java 测试及 791 项模拟断言通过。未实车安装或验证真实蓝牙、投屏和回连 |

[实车核对项目](CarMore-144-Test.md) · [正式发布说明](RELEASE.md)
