# 提取文件与参考分析说明

本目录保存从 E03 车机只读提取的关键文件与分析输出，供离线开发/反编译使用。

## 目录

- `framework/`
  - `ecarx.adaptapi.jar`：已从 `framework-jars.tar` 解出，包含 `com.ecarx.xui.adaptapi.*`（车控、DIM 等）。
  - `framework-jars.tar`：原始三件套 `ecarx.adaptapi.jar` + `services.jar` + `framework.jar`。
- `launcher/`
  - `XCLauncher3.tar`：`/system/priv-app/XCLauncher3` 完整目录（APK + lib + oat）。
  - `launcher-data.tar`：`ecarx.launcher3` 私有数据（`launcher.db`、`shared_prefs` 等）。
  - `data-ecarx.launcher3.tar`：同 `launcher-data.tar`，来自 next 批次，保留备用。
- `config/`
  - `app_ecarx_policy.xml`：自启动白名单、`brwhitelist`（含 `APPWIDGET_UPDATE/ENABLED/CONFIGURE`）、进程清理参数。
  - `appblocklist.xml`、`ecarx-adaptapi-whitelist.xml`、`framework-sysconfig.xml`。
  - `data-com.ecarx.*.tar`：OEM 应用数据样本。
- `dumps/`
  - `car-service-full.txt`：VHAL 全量属性（用于确认哪些信号未开放）。
  - `package-ecarxcar.txt` / `package-dim.txt` / `package-amap.txt`：包与权限信息。
  - `activity-services.txt`、`window-dumpsys.txt`、`bluetooth-dumpsys.txt`、`service-list.txt` 等。
  - `logcat-full.txt`：开机/策略/OEM 小工具启动日志样本（约 24MB）。
- `reference/`
  - `XCLauncher3-manifest-tree.txt`：HOME Manifest 树。
  - `XCMyCar-manifest-tree.txt` / `XCMyCar-widget-info1x1.txt` / `XCMyCar-widget-info1x2.txt`：OEM 小工具声明样本（`widgetCategory=97`、1×2 为 120dp×160dp）。
  - `launcher-db-widgets.txt`：当前桌面 `favorites` 中的 3 个 1×2 小工具与屏幕列表。

## 未复制的大文件（仍在原始抓包目录）

原始路径：

```text
d:\data\test\聊天记录导出\temp_20261229_01\e03-readonly-probe-v2\e03-system-capture\20261229-170931
```

未复制项：

- `apk/selected-system-apks.tar`（约 1.1GB，含 OEM 系统 APK）
- `apk/autonavi-amap.tar`（约 217MB）
- `next/vendor/*`（约 22MB，vendor 二进制/库）
- `next/data/amap-prefs-db.tar`（约 7MB）
- 完整 `e03-system-capture` 目录（约 1.5GB）

如后续确实需要分析 OEM APK（如 `XCMyCar.apk`、`XSFMediaCenter.apk`、`XCSettings2.apk`）或高德内部实现，再回到原始目录按需提取即可。
