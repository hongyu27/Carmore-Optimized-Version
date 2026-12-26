# CarMore V1.4（144）源码入口

本目录包含在正式版 124 上应用的增量代码、构建工具与测试。原包名和证书连续性由独立核验脚本检查。[构建与核验](../../docs/V1.4/BUILD.md) · [优化说明](../../docs/V1.4/CarMore-144-Optimizations.md) · [许可](../../NOTICE.md)

| 路径 | 用途 |
| --- | --- |
| [scripts/build.py](scripts/build.py)、[scripts/variant.py](scripts/variant.py) | 校验输入、执行测试、合包、版本及资源 |
| [scripts/integrate.py](scripts/integrate.py)、[bridge](bridge/) | 连接入口、状态切换、首帧、已有服务与版本显示 |
| [src/com/carmore/p1](src/com/carmore/p1/) | CarLife 蓝牙、直连、热点选机、会话、日志和回收。保留内部 Java 命名与历史日志兼容 |
| [scripts/apple142.py](scripts/apple142.py)、[apple](apple/) | CarPlay 引擎修改顺序、USB 优先、无线回退、音乐和诊断 |
| [tests](tests/) | 蓝牙帧、重试、连接状态、设备识别、日志过滤、无线模拟 |
| [scripts/verify_release.py](scripts/verify_release.py) | 公开发行包的签名、升级条件、版本标识、资源、逐类回读与对齐检查 |

更改连接时序时一起检查 `DirectTiming143`、`Manual`、`BtPipe`、`DirectRadio` 及对应测试。更新版本时检查设置页、关于页、连接页、诊断文件、会话格式和历史日志。更改类清单基准前先独立核对原类与新增类的差异。
