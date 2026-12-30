# 任务板（TASKS）

> 一次只做一个任务。任务卡在 `docs/tasks/Sx.md`，验收用例在 `docs/testcases/Sx.md`。
> 状态：`TODO` / `DOING` / `BLOCKED` / `DONE`
> 最后更新：2026-12-30（S0/S1 实机验收与 Tag 完成；S2-1/2/3 真机通过；S2-9 需求修订 v1.5/v1.6/v1.7 文档与 L1/L2 完成；**v1.8 阶段门禁调整：S2-5 真机绑定验收与 S4 后置到传感器到位后，S2-7 与 S5-1~S5-5 提前**）

## 1. 阶段总览

| 阶段 | 内容 | 卡片 | 测试 | 状态 |
|---|---|---|---|---|
| S0 | 工程骨架、构建、日志、服务空壳、静态主界面 | [tasks/S0.md](tasks/S0.md) | [testcases/S0.md](testcases/S0.md) | DONE（Tag `v0.1.0`；TC-S0-04 L3 导出 UI 入口已补，待设备复验） |
| S1 | 主界面只读：车控、模式/ISS、油量/续航、权限引导 | [tasks/S1.md](tasks/S1.md) | [testcases/S1.md](testcases/S1.md) | DONE（Tag `v0.2.0`；TC-S1-02 真断线豁免待人工） |
| S2 | 主界面控制：模式记忆、ISS 守护、快速/手动配对 | [tasks/S2.md](tasks/S2.md) | [testcases/S2.md](testcases/S2.md) | DOING（S2-1/2/3 真机通过；S2-4 配对 UI、S2-6 遮罩、S2-7 模拟协议待做；S2-5 真机绑定后置） |
| S3 | 1×2 桌面小工具 | [tasks/S3.md](tasks/S3.md) | [testcases/S3.md](testcases/S3.md) | DOING（S3-1 完成；S3-4/S3-5 逻辑侧离线先做） |
| S4 | TPMS 真实协议闭环（低功耗策略待测试后补充） | 阶段启动时按模板细化，先读 [TPMS-GUIDE.md](TPMS-GUIDE.md) | [testcases/S4.md](testcases/S4.md) | TODO（**后置**：传感器到位后收尾，含 S2-5 真机绑定验收） |
| S5 | 自启动、保活、全量验收、发布 | 阶段启动时按模板细化 | [testcases/S5.md](testcases/S5.md) | TODO（**S5-1~S5-5 可提前至 S4 之前**；S5-6 发布待 S4 闭环） |

## 2. S0 任务清单

| ID | 任务 | 依赖 | 状态 | 任务卡 |
|---|---|---|---|---|
| S0-1 | 创建 `app/` 工程、Manifest、资源骨架、图标 | 无 | DONE | [S0.md#s0-1](tasks/S0.md#s0-1) |
| S0-2 | 构建/安装/校验脚本与签名 | S0-1 | DONE | [S0.md#s0-2](tasks/S0.md#s0-2) |
| S0-3 | `AppLog` / `FileLog` 日志 | S0-1 | DONE（含日志导出 UI 入口；L3 导出待设备复验） | [S0.md#s0-3](tasks/S0.md#s0-3) |
| S0-4 | `NotificationHelper` + `CoreService` 空壳 | S0-2/S0-3 | DONE | [S0.md#s0-4](tasks/S0.md#s0-4) |
| S0-5 | 主界面静态骨架（1280×720） | S0-1 | DONE | [S0.md#s0-5](tasks/S0.md#s0-5) |
| S0-6 | 真机安装、启动、卸载验证 | S0-2~S0-5 | DONE（2026-12-30 真机；TC-S0-04 导出 UI 已补，L3 待设备） | [S0.md#s0-6](tasks/S0.md#s0-6) |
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
| S2-4 | `TpmsPairingController` + `TpmsConfigImporter` 快速配置 | S1-7 | DOING（纯逻辑 L2 + `TpmsPairingController`/URI/预览对话框 L1 完成；`TC-S2-06/07/09` 真机 L3/L4 待设备） |
| S2-5 | 手动逐轮扫描配对向导 | S2-4 | BLOCKED（真机绑定验收 `TC-S2-08` 后置到 S4 收尾阶段，依赖真实传感器 I-001；不阻塞 S2-8 其余项） |
| S2-6 | 车速驻车锁定（写入/设置/配对） | S2-1~S2-5（已放宽：逻辑侧先做） | DOING（`DriveLockPolicy` L2 + `LockMaskView` 遮罩接入 L1 完成；写入侧/导入门禁已通过；L3/L4 行驶显隐与拦截待设备） |
| S2-7 | 模拟协议联调（debug 专用，UI 标注） | TpmsProtocol 抽象（原 S2-5 依赖放宽，不依赖真实传感器；见 v1.8 门禁） | TODO（提前：设备在线即可执行） |
| S2-8 | 真机控制验收 + Tag `v0.3.0` | S2-1~S2-4、S2-6、S2-7（S2-5 真机绑定验收后置 S4） | TODO（S2-1/2/3 已真机通过；待 S2-4/6/7） |

任务卡：[tasks/S2.md](tasks/S2.md)（S2-1/S2-2/S2-3/S2-4/S2-6 已细化）

### 4.2 S3 桌面小工具（Tag `v0.4.0`）

| ID | 任务 | 依赖 | 状态 |
|---|---|---|---|
| S3-1 | `WidgetSnapshot` + `WidgetStateStore` JSON | S2-8 | DONE（L2 通过，L3/L4 待设备） |
| S3-2 | `widget_tpms_fuel.xml` + `tpms_widget_info.xml` 1×2/1×1 双形态布局 | S3-1 | DONE（L1 双布局/Provider 配置完成；L4 目检与调高刷新待设备） |
| S3-3 | `WidgetRenderer` + `TpmsWidgetProvider` | S3-1/S3-2 | DONE（L1 渲染/Provider/Manifest/双布局选择完成；L3/L4 待设备） |
| S3-4 | `WidgetPublisher` 节流推送 | S3-3 | DOING（`WidgetPublishPolicy` L2 30 断言 + `WidgetPublisher`/`CarSession` 接线 L1 完成；L3/L4 `TC-S3-02` 待设备；胎压源待 S4/S2-7） |
| S3-5 | 过期/空态/服务停止样式 | S3-3 | DOING（`WidgetStatusResolver` + `WidgetRenderer` 灰显/状态行已接；L3/L4 `TC-S3-04/05` 待设备） |
| S3-6 | 重启保留/重装引导/点击打开 | S3-3 | DOING（L1：重启 serviceAlive 修正、重装/添加引导入口、点击打开；L4 `TC-S3-01/03/06` 待设备） |
| S3-7 | 真机小工具验收 + Tag `v0.4.0` | S3-1~S3-6 | TODO |

### 4.3 S4 TPMS 真机闭环（Tag `v0.5.0`）

| ID | 任务 | 依赖 | 状态 |
|---|---|---|---|
| S4-1 | 收集真实传感器协议（UUID/广播/通知格式）；**含 S2-5 手动配对真机绑定验收 TC-S2-08** | 传感器到位（I-001）；采集方法先按 [TPMS-GUIDE.md](TPMS-GUIDE.md) | TODO（后置收尾） |
| S4-2 | `BleTpmsProtocol` + `TpmsParser`（先用 S4-1 样本做 L2 golden vectors） | S4-1 | TODO |
| S4-3 | `TpmsGattSession` 建连/订阅/超时 | S4-2 | TODO |
| S4-4 | 四路调度、休眠唤醒与重连 | S4-3 | TODO |
| S4-5 | 熄火/重启/蓝牙重启恢复 | S4-4 | TODO |
| S4-6 | 主界面与小工具真实数据联调 | S4-4 | TODO |
| S4-7 | 真机 TPMS 验收 + Tag `v0.5.0` | S4-1~S4-6 | TODO |

### 4.4 S5 自启动、保活与发布（Tag `v1.0.0`）

| ID | 任务 | 依赖 | 状态 |
|---|---|---|---|
| S5-1 | 通知监听自启（优先系统绑定通道，实测最早约开机后 19~25s） | S3-7（v1.8 提前，不依赖真实传感器） | TODO（可提前） |
| S5-2 | 无障碍自启（同上；与 S5-1 比较实测触发时点，选更早者作为主通道） | S5-1 | TODO（可提前） |
| S5-3 | JobScheduler 自启（可能被系统延后；启动 Intent 必须携带“开机触发”标记，避免被 120s 上电会话判定误判为中途启动） | S5-1 | TODO（可提前） |
| S5-4 | 心跳/电池白名单/有限重启 | S5-1~S5-3 | TODO（可提前） |
| S5-5 | 全量验收清单逐项验证 | S5-4（TPMS 真实传感器项由 S4 收尾补齐） | TODO（可提前） |
| S5-6 | 发布构建、Tag `v1.0.0`、远程同步 | S5-5 + S4-7（待 S4 闭环） | TODO |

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
| S3-5 逻辑侧：`WidgetStatusResolver` | 展示态判定（实时/过期/停车休眠/服务停止/未连接/无数据）与状态行文案，过期阈值 60s/300s（SDD 5.9.3） | L2：新增状态判定用例 | 已放宽 S3-3（v1.8 门禁）；样式渲染待设备 | DONE（`WidgetStatusResolverTests` 28 断言） |
| S3-4 逻辑侧：`WidgetPublishPolicy` | 推送节流决策：胎压 1000ms、油量变化 >0.5L 立即、否则 30s 节流（SDD 5.9.3/5.6）；`markPublished` 外部强制推送同步基准 | L2：`WidgetPublishPolicyTests` 30 断言 | `WidgetPublisher`/`CarSession` 接线见 S3-4 主任务；L3/L4 待设备 | DONE（`WidgetPublishPolicyTests` 30 断言） |
| `UnitConverter` 压力换算 | SDD 5.8.3 `kpaToBar/kpaToPsi/barToKpa/formatPressure`（含非法值/无数据 `--`、单位回退） | L2：换算精度、非法值 | 无 | DONE（`UnitConverterTests` 22 断言） |
| S2-6 锁态模型 | `DriveLockPolicy`：锁定 = 非驻车（≥1 或不可读），模式/设置/配对入口统一判定与遮罩文案 | L2：`DriveLockPolicyTests` 65 断言 | 复用 `DriveModeGuard.isParked`；I-015 已按方案 A 关闭；UI 待设备 | DONE（20261230-1656） |
| S2-4 导入预览/确认/审计模型 | `TpmsImportPreview`（`Result` → 预览行/中文警告 + `confirm` 驻车门禁与应用）+ `TpmsPairingAudit`（`AUDIT_PAIR source/before/target/accepted/after/elapsedMs/reason`） | L2：`TpmsImportPreviewTests` 97 断言 | 已并入 S2-4；I-010 未决（按契约回退+警告） | DONE（20261230-1643） |
| S2-3 结果模型 | 写入结果枚举与文案映射（审计日志已由 S2-1/S2-2 内联产出） | L2：状态→文案 | UI 呈现仍待设备 | 候选 |

**当前不可离线**：S2-5 真机绑定验收（`TC-S2-08`，I-001）、S4-1~S4-7（真实 TPMS 协议，I-001）；S3-2/S3-3 布局与 AppWidget 目检/刷新需设备（代码可离线编写，需另确认）；S5-1~S5-5 需车机重启/保活实测；S0-6/S0-7/S1-7/S2-8/S3-7/S4-7 验收与打 Tag。

**门禁决议**：
- 2026-12-30：负责人已确认放宽 `S1-7`（S2-4/S2-6）与 `S2-8`（S3-1）依赖；上述已完成项均为纯逻辑 + L2，L3/L4 仍待设备。
- 2026-12-30（v1.8，负责人批准）：**依赖真实传感器的 S2-5 真机绑定验收（`TC-S2-08`）与 S4 全部后置到传感器到位后的收尾阶段**，传感器到位前先按 [TPMS-GUIDE.md](TPMS-GUIDE.md) 做好采集/交接准备；**S2-7 模拟协议联调（debug 专用）与 S5-1~S5-5 自启保活不依赖真实传感器，提前执行**（S5-6 发布仍在 S4 闭环后）；**S3-4/S3-5 逻辑侧按纯逻辑先行放宽 S3-3 依赖**（同 S3-1 先例），L3/L4 仍待设备。
- 2026-12-30（I-015 方案 A，负责人批准）：**行车锁定统一为“非驻车 = 车速 ≥1 km/h 或不可读”**，与写入/配对门禁同源；SRS/SDD v1.9 已同步，S2-6 锁态纯逻辑 `DriveLockPolicy` 与 L2 完成；小工具展示过期阈值仍按行驶 `>1 km/h` 60s / 驻车 300s，不在锁定口径内。
- 2026-12-30（I-016，负责人批准）：**小工具同时支持 1×2 满高（3 个，3:4）与 1×1 半高（6 个，3:2，纵向可调高度）**；车机 `XCLauncher3` 为 3 列 × 2 行小工具页、下部 91px 为由 SystemUI 任务栏、跨度下取整；SRS/SDD v1.10 已同步，`resizeMode=vertical`、`minResizeWidth/Height=120/80dp`，双布局按 `appWidgetOptions` 选择，S3-6 引导按 launcher 实际入口。

