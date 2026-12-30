# S3-2 小工具 1×2 布局 L1 证据（L4 目检待设备）

- 时间：2026-12-30 17:01
- 任务：S3-2 `widget_tpms_fuel.xml` + `tpms_widget_info.xml` 1×2 布局
- 设备：暂无 ADB 设备（`TC-S3-07` 120×160dp 目检待设备）

## 变更

- 新增 `res/layout/widget_tpms_fuel.xml`：仅使用 RemoteViews 支持的 `LinearLayout`/`TextView`/`ProgressBar`；顶栏“领克 03 · 时间占位”、四轮 2×2 区域（`widget_fl_value/fr/rl/rr`）、燃油百分比与续航行（`widget_fuel_percent`/`widget_fuel_range`）、油量进度条（`widget_fuel_progress`）、状态行（`widget_status`）；
- 新增 `res/xml/tpms_widget_info.xml`：`minWidth=120dp`、`minHeight=160dp`、`initialLayout=@layout/widget_tpms_fuel`、`resizeMode=none`、`widgetCategory=home_screen`、`updatePeriodMillis=0`（刷新由前台服务推送，不依赖周期唤醒）；`previewImage` 暂用本地占位 drawable；
- 新增 `res/drawable/widget_preview.xml`（本地 shape 占位，正式视觉待 L4 目检后替换）；
- `strings.xml` 新增小工具占位字符串（`widget_title`、`widget_time_placeholder`、`widget_fuel_percent_placeholder`、`widget_fuel_range_placeholder`、`widget_status_placeholder`）；
- 未注册 Provider/Receiver（S3-3），未新增权限/依赖/组件。

## L1 结果

```bash
bash scripts/build.sh
bash scripts/verify.sh
```

```text
构建完成：dist/e03-app-0.1.0-914e61a.apk（112290 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

## 待设备（L4，`TC-S3-07`）

- 添加到桌面后 1×2 空位可放置；120×160dp 内四轮/油量/续航/状态不溢出、不裁剪；
- 字号与进度条视觉对照设计稿；`previewImage` 占位图待替换为正式视觉图。
