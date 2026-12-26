# CarMore V1.4（144）

**车机安装只需下载 [CarMore-V1.4-Release.apk](https://github.com/hongyu27/Carmore-Optimized-Version/releases/download/v1.4/CarMore-V1.4-Release.apk)。** 建议使用 Android 7.0 及以上车机。请停车后安装。

## 本版变化

- **CarLife 新增 Wi-Fi 直连。** 蓝牙配对后在车机点「安卓手机 → Wi-Fi 直连」，选择手机并点「开始直连」。手机需支持相应的 CarLife 无线入口，首次连接可能需要解锁、授权或确认邀请。保留原有 USB 和热点接法。
- **常用手机可记住。** 勾选「成功后记住，首页优先连接」并设为默认直连，出画面后下次从首页点「安卓手机」会优先尝试该手机。多部手机切换时会复核连接组和接口。
- **减少部分连接等待。** 在确认蓝牙服务可切换时提前重试。成组后提前检查接口，兼容先回空地址和稍后补发地址的手机。「最近记录」增加空地址次数和窗口恢复耗时。
- **CarPlay 插拔与音乐。** 调整 USB 接管、断线恢复、直连音乐缓冲和接收统计。可设置拔线后是否自动尝试无线连接。

## 升级与核验

沿用正式包名 `com.unifiedconnect.app` 和 R18 签名。同签名 V1.3（124）可选择更新，应用名为 CarMore，关于页显示 V1.4（144）。独立测试应用 CarM-P1 使用另一个包名，会与正式版并存。请先保存旧安装包和记录，系统通常不支持直接降级。

9 组 Java 测试、791 项无线模拟断言、两份 DEX 逐类核验、签名 v1/v2/v3、Android 8.1 验签及对齐检查通过。已核对版本和覆盖安装条件，尚未完成实车安装和各机型连接测试。实际表现与手机系统、车联组件、授权和车机硬件有关。

APK SHA-256 为 `b96af4b294d1cf376b14094953f349815437b1223721a574c8e2436ff2545051`。

[安装教程](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.4/INSTALL.md) · [详细优化](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.4/docs/V1.4/CarMore-144-Optimizations.md) · [停车测试](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.4/docs/V1.4/CarMore-144-Test.md) · [源码与构建](https://github.com/hongyu27/Carmore-Optimized-Version/blob/v1.4/docs/V1.4/BUILD.md)

开发者可下载 CarMore-engine-source-V1.4.zip，另需 V1.3 正式底包。修改版 DiPlay 引擎沿用 GPL-3.0。原车机外壳和 CarLife SDK 归各自权利人所有，请仅在获授权的设备与场景使用。
