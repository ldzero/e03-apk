# TC-S0-05 前台服务与常驻通知

- 结果：PARTIAL（静态构建/L2 通过；ADB L3 待设备）
- 执行者：AI（L1/L2）
- 时间：2026-12-30 03:06
- 构建：versionName 0.1.0 / versionCode 1（父提交 82bb566 + S0-4 工作区）
- 设备：无已连接 ADB 设备（见 `adb-devices.txt`）
- 前置：`NotificationHelper`、`CoreService`、`ServiceController` 已实现；Manifest 中 `CoreService` exported=false
- 已执行步骤：
  - `bash scripts/build.sh` -> 成功
  - `bash scripts/verify.sh` -> `VERIFY PASS`（含无 lambda、无 AndroidX、签名、权限白名单）
  - `bash scripts/test.sh` -> `ALL L2 TESTS PASSED`
  - 检查 `adb devices` -> 无设备
- 待设备在线后执行的 L3 步骤（S0-6 补证）：
  1. `adb install -r dist/e03-app-0.1.0-<sha>.apk`
  2. `adb shell am start-foreground-service -n com.lynkco.e03app/.core.CoreService`
  3. `adb shell dumpsys activity services com.lynkco.e03app` 确认 `isForeground=true`
  4. `adb shell dumpsys notification --noredact` 确认通道 `e03_core`、重要性 LOW、通知 ID 1001 常驻
  5. `adb logcat` 确认 `E03/CORE` 启动日志与 5 秒内 `startForeground`
  6. 重复执行 start 命令确认幂等；`adb shell am stopservice` 后确认通知消失
- 证据文件：`build-output.txt`、`verify-output.txt`、`test-output.txt`、`adb-devices.txt`、`manifest-tree.txt`
- 备注：未将 L3 标为通过；无设备是当前唯一阻塞
