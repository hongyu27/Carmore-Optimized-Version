## [下载 CarMore V1.2 R9（123）车机安装包](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-V1.2-R9-Release.apk)

从 116 升级，最明显的变化是安卓手机退出投屏后可以保留数据线，想继续时点「有线重连」。地图拖动、导航压低音乐、切换手机和连接检查也有更新。

**停车后只装 APK。** 建议安卓 7.0 及以上车机。保留包名和原签名，可直接尝试覆盖安装。提示签名冲突时先保留旧应用和数据。已装 123 的用户无需重装。

### 从 116 到 123

以下改动已合并到这一个安装包，直接安装 123 即可。117 已撤回，未纳入本次发布。

| 版本 | 使用时能看到的变化 |
| --- | --- |
| **118 · R4** | 安卓启动与切换时显示进度，增加 CarLife 连接检查和 USB 授权状态。改进导航压低音乐五档、平滑恢复、首帧判断和画面边缘触控。整理圆角菜单，合并重复检测。开始处理拔插后反复跳页和退出不同步。 |
| **119 · R5** | 调整 USB 分段读写，避免上一轮读写线程影响新连接。日志把本地准备好、手机回复和解码就绪分开记，方便排查连上几秒就断。 |
| **120 · R6** | 增加「有线重连」。主动退出时通知手机结束投屏，可留线再连。对已授权的原附件尝试恢复，不替用户授权。 |
| **121 · R7** | 记住主动暂停状态，进设置不应自行拉起。新插线、意外断开和手动重连分开处理。断开时清掉旧手势，增加画面异常记录。 |
| **122 · R8** | 苹果投屏在后台保持时，点安卓先确认。增加连接耗时、断开原因和音轨记录。针对双轨导航开头部分数据没写完的情况补写一次。 |
| **123 · R9** | 快速拖动时合并相邻的多余移动，保留松手和双指变化。清理迟到的 USB 连接，防止旧超时打断新连接。无线触控恢复时核对通道。记录长时间运行的资源占用，补强解码器异常释放。 |

继续保留无线 CarPlay 音乐、蓝牙握手重连、iPhone 有线优先、启动记忆和后台保持。CarPlay 导航压低音乐仍为六档，CarLife 双音轨为五档。

### 123 验证到了哪一步

- 有线短测 5 项通过，覆盖连续拖动、双指和边缘松手、拖动中断线、留线退出再连、建连中断后重连。手机模拟接收端记录约 20 分钟，退出再连 5/5。
- 个别拔插场景需要把 USB 切到「文件传输」才能恢复。请先确认使用可传数据的线和接口。
- 无线 CarLife 本轮待测，30 分钟以上连续投屏、拔线后音轨状态和导航首句偶发卡顿继续观察。不同车型的结果可能有差异。

[安装与连接](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R9/INSTALL.md) · [问题排查](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R9/KNOWN_ISSUES.md) · [测试范围](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R9/docs/V1.2-R9/TESTING.md) · [优化清单](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R9/docs/V1.2-R9/CarMore-116-CarLife-Tracker.md) · [上个公开版 116](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R2)

### 源码和校验

[引擎源码、CarLife 修改工具及测试](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/CarMore-engine-source-V1.2-R9.zip) · [SHA-256 校验表](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R9/SHA256SUMS.txt) · [构建步骤](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R9/docs/V1.2-R9/BUILD.md)

APK SHA-256　`fa5f4f95d2ec9af66f967a2badb71247f1bcf4ae5218ae771796a4cc00567356`

当前开发基线为 `v1.2-R9`。合包仍以原签名 116 为输入。源码包包含修改后的 DiPlay 工程及本项目的修改工具，原车机外壳和 CarLife 完整原工程未提供。使用范围与许可见[项目声明](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R9/NOTICE.md)。
