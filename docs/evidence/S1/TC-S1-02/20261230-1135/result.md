# TC-S1-02 断线重连

- 结果：PARTIAL（L3 退避重连与服务停启恢复通过；真实车控链路断开/重启车机后的自动恢复待人工 L4）
- 执行者：AI（L3）
- 时间：2026-12-30 11:19–11:35（车机时间）
- 构建：versionName 0.1.0；commit `5ab4746` + 工作区 Looper 修复
- 设备：领克 E03（Android 10 / API 29），驻车、通电
- 步骤：
  1. 连接失败场景（I-011 修复前）观察退避重连
  2. 通过界面“停止服务”断开数据源，再“启动服务”恢复，观察重连与 UI 恢复
- 期望：退避重连；期间 UI 降级；恢复后自动更新
- 实际：
  - 退避策略：连接失败时按 `1000ms → 2000ms → 4000ms → 8000ms → 16000ms → 30000ms` 逐次退避（`backoff-log.txt`，期间进程不崩溃）
  - 断开与恢复：`AdaptApiClient disconnect` / `CarRepository stop` → UI 降级（`--`、未连接）→ 服务重启后 `Car.create` → `registerConnectWatcher` → `registerFunctionValueWatcher` → `车控连接成功` → `车控已连接`，UI 恢复实时（`stop-start-log.txt`，约 1.2s 内恢复）
- 证据文件：`backoff-log.txt`、`stop-start-log.txt`
- 备注：真实车控服务断线/车机重启（`adb reboot` 或车控服务重启）未执行，需人工 L4 补测（I-007）
