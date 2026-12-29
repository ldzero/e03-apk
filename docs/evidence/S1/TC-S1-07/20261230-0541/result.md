# TC-S1-07 权限引导

- 结果：PARTIAL（L1 构建/L2 通过；L3 截图、系统页跳转与授权后刷新待设备）
- 执行者：AI
- 时间：2026-12-30 05:41
- 父提交：`dc42cb9`
- 已执行：
  - `bash scripts/build.sh` -> 成功
  - `bash scripts/verify.sh` -> `VERIFY PASS`（权限白名单保持 S0 7 项，无新增敏感权限）
  - `bash scripts/test.sh` -> `ALL L2 TESTS PASSED`（11 用例）
- 实现核对：
  - `PermissionGuide` 检测五项状态：蓝牙/定位（FINE_LOCATION）、通知使用权（enabled_notification_listeners）、无障碍（ENABLED_ACCESSIBILITY_SERVICES）、电池优化白名单（PowerManager）、通知（NotificationManager）
  - 对应跳转：定位运行时申请/应用详情、通知使用权设置、无障碍设置、电池优化请求/列表、应用通知设置；每次跳转均做 `resolveActivity` 检查并保留备用入口
  - `PermissionCardView` 展示名称、状态（已授权/未授权/不可用）、用途、操作按钮（触控高度 ≥48dp）与手动路径；跳转失败显示“手动路径：...”
  - `MainActivity.onResume` 与 `onRequestPermissionsResult` 刷新权限卡；拒绝授权不回崩溃
  - 未请求网络、悬浮窗、使用情况权限；Manifest 无需新增权限
- 待设备补证（L3）：
  - 五项逐项点击跳转截图、系统页返回后状态更新、拒绝定位权限后无崩溃
  - 授权后状态由“未授权”变“已授权”
- 证据文件：`build-output.txt`、`verify-output.txt`、`test-output.txt`
