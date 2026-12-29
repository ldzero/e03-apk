# 0004 TPMS 协议抽象与 Mock 边界

- 日期：2026-12-29
- 状态：接受
- 关联：SRS FR-09/FR-20、SDD 5.7

## 背景

真实 TPMS 的 Service/Characteristic UUID、广播/通知格式尚未取得；4 路 GATT 容量未验证。

## 决策

- `TpmsProtocol` 抽象协议解析；`TpmsManager` 负责调度；
- 正式包在协议未确认时显示“未接入”，不启用 Mock；
- Mock 仅 debug 构建，UI 明确标注“模拟数据”；
- 配对（扫描/绑定）与数据连接分离。

## 影响

S2 可先完成配对 UI 与缓存链路；S4 再接真实协议。

## 被否决

- 猜测 UUID/格式并写入正式包；
- 用模拟数据冒充真实胎压。
