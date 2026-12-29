# 任务板（TASKS）

> 一次只做一个任务。任务卡在 `docs/tasks/Sx.md`，验收用例在 `docs/testcases/Sx.md`。
> 状态：`TODO` / `DOING` / `BLOCKED` / `DONE`
> 最后更新：2026-12-29

## 1. 阶段总览

| 阶段 | 内容 | 卡片 | 测试 | 状态 |
|---|---|---|---|---|
| S0 | 工程骨架、构建、日志、服务空壳、静态主界面 | [tasks/S0.md](tasks/S0.md) | [testcases/S0.md](testcases/S0.md) | TODO |
| S1 | 主界面只读：车控、模式/ISS、油量/续航、权限引导 | [tasks/S1.md](tasks/S1.md) | [testcases/S1.md](testcases/S1.md) | TODO |
| S2 | 主界面控制：模式记忆、ISS 守护、快速/手动配对 | 阶段启动时按模板细化 | [testcases/S2.md](testcases/S2.md) | TODO |
| S3 | 1×2 桌面小工具 | 阶段启动时按模板细化 | [testcases/S3.md](testcases/S3.md) | TODO |
| S4 | TPMS 真实协议闭环（低功耗策略待测试后补充） | 阶段启动时按模板细化 | [testcases/S4.md](testcases/S4.md) | TODO |
| S5 | 自启动、保活、全量验收、发布 | 阶段启动时按模板细化 | [testcases/S5.md](testcases/S5.md) | TODO |

## 2. S0 任务清单

| ID | 任务 | 依赖 | 状态 | 任务卡 |
|---|---|---|---|---|
| S0-1 | 创建 `app/` 工程、Manifest、资源骨架、图标 | 无 | TODO | [S0.md#s0-1](tasks/S0.md#s0-1) |
| S0-2 | 构建/安装/校验脚本与签名 | S0-1 | TODO | [S0.md#s0-2](tasks/S0.md#s0-2) |
| S0-3 | `AppLog` / `FileLog` 日志 | S0-1 | TODO | [S0.md#s0-3](tasks/S0.md#s0-3) |
| S0-4 | `NotificationHelper` + `CoreService` 空壳 | S0-2/S0-3 | TODO | [S0.md#s0-4](tasks/S0.md#s0-4) |
| S0-5 | 主界面静态骨架（1280×720） | S0-1 | TODO | [S0.md#s0-5](tasks/S0.md#s0-5) |
| S0-6 | 真机安装、启动、卸载验证 | S0-2~S0-5 | TODO | [S0.md#s0-6](tasks/S0.md#s0-6) |
| S0-7 | Git 基线 Tag `v0.1.0` | S0-6 | TODO | [S0.md#s0-7](tasks/S0.md#s0-7) |

## 3. S1 任务清单

| ID | 任务 | 依赖 | 状态 | 任务卡 |
|---|---|---|---|---|
| S1-1 | `AdaptApiClient` 连接/重连/句柄 | S0-7 | TODO | [S1.md#s1-1](tasks/S1.md#s1-1) |
| S1-2 | `CarRepository` 模式/ISS/车速/里程 | S1-1 | TODO | [S1.md#s1-2](tasks/S1.md#s1-2) |
| S1-3 | `FuelReader` 油量/续航/油箱容量 | S1-1 | TODO | [S1.md#s1-3](tasks/S1.md#s1-3) |
| S1-4 | 主界面状态绑定 | S1-2/S1-3 | TODO | [S1.md#s1-4](tasks/S1.md#s1-4) |
| S1-5 | `PermissionGuide` 权限引导 | S0-5 | TODO | [S1.md#s1-5](tasks/S1.md#s1-5) |
| S1-6 | 过期/空态/未连接降级 | S1-4 | TODO | [S1.md#s1-6](tasks/S1.md#s1-6) |
| S1-7 | 真机只读验收 + Tag `v0.2.0` | S1-1~S1-6 | TODO | [S1.md#s1-7](tasks/S1.md#s1-7) |

## 4. S2–S5 任务来源

阶段启动时，用 [templates/TASK.md](templates/TASK.md) 将 SDD 第 14 节拆成 ≤1 页的原子任务卡，并加入本板。

| 阶段 | 关键任务（详见 SDD 14.3–14.6） |
|---|---|
| S2 | 模式记忆、ISS 守护、快速配对、手动配对、驻车锁定、模拟协议 |
| S3 | 缓存、1×2 布局、Provider、推送、过期、重启保留 |
| S4 | 真实协议、解析、GATT、四路调度、熄火恢复、真实数据联调 |
| S5 | 三通道自启、保活、全量验收、发布 |

## 5. 规则

1. 一个新任务开始前：依赖必须 `DONE`，并把状态改为 `DOING`。
2. 任务结束：更新状态、证据、STATUS；一次提交只对应一个任务。
3. 任务超过 1 个模块或 400 行：拆卡，不硬做。
4. 契约变更：先改 `CONTRACTS.md` + ADR，再改代码。
5. S2–S5 任务卡不提前写死细节，避免测试前固化。
