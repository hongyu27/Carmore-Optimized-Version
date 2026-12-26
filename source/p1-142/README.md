# CarM-P1.17（142）独立开发源码

这个目录保存 P1 测试线在 142 的源码、补丁和离线测试。应用标识为 `com.unifiedconnect.p1t`，显示名称为 CarM-P1。它以仓库内的 [V1.3（124）正式包](../../delivery/V1.3/CarMore-V1.3-Release.apk) 为输入，沿用该版本的外壳、SDK 和未改动资源。无需 125 至 141 的安装包或本地交接目录。

**与 U011 的关系**　两条开发线仍然独立。这里的构建不会执行 U011 的触控、解码或画面恢复补丁。构建 U011 请使用 [U011 构建说明](../../docs/V1.3/BUILD.md)。第三方代码及授权范围请参阅[项目声明](../../NOTICE.md)。

## 从干净检出构建

在 Linux x86_64 上使用 Python 3.12、JDK 25、Android SDK Platform 37.0（修订版 2）和 Build Tools 36.0.0。确保 `ANDROID_HOME` 指向 SDK，`java` 和 `javac` 都来自同一套 JDK。使用 UTF-8 环境，保留 Python 断言。以下命令均从仓库根目录开始。

仅运行 Java 测试和 Wi-Fi 直连模拟测试时，无需下载 smali 工具。

```bash
python3 -B source/p1-142/scripts/build.py --test-only
```

完整构建复用仓库的 [tools.lock](../carlife-phase2/tools.lock)。首次下载工具需联网，已有对应的 11 个 JAR 时可直接放入 `source/p1-142/tools/` 并离线执行。脚本会校验目录内的所有 JAR。

```bash
set -eu
cd source/p1-142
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

成功后生成 `source/p1-142/out/CarMore-P1.17-142-unsigned.apk`。只有最后打印 `Unsigned:` 才表示本轮构建完成。该文件未签名，无法直接安装或覆盖已有的原签名测试包。构建流程不读取签名材料。

## 如何核对 142

1. 校验正式版 124 的 SHA-256 为 `51215cd0400708a702d9ac530b0bd77f805dc1a250c98049984b4c82e5992fea`。
2. 运行 8 组 Java 测试和 659 项模拟断言。编译桩只用于编译与测试。
3. 从 124 重建主程序及 CarPlay 引擎。主程序修改 30 个原类，增加 179 个类（含桥接类）。引擎按照历史补丁顺序处理，只对后续补丁还会改动的类生成中间 DEX。
4. 回读两份 DEX，对按路径排序的每个 smali 文件逐一计算摘要，再校验整个清单。基准来自 142 测试包。多线程汇编可能改变 DEX 容器内部顺序，整包字节摘要可能变化。
5. 校验应用清单、资源表、其余沿用文件和 ZIP 对齐。构建成功只说明离线核验通过，蓝牙、热点、投屏首帧和音乐播放仍需停车实测。

| 142 回读结果 | 类数 | smali 清单 SHA-256 |
| --- | ---: | --- |
| 主程序 classes.dex | 4769 | `a71a16c912df0a45e9c8052fa26488d9e9bcf7e51d4a3820ec916519d833d9f3` |
| CarPlay classes3.dex | 6520 | `7bebdf8c91e23a6d9d42348fded711dd3a5721053ee2b51fbe2ced00c172f247` |

## 开发入口

| 路径 | 作用 |
| --- | --- |
| [scripts/build.py](scripts/build.py)、[scripts/variant.py](scripts/variant.py) | 依赖校验、测试、DEX 重建、独立包名与版本、未签名合包 |
| [src/com/carmore/p1](src/com/carmore/p1/) | CarLife 蓝牙协商、直连成组、手机地址和投屏通道、连接页、资源回收与诊断 |
| [scripts/integrate.py](scripts/integrate.py)、[bridge](bridge/) | 向 124 接入连接、首帧、退出和恢复逻辑 |
| [scripts/known142.py](scripts/known142.py)、[PeerStore142.java](src/com/carmore/p1/PeerStore142.java) | 首页优先上次成功手机，热点仅在支持且能唯一识别时简化确认。保留换机、取消和新手机确认 |
| [scripts/apple142.py](scripts/apple142.py)、[apple](apple/) | CarPlay 蓝牙交接、USB 优先、无线回退、NCM 启动、无线音乐诊断。142 扩展统计范围，未调整播放缓冲策略 |
| [tests](tests/) | 协议、状态切换、手机识别、日志保护及模拟无线环境 |

若回读不匹配，请先核对 JDK、SDK、工具版本及输入包，再检查变更。下一版修改运行代码时，应单独核对差异并建立该版本自己的校验基准。
