# 0008 油箱容量用户标定优先

- 日期：2026-12-30
- 状态：接受
- 关联：SRS FR-07 / 8.1 / 8.3、SDD 5.6、CONTRACTS §2/§3

## 背景

E03 车机 `ICarInfo.FLT_INFO_FUEL_CAPACITY=2097408` 实测返回 55000 mL（55.0L），而实车油箱标称为 50L。换算公式无误，偏差来自 ROM 标定本身；容量偏大会使油量百分比系统性偏低。旧实现固定 ICarInfo 优先，用户标定值无法生效。

## 决策

- `tank_capacity_l` 默认改为 **50**，允许范围对齐 SRS 为 **40~80L**；
- 新增 `tank_capacity_override`（bool，默认 **true**）：为真时用户标定值优先于 ICarInfo；为假时保持 ICarInfo 优先、读不到回退标定值；
- 百分比使用最终生效容量计算（默认 22L/50L = 44%）；
- 设置页提供「油箱容量标定」开关与 −/+ 调整（40~80L，1L 步进），修改后重置容量缓存立即重算。

## 影响

- `AppPrefs`/`Settings` 新增键与校验范围；`UnitConverter.resolveTankCapacityL` 增加 override 分支；
- `FuelReader` 需要可动态更新标定值与覆盖开关；
- `DEFAULT_TANK_CAPACITY_L` 55 → 50，相关 L2 断言同步更新。

## 被否决的方案

- 继续以 ICarInfo 为准：与实车 50L 不符，用户明确需要可覆盖标定；
- 修改换算公式：55L 是 ROM 标定值，换算无误，改公式无法修正且会引入新偏差。
