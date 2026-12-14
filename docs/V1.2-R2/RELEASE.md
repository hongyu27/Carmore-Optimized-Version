## [下载 CarMore V1.2 R2（116）车机安装包](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R2/CarMore-V1.2-R2-Release.apk)

**这版重点解决选了安卓手机，重开应用却又退回首页的问题。** 从 115 升级时可以直接覆盖安装，原来的启动选项和配对记录可以保留。建议使用安卓 7.0 及以上车机，请停车后操作。

### 这次改了什么

- **记住启动选择。** 在「设置 → 启动时进入」选择首页、苹果手机或安卓手机。车机保存成功后才会关闭选择框。关闭应用再打开，仍按上次选项进入。
- **安卓页面不再抢先打开。** 先等 CarLife 连接服务准备好，再由首页打开安卓页面。点「切换手机」回到首页后会留在首页，下次启动的选择不变。
- **两部手机同时上车时，优先准备你选的那一部。** 选安卓时，CarMore 会拦住苹果端自动切网、蓝牙自动跳转和 USB 自动进入。已经打开的热点会保留。选苹果时，仍按原设置优先使用有线连接或准备无线连接。
- **切换手机时先释放旧连接。** 苹果投屏在后台保持时，点安卓会先等苹果端释放。等不到确认就留在首页提示重试，迟到的回复不会把页面拉走。

沿用 115 的导航音量六档设置、通话和语音处理，保留无线 CarPlay 音乐通道、蓝牙握手重连、原版 CarLife 和原 APK 签名。**本次没有更换 CarLife USB 通信程序。**

### 验证情况和使用提醒

- 车主复测确认 **116 的 CarLife USB 直连正常**。安卓 7 模拟器验证了从 115 覆盖安装、彻底关闭后手动重开、三种启动选择和返回首页。自动化测试 3,852 项通过。
- 「启动时进入」管的是打开 CarMore 后先去哪里。上电自启、USB 选择框和网络权限仍由车机系统控制。第一次使用请按提示授权。
- 双手机同时到达、不同车机的热点与蓝牙重连、休眠唤醒、语音打断后的音乐恢复仍需按车型实测。部分老车机即使能安装，也可能因系统或图形支持不足而闪退。

[安装和设置](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R2/INSTALL.md) · [问题排查](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R2/KNOWN_ISSUES.md) · [上一版 115](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.2-R1)

### 源码和校验

[116 引擎源码、测试及合包工具](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R2/CarMore-engine-source-V1.2-R2.zip) · [SHA-256 校验表](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.2-R2/SHA256SUMS.txt) · [复现步骤](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.2-R2/docs/V1.2-R2/BUILD.md)

要完整复现，请下载本页 GitHub 自动生成的 **Source code (zip)** 或检出 `v1.2-R2`。仓库快照包含 116 源码包、[103 原底包及参考引擎](https://github.com/hongyu27/Carmore-Optimized-Version/tree/v1.2-R2/delivery)和复现脚本。原车机外壳、CarLife 沿用底包，未提供它们的完整源码。可核对全部 1,273 个非签名文件。公开资料不含 APK 签名私钥或口令。
