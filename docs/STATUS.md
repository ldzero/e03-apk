# 项目状态（STATUS）

> 单一滚动状态源。**每个任务结束时由 AI 更新**，下一次会话先读这里。
> 最后更新：2026-12-30

## 1. 当前快照

| 项 | 值 |
|---|---|
| 当前阶段 | S1 代码完成；S2-1/S2-2/S2-4(Importer)/S2-6(逻辑侧)/S3-1 纯逻辑先行（L2 通过）；S0-6/S0-7/S1-7 与其余待设备 |
| 当前任务 | 实机测试准备完成（离线预检 APK 就绪，等待设备） |
| 下一任务 | `S0-6` 真机安装/启动/卸载验证（需设备，未执行）；出发前按 `RUNBOOK.md` 4.2 检查并运行 `scripts/device-accept.sh` |
| 代码状态 | S0 骨架；S1-1~S1-4 只读车况与主界面；S1-5 权限引导；S1-6 `data/Freshness`（120s）+ `MainViewBinder` 统一降级；S2-1 `DriveModeGuard`；S2-2 `IssGuard`；新增 `data/KeyValueStore`、`data/AppPrefs`、`data/Settings`（实现 `DriveModeSettings`，含 `applyTpmsBindings` 原子写入/回滚）；`util/Json` 纯 Java 最小 JSON；`tpms/TpmsPosition`、`TpmsMac`、`TpmsConfigImporter`（解析/校验/未知协议回退/驻车校验/原子应用）；`data/TyreState`、`WidgetSnapshot`、`WidgetStateStore`、`WidgetStateStoreImpl`（小工具缓存 JSON） |
| 构建状态 | `bash scripts/test.sh` 全部 L2 通过（原 11 用例 + `FreshnessTests` 9 断言 + `DriveModeGuardTests` 9 + `IssGuardTests` 7 + `JsonTests` 6 + `SettingsTests` 9 + `TpmsConfigImporterTests` 16 + `WidgetStateStoreTests` 9）；实机前预检生成唯一 `dist/e03-app-0.1.0-1ff8eaf.apk`（87486 字节，md5 `2329df15f6fbbe63b219979d392c3fef`）；`verify.sh` PASS；`device-accept.sh` 已加固并 `bash -n` 通过（实机首跑待设备） |
| 远程仓库 | `origin=https://github.com/ldzero/e03-apk.git`，**未推送** |
| 最近提交 | `1ff8eaf`（chore(scripts)）；工作区为实机前预检证据与 STATUS 更新 |

## 2. 已完成

- 需求规格说明书 v1.4、开发设计文档 v1.4
- AI 协作文档：AGENTS、INDEX、STATUS、TASKS、CONTRACTS、RUNBOOK、ENV、TESTPLAN、用例、ADR、追踪矩阵等
- Git 仓库瘦身：排除 `E03-APK-DevKit/tools/`，`.git` 约 25MB
- 工具链本地验证：JDK、aapt2、adb、Python 3.10 可用（Git Bash 在 `D:\Program Files\Git\bin\bash.exe`，tools 位于 `D:\E03-APK-DevKit\tools`，仓库内 junction 指向）
- S0-1：`app/` 工程骨架、Manifest、最小资源、矢量图标、`version.properties`
- S0-2：`build.sh`、`install.sh`、`verify.sh`、`test.sh`、`device-check.sh`、`common.sh`；干净构建 -> 签名 APK -> 静态校验通过
- S0-3：`AppLog`（内存环形 2000 + audit + 导出）、`FileLog`（异步 5MB 轮转 `app.log.1`）、`Clock`；L2 4 用例通过
- S0-4：`NotificationHelper`（通道 `e03_core` / LOW / ID 1001）、`CoreService`（手动启动、`startForeground`、`START_STICKY`、幂等）、`ServiceController`；静态/L2 通过
- S0-5：主界面静态骨架（顶栏 64dp、左导航 64dp、车辆状态/驾驶模式/设置三列、占位 `--`、触控目标 ≥48dp 静态核对）；静态/L2 通过，设备截图与触控实测待 S0-6
- S1-1：`CarConstants`、`CarGateway`、`AdaptApiClient`（反射连接 Car/ICarFunction/ISensor/ICarInfo、连接与功能监听、1s~30s 退避重连、只读拒绝写入）；静态构建通过，L3/L4 待设备
- S1-2：`VehicleSnapshot`、`CarRepository`（500ms 轮询模式/ISS/车速/总里程、回调 80ms 复核、非法值置未知、异常保留旧值、断连标记）；L2 3 用例通过，L3/L4 待设备
- S1-3：`UnitConverter`、`CarInfoReader`、`FuelReader`（mL→L、ICarInfo 容量 55L 优先/配置兜底、油量百分比、续航 0 处理、失效保留旧值与时间戳）；L2 4 用例通过，L3/L4 待设备
- S1-4：`MainActivity`/`MainViewBinder` 绑定真实数据与服务状态、局部刷新、页面不可见停止定时器与数据源、`CoreService` 自动启动与手动启停；构建与绑定 ID 静态核对通过，L3 截图待设备
- S1-5：`PermissionGuide`（五项检测与安全跳转）、`PermissionCardView`（状态/用途/按钮/手动路径）并接入设置卡片与 `onResume` 刷新；未新增权限/网络/悬浮窗/使用情况；L3 跳转待设备
- S1-6：`Freshness`（默认 120s，边界/无数据/时钟回拨覆盖）；`MainViewBinder` 统一降级展示、`--`、灰色、最后更新时间、重试入口，恢复自动回实时，不显示 0 冒充有效值；L2 9 断言通过，L3 截图/logcat 待设备
- S2-1：`DriveModeController`/`DriveModeSettings`/`DriveModeGuard`；仅写三合法模式、车速 <1 km/h 才写、写前读、延时 1s 回读、失败重试 1 次后暂停、冷却 3s、2s 回声窗口跟随手动切换；L2 9 用例通过，L3/L4 待设备
- S2-2：`IssGuard`/`IssGuardStateMachine`；模式变化开 8s 窗口、只写 0、写前确认 ISS=1、写后回读、冷却 2s、单轮 ≤3 次、连续失败 2 次暂停；L2 7 用例通过，L3/L4 待设备
- P0 基础设施：`KeyValueStore`（纯 Java 键值存储抽象 + `Editor` 批量提交）、`AppPrefs`（契约第 3 节键名与默认值）、`Settings`（12 组键默认值/范围回退、异常兜底、实现 `DriveModeSettings`、`applyTpmsBindings` 单次 commit 原子写入并在失败时按类型回滚）；`util/Json`（严格解析/序列化、深度 64 限制、拒绝重复键与尾随垃圾）；`JsonTests` 6、`SettingsTests` 9 通过
- S2-4（离线部分）：`TpmsPosition`、`TpmsMac`（大小写归一化）、`TpmsConfigImporter`（≤64KB、严格 UTF-8、schema/version、1~4 传感器、轮位/MAC 唯一、未知字段忽略、未知协议回退 `ble_tpms_v1` 并提示、车型不匹配仅提示、失败原因码+文案、驻车校验、原子应用）；`TpmsConfigImporterTests` 16 通过；`TpmsPairingController`/URI/预览 UI 待设备
- S2-6（逻辑侧）：复用 `DriveModeGuard.isParked`；导入应用入口拒绝车速 ≥1 / 不可读 / NaN / 负值
- S3-1：`TyreState`/`WidgetSnapshot`/`WidgetStateStore` 接口 + `WidgetStateStoreImpl`（`widget_state_json` 编解码、L↔mL、NaN 车速写 null、非法值净化、损坏/版本不符回退空快照、读写异常不崩溃）；`WidgetStateStoreTests` 9 通过
- 工具：`scripts/device-accept.sh` 一次性真机验收采集（安装/启动/崩溃/服务/车控日志/权限/导出/卸载残留 + `summary.md` 用例映射），待设备首次执行

## 3. 待人工确认 / 阻塞

> 详情与处理记录以 [ISSUES.md](ISSUES.md) 为准，本节只列摘要。

| 编号 | 事项 | 影响 | 责任 |
|---|---|---|---|
| I-001 | 真实 TPMS 品牌/型号/MAC/UUID/数据格式 | S4 无法闭环 | 人（实车测试） |
| I-002 | 低功耗策略与参数 | S4 后补充设计 | 人（实车测试） |
| I-003 | GitHub 首次推送（约 25MB 包） | 异地同步 | 人（网络/凭据） |
| I-006 | 签名密钥与证书指纹 | 发布 | 人（本地保管） |
| I-007 | 实车 L4 测试（模式/ISS/胎压/自启） | 阶段验收 | 人 |
| I-008 | 当前无已连接 ADB 设备，S0-3/S0-4/S0-5 的 L3 证据待补 | S0-6 前置 | 人（连接设备/模拟器） |
| I-009 | 本机 Git Bash 不在 PATH、tools 位于 `D:\E03-APK-DevKit\tools` | 已用 junction 接入，脚本实跑通过 | 已解决 |
| I-010 | SRS 8.2 第 5 条括号列“协议未知”为失败原因，8.5/契约要求“未知 protocol 回退默认并提示” | 当前按 8.5/契约实现回退+警告，待确认 | 人 |

## 4. 最近证据

| 日期 | 任务 | 证据 |
|---|---|---|
| 2026-12-29 | 文档基线 | `docs/`、Git 提交 `daa3b37` |
| 2026-12-29 | S0-1 静态构建/红线 | `docs/evidence/S0/TC-S0-03/20261229-2259/` |
| 2026-12-29 | S0-2 构建可复现/静态红线 | `docs/evidence/S0/TC-S0-01/20261229-2301/`、`docs/evidence/S0/TC-S0-03/20261229-2301/` |
| 2026-12-29 | S0-3 日志 L2/轮转/导出 | `docs/evidence/S0/TC-S0-04/20261229-2304/` |
| 2026-12-30 | S0-4 服务静态/L2（L3 待设备） | `docs/evidence/S0/TC-S0-05/20261230-0306/` |
| 2026-12-30 | S0-5 主界面静态/布局校验（L3 截图待设备） | `docs/evidence/S0/TC-S0-06/20261230-0308/` |
| 2026-12-30 | S1-1 车控连接静态构建（L3/L4 待设备） | `docs/evidence/S1/TC-S1-01/20261230-0536/` |
| 2026-12-30 | S1-2 车况聚合 L2（L3/L4 待设备） | `docs/evidence/S1/TC-S1-03/20261230-0537/` |
| 2026-12-30 | S1-3 油量/续航 L2（L3/L4 待设备） | `docs/evidence/S1/TC-S1-05/20261230-0538/` |
| 2026-12-30 | S1-4 主界面绑定（L3 截图待设备） | `docs/evidence/S1/TC-S1-09/20261230-0540/` |
| 2026-12-30 | S1-5 权限引导（L3 跳转/截图待设备） | `docs/evidence/S1/TC-S1-07/20261230-0541/` |
| 2026-12-30 | S1-6 降级与过期（L3 截图/logcat 待设备） | `docs/evidence/S1/TC-S1-08/20261230-0543/` |
| 2026-12-30 | S2-1/S2-2 纯逻辑 L2（L3/L4 待设备） | `docs/evidence/S2/L2/20261230-0900/` |
| 2026-12-30 | P0 Settings/Json + S2-4 Importer + S2-6 逻辑侧 L2（L3/L4 待设备） | `docs/evidence/S2/L2/20261230-0939/` |
| 2026-12-30 | S3-1 小工具缓存 L2（L3/L4 待设备） | `docs/evidence/S3/L2/20261230-0939/` |
| 2026-12-30 | 实机前预检：构建/静态校验/L2（commit `1ff8eaf`） | `docs/evidence/S0/TC-S0-01/20261230-0948/` |

## 5. 下一步

1. **设备空窗期**：离线批次已完成（`KeyValueStore/AppPrefs/Settings`、`Json`、S2-4 Importer、S2-6 逻辑侧、S3-1），见 [TASKS.md 第 6 节](TASKS.md#6-离线可开发池不依赖实机待排期)；剩余候选仅 S2-3 结果模型、`UnitConverter` 压力换算，价值低、可按需开卡；`S1-7`/`S2-8` 门禁已确认放宽。
2. 设备在线后**一次跑完**：出发前按 `RUNBOOK.md` 4.2 检查；现场 `bash scripts/device-accept.sh`（S0-2/S0-4/S0-5/S0-6、S1 只读采集），再按 `docs/evidence/README.md` 归档并补 `S0-6`/`S0-7`/`S1-7`；现场不改代码，异常按 4.2.3 记录；
3. 同一次上车补 S2-1/S2-2 的 L3/L4：`TC-S2-01`~`TC-S2-05`（重启恢复、行车拒绝、审计字段、ISS 连续切换、窗口外不干预）；
4. 设备验收通过后补 S2-4 `TpmsPairingController`/预览 UI 与 S3-2~S3-7，再打 Tag `v0.1.0`、`v0.2.0`；
5. I-009 已关闭；后续 L1/L2 直接在 Git Bash 中运行 `scripts/*.sh`；I-010 待确认。

## 6. 已知风险提醒

- 当前无 `INTERNET`、无 AndroidX、无 lambda，是硬约束。
- `E03-APK-DevKit/tools/` 不在 Git 中，异地 clone 后需按 `ENV.md` 恢复。
- 未验证的能力不得写进 UI 或对外说明。
- 当前无已连接 ADB 设备（I-008）；`install.sh` 实机安装、S0-3 `adb pull`、S0-4 前台通知、S0-5 截图均需设备在线后补证。
- `E03-APK-DevKit/env.sh` 导出的 `E03_PYTHON` 指向 WindowsApps `python3`；脚本已改为优先使用 `python` 3.10。
- 本机 tools 位于 `D:\E03-APK-DevKit\tools`，仓库内通过 junction `E03-APK-DevKit/tools` 指向（已 gitignore）；Git Bash 用 `D:\Program Files\Git\bin\bash.exe`；`test.sh`/`build.sh`/`verify.sh` 已实跑通过（I-009 已解决）。
