# S3-6 重启保留/重装引导/点击打开 L1 证据（L4 待设备）

- 时间：2026-12-30 17:11
- 任务：S3-6 小工具体验闭环（重启保留状态修正、重装/清数据后添加引导、点击打开确认、压力单位展示补齐）
- 设备：暂无 ADB 设备（`TC-S3-03` 重启保留、`TC-S3-06` 点击打开、`TC-S3-01` 添加待设备/人）

## 变更

- **重启保留（状态真实性）**：
  - `CoreService` 增加进程内静态 `isRunning()`（`onCreate` 置 true、`onDestroy` 置 false）；
  - `TpmsWidgetProvider.renderAll` 读取缓存后，若缓存 `serviceAlive=true` 但当前进程 `CoreService` 未运行（重启/进程重建场景），先将缓存修正为 `markServiceAlive(false)` 再渲染，避免把上次会话的“实时”错误展示；重启后显示“服务未运行/未连接”等灰显状态，服务启动后由 `WidgetPublisher.onServiceAlive(true)` 恢复。
  - 小工具实例与绑定关系由系统 Launcher/AppWidgetHost 在重启后保留（Provider 已在 Manifest 声明，缓存存于 SharedPreferences）；未注册 `BOOT_COMPLETED`。
- **重装/清数据引导**：
  - `card_settings.xml` 新增“桌面小工具”区块：说明文案（重装/清数据后需重新添加；长按桌面 → 小工具 → 选择「E03 车机助手」）+ “添加桌面小工具”按钮（`add_widget_button`）；
  - `MainViewBinder.requestAddHomeWidget()`：优先 `AppWidgetManager.requestPinAppWidget`（API 26+，先检查 `isRequestPinAppWidgetSupported()`），成功提示“请在桌面确认添加小工具”；不支持或失败时 Toast 手动添加路径；异常仅记录；
  - 设置卡在行车锁定时被 `LockMaskView` 覆盖，引导入口同样受锁定保护。
- **点击打开（复核）**：`WidgetRenderer` 已用 `PendingIntent.getActivity(..., FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE)` 指向 `MainActivity`（`NEW_TASK | CLEAR_TOP`），本次未改动。
- **FR-11 规则 4 补齐（含单位）**：小工具顶栏右侧由 `HH:mm` 改为 `单位 · HH:mm`（如 `bar · 14:26`；单位取 `Settings.getTpmsUnit()`，支持 bar/psi/kPa）。
- 未新增权限/依赖/组件；无 lambda；`verify.sh` 组件基线不变。

## L1/L2 结果

```bash
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

```text
ALL L2 TESTS PASSED（WidgetPublishPolicyTests: 30 assertions passed 等）
构建完成：dist/e03-app-0.1.0-a5457a9.apk（120557 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名、组件基线通过）
```

## 待设备（L3/L4）

- `TC-S3-03` 重启车机：小工具仍在；服务未启动时显示“服务未运行”（灰显），启动服务并连接后数据恢复；
- `TC-S3-01`/重装引导：清除数据/重装后设置卡显示引导；点击“添加桌面小工具”验证桌面固定弹窗或手动路径 Toast；
- `TC-S3-06` 点击小工具打开主界面、无 ANR；
- 设置不同压力单位后小工具顶栏显示对应单位标签。
