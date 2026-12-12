# 安装说明（CarMore v1.0）

## 一、准备

- 安卓车机（Android 7.0 及以上；CarLife 功能对更低版本仍沿用外壳的兼容性）
- iPhone（有线 CarPlay；iOS 版本以 DiPlay 0.2.22 的兼容范围为准）
- 若之前装过**原厂签名**的 CarMore（`com.unifiedconnect.app`，签名不是 `CN=CarMore R18`），需要先卸载，因为不同签名的应用不能覆盖安装。

## 二、安装（推荐：单文件版）

1. 把 `apk/CarMore-v1.0-DiPlay-bundled.apk` 拷到车机并安装；
   - 通过 adb：`adb install -r CarMore-v1.0-DiPlay-bundled.apk`
2. 打开 **CarMore**，首页应显示"苹果手机 / 安卓手机"两张卡片；
3. 点 **🍎 苹果手机**：
   - 第一次会提示准备/安装 CarPlay 引擎（引擎已内置于 APK，按系统安装界面点"安装"即可；如系统提示"安装未知应用"，请允许 CarMore）；
   - 安装完成后，**再点一次"苹果手机"**，即进入 DiPlay 引擎界面；
4. 在 DiPlay 里连接 iPhone（USB 线），CarPlay 画面出现后可正常点击；
5. 点 **🤖 安卓手机** 进入 CarLife，与 CarMore 原版一致。

> 若车机上已经装着官方签名的 DiPlay（同包名 `com.shihab.diplay`、不同签名），
> CarMore 会**直接打开已安装的 DiPlay**（CarPlay 同样可用）；想改用本仓库的无图标引擎，
> 先卸载官方 DiPlay 再点"苹果手机"：
> ```bat
> adb uninstall com.shihab.diplay
> ```

## 三、安装（两文件版，便于单独替换引擎）

```bat
adb install -r CarMore-CarPlayEngine-minimal.apk
adb install -r CarMore-v1.0-shell.apk
```
启动顺序：先引擎后外壳；功能与单文件版相同。

## 四、回退

| 现象 | 处理 |
|---|---|
| 点"苹果手机"没反应/提示安装失败 | 手动安装 `CarMore-CarPlayEngine-minimal.apk` 后再点 |
| 安装引擎提示"应用未安装" | 车机上有官方签名 DiPlay：`adb uninstall com.shihab.diplay` 后重试 |
| 点"苹果手机"进入的是有图标的 DiPlay | 正常：说明车机已有官方 DiPlay，可正常使用；要去掉图标需先卸载官方版（见上） |
| CarPlay 卡死/黑屏 | 属 DiPlay 引擎侧问题：在 DiPlay 设置→诊断里导出诊断报告；也可回退为官方 DiPlay 引擎 |
| 想完全回退到原 CarMore | 卸载后安装原版 CarMore 0.2.10（需原厂签名版本，注意原版 CarPlay 问题仍在） |

## 五、已知限制

- CarPlay 引擎（DiPlay 0.2.22）需要 Android 7.0+；
- 建议在 DiPlay 设置里关闭"自动检查更新"（本仓库 APK 为自签名，官方更新包签名不同无法安装）；
- 本版本不修改 CarLife 逻辑；若 CarLife 在特定车型上原本有问题，本版行为与原版一致。
