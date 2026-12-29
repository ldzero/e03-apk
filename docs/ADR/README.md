# 架构决策记录（ADR）

> 记录已定决策，防止反复推翻。新增决策用 `NNNN-短名.md`，状态 `提议/接受/废弃/替代`。
> 模板见文末。

## 索引

| 编号 | 决策 | 状态 |
|---|---|---|
| [0001](0001-three-drive-modes.md) | 只支持经济/舒适/运动三种驾驶模式 | 接受 |
| [0002](0002-speed-based-parking.md) | 用车速≈0 判定驻车，不用挡位 | 接受 |
| [0003](0003-safety-boundaries.md) | 不写车窗、不做默认悬浮窗、无 INTERNET | 接受 |
| [0004](0004-tpms-abstraction.md) | TPMS 协议抽象，Mock 仅 debug | 接受 |
| [0005](0005-low-power-deferred.md) | 低功耗策略待实车测试后补充 | 接受 |
| [0006](0006-tools-excluded.md) | 工具链移出 Git，离线分发 | 接受 |

## 模板

```markdown
# NNNN 标题

- 日期：
- 状态：提议 | 接受 | 废弃 | 替代
- 关联：SRS FR-xx / SDD 章节 / ISSUE

## 背景
## 决策
## 影响
## 被否决的方案
```
