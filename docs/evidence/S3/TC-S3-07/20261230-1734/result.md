# I-016 小工具双形态（1×2 满高 / 1×1 半高可调）L1 证据（L4 待设备）

- 时间：2026-12-30 17:34
- 任务：按 I-016 决议适配 `XCLauncher3` 3 列 × 2 行小工具页，支持 1×2 满高（3 个）与 1×1 半高（6 个，纵向可调高度）
- 设备：暂无 ADB 设备（L4 目检、长按调高刷新待设备）

## 变更

- 尺寸声明 `res/xml/tpms_widget_info.xml`：
  - `minWidth=120dp`、`minHeight=160dp`（默认 1×2 满高，launcher 下取整 → spanX=1/spanY=2）；
  - 新增 `minResizeWidth=120dp`、`minResizeHeight=80dp`、`resizeMode="vertical"`（允许纵向在 1×2 与 1×1 之间调整；minSpan=1×1）；
  - 保持 `widgetCategory="home_screen"`（launcher 仅接受 1/97，1 走标准宿主）、`updatePeriodMillis=0`。
- 布局：
  - 重写 `res/layout/widget_tpms_fuel.xml`（1×2 满高 3:4，约 400×520px 槽位）：竖排，行用 `layout_weight` 撑满；标题 20sp、轮位 15sp、压力 38sp、燃油 19sp、状态 15sp、内边距 20dp；
  - 新增 `res/layout/widget_tpms_fuel_compact.xml`（1×1 半高 3:2，约 400×250px 槽位）：横向紧凑，左侧四轮 2×2、右侧油量/进度/续航/状态；标题 13sp、轮位 11sp、压力 23sp、燃油 14sp、状态 11sp、内边距 12dp；
  - 两个布局共用同一组 view id，供 `WidgetRenderer` 统一绑定。
- 渲染与 Provider：
  - `WidgetRenderer` 新增 `build(context, snapshot, nowMs, unit, compact)` 选择布局；`isCompact(context, appWidgetId)` 读取 `AppWidgetManager.getAppWidgetOptions`（min 优先、缺失取 max；高度 < 宽度判为半高；无 options 默认满高）；
  - `TpmsWidgetProvider.onUpdate`/`REFRESH_WIDGET` 按实例 `isCompact` 选布局；新增 `onAppWidgetOptionsChanged` 在用户调高后按新 options 重渲染缓存；
  - `WidgetPublisher` 推送循环按实例 `isCompact` 选布局。
- S3-6 引导：
  - `strings.xml` 更新车机实际入口文案（长按桌面空白 → 小部件 → 添加小工具 / 小工具页「+」），并说明 3 个 1×2 满高 / 6 个 1×1 半高可调高度；
  - `MainViewBinder.requestAddHomeWidget()`：`requestPinAppWidget` 不可用（本 launcher 未实现）时弹 `AlertDialog` 展示上述引导，而非仅 Toast。
- 文档：SRS/SDD v1.10、KNOWN-LIMITS 第 4 节、I-016 RESOLVED、S3 任务卡/TASKS 同步。

## L1/L2 结果

```bash
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

```text
ALL L2 TESTS PASSED（DriveLockPolicy 65 / TpmsImportPreview 97 / WidgetPublishPolicy 30 等）
构建完成：dist/e03-app-0.1.0-5f1b36b.apk（120642 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名、组件基线通过）
```

## 待设备（L3/L4）

- 小工具页可放 3 个 1×2 满高长条；长按调低到 1×1 后最多放 6 个，布局切换为横向紧凑且不裁剪/不溢出（`TC-S3-07`）；
- 调高/调低触发 `onAppWidgetOptionsChanged` 后 1 次刷新内正确重绘（`TC-S3-02`）；
- 实测槽位像素与字号/内边距匹配（目标约 400×520 / 400×250px，160dpi）；顶栏 `单位 · HH:mm` 不挤压；
- 底部 91px SystemUI 任务栏不遮挡小工具；
- 点击“添加桌面小工具”按钮：pin 不支持时弹引导对话框，文案与 launcher 实际入口一致（`TC-S3-01/06`）。
