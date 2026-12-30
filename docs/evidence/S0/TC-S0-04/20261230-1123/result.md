# TC-S0-04 日志导出（L3 部分）

- 结果：BLOCKED（L3 导出部分待补；L2 内存/轮转/导出已通过，见 `20261229-2304`）
- 执行者：AI（L3）
- 时间：2026-12-30 11:23（车机时间）
- 构建：commit `5ab4746`
- 设备：领克 E03（Android 10 / API 29）
- 前置：应用已启动并通过 `setprop log.tag.E03 VERBOSE` 无关，直接观察 logcat 与导出目录
- 步骤：
  1. 启动应用产生 D/I/W 日志（logcat 可见 `E03/UI`、`E03/CORE`、`E03/CAR`）
  2. `adb shell ls /sdcard/Android/data/com.lynkco.e03app/files/export`
  3. `adb pull /sdcard/Android/data/com.lynkco.e03app/files/export`；调试包尝试 `run-as` 读取内部 `files/logs/app.log`
- 期望：内存可查看；文件 5MB 轮转；导出路径存在
- 实际：
  - 运行期 logcat 可见 D/I/W/E 四级日志（`E03/CAR`、`E03/CORE`、`E03/UI`），内存环形日志可用
  - `files/export` 目录为空（见 export-list.txt）；`run-as` 不可用（发布构建非 debuggable），内部 `app.log` 未取到
  - 原因：`AppLog.export()` 当前无 UI 入口（S0-3 任务卡设计如此），现场未改代码
- 证据文件：`export-list.txt`
- 备注：按 RUNBOOK 4.1 将该用例标为待补/BLOCKED；文件 5MB 轮转与导出逻辑的桌面 JVM 验证见 `docs/evidence/S0/TC-S0-04/20261229-2304/`
