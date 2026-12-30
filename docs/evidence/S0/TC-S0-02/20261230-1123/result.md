# TC-S0-02 安装与启动

- 结果：PASS
- 执行者：AI（L3）
- 时间：2026-12-30 11:23（车机时间）
- 构建：versionName 0.1.0；commit `5ab4746` + 工作区 `AdaptApiClient` Looper 修复（dirty_files=1），APK md5 `ccd69b449e44ed705d4a9b9681c0490f`
- 设备：领克 E03（model `Lynk & Co`，Android 10 / API 29，1280×720），序列号 `1EC8DD8A702`
- 前置：车机首次安装（安装前 `pm list packages | grep e03app` 为空）；驻车、通电、屏幕解锁、USB 调试已授权；无旧包冲突
- 步骤：
  1. `adb install -r dist/e03-app-0.1.0-5ab4746.apk`
  2. `adb shell am start -W -n com.lynkco.e03app/.MainActivity`
  3. 静置 8s 后截图并抓取 logcat 与 crash buffer
- 期望：安装成功；主界面显示；无 `AndroidRuntime` 崩溃
- 实际：
  - 安装输出 `Success`（见 install.txt，自动重试分支未触发）
  - 启动 `Status: ok`，`LaunchState: COLD`，`TotalTime: 488ms`
  - 主界面完整显示（截图），`mCurrentFocus=com.lynkco.e03app/com.lynkco.e03app.MainActivity`
  - logcat 与 crash buffer 无 `FATAL EXCEPTION`；进程全程存活
- 证据文件：`install.txt`、`start.txt`、`verify.txt`、`env.txt`、`shots/01-main.png`、`dumpsys/activity.txt`、`dumpsys/window.txt`、`logcat/crash-buffer.txt`
- 备注：
  - 本轮为修复 Looper 后的覆盖安装（同签名 `-r`），首次冷安装/启动证据见 `build/device-accept/s0-s1-run1`
  - 修复提交 `4b529b4` 干净构建的卸载后全新安装/冷启动复验见 `docs/evidence/S1/TC-S1-01/20261230-1141/`（`Performing Streamed Install Success`、`Status: ok`、477ms）
