# 项目状态（STATUS）

> 单一滚动状态源。**每个任务结束时由 AI 更新**，下一次会话先读这里。
> 最后更新：2026-12-30

## 1. 当前快照

| 项 | 值 |
|---|---|
| 当前阶段 | S1 主界面只读（静态开发中；S0-6/S0-7 待设备） |
| 当前任务 | 无 |
| 下一任务 | `S1-7` 真机只读验收与 Tag（需设备，未执行） |
| 代码状态 | S0 骨架；S1-1~S1-4 只读车况与主界面；S1-5 权限引导；S1-6 `data/Freshness`（120s）+ `MainViewBinder` 未连接/无数据/过期/错误/实时统一降级、`--`/灰色/最后更新时间/重试按钮、恢复自动回实时 |
| 构建状态 | `build.sh` 可用；`verify.sh` 通过；`test.sh` 11 个 L2 用例 + `FreshnessTests` 9 断言通过 |
| 远程仓库 | `origin=https://github.com/ldzero/e03-apk.git`，**未推送** |
| 最近提交 | 待提交 S1-6（父提交 `346b7d7`） |

## 2. 已完成

- 需求规格说明书 v1.4、开发设计文档 v1.4
- AI 协作文档：AGENTS、INDEX、STATUS、TASKS、CONTRACTS、RUNBOOK、ENV、TESTPLAN、用例、ADR、追踪矩阵等
- Git 仓库瘦身：排除 `E03-APK-DevKit/tools/`，`.git` 约 25MB
- 工具链本地验证：JDK、aapt2、adb、Python 3.10 可用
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

## 5. 下一步

1. 用户指定已完成 `S1-1`~`S1-6`；无设备前不执行 `S1-7` 与 `S0-6`/`S0-7`。
2. 设备在线后补 `S0-6`/`S0-7` 及 S1 各任务 L3/L4 证据，最后执行 `S1-7` Tag `v0.2.0`。

## 6. 已知风险提醒

- 当前无 `INTERNET`、无 AndroidX、无 lambda，是硬约束。
- `E03-APK-DevKit/tools/` 不在 Git 中，异地 clone 后需按 `ENV.md` 恢复。
- 未验证的能力不得写进 UI 或对外说明。
- 当前无已连接 ADB 设备（I-008）；`install.sh` 实机安装、S0-3 `adb pull`、S0-4 前台通知、S0-5 截图均需设备在线后补证。
- `E03-APK-DevKit/env.sh` 导出的 `E03_PYTHON` 指向 WindowsApps `python3`；脚本已改为优先使用 `python` 3.10。
