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

## 完整原始抓包（GitHub Release 附件）

本目录只保留关键子集；原始抓包目录（111 文件、约 1.4GB）已打包为单个 tar 并上传到 GitHub Release 附件：

- Release：https://github.com/ldzero/e03-apk/releases/tag/capture-20261229-170931
- 附件：`e03-system-capture-20261229-170931.tar`（1,469,390,336 字节，1.4GB）
- 直链：https://github.com/ldzero/e03-apk/releases/download/capture-20261229-170931/e03-system-capture-20261229-170931.tar
- SHA256：`83d48da2a6267cde15c6b6fa3c386adbf2a3c0e25f02a6b0193d6e04aaffa028`
- 打包命令：`tar -cf e03-system-capture-20261229-170931.tar -C <e03-system-capture> 20261229-170931`

原始抓包目录（打包来源，仍在本地）：

```text
d:\data\test\聊天记录导出\temp_20261229_01\e03-readonly-probe-v2\e03-system-capture\20261229-170931
```

其中未放入本目录的大文件（均在 Release 附件内）：

- `apk/selected-system-apks.tar`（约 1.08GB，含 OEM 系统 APK）
- `apk/autonavi-amap.tar`（约 207MB）
- `next/vendor/*`（约 22MB，vendor 二进制/库）
- `next/data/amap-prefs-db.tar`（约 7MB）

> 单文件超过 GitHub 普通仓库 100MB 上限，故走 Release 附件而非 Git/LFS；本地 tar 打包件位于 `dist/release/e03-system-capture-20261229-170931.tar`。
