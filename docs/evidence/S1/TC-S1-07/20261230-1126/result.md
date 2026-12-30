# TC-S1-07 权限引导

- 结果：PASS（L3 五项检测 + 全部跳转 + 状态刷新；通知使用权/无障碍的实际开启待 S5 对应 Service 声明后复验）
- 执行者：AI（L3，ADB 点击/截图/系统设置查询）
- 时间：2026-12-30 11:26–11:31（车机时间）
- 构建：versionName 0.1.0；commit `5ab4746` + 工作区 Looper 修复
- 设备：领克 E03（Android 10 / API 29）
- 前置：首次安装后五项状态为 1/5 已授权（仅通知权限）
- 步骤：在设置列滚动到“权限引导”卡片，逐项点击“去授权”，检查前台 Activity/对话框、返回后状态刷新与崩溃
- 期望：状态实时刷新；拒绝不崩溃；无网络/悬浮窗权限
- 实际：
  1. **蓝牙与定位权限**：点击“去授权”→ 系统权限请求，授权返回后卡片由“未授权”变“已授权”，计数 `1/5 → 2/5`（`dumpsys package` 确认 `ACCESS_FINE_LOCATION`/`ACCESS_COARSE_LOCATION` `granted=true`；截图 01）
  2. **通知使用权**：点击后跳转 `com.android.settings/.Settings$NotificationAccessSettingsActivity`（截图 02）；返回后仍“未授权”，不崩溃。当前 S1 阶段应用未声明 NotificationListenerService，系统列表暂无可开启项，实际授权待 S5
  3. **无障碍服务**：点击后跳转 `com.android.settings/.Settings$AccessibilitySettingsActivity`（截图 03）；返回后仍“未授权”，不崩溃。无障碍 Service 待 S5 声明后验证实际开启
  4. **电池优化白名单**：点击后弹出系统对话框“要允许应用始终在后台运行吗？”（截图 04）；允许后 `dumpsys deviceidle whitelist` 出现 `user,com.lynkco.e03app,10022`，卡片变“已授权”，计数 `2/5 → 3/5`（截图 05）
  5. **通知权限**：系统默认已授权，卡片显示“已授权”
  - 全程无崩溃、无 ANR；Manifest 未含 INTERNET / SYSTEM_ALERT_WINDOW / PACKAGE_USAGE_STATS
- 证据文件：`shots/01-location-granted-2of5.png`、`shots/02-notification-listener-settings.png`、`shots/03-accessibility-settings.png`、`shots/04-battery-whitelist-dialog.png`、`shots/05-battery-granted-3of5.png`、`ui-perm-status.txt`
- 备注：测试结束后定位权限与电池白名单保持授权状态，卸载时一并清理
