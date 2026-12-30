# TC-S2-03 行车禁止模式写入

- 结果：BLOCKED（安全规则禁止行驶中写入测试，未在行驶状态执行）
- 执行者：AI（L2 覆盖）/ 待人工（真车行驶拒绝）
- 时间：2026-12-30
- 构建：`6c03537` / `617cde6`
- 设备：领克 E03（Android 10 / API 29）
- 前置：驻车
- 步骤（未执行）：车速 >1 km/h 时触发记忆/点击模式
- 期望：不写入；UI 提示停车；日志 `notParked`
- 实际：
  - 按 `RUNBOOK.md` “不做行驶中的驾驶模式写入测试”，未执行真车行驶场景
  - 驻车判定逻辑由 `DriveModeGuard.isParked`（车速 <1 km/h；不可读/NaN/负值拒绝）实现，`DriveModeGuardTests` 覆盖 `notParked` 拒绝
  - UI 预检查：`MainViewBinder.onModeButtonClicked` 在 `!isParked` 时提示 `请停车后切换` 且不调用写入；`CarSession` 写入也会二次校验
- 证据文件：L2 见 `docs/evidence/S2/L2/20261230-0900/`；UI 代码见 `MainViewBinder`
- 备注：真车行驶拒绝待人工在安全场地验证，记入 I-007
