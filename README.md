# CarMore 优化版 · v1.1-R32（103）

CarMore 把 iPhone 的 CarPlay 和安卓手机的 CarLife 放在同一个车机首页。iPhone 可以插线，也可以通过车机热点或 Wi-Fi 直连投屏。插线时优先走 USB。

**[下载已签名的车机安装包](https://github.com/hongyu27/Carmore-Optimized-Version/raw/refs/tags/v1.1-R32/delivery/CarMore-v1.1-R32-Release.apk)** · [全部下载文件](https://github.com/hongyu27/Carmore-Optimized-Version/releases/tag/v1.1-R32) · [安装与使用](INSTALL.md) · [文件用途](delivery/README.md)

> R32 供停车试装。CarPlay 建议使用 Android 7.0 及以上车机。3,575 项电脑测试通过，尚未在 B9560 上完成 103 版实车复测。请先保留可用的旧安装包。

## 第一次用

1. 把下载的 APK 复制到 U 盘，停车后在车机文件管理器中打开，按提示安装。已装同签名 102 的车机可直接尝试覆盖。
2. iPhone 用户先用数据线接车机 USB 数据口，解锁手机，点「苹果手机」，按提示授权。安卓用户先在手机上打开 CarLife，再点「安卓手机」。
3. 想改用无线 CarPlay，先拔线，在车机系统配对蓝牙，再到「设置 → 无线 CarPlay」选择首选手机和连接方式。[查看两种无线方式的具体步骤](INSTALL.md#无线-carplay)

## R32 有哪些变化

| 使用场景 | 本次改动 |
| --- | --- |
| 插线没有弹窗 | 分开处理已经授权、等待、拒绝和超时。系统已授权时可以直接连接。 |
| 调大文字后画面模糊 | 调整传给 iPhone 的屏幕尺寸，保留同档视频像素。彻底断开再连后生效。 |
| 弹窗有两层框、顶栏挡住画面 | 统一弹窗底框，投屏回到前台或关掉弹窗后重新请求全屏。 |
| 无线连接卡住 | 分阶段记录蓝牙、网络和首帧等待，增加超时提示，可选首页蓝牙自动连接。 |

[停车复测清单](docs/R32停车复测清单.md) · [验证范围及已知限制](docs/R32修复与验证.md) · [更新历史](CHANGELOG.md)

## 维护与许可

新云环境请从 **main** 读取[项目交接单](项目交接单.md)。[R32 引擎源码](https://github.com/hongyu27/Carmore-Optimized-Version/raw/refs/tags/v1.1-R32/delivery/CarMore-engine-source-R32.zip)含工程和合包脚本，重新制作安装包请看[构建与签名](docs/R32构建与签名.md)。仓库 `apk/` 保留的是 [v1.0 历史版本](INSTALL-v1.0.md)。

项目脚本和文档采用 MIT 许可，CarPlay 引擎基于 [DiPlay](https://github.com/shihabal3amri/DiPlay)（GPL-3.0）。CarMore 外壳和 CarLife SDK 归各自权利人所有，仅供获授权的设备与场景使用。项目与 Apple、百度、比亚迪及 DiPlay 官方无隶属关系。详见 [NOTICE.md](NOTICE.md)。
