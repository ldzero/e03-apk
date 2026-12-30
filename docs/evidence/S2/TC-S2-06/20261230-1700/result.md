# S2-4 快速配对 UI（TpmsPairingController）L1 证据（L3/L4 待设备）

- 时间：2026-12-30 17:00
- 范围：快速设置入口 → `ACTION_OPEN_DOCUMENT` → ≤64KB 读取 → 解析校验 → 预览对话框 → 确认原子应用 → 审计与配置副本
- 设备：暂无 ADB 设备（L3/L4 待设备）

## 变更

- 新增 `tpms/TpmsPairingController.java`（Android 侧流程编排）：
  - `importConfig(uri, callback)`：后台线程 `e03-tpms-import` 用 `ContentResolver.openInputStream` 读取上限 `MAX_BYTES+1`（超限由 `TpmsConfigImporter` 返回 `too_large`），解析失败/IO 失败主线程 `onRejected(具体原因)`，成功 `onPreview(TpmsImportPreview)`；
  - `confirmImport(preview, speedKph, callback)`：后台线程 `e03-tpms-apply` 调 `TpmsImportPreview.confirm`（驻车门禁 + 原子应用），补耗时并输出 `AUDIT_PAIR ...` 审计日志；成功时保存 `getFilesDir()/tpms/imported-config.json` 副本；主线程 `onResult(audit)`。
- `TpmsImportPreview` 暴露 `rawJson`（仅用于诊断副本，不写日志）；`TpmsPairingAudit` 增加 `withElapsedMs`。
- `card_settings.xml`：`pairing_source_value` 展示来源/绑定轮数；`quick_pairing_row` 可点击（手动配对行保持不可点击，S2-5 后置）。
- `MainActivity.onActivityResult` 转发快速配置 URI；`MainViewBinder`：
  - 点击快速设置先按 `DriveLockPolicy` 锁定判定（非驻车拒绝并 Toast 锁定文案）；驻车打开 `ACTION_OPEN_DOCUMENT`（`application/json`/`text/plain`，无新权限）；
  - 预览对话框（框架 `AlertDialog`，无 AndroidX）：轮位/名称/MAC/协议/回退标记 + 中文警告；“应用”再次做锁定判定后确认；
  - 结果 Toast：已应用 N 轮 / 请停车后操作 / 保存失败原绑定未改变；刷新来源摘要。
- 未新增权限/依赖/组件；正式包无 Mock。

## L1/L2 结果

```bash
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

```text
TpmsImportPreviewTests: 97 assertions passed（其余 L2 同前，ALL L2 TESTS PASSED）
构建完成：dist/e03-app-0.1.0-2f0850d.apk（107966 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

## 待设备（L3/L4，`TC-S2-06/07/09/10`）

- 合法 4 轮 JSON：选择文件 → 预览显示 4 行 → 应用 → 四轮绑定生效、来源=quick、重启保留；
- 非法配置（坏 JSON/重复 MAC/非法轮位/>64KB）：拒绝 Toast 具体原因、原绑定不变；
- 覆盖已有轮位二次确认与重复 MAC 校验（不合法配置由 `TpmsConfigImporter` 拒绝）；
- `AUDIT_PAIR` 日志字段完整、`getFilesDir()/tpms/imported-config.json` 生成；
- 行驶中（含 1.0/不可读）点击快速设置被锁定拒绝；`TC-S2-08` 真实传感器绑定随 S4 后置。
