# E03 APK DevKit

Lynk & Co E03 车机第三方 APK 开发资料包。包含开发指南、离线构建工具、从车机提取的关键系统文件、以及已真机验证的探针 v9 参考工程。

## 快速入口

- 主开发指南：[docs/E03-APK-开发指南.md](docs/E03-APK-开发指南.md)
- 历史浮窗探针指导：[docs/legacy-E03-浮窗探针APK-开发指导.md](docs/legacy-E03-浮窗探针APK-开发指导.md)
- 提取文件说明：[extracted/README.md](extracted/README.md)
- 参考探针工程：[reference/probe-v9/](reference/probe-v9/)

## 加载环境

PowerShell：

```powershell
. D:\E03-APK-DevKit\env.ps1
```

Git Bash / MSYS：

```bash
source /d/E03-APK-DevKit/env.sh
```

## 工具链

| 工具 | 路径 |
|---|---|
| JDK 24.0.2（javac/java/keytool） | `tools/jdk/bin` |
| aapt2 / zipalign / dexdump | `tools/android-sdk/build-tools/android-10` |
| dx.jar / apksigner.jar | `tools/android-sdk/build-tools/android-10/lib` |
| android.jar (API 29) | `tools/android-sdk/platforms/android-10/android.jar` |
| adb | `tools/android-sdk/platform-tools/adb.exe` |
| Python 3 | `D:\Programs\Python\Python38\python.exe`（外部依赖，未打包） |

> `tools/` 已随仓库分发（2026-12-30 起纳入 Git，约 305MB），`git clone` 后无需另行恢复工具链；`extracted/` 为从车机只读提取的文件，同样随仓库分发。

## 已验证的关键结论（先看这些，少走弯路）

- 驾驶模式 `func=570491136`（经济 570491137 / 舒适 570491138 / 运动 570491139）、自动启停 `func=537002240`：普通第三方签名 APK 可读、可写、可监听。
- 驾驶模式回调 value 混合 0/1 与模式 ID，必须回调后用 `getFunctionValue` 复核。
- `BOOT_COMPLETED` 被 E03 策略拦截；自启动用通知监听 / 无障碍 / JobScheduler + 前台服务。
- 转速、水温、油耗、挡位、油门深度等信号车机未向第三方开放，不要浪费时间。
- 剩余油量可读（mL，实测 22.0L/55L）；BLE 扫描可用，但具体 TPMS 的 4 路 GATT/解析尚未闭环，需真实传感器复测。
- 桌面小工具：标准 `AppWidgetProvider` + `widgetCategory="home_screen"` 可手动添加到 HOME；不能改系统预置默认布局；小工具只做展示，实时数据由 APK 前台服务推送。
- 不 root、不改系统分区、不需要 platform 签名、不申请网络权限。
