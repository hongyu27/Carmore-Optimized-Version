## [下载 CarMore V1.2 R1 安装包（APK）](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R1/CarMore-V1.2-R1-Release.apk)

**车主只需下载 APK。建议安卓 7.0 及以上车机使用，请停车后操作。** 本版内部版本号为 115，沿用 114 的签名、无线 CarPlay 音乐通道、蓝牙握手重连和 CarLife。可以先尝试覆盖安装，保留蓝牙配对。若提示签名冲突，请先保留旧应用和数据。

### 导航说话时，音乐能调低多少？

打开「设置 → 导航播报时压低音乐」，可选 **0%、20%、40%、60%、80%、100%**。默认降低 60%，音乐保留 40%。播报开始时音乐逐渐变小，结束后平滑恢复。选 0% 时 CarMore 不额外压低，选 100% 时播报期间音乐静音。手机和车机系统也可能自行调节音量。

这个设置适用于有线和无线 CarPlay。改完选「彻底断开」，重新连接后生效。无线听歌推荐选「CarPlay 增强」，关闭「用原车蓝牙播放」，出画面后手动点播放。通过原车蓝牙播放的音乐不受这项设置控制。

### 来电和语音消息

- 通话或能识别的语音消息开始时，优先播放人声，暂时静音独立的导航播报。打断结束后恢复后续导航，不补播错过的路口。
- 如果车机发出了暂停指令，手机也确认同一首歌已暂停，结束后车机会尝试续播。原本手动暂停的歌保持暂停。手机先暂停的音乐由手机决定是否恢复。
- 微信等应用有时会把语音和音乐混在一起传给车机。这时可能听到音乐继续播放，或音乐没声但进度仍在走。建议试听时同时观察歌曲秒数。

### 兼容性和测试范围

在安卓模拟器上，4.3.1 拒绝安装，4.4.2 和 6.0 可以安装但打开时闪退，7.0 可以进入首页。**新版的通话、微信语音、导航和无线重连仍需实车验证。** 114 的实车结论仅适用于当时验证过的车辆和版本。

首次自动检查 3,821 项中通过 3,820 项，仪表屏切换有 1 项失败。该项后续单独复测及扩大范围复测均通过，首次失败原因尚未确认。

[图文教程](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R1/INSTALL.md) · [问题排查](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R1/KNOWN_ISSUES.md) · [下载引擎源码和合包工具](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R1/CarMore-engine-source-V1.2-R1.zip) · [文件校验表](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R1/SHA256SUMS.txt) · [上一版 114](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R43)

源码包包含修改后的 DiPlay 引擎、测试和合包工具。原车机外壳及 CarLife 的完整源码不在其中。GitHub 自动生成的 Source code 文件包含整个仓库快照。
