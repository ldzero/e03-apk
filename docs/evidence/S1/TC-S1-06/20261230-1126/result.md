# TC-S1-06 续航 0 处理

- 结果：PASS
- 执行者：AI（L3/L4 只读观察）
- 时间：2026-12-30 11:36（车机时间）
- 构建：versionName 0.1.0；commit `5ab4746` + 工作区 Looper 修复
- 设备：领克 E03（Android 10 / API 29），驻车、通电
- 前置：续航原始读数为 `0`，油量读数 `22.0 L`（>5L）
- 步骤：车辆信号激活后打开主界面，观察续航显示与日志
- 期望：显示 `--`，不显示 `0 km`
- 实际：
  - 日志每秒记录：`续航原始值为 0 且油量=22.0L，按不可用处理`（`FuelReader`）
  - UI 显示 `续航 -- km`（截图），未出现 `0 km`
  - 油量与容量仍正常显示 `22.0 L` / `55.0 L`，未被续航 0 连带隐藏
- 证据文件：`screenshot-live.png`、`logcat-range.txt`
- 备注：与 `UnitConverter.normalizeRangeKm` 的 L2 用例一致（见 `docs/evidence/S1/TC-S1-05/20261230-0538/`）
