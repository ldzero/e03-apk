# 任务板（TASKS）

> 一次只做一个任务。任务卡在 `docs/tasks/Sx.md`，验收用例在 `docs/testcases/Sx.md`。
> 状态：`TODO` / `DOING` / `BLOCKED` / `DONE`
> 最后更新：2026-12-30（S0/S1 实机验收与 Tag 完成；S2-1/2/3 真机通过；S2-9 需求修订 v1.5/v1.6/v1.7 文档与 L1/L2 完成，L3/L4 待设备）

## 1. 阶段总览

| 阶段 | 内容 | 卡片 | 测试 | 状态 |
|---|---|---|---|---|
| S0 | 工程骨架、构建、日志、服务空壳、静态主界面 | [tasks/S0.md](tasks/S0.md) | [testcases/S0.md](testcases/S0.md) | DONE（Tag `v0.1.0`；TC-S0-04 L3 导出待 UI 入口） |
| S1 | 主界面只读：车控、模式/ISS、油量/续航、权限引导 | [tasks/S1.md](tasks/S1.md) | [testcases/S1.md](testcases/S1.md) | DONE（Tag `v0.2.0`；TC-S1-02 真断线豁免待人工） |
| S2 | 主界面控制：模式记忆、ISS 守护、快速/手动配对 | [tasks/S2.md](tasks/S2.md) | [testcases/S2.md](testcases/S2.md) | DOING（S2-1/2/3 真机通过；S2-4 配对 UI、S2-6 遮罩、S2-5/7 待做） |
| S3 | 1×2 桌面小工具 | [tasks/S3.md](tasks/S3.md) | [testcases/S3.md](testcases/S3.md) | DOING |
| S4 | TPMS 真实协议闭环（低功耗策略待测试后补充） | 阶段启动时按模板细化 | [testcases/S4.md](testcases/S4.md) | TODO |
| S5 | 自启动、保活、全量验收、发布 | 阶段启动时按模板细化 | [testcases/S5.md](testcases/S5.md) | TODO |

## 2. S0 任务清单

| ID | 任务 | 依赖 | 状态 | 任务卡 |
|---|---|---|---|---|
| S0-1 | 创建 `app/` 工程、Manifest、资源骨架、图标 | 无 | DONE | [S0.md#s0-1](tasks/S0.md#s0-1) |
| S0-2 | 构建/安装/校验脚本与签名 | S0-1 | DONE | [S0.md#s0-2](tasks/S0.md#s0-2) |
| S0-3 | `AppLog` / `FileLog` 日志 | S0-1 | DONE | [S0.md#s0-3](tasks/S0.md#s0-3) |
| S0-4 | `NotificationHelper` + `CoreService` 空壳 | S0-2/S0-3 | DONE | [S0.md#s0-4](tasks/S0.md#s0-4) |
| S0-5 | 主界面静态骨架（1280×720） | S0-1 | DONE | [S0.md#s0-5](tasks/S0.md#s0-5) |
| S0-6 | 真机安装、启动、卸载验证 | S0-2~S0-5 | DONE（2026-12-30 真机；TC-S0-04 导出 BLOCKED） | [S0.md#s0-6](tasks/S0.md#s0-6) |
| S0-7 | Git 基线 Tag `v0.1.0` | S0-6 | DONE（Tag `v0.1.0`） | [S0.md#s0-7](tasks/S0.md#s0-7) |

## 3. S1 任务清单

| ID | 任务 | 依赖 | 状态 | 任务卡 |
|---|---|---|---|---|
| S1-1 | `AdaptApiClient` 连接/重连/句柄 | S0-7 | DONE | [S1.md#s1-1](tasks/S1.md#s1-1) |
| S1-2 | `CarRepository` 模式/ISS/车速/里程 | S1-1 | DONE | [S1.md#s1-2](tasks/S1.md#s1-2) |
| S1-3 | `FuelReader` 油量/续航/油箱容量 | S1-1 | DONE | [S1.md#s1-3](tasks/S1.md#s1-3) |
| S1-4 | 主界面状态绑定 | S1-2/S1-3 | DONE | [S1.md#s1-4](tasks/S1.md#s1-4) |
| S1-5 | `PermissionGuide` 权限引导 | S0-5 | DONE | [S1.md#s1-5](tasks/S1.md#s1-5) |
| S1-6 | 过期/空态/未连接降级 | S1-4 | DONE | [S1.md#s1-6](tasks/S1.md#s1-6) |
| S1-7 | 真机只读验收 + Tag `v0.2.0` | S1-1~S1-6 | DONE（2026-12-30 真机；Tag `v0.2.0`；TC-S1-02 真断线豁免待人工） | [S1.md#s1-7](tasks/S1.md#s1-7) |

## 4. S2–S5 任务清单

任务 ID 按 SDD 14.3–14.6 冻结，**不得自行增删或改号**；卡片细节在阶段启动时用 [templates/TASK.md](templates/TASK.md) 细化，仍不提前写死实现。

### 4.1 S2 主界面控制（Tag `v0.3.0`）

| ID | 任务 | 依赖 | 状态 |
|---|---|---|---|
| S2-1 | `DriveModeGuard` 校验/写入/回读/限次 | S1-7 | DONE（逻辑 L2 + 真机 TC-S2-01/02；TC-S2-03 行驶项待人工） |
| S2-2 | `IssGuard` 窗口/冷却/限次 | S1-7 | DONE（逻辑 L2 + 真机 TC-S2-04/05；I-013 修复） |
| S2-3 | 写入审计与 UI 结果提示 | S2-1/S2-2 | DONE（真机：模式按钮/开关/结果提示/审计；TC-S2-10 部分） |
| S2-4 | `TpmsPairingController` + `TpmsConfigImporter` 快速配置 | S1-7 | DOING（`TpmsConfigImporter` + L2 完成；Controller/URI/预览 UI 待实现） |
| S2-5 | 手动逐轮扫描配对向导 | S2-4 | TODO（需真实 BLE 传感器 I-001） |
| S2-6 | 车速驻车锁定（写入/设置/配对） | S2-1~S2-5 | DOING（写入侧/导入门禁 L2+真机间接通过；`LockMaskView` 遮罩待实现） |
| S2-7 | 模拟协议联调（debug 专用，UI 标注） | S2-5 | TODO |
| S2-8 | 真机控制验收 + Tag `v0.3.0` | S2-1~S2-7 | TODO（S2-1/2/3 已真机通过；待 S2-4/5/6/7） |

任务卡：[tasks/S2.md](tasks/S2.md)（S2-1/S2-2/S2-3/S2-4/S2-6 已细化）

### 4.2 S3 桌面小工具（Tag `v0.4.0`）

| ID | 任务 | 依赖 | 状态 |
|---|---|---|---|
| S3-1 | `WidgetSnapshot` + `WidgetStateStore` JSON | S2-8 | DONE（L2 通过，L3/L4 待设备） |
| S3-2 | `widget_tpms_fuel.xml` + `tpms_widget_info.xml` 1×2 布局 | S3-1 | TODO |
| S3-3 | `WidgetRenderer` + `TpmsWidgetProvider` | S3-1/S3-2 | TODO |
| S3-4 | `WidgetPublisher` 节流推送 | S3-3 | TODO |
| S3-5 | 过期/空态/服务停止样式 | S3-3 | TODO |
| S3-6 | 重启保留/重装引导/点击打开 | S3-3 | TODO |
| S3-7 | 真机小工具验收 + Tag `v0.4.0` | S3-1~S3-6 | TODO |

### 4.3 S4 TPMS 真机闭环（Tag `v0.5.0`）

| ID | 任务 | 依赖 | 状态 |
|---|---|---|---|
| S4-1 | 收集真实传感器协议（UUID/广播/通知格式） | S3-7 | TODO |
| S4-2 | `BleTpmsProtocol` + `TpmsParser` | S4-1 | TODO |
| S4-3 | `TpmsGattSession` 建连/订阅/超时 | S4-2 | TODO |
| S4-4 | 四路调度、休眠唤醒与重连 | S4-3 | TODO |
| S4-5 | 熄火/重启/蓝牙重启恢复 | S4-4 | TODO |
| S4-6 | 主界面与小工具真实数据联调 | S4-4 | TODO |
| S4-7 | 真机 TPMS 验收 + Tag `v0.5.0` | S4-1~S4-6 | TODO |

### 4.4 S5 自启动、保活与发布（Tag `v1.0.0`）

| ID | 任务 | 依赖 | 状态 |
|---|---|---|---|
| S5-1 | 通知监听自启（优先系统绑定通道，实测最早约开机后 19~25s） | S4-7 | TODO |
| S5-2 | 无障碍自启（同上；与 S5-1 比较实测触发时点，选更早者作为主通道） | S5-1 | TODO |
| S5-3 | JobScheduler 自启（可能被系统延后；启动 Intent 必须携带“开机触发”标记，避免被 120s 上电会话判定误判为中途启动） | S5-1 | TODO |
| S5-4 | 心跳/电池白名单/有限重启 | S5-1~S5-3 | TODO |
| S5-5 | 全量验收清单逐项验证 | S5-4 | TODO |
| S5-6 | 发布构建、Tag `v1.0.0`、远程同步 | S5-5 | TODO |

## 5. 规则

1. 一个新任务开始前：依赖必须 `DONE`，并把状态改为 `DOING`。
2. 任务结束：更新状态、证据、STATUS；一次提交只对应一个任务。
3. 任务超过 1 个模块或 400 行：拆卡，不硬做。
4. 契约变更：先改 `CONTRACTS.md` + ADR，再改代码。
5. S2–S5 任务卡不提前写死细节，避免测试前固化。

## 6. 离线可开发池（不依赖实机，待排期）

> 设备不可用期间可做的纯逻辑/静态任务。**已确认执行方式**：只做 L2 可验收的纯逻辑部分，L3/L4 后置登记；正式开卡前需按规则 1 确认依赖放宽。

| 候选 | 内容 | 离线验收 | 依赖/门槛 | 状态 |
|---|---|---|---|---|
| 纯 Java `util/Json` | 最小 JSON 编解码（对象/数组/字符串/数字/布尔/null，严格模式、深度限制、拒绝重复键与尾随垃圾） | L2：`JsonTests` 6 用例 | 无；桌面 JVM 无 `org.json`（`test.sh` 运行期 classpath 只有 classes） | DONE（20261230-0939） |
| AppPrefs / Settings 纯逻辑 | 契约第 3 节 12 组键默认值与类型/范围回退；`Settings implements DriveModeSettings`；`applyTpmsBindings` 原子写入与回滚 | L2：`SettingsTests` 9 用例 | 新增 `KeyValueStore` 接口隔离 Android `SharedPreferences` | DONE（20261230-0939） |
| S2-4 的 `TpmsConfigImporter` | 契约第 4 节配置 JSON 解析/校验（≤64KB、schema/version、轮位与 MAC 唯一、未知 protocol 回退）与原子应用 | L2：`TpmsConfigImporterTests` 16 用例（覆盖 `TC-S2-07` + 合法 4 轮 + 回滚 + 驻车拒绝） | 已放宽 S1-7；`TpmsPairingController`/URI/预览 UI/L3/L4 待设备 | DOING（离线部分 DONE） |
| S2-6 驻车锁定（逻辑侧） | 配对/导入/设置入口的车速 <1 门禁判定 | L2：车速 <1 / ≥1 / 不可读 / NaN / null / 负值 | 可并入 S2-4；UI 锁定待设备 | DOING（逻辑部分 DONE） |
| S3-1 `WidgetSnapshot` + 编解码 | 契约第 5 节小工具 JSON 编解码、版本回退/损坏回退空快照、非法值净化、`WidgetStateStoreImpl` | L2：`WidgetStateStoreTests` 9 用例 | 已放宽 S2-8；存储用 `KeyValueStore` 接口隔离；渲染/AppWidget 待设备 | DONE（20261230-0939） |
| S2-3 结果模型 | 写入结果枚举与文案映射（审计日志已由 S2-1/S2-2 内联产出） | L2：状态→文案 | UI 呈现仍待设备 | 候选 |
| `UnitConverter` 压力换算 | SDD 5.8.3 `kpaToBar/kpaToPsi/barToKpa/formatPressure`（当前 `UnitConverter` 只有油量/续航） | L2：换算精度、非法值 | 无，可并入其他任务 | 候选 |

**当前不可离线**：S2-5/S2-7（BLE 扫描与配对）、S3-2/3 布局渲染与 1×2 目检、S4（协议未知 I-001）、S5（自启保活）、S0-6/S0-7/S1-7/S2-8 验收与打 Tag。

**门禁决议**：2026-12-30 负责人已确认放宽 `S1-7`（S2-4/S2-6）与 `S2-8`（S3-1）依赖；上述已完成项均为纯逻辑 + L2，L3/L4 仍待设备。

