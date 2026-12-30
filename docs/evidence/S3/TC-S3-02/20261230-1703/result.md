# S3-3 小工具渲染/Provider L1 证据（L3/L4 待设备）

- 时间：2026-12-30 17:03
- 任务：S3-3 `WidgetRenderer` + `TpmsWidgetProvider` + Manifest receiver + `verify.sh` 组件基线细化
- 设备：暂无 ADB 设备（`TC-S3-01/02/03/04/05/06` 待设备）

## 变更

- 新增 `widget/WidgetRenderer.java`：`build(Context, WidgetSnapshot, nowMs, unit)`
  - 四轮压力走 `UnitConverter.formatPressure`（单位取 `Settings.getTpmsUnit()`；≤0/哨兵显示 `--`）；
  - 油量百分比/进度条/续航走 `UnitConverter`（无效显示 `燃油 --`/`油量 --`/`续航 -- km`）；
  - 状态行走 `WidgetStatusResolver.statusText`（实时/已过期 HH:mm/停车休眠/服务未运行/未连接/暂无数据），非实时全部灰显（文字 `dim`），实时状态行 `accent`；
  - 点击整体 `PendingIntent` → `MainActivity`（`FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE`）。
- 新增 `widget/TpmsWidgetProvider.java`：`onUpdate` 只读 `WidgetStateStoreImpl` 缓存渲染，不启动服务、不做 BLE；`onReceive` 处理 `com.lynkco.e03app.action.REFRESH_WIDGET` 重渲染缓存；`onEnabled` 尝试 `ServiceController.start`，失败只记录。
- `AndroidManifest.xml`：声明 `.widget.TpmsWidgetProvider`（`exported=true`，`APPWIDGET_UPDATE` intent-filter + `@xml/tpms_widget_info` meta-data）；未声明 `BOOT_COMPLETED` 或其它 receiver。
- `scripts/verify.sh`：组件基线改为“禁止 `android.intent.action.BOOT_COMPLETED`；若存在 receiver 则只允许 `TpmsWidgetProvider` 一个且必须含 `APPWIDGET_UPDATE`”；其余基线不变。
- `widget_tpms_fuel.xml` 根节点增加 `widget_root` id；`strings.xml` 新增小工具格式化文案。
- 未新增权限/依赖/组件；`WidgetPublisher`（S3-4 接线）尚未实现。

## L1/L2 结果

```bash
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

```text
ALL L2 TESTS PASSED
构建完成：dist/e03-app-0.1.0-7eec229.apk（112290 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名、组件基线通过）
```

## 待设备（L3/L4）

- 添加小工具（`TC-S3-01`）、`dumpsys appwidget` 可见 `TpmsWidgetProvider`；
- 缓存写入后刷新、无缓存/未配对显示 `--` 与状态行（`TC-S3-02/05`）；
- 过期/停车休眠灰显（`TC-S3-04`）、重启保留（`TC-S3-03`）、点击打开主界面无 ANR（`TC-S3-06`）；
- 1×2 目检与占位预览图替换（`TC-S3-07`）。
