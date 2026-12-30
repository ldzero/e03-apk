# TC-S1-08 过期/空态

- 结果：PASS（真机降级由“停止服务”触发；连接存活但信号超过 120s 的 STALE 态由 L2 `FreshnessTests` 覆盖，未在真机单独触发）
- 执行者：AI（L3）
- 时间：2026-12-30 11:32–11:36（车机时间）
- 构建：versionName 0.1.0；commit `5ab4746` + 工作区 Looper 修复
- 设备：领克 E03（Android 10 / API 29），驻车、通电
- 前置：主界面已连接并显示实时数据（22.0 L / 55.0 L / 舒适）
- 步骤：
  1. 点击“停止服务”（11:32:42）
  2. 保持降级 120s，11:34:42（停止后恰好 120s）截图与导出 UI 文本
  3. 点击“启动服务”，等待 4s 后截图与抓日志
  4. 补充一轮 stop/start 循环采集完整日志（11:35:25 停止 → 11:35:30 启动）
- 期望：灰显 + 时间；恢复后回实时；无 0 冒充
- 实际：
  - 停止后立即降级：顶栏“未连接 / 服务未运行”，车辆卡片“服务未运行”，模式“未知”，车速 `-- km/h`，油量/续航/油箱全部 `--`，保留 `数据更新 11:32:42` 与“重试”按钮（截图 01、`ui-stopped.txt`）
  - 120s 后状态保持，无 `0 L`/`0 km` 冒充有效值（截图 02、`ui-stale.txt`）
  - 点击“启动服务”后：`CoreService onCreate → started in foreground`、`CarRepository start`、`车控连接成功`、`车控已连接`，UI 恢复“已连接 / 实时”，油量 `22.0 L`、续航 `-- km`、模式“舒适”（截图 03、`ui-recovered.txt`）
  - 第二轮 stop/start 同样恢复（截图 04/05）；日志见 `logcat.txt`
  - 全程无崩溃、无 ANR
- 证据文件：`shots/01-stopped.png`、`shots/02-stale-at-120s.png`、`shots/03-recovered.png`、`shots/04-stopped-cycle2.png`、`shots/05-recovered-cycle2.png`、`ui-stopped.txt`、`ui-stale.txt`、`ui-recovered.txt`、`logcat.txt`
- 备注：停止服务会同时断开 `AdaptApiClient`（`AdaptApiClient disconnect`）并停止轮询；恢复时重新 `Car.create/connect` 成功
