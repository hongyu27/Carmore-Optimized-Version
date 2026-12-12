# 变更记录

## v1.1-R32（103）— 2026-12-12

- 已用原 R18 证书签名，保留 CarLife 和原包名。新增车机热点及 Wi-Fi 直连使用说明。
- 改进 USB 授权与重试、显示比例、弹窗底框和投屏全屏恢复。
- 增加可选首页蓝牙自动连接，细分无线握手和等待画面的超时提示，支持本地保存与导出会话日志。
- 3,575 项电脑测试通过。103 实车结果待补，详见[修复与验证](docs/R32修复与验证.md)。

## v1.0 — 2026-12-08

首个发布版本（基于 CarMore 0.2.10 外壳 + DiPlay 0.2.22 CarPlay 引擎）。

### 主要变更
- **CarPlay 实现替换**：停用 CarMore 自研 CarPlay 路径，苹果入口改为启动 DiPlay 0.2.22 引擎；
  该引擎在同一车机上实测 CarPlay 显示与点击正常。
- **两个入口保留**：苹果 → DiPlay CarPlay；安卓 → CarLife（CarLife 代码与行为未改）。
- **UI 沿用 CarMore**：首页两张卡片、中文界面、配色与图标不变。
- **单文件安装**：CarPlay 引擎内置 `assets`，首次点击苹果入口自动引导安装（React 态：复用应用自带 FileProvider，`cache/diplay-updates`）。
- **防止旧 CarPlay 干扰**：启动时组件级禁用 CarMore 旧的 `CarPlayHostActivity`，插 USB 不再拉起旧流程。
- **版本号**：`versionName` → `v1.0`，`versionCode` → `100`；应用"关于"页与诊断报告头部同步显示 `v1.0`。
- **签名**：使用 `CN=CarMore R18` 证书重新签名（证书 SHA-256 与包内签名钉一致）。

### 工程
- 主 `classes.dex` 仅在 `UnifiedMainActivity` 等少量类上修改；资源表、二级 dex、native 库保持原样。
- CarPlay 引擎 APK 以官方 0.2.22 为基底，仅移除 `DiPlayActivity` 的 MAIN/LAUNCHER 启动项（其余 359 个条目逐字节一致），重新签名。
