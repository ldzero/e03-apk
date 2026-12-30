# TC-S0-05 前台服务

- 结果：PASS
- 执行者：AI（L3）
- 时间：2026-12-30 11:23（车机时间）
- 构建：commit `5ab4746` + 工作区 Looper 修复，APK md5 `ccd69b449e44ed705d4a9b9681c0490f`
- 设备：领克 E03（Android 10 / API 29）
- 前置：主界面启动后自动拉起 `CoreService`
- 步骤：`am start` 启动主界面 → 等待 ≥5s → `dumpsys activity services com.lynkco.e03app`、`dumpsys notification --noredact`
- 期望：`startForeground` 成功；常驻通知存在；`dumpsys` 可见
- 实际：
  - 日志：`CoreService onCreate` → `CoreService started in foreground`（11:23:17.842）
  - `dumpsys activity services`：`CoreService` 存在，`isForeground=true foregroundId=1001`
  - 通知：`pkg=com.lynkco.e03app id=1001 channel=e03_core`，`flags=0x6a`，标题 `E03 车机助手`、正文 `核心服务运行中`，类别 `service`
  - 通知通道 `e03_core` 已创建（`mImportance=LOW`）
  - 截图见 `shots/02-service.png`
- 证据文件：`dumpsys-service.txt`、`dumpsys-notification.txt`、`shots/02-service.png`
- 备注：截图中顶栏显示“服务运行中”，与 dumpsys 一致；修复提交 `4b529b4` 干净构建复验（run3）同样通过
