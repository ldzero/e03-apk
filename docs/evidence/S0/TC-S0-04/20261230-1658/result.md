# TC-S0-04 日志导出 UI 入口 L1 证据（L3 待设备）

- 时间：2026-12-30 16:58
- 任务：S0-3/S0-4 补齐日志导出 UI 入口（原 `TC-S0-04` L3 导出 BLOCKED）
- 设备：暂无 ADB 设备（L3 真机取证待设备在线）

## 变更

- `card_settings.xml`：“日志诊断/查看”行加 id `log_export_row`，可点击可聚焦（视觉不变）；
- `MainViewBinder`：点击后置后台线程 `e03-log-export` 调用 `AppLog.export()`，主线程按成功/失败 Toast 展示导出路径或 `AppLog.getLastError()` 原因；`activity.isFinishing()` 时丢弃回调；
- `strings.xml`：新增 `toast_log_exported` / `toast_log_export_failed`；
- 未新增权限/依赖/组件；导出目录沿用 `getExternalFilesDir(null)/export/e03-log-<时间>.txt`。

## L1 结果

```bash
bash scripts/build.sh
bash scripts/verify.sh
```

```text
构建完成：dist/e03-app-0.1.0-2e93890.apk（103870 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

## 待设备（L3）

- 安装后点击“设置卡 → 日志诊断”：确认 Toast 显示导出路径、文件生成、`adb pull` 内容含近期日志；
- 模拟导出失败（目录不可写）时 Toast 显示失败原因；
- 导出期间不阻塞主线程（无 ANR）。
