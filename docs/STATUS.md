# 项目状态（STATUS）

> 单一滚动状态源。**每个任务结束时由 AI 更新**，下一次会话先读这里。
> 最后更新：2026-12-30

## 1. 当前快照

| 项 | 值 |
|---|---|
| 当前阶段 | S0/S1 实机验收完成并打 Tag `v0.1.0`、`v0.2.0`；S2-1/S2-2 接入 + S2-3 真机通过；S2-9 需求修订 v1.5/v1.6 代码与 L1/L2 完成（设备离线，L3/L4 待复测）；**v1.8 阶段门禁调整：S2-5 真机绑定验收与 S4 后置到传感器到位后收尾，S2-7 与 S5-1~S5-5 提前** |
| 当前任务 | 离线纯逻辑完成（UnitConverter / S3-5 / S3-4 / S2-4 预览审计 / S2-6 `DriveLockPolicy`）+ Android 侧离线编码：S0-4 导出入口、S2-4 配对 UI、S3-2/3 小工具、S2-6 `LockMaskView`、S3-4 `WidgetPublisher`、S3-6 重启/重装引导、I-016 小工具 1×2/1×1 双形态与纵向调高完成；L1/L2 通过 |
| 下一任务 | S3 离线项（S3-1~S3-6 + I-016）已完成，S3-7 真机验收 + Tag `v0.4.0` 待设备；设备在线后优先验证小工具 3 满高/6 半高、长按调高切换与引导对话框；复测 `TC-S2-01/02/04/04b/05/11/12`、补 L3（`TC-S0-04`、`TC-S2-06/07/09/10`、`TC-S3-01~07`、`TC-S2-03`）并推进 S2-8/S3/S2-7/S5-1~S5-5；传感器到位后 S4 + S2-5 → S5-6 发布 |
| 代码状态 | `DriveModeGuard` 单开关恢复+15s 启动保护窗口，v1.6 增加 `onStartup(boolean powerOnCycle)`、ECU 基线/运动采纳、窗口内用户切换采纳；`CarSession` 以 `SystemClock.elapsedRealtime()<120s` 判定上电会话，仅上电会话恢复模式与关闭 ISS；`IssGuardStateMachine` 仅经济/舒适生效、进入时 ISS=1 立即写 0、运动模式关窗口不写；`Settings` 新键 `restore_last_drive_mode`/`last_drive_mode`/`tank_capacity_override`，`tank_capacity_l` 默认 50（40~80）；`FuelReader` 标定优先与动态重算；设置页新增油箱标定 UI；新增纯逻辑 `UnitConverter` 压力换算、`WidgetStatusResolver`（小工具展示态）、`WidgetPublishPolicy`（小工具推送节流）、`TpmsImportPreview`/`TpmsPairingAudit`（S2-4 预览与配对审计）、`DriveLockPolicy`（S2-6 行车锁定：非驻车即锁，行驶/不可读文案）；设置卡“日志诊断”行可点击后台导出日志并 Toast 路径/失败；新增 `TpmsPairingController`（`ACTION_OPEN_DOCUMENT` 读取 ≤64KB → 解析 → 预览对话框 → 确认原子应用 → `AUDIT_PAIR` 审计 + `getFilesDir()/tpms/imported-config.json` 副本）与设置卡配对来源摘要/快速配对入口（`DriveLockPolicy` 锁定门禁）；新增小工具 1×2 布局 `widget_tpms_fuel.xml` + `tpms_widget_info.xml` + 占位预览图（S3-2）；新增 `WidgetRenderer`/`TpmsWidgetProvider` 并注册唯一允许的 receiver（S3-3，`verify.sh` 组件基线同步细化）；新增自绘 `LockMaskView` 并叠加驾驶模式卡与设置卡（S2-6，车辆状态只读卡不遮挡），模式/设置/配对入口统一用 `DriveLockPolicy` 锁定；新增 `WidgetPublisher` 并在 `CarSession` 接线（S3-4：车况/油量/服务存活 → 缓存 → 节流 → 主线程渲染推送；胎压入口待 S4/S2-7）；`CoreService.isRunning()` + Provider 重启后 `serviceAlive` 修正、设置卡“桌面小工具”引导与 `requestPinAppWidget` 按钮（不支持时弹 launcher 实际入口 `AlertDialog`）、小工具顶栏 `单位 · HH:mm`（S3-6）；I-016：`tpms_widget_info.xml` `minResizeWidth/Height=120/80dp`、`resizeMode=vertical`；新增 `widget_tpms_fuel_compact.xml` 紧凑布局，`WidgetRenderer.isCompact` 按 `appWidgetOptions` 选择，Provider `onAppWidgetOptionsChanged` 调高重绘；满高/半高字号与内边距按约 400×520 / 400×250px 槽位调整；**UI/小工具两轮优化**：①三列权重、`CarSilhouetteView` 车模剪影、权限折叠、小工具 2×2 卡片 + 每轮单位；②取消左侧静态导航、全宽三列 1.05/1/1.05、字号阶梯放大（value 40 / mode 34 / body 15 / caption 13）、小工具放大（满高 52sp / 半高 29sp）；L1/L2 通过，真机目检待设备 |
| 构建状态 | `scripts/test.sh` 全部 L2 通过（DriveModeGuard 13 / DriveLockPolicy 65 / IssGuard 9 / FuelReader 5 / CarRepository 4 / Settings 9 / TpmsConfigImporter 16 / TpmsImportPreview 97 / UnitConverter 22 / WidgetStatusResolver 28 / WidgetSizeResolver 12 / WidgetPublishPolicy 30 / WidgetLayoutConsistency 等）；`dist/e03-app-0.1.0-7d2fc9a.apk`（124738 字节，工作区含第二轮 UI 重排）；`verify.sh` PASS |
| 远程仓库 | `origin=https://github.com/ldzero/e03-apk.git`，已推送 `main`（`4fb512f..f6da289`：离线工具链 JDK/SDK 474 文件约 305MB 入库；此前 `caa89b5..6dd6285` 两轮 UI/小工具优化） |
| 最近提交 | `1055239`（test(s3) 小工具尺寸判定/双布局一致性 L2）+ `cd458e6`（feat(s3) I-016 1×2/1×1 双形态与纵向调高）+ `5f1b36b`（docs(issue) 修正 I-016 为 3×2）+ `0c6a3d5`（feat(s3) S3-6 重启/重装引导）；此前 `a5457a9`（S3-4 推送）、`630b9f8`（S2-6 遮罩）、`777b671`（S3-3 渲染）、`7eec229`（S3-2 布局）、`914e61a`（S2-4 配对 UI）、`2f0850d`（S0-4 导出入口）、`16d97ef`（S2-4 预览审计）、`2e93890`（DriveLockPolicy）、`64bb83f`/`e6a683b`/`99244de`（离线纯逻辑）；Tag `v0.1.0`、`v0.2.0` |

## 2. 已完成

- 需求规格说明书 v1.4、开发设计文档 v1.4
- AI 协作文档：AGENTS、INDEX、STATUS、TASKS、CONTRACTS、RUNBOOK、ENV、TESTPLAN、用例、ADR、追踪矩阵等
- Git 仓库瘦身：排除 `E03-APK-DevKit/tools/`，`.git` 约 25MB；工具链本地验证（Git Bash、JDK、aapt2、adb、Python 3.10）
- S0-1~S0-5：工程骨架、构建/安装/校验脚本、日志、前台服务空壳、静态主界面（L1/L2 通过）
- S1-1~S1-6：车控连接、车况聚合、油量续航、主界面绑定、权限引导、降级过期（L2 通过）
- S2-1/S2-2/S2-4(Importer)/S2-6(逻辑侧)/S3-1：纯逻辑先行，L2 通过（`11 + 9 + 7 + 6 + 9 + 16 + 9` 等用例）
- **S0-6 真机安装/启动/服务/通知/布局/卸载清理**（2026-12-30）：安装 `Success`、冷启动 477~488ms、`CoreService` 前台通知 ID 1001、1280×720 布局完整、卸载后无服务/通知/无障碍/白名单残留
- **S0-7**：Tag `v0.1.0`（`TC-S0-04` L3 导出因 `AppLog.export()` 无 UI 入口标 BLOCKED 待补）
- **S1 实机只读验收**（2026-12-30）：
  - `TC-S1-01` 车控连接 PASS（修复 I-011 后：`车控连接成功 fn=CarFunctionImpl sensor=SensorImpl carInfo=CarInfo`）
  - `TC-S1-03` 驾驶模式读取 PASS（人切换 经济→舒适→运动→舒适，回调→复核 <100ms）
  - `TC-S1-04` ISS 读取 PASS（人切换 关→开→关，回调→快照 <15ms；修复 I-012 后 UI 展示“启停 开/关”）
  - `TC-S1-05`/`TC-S1-06` 油量 22.0 L / 箱容 55.0 L / 续航原始 0 且油量>5L 显示 `--` PASS
  - `TC-S1-07` 权限引导 PASS（五项跳转；定位/电池授权刷新 1/5→2/5→3/5；通知使用权/无障碍实际开启待 S5 声明 Service）
  - `TC-S1-08` 降级/过期 PASS（停止服务 120s 保持 `--`/灰显/保留更新时间/重试，重启服务恢复实时）
  - `TC-S1-09` 主界面绑定 PASS（实时刷新、切页停/启数据源、无 ANR）
  - `TC-S1-02` PARTIAL：退避重连（1s→30s）与服务停启恢复通过；真实车控链路断开/重启车机项豁免待人工（I-007）
- **S1-7**：Tag `v0.2.0`
- 修复缺陷：I-011（`AdaptApiClient` 连接线程补 `Looper.prepare()`，P0）、I-012（主界面补 ISS 启停展示行，P1）
- **S2 接入与实车控制**（2026-12-30）：
  - `71ad6bb`：车控会话下沉 `CoreService`/`CarSession`；新增 `SharedPrefsStore`；`AdaptApiClient.writeFunction` 真机写入通道（两参优先）
  - `6c03537`：模式按钮/记忆开关/启停守护开关/写结果提示接线（S2-3）
  - `617cde6`：ISS 守护延迟复核修复 I-013
  - `TC-S2-01` 驾驶模式记忆 PASS（点击运动→AUDIT→`adb reboot`→连接自动恢复写入 `trigger=connect`）
  - `TC-S2-02` 不抢占手动切换 PASS（手动切舒适→目标跟随、无写回；重启后 `target=570491138` 不恢复运动）
  - `TC-S2-03` BLOCKED（安全规则不做行驶写入；L2 `notParked` + UI 预检查覆盖）
  - `TC-S2-04` ISS 守护连续切换 PASS（每次联动 ISS 写回 0，间隔≥6s，单轮 1/3；I-013 修复后复测 2/2）
  - `TC-S2-05` 窗口外手动 ISS PASS（只记录不干预，UI 启停 开）
  - `TC-S2-10` 写入审计 PARTIAL（模式/ISS 审计字段完整；配对审计待 S2-4）
  - 回归：服务停止/启动后 `CarSession stop/start` 连接恢复正常，S1 能力未退化
- **S2-9 需求修订 v1.5（2026-12-30）**：
  - 文档：SRS v1.5、SDD v1.5、CONTRACTS v1.5、ADR-0007/0008/0009、任务卡 S2-9、用例 TC-S2-01/02/04/04b/05/11/12（`bd39f77`）
  - 代码：驾驶模式单开关恢复 + 15s 启动保护窗口（信号未就绪/非驻车每 1s 重试）；ISS 守护仅经济/舒适、进入时 ISS=1 立即写 0、运动模式关窗口不写、上电关闭；油箱默认 50L + 覆盖开关默认开 + 设置页 −/+ 调整；车速 km/h 口径回归（raw 40→40，无 3.6）
  - L1：`build.sh`、`verify.sh` PASS；L2：`test.sh` 全量通过（DriveModeGuard 10 / IssGuard 9 / FuelReader 5 / CarRepository 4 / Settings 9）
  - ADB 常驻诉求：普通 APK 无法保证（init 覆盖 `persist.sys.usb.config`），记录 I-014 与 ENV 处理建议，不 root/不改系统分区
  - 待设备：TC-S2-01/02/04/04b/05/11/12 真机复测
- **S2-9 v1.6 上电时序适配（2026-12-30）**：
  - 背景：ECU 约 1~2s 启动即显示默认模式，Android 车机约 15s 启动（ADR-0010）
  - 代码：`onStartup(boolean powerOnCycle)`；上电会话判定 `elapsedRealtime()<120s`；窗口内首次合法读数为 ECU 基线，偏离基线或首次即运动（ECU 默认不会运动）视为用户选择并采纳、停止恢复；中途启动跳过自动恢复与上电关闭 ISS
  - L1/L2：`test.sh`（DriveModeGuard 13 用例）、`build.sh`、`verify.sh` 全通过；证据 `docs/evidence/S2/L2/20261230-1550/`
  - 待设备：上电期间用户切运动采纳、中途启动不覆盖、上电 ISS 关闭与运动不写
- **启动时序调研（2026-12-30，文档 v1.7）**：
  - 冷启动实测：内核/fsck 0~4.6s、zygote 5.32s、360 环影 native 守护 5.60s、bootanim 9.26~25.26s、`boot_completed` 17.4s、Launcher ~19.9s、桌面卡片 23~30s
  - 结论：普通 APK 无法缩短整体开机时间，最早约 19~25s 由系统绑定通道拉起；本 APK 不注册 BOOT_COMPLETED、无 native 服务、不增加开机负担；v1.6 的 120s 上电会话判定仍适用
  - S5 要求：优先通知监听/无障碍通道；启动 Intent 必须携带“开机触发”标记，避免被 120s 判定误判为中途启动（已记入 TASKS S5-1/2/3 与 KNOWN-LIMITS 第 7 节）
- **v1.8 门禁调整与离线纯逻辑（2026-12-30）**：
  - 文档：SRS/SDD v1.8、`docs/TPMS-GUIDE.md`（TPMS 协议采集与开发指南）、TASKS 依赖/门禁/离线池、S3 任务卡（`2008d82`）
  - 门禁：S2-5 真机绑定验收（`TC-S2-08`）与 S4 后置到传感器到位后收尾；S2-7 模拟协议与 S5-1~S5-5 提前；S3-4/S3-5 逻辑侧放宽 S3-3 依赖
  - 代码/测试：`UnitConverter` 压力换算（`UnitConverterTests` 22 断言）、S3-5 `WidgetStatusResolver`（28 断言）、S3-4 `WidgetPublishPolicy`（27 断言）、S2-4 `TpmsImportPreview`/`TpmsPairingAudit`（`TpmsImportPreviewTests` 97 断言）；L1/L2 全通过
  - 证据：`docs/evidence/S3/L2/20261230-1630/result.md`、`docs/evidence/S2/L2/20261230-1643/result.md`
- **S2-6 锁态纯逻辑（v1.9 / I-015 方案 A，2026-12-30）**：
  - 文档：SRS/SDD v1.9 统一行车锁定口径为“非驻车（车速 ≥1 km/h 或不可读）”，不可读文案“无法确认驻车状态 / 停车后即可操作”；I-015 关闭
  - 代码/测试：`DriveLockPolicy`（`DriveLockPolicyTests` 65 断言：驻车边界 0/0.5/0.9/0.999 不锁、≥1 行驶锁、null/NaN/负/±Infinity 不可读锁、与 `isParked` 全输入一致、文案无“P 挡”）；L1/L2 全通过
  - 证据：`docs/evidence/S2/L2/20261230-1656/result.md`；`LockMaskView` 遮罩待实现/设备
- **S0-4 日志导出 UI 入口（2026-12-30，Android 侧离线编码第 1 项）**：
  - `card_settings.xml` 日志诊断行可点击 → `MainViewBinder.exportLogs()` 后台线程调用 `AppLog.export()`，主线程 Toast 导出路径/失败原因（`toast_log_exported`/`toast_log_export_failed`）；无新增权限/组件
  - L1：`build.sh`/`verify.sh` PASS；L3 真机导出取证待设备
  - 证据：`docs/evidence/S0/TC-S0-04/20261230-1658/result.md`
- **S2-4 快速配对 UI（2026-12-30，Android 侧离线编码第 2 项）**：
  - `TpmsPairingController`：`ACTION_OPEN_DOCUMENT` 读取（上限 64KB+1）→ 解析校验 → 预览 → 确认原子应用（后台线程，补耗时）→ `AUDIT_PAIR` 日志 + `getFilesDir()/tpms/imported-config.json` 副本
  - `MainActivity`/`MainViewBinder`/`card_settings.xml`/`strings.xml`：快速设置入口锁定门禁（`DriveLockPolicy`）、框架 `AlertDialog` 预览（轮位/名称/MAC/协议回退/中文警告）、结果 Toast、来源摘要刷新；无新权限/组件
  - L1/L2：`build.sh`/`verify.sh` PASS、L2 全通过；L3/L4 `TC-S2-06/07/09/10` 待设备
  - 证据：`docs/evidence/S2/TC-S2-06/20261230-1700/result.md`
- **S3-2 小工具 1×2 布局（2026-12-30，Android 侧离线编码第 3 项）**：
  - `widget_tpms_fuel.xml`（仅 LinearLayout/TextView/ProgressBar，四轮 2×2、油量/续航、进度条、状态行）、`tpms_widget_info.xml`（120×160dp、`home_screen`、`resizeMode=none`、`updatePeriodMillis=0`）、`widget_preview.xml` 占位
  - L1：`build.sh`/`verify.sh` PASS；L4 目检 `TC-S3-07` 待设备；Provider/Receiver 注册在 S3-3
  - 证据：`docs/evidence/S3/TC-S3-07/20261230-1701/result.md`
- **S3-3 小工具渲染/Provider（2026-12-30，Android 侧离线编码第 4 项）**：
  - `WidgetRenderer`：四轮压力（`UnitConverter.formatPressure` 按设置单位）、油量百分比/进度条/续航、状态行（`WidgetStatusResolver`，非实时灰显）、点击打开 `MainActivity`；
  - `TpmsWidgetProvider`：`onUpdate` 只读缓存渲染不启动服务/不做 BLE；`REFRESH_WIDGET` 重渲染缓存；`onEnabled` 尝试启动前台服务失败仅记录；
  - Manifest 声明唯一 receiver `TpmsWidgetProvider`（`exported=true`、`APPWIDGET_UPDATE` + meta-data）；`verify.sh` 组件基线改为禁止 `BOOT_COMPLETED`、仅允许该 receiver；
  - L1/L2：`build.sh`/`verify.sh` PASS、L2 全通过；L3/L4 `TC-S3-01~07` 待设备
  - 证据：`docs/evidence/S3/TC-S3-02/20261230-1703/result.md`
- **S2-6 LockMaskView 行驶遮罩（2026-12-30，Android 侧离线编码第 5 项）**：
  - `LockMaskView`（自定义 FrameLayout：半透明圆角遮罩 + Canvas 自绘锁图标 + 两行文案，可见时拦截全部触摸）叠加于驾驶模式卡与设置卡；车辆状态只读卡不遮挡（行车仍可查看）
  - `MainViewBinder`：`tick()` 按 `DriveLockPolicy.resolve(speedKph)` 同步显隐/文案；模式按钮预检查改用 `DriveLockPolicy.isLocked`（与遮罩/写入/配对同源）
  - L1/L2：`build.sh`/`verify.sh` PASS、L2 全通过；L3/L4 `TC-S2-03` 待设备
  - 证据：`docs/evidence/S2/TC-S2-03/20261230-1705/result.md`
- **S3-4 WidgetPublisher 服务推送（2026-12-30）**：
  - 新增 `core/WidgetPublisher.java`：`onVehicleState` 合并油量快照 → `WidgetPublishPolicy` 节流（首次/连接变化/油量未知→已知立即推送并 `markPublished` 同步基准；油量变化 >0.5L 立即，否则 30s）→ 写缓存 → 主线程渲染推送；`onTyresChanged` 1000ms 节流入口（待 S4/S2-7 胎压源）；`onServiceAlive` 立即刷新“服务未运行”；无小工具实例时只写缓存
  - `CarSession`：`start/stop` 上报服务存活；`handleSnapshot` 与 1s 油量刷新后上报车辆状态
  - L1/L2：`WidgetPublishPolicyTests` 30 断言、`build.sh`/`verify.sh` PASS；L3/L4 `TC-S3-02/04/05` 待设备
  - 证据：`docs/evidence/S3/TC-S3-02/20261230-1709/result.md`
- **S3-6 重启保留/重装引导（2026-12-30）**：
  - 重启保留：`CoreService.isRunning()` 进程内标志；`TpmsWidgetProvider` 渲染前若缓存 `serviceAlive=true` 而服务未运行则修正为 `false`（显示“服务未运行”等灰显态），不注册 `BOOT_COMPLETED`；实例由系统 Launcher 保留
  - 重装引导：设置卡新增“桌面小工具”说明与 `add_widget_button`，点击优先 `requestPinAppWidget`（API 26+，先检查 `isRequestPinAppWidgetSupported()`），不支持/失败回退手动添加路径 Toast；受 `LockMaskView` 锁定保护
  - 点击打开复核：`WidgetRenderer` PendingIntent 指向 `MainActivity`（`FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE`、`NEW_TASK | CLEAR_TOP`）
  - FR-11 规则 4 补齐：小工具顶栏显示 `单位 · HH:mm`
  - L1/L2：`build.sh`/`verify.sh` PASS、L2 全通过；L4 `TC-S3-01/03/06` 待设备
  - 证据：`docs/evidence/S3/TC-S3-03/20261230-1711/result.md`
- **I-016 小工具 1×2/1×1 双形态适配（2026-12-30）**：
  - SRS/SDD v1.10、KNOWN-LIMITS 第 4 节同步：E03 桌面 3 列 × 2 行小工具页、下部 91px SystemUI 任务栏、下取整跨度（1×2=3:4 / 1×1=3:2）、launcher 无 `requestPinAppWidget`
  - 代码：`tpms_widget_info.xml` `resizeMode=vertical`、`minResizeWidth/Height=120/80dp`；重写 `widget_tpms_fuel.xml`（满高，约 400×520px 字号）、新增 `widget_tpms_fuel_compact.xml`（半高 3:2，约 400×250px）；`WidgetRenderer.isCompact` 按 `appWidgetOptions` 选布局；Provider `onAppWidgetOptionsChanged` 调高重绘；Publisher 按实例选布局；S3-6 不支持 pin 时弹 launcher 入口引导对话框
  - L1/L2：`build.sh`/`verify.sh` PASS、L2 全通过；L4 目检/调高刷新待设备
  - 证据：`docs/evidence/S3/TC-S3-07/20261230-1734/result.md`
- **本地可测任务审计与 L2 补充（2026-12-30，设备离线）**：
  - 审计确认无仅靠桌面完成的剩余功能任务；补齐 I-016 新增逻辑的本地测试：`WidgetSizeResolver`（纯逻辑）+ `WidgetSizeResolverTests` 12 断言、`WidgetLayoutConsistencyTests`（双布局 id 一致/仅 RemoteViews 控件/声明校验）
  - `test.sh`/`build.sh`/`verify.sh` 全通过；未发现功能缺陷需修复
  - 证据：`docs/evidence/S3/L2/20261230-1739/result.md`
- **UI / 小工具界面优化（2026-12-30，用户确认范围：小工具重排 + 主界面信息架构 + 视觉打磨）**：
  - 主界面：三列权重 `1.15 / 1 / 0.95` → `0.95 / 1 / 1.15`；车辆状态卡新增本地 `CarSilhouetteView` 自绘俯视剪影（替代“车模占位”文案块，纯 Canvas、无图片/网络资源、不拦截触摸）；`PermissionCardView` 默认折叠为单行标题（“权限引导（x/5 已授权）+ 展开/收起”，≥48dp 触控高度），展开仍为 5 项完整引导；删除过时底注“静态骨架 · 未接入车控 / BLE”
  - 视觉打磨：`dim` 45%→58%、`dimmer` 28%→36%；字号阶梯 title 17 / section 15 / body 14 / caption 12 / value 26 / value_small 19 / nav 13sp；遮罩标题 17 / 副标题 13sp
  - 小工具：1×2 满高改 2×2 胎压卡片网格（`bg_surface_box`，压力 44sp + 每轮单位 15sp、轮位 15sp，行/列间距 12dp、权重填满槽位），底部燃油 20sp / 油量·续航 15sp / 10dp 进度条 / 状态 15sp；1×1 半高压力 24sp + 单位 10sp、燃油 15sp；`WidgetRenderer` 绑定四轮单位文本（随 bar/psi/kPa 与过期灰显规则），`WidgetLayoutConsistencyTests` 新增 4 个单位 id 校验
  - L1/L2：`test.sh`（含 `WidgetLayoutConsistencyTests`）、`build.sh`、`verify.sh` PASS；离线等比例渲染图见 `docs/evidence/UI/20261230-1747/`；真机 `screencap` 与交互目检待设备
  - 文档：SDD 10.1/10.2/10.4/10.5 同步（令牌、列权重与字号阶梯、车模剪影、小工具视觉）
- **UI / 小工具第二轮重排（2026-12-30，按“第一性原理 + 放大字号”确认范围）**：
  - 取消左侧静态导航（无交互/无页面切换，冗余）；内容区扩为全宽三列，权重 `1.05 / 1 / 1.05`（车辆 / 驾驶模式 / 设置）
  - 重建字号阶梯：caption 13 / body 15 / section 16 / title 18 / status 15 / button 19 / mode 34 / value 40 / value_small 24sp；顶栏品牌 20sp、状态胶囊 44dp/15sp/圆点 10dp；胎压格 104dp、模式按钮 76dp、设置行 56dp、分段 52dp、进度条 12dp；锁遮罩 20/15sp + 44dp 图标；权限面板同步放大（标题 16、名称 15、说明 13）
  - 小工具：1×2 满高品牌 22sp + 时间 17sp、压力 52sp + 每轮单位 17sp、轮位 17sp、卡片内边距 16dp、燃油 24sp、油量/续航 17sp、状态 17sp、进度条 12dp；1×1 半高品牌 15sp + 时间 12sp、压力 29sp + 单位 12sp、轮位 13sp、燃油 18sp、油量/续航与状态 13sp、进度条 8dp、左右权重 1:1
  - 文档：SRS 9.2/9.3/FR-12（取消左侧导航）、SDD 5.1.1/10.1/10.2/10.4/10.5、testcases/S0 TC-S0-06 同步
  - L1/L2：`test.sh`、`build.sh`、`verify.sh` PASS；离线渲染图见 `docs/evidence/UI/20261230-1802/`；真机 `screencap` 目检待设备
- **离线工具链与车机提取文件入库（2026-12-30）**：
  - `E03-APK-DevKit/tools/`（JDK 24.0.2 + Android SDK，474 文件约 305MB）自 `.gitignore` 移出并纳入 Git（`.gitattributes` 标记 `tools/**` 二进制原样保存），提交 `f6da289` 已推送 `origin/main`；clone 后可直接构建
  - 车机提取文件 `E03-APK-DevKit/extracted/`（38 文件约 74MB，含 `framework-jars.tar` 40MB、`logcat-full.txt` 24MB）与 `reference/`（349 文件约 13MB）此前已入库并推送
  - 原始抓包目录（111 文件约 1.4GB）打包为 `e03-system-capture-20261229-170931.tar`（1,469,390,336 字节，SHA256 `83d48da2…a028`），以 Release 附件上传成功：tag `capture-20261229-170931`、asset id `975332628`、状态 `uploaded`；链接 `https://github.com/ldzero/e03-apk/releases/download/capture-20261229-170931/e03-system-capture-20261229-170931.tar`（未走 Git/LFS，避免超单文件 100MB 与 LFS 1GiB 配额）
  - GitHub 对 `jdk/lib/modules` 80.4MB 给出 >50MB 建议警告（未超 100MB 单文件上限）；原始 tar 打包件保留本地 `dist/release/`（Git 忽略）
  - 文档：ADR-0006 标记被取代、ENV 第 2/4 节、ISSUES I-004 关闭、SDD 12.3、KNOWN-LIMITS、AGENTS 仓库布局同步
- 证据归档：`docs/evidence/S0/`、`docs/evidence/S1/`、`docs/evidence/S2/TC-S2-01|02|03|04|05|10/`、`docs/evidence/S2/L2/20261230-1535/`、`docs/evidence/S2/L2/20261230-1550/`、`docs/evidence/S3/L2/20261230-1630/`

## 3. 待人工确认 / 阻塞

> 详情与处理记录以 [ISSUES.md](ISSUES.md) 为准，本节只列摘要。

| 编号 | 事项 | 影响 | 责任 |
|---|---|---|---|
| I-001 | 真实 TPMS 品牌/型号/MAC/UUID/数据格式 | S4 与 S2-5 真机绑定验收后置到传感器到位后（v1.8 门禁）；S2-7 模拟协议不受阻 | 人（实车测试） |
| I-002 | 低功耗策略与参数 | S4 后补充设计 | 人（实车测试） |
| I-006 | 签名密钥与证书指纹 | 发布 | 人（本地保管） |
| I-007 | 实车 L4 剩余项：TC-S1-02 真断线、S2-01~05（写入/重启；S2-9 已改 v1.6，待复测）、S4 胎压、S5 自启保活 | 阶段验收 | 人 |
| I-010 | SRS 8.2 括号项与 8.5/契约“未知 protocol 回退并提示”冲突 | S2-4 导入行为歧义 | 人（待确认） |
| I-014 | 车机重启后 ADB 调试自动关闭（init 覆盖 `persist.sys.usb.config`），普通 APK 无法常驻 | 每次重启需人工开 ADB；下次在线可试 `settings put global adb_enabled 1` | 人/AI |
| W-01 | 豁免记录（S0/S1 Tag）：`TC-S0-04` L3 导出 UI 入口已补（待设备复验）；`TC-S1-02` 真断线/重启；`TC-S1-04` 非法 ISS 注入（逻辑覆盖） | 后续在 S5/人工 L4 复核 | 人/AI |

## 4. 最近证据

| 日期 | 任务 | 证据 |
|---|---|---|
| 2026-12-29 | 文档基线 | `docs/`、Git 提交 `daa3b37` |
| 2026-12-29 | S0-3 日志 L2/轮转/导出 | `docs/evidence/S0/TC-S0-04/20261229-2304/` |
| 2026-12-30 | S0-1~S1-6 离线 L1/L2 与静态证据 | `docs/evidence/S0/`、`docs/evidence/S1/`（0536~0543） |
| 2026-12-30 | S2-1/S2-2、Settings/Json/TpmsConfigImporter、S3-1 L2 | `docs/evidence/S2/L2/20261230-0900/`、`20261230-0939/`、`docs/evidence/S3/L2/` |
| 2026-12-30 | S0-6 真机安装/启动/服务/通知/布局 | `docs/evidence/S0/TC-S0-02/`、`TC-S0-05/`、`TC-S0-06/` 各自 `20261230-1123/` |
| 2026-12-30 | S0-6 卸载清理 | `docs/evidence/S0/TC-S0-07/20261230-1140/` |
| 2026-12-30 | TC-S0-04 L3 导出（BLOCKED，无 UI 入口） | `docs/evidence/S0/TC-S0-04/20261230-1123/` |
| 2026-12-30 | TC-S1-01 连接失败（I-011）→ 修复后通过 | `docs/evidence/S1/TC-S1-01/20261230-1118/` |
| 2026-12-30 | TC-S1-01 干净构建复验（`4b529b4`） | `docs/evidence/S1/TC-S1-01/20261230-1141/` |
| 2026-12-30 | TC-S1-02 退避重连与服务停启恢复（PARTIAL） | `docs/evidence/S1/TC-S1-02/20261230-1135/` |
| 2026-12-30 | TC-S1-03/04 实车模式/ISS 切换 | `docs/evidence/S1/TC-S1-03/20261230-1148/`、`TC-S1-04/20261230-1150/` |
| 2026-12-30 | TC-S1-05/06/09 油量/续航/绑定 | `docs/evidence/S1/TC-S1-05/`、`TC-S1-06/`、`TC-S1-09/` 各自 `20261230-1126/` |
| 2026-12-30 | TC-S1-07 权限引导 | `docs/evidence/S1/TC-S1-07/20261230-1126/` |
| 2026-12-30 | TC-S1-08 降级/过期/恢复 | `docs/evidence/S1/TC-S1-08/20261230-1132/` |
| 2026-12-30 | S2 接入 S2-3/S2-1/S2-2 真机（连接/写入/审计/重启） | `docs/evidence/S2/TC-S2-01/20261230-1214/`、`TC-S2-02/20261230-1224/` |
| 2026-12-30 | TC-S2-03 行车拒绝（BLOCKED，安全约束） | `docs/evidence/S2/TC-S2-03/20261230-1200/` |
| 2026-12-30 | TC-S2-04/05 ISS 守护写回与窗口外不干预 | `docs/evidence/S2/TC-S2-04/20261230-1209/`、`TC-S2-05/20261230-1211/` |
| 2026-12-30 | TC-S2-10 写入审计（模式/ISS） | `docs/evidence/S2/TC-S2-10/20261230-1208/` |
| 2026-12-30 | S2-9 v1.5 需求修订 L1/L2 | `docs/evidence/S2/L2/20261230-1535/result.md` |
| 2026-12-30 | S2-9 v1.6 上电时序适配 L1/L2 | `docs/evidence/S2/L2/20261230-1550/result.md` |
| 2026-12-30 | S3-4/S3-5 逻辑侧 + UnitConverter 压力换算 L1/L2 | `docs/evidence/S3/L2/20261230-1630/result.md` |
| 2026-12-30 | S2-4 导入预览/审计模型 L1/L2 | `docs/evidence/S2/L2/20261230-1643/result.md` |
| 2026-12-30 | S2-6 锁态纯逻辑（I-015 方案 A）L1/L2 | `docs/evidence/S2/L2/20261230-1656/result.md` |
| 2026-12-30 | S0-4 日志导出 UI 入口 L1（L3 待设备） | `docs/evidence/S0/TC-S0-04/20261230-1658/result.md` |
| 2026-12-30 | S2-4 快速配对 UI L1（L3/L4 待设备） | `docs/evidence/S2/TC-S2-06/20261230-1700/result.md` |
| 2026-12-30 | S3-2 小工具 1×2 布局 L1（L4 待设备） | `docs/evidence/S3/TC-S3-07/20261230-1701/result.md` |
| 2026-12-30 | S3-3 小工具渲染/Provider L1（L3/L4 待设备） | `docs/evidence/S3/TC-S3-02/20261230-1703/result.md` |
| 2026-12-30 | S2-6 LockMaskView 行驶遮罩 L1（L4 待设备） | `docs/evidence/S2/TC-S2-03/20261230-1705/result.md` |
| 2026-12-30 | S3-4 WidgetPublisher 服务推送 L1/L2（L3/L4 待设备） | `docs/evidence/S3/TC-S3-02/20261230-1709/result.md` |
| 2026-12-30 | S3-6 重启保留/重装引导 L1（L4 待设备） | `docs/evidence/S3/TC-S3-03/20261230-1711/result.md` |
| 2026-12-30 | I-016 小工具 1×2/1×1 双形态与纵向调高 L1（L4 待设备） | `docs/evidence/S3/TC-S3-07/20261230-1734/result.md` |
| 2026-12-30 | 本地可测审计 + I-016 尺寸判定/布局一致性 L2 | `docs/evidence/S3/L2/20261230-1739/result.md` |
| 2026-12-30 | UI/小工具界面优化（离线渲染 + L1/L2，真机目检待设备） | `docs/evidence/UI/20261230-1747/result.md` |
| 2026-12-30 | UI/小工具第二轮重排：去导航 + 字号放大（离线渲染 + L1/L2，真机目检待设备） | `docs/evidence/UI/20261230-1802/result.md` |

## 5. 下一步

0. **S3 离线项（S3-1~S3-6 + I-016 双形态/纵向调高）已全部完成**；S3-7 真机验收与 Tag `v0.4.0` 待设备；设备在线后优先验证小工具 3 满高/6 半高、长按调高布局切换与引导对话框，并补 `TC-S3-01~07` 等 L3 证据。同时真机 `screencap` 复核两轮 UI/小工具优化（全宽三列无截断、字号实际观感、`CarSilhouetteView` 绘制、设置卡权限折叠点击与滚动、1×2 卡片网格/1×1 半高溢出、行车遮罩文案）。
1. **设备在线后先复测 S2-9 真机项**：`TC-S2-01/02/11`（上电恢复/窗口重试/跟随）、`TC-S2-04/04b/05`（经济↔舒适/上电默认 ISS=1/运动不写/窗口外手动 ISS）、`TC-S2-12`（油箱标定 UI 与 44%/40%）；并尝试 `adb shell settings put global adb_enabled 1` + `adb reboot` 验证 ADB 是否能保留（I-014）。
2. **S2-4 配对 UI（优先）**：实现 `TpmsPairingController` + `ACTION_OPEN_DOCUMENT`（`application/json`）读取 ≤64KB → `TpmsConfigImporter` 解析校验 → 预览对话框（轮位/MAC/协议/警告）→ 确认原子应用；补 `TC-S2-06/07/09` 真机与 `TC-S2-10` 配对审计。
3. **S2-6 行驶遮罩**：实现 `LockMaskView`（车速 ≥1 覆盖驾驶模式/设置/传感器区并拦截触摸，文案“行驶中不可操作 / 停车后即可操作”）；当前仅点击时预检查 + Toast。
4. **S0-4 日志导出 UI**：关于/日志诊断卡“查看”调用 `AppLog.export()`，补 `TC-S0-04` L3 导出证据。
5. **S2-8 收尾（不含 S2-5 真机绑定）**：补齐 S2-4/6/7 后按 `TC-S2-*` 验收并打 Tag `v0.3.0`；`TC-S2-08` 后置到 S4 收尾；S2-7 模拟协议联调需 debug 构建。
6. **S3 收尾**：S3-2/S3-3/S3-6 与 `TC-S3-*` 验收（胎压无数据/`--` 可验），Tag `v0.4.0`。
7. **S2-7 与 S5-1~S5-5 提前**：模拟协议联调、通知监听/无障碍/JobScheduler 自启、心跳/白名单/保活、全量验收（TPMS 真实数据项由 S4 补齐）；S5-6 发布待 S4 闭环。
8. **传感器到位后收尾**：按 [TPMS-GUIDE.md](TPMS-GUIDE.md) 采集 → S4-1~S4-7（含 `TC-S2-08` 手动配对真机绑定）→ Tag `v0.5.0` → S5-6 发布 `v1.0.0`。
9. 人侧事项：I-010 契约确认、I-006 签名密钥、I-007 剩余 L4（含 TC-S2-03 行驶拒绝）、传感器到位后提供真实样本。

## 6. 已知风险提醒

- 当前无 `INTERNET`、无 AndroidX、无 lambda，是硬约束。
- 设备在线期间注意：车控写入只在驻车且用户授权下进行；ISS 守护只写 0；不得抢占手动切换。
- `E03-APK-DevKit/tools/` 已入库（474 文件约 305MB），异地 clone 后可直接构建；本机 tools 为指向 `D:\E03-APK-DevKit\tools` 的 junction（Git 跟踪内容，clone 后为普通目录）；Git Bash 在 `D:\Program Files\Git\bin\bash.exe`。
- 车机 `cmd notification list_listeners` 不支持，残留检查改用 `settings get secure enabled_notification_listeners`。
- 车机信号在刚上电/未唤醒时油量可能短时读 0.0 L、ISS/模式为上次缓存；等待信号激活后为 22.0 L / 实时。
- 车机重启后默认驾驶模式为舒适/经济（实测两次重启），这是恢复上次模式有意义的场景；S5 自启未实现，重启后需人工打开应用才会触发恢复（`CoreService` 启动后进入 15s 启动保护窗口）。
- 切到“运动”时车机不会联动开启 ISS（实测）；v1.5 起 ISS 守护明确仅经济/舒适生效，运动模式关闭窗口不写 ISS。
- 车机重启后 ADB 调试自动关闭，普通 APK 无法常驻（I-014）。
- 车机 ROM 油箱容量标定为 55L 与实车 50L 不符；v1.5 默认 50L + 标定覆盖开关默认开。
- `TC-S2-03` 行驶拒绝受安全规则限制未做真车行驶测试，仅有 L2 与 UI 预检查；需人工在安全场地补验。
- `LockMaskView` 行驶遮罩已实现并接入驾驶模式卡/设置卡（隐藏时不影响交互，显示时拦截触摸）；L3/L4 实车行驶显隐与拦截待验证。
- v1.8 起 S2-5 真机绑定验收（`TC-S2-08`）与 S4 后置到传感器到位后收尾，传感器到位前先按 [TPMS-GUIDE.md](TPMS-GUIDE.md) 准备采集；S2-7 模拟协议与 S5-1~S5-5 不依赖真实传感器，可提前执行。
- `E03-APK-DevKit/env.sh` 导出的 `E03_PYTHON` 指向 WindowsApps `python3`；脚本已改为优先使用 `python` 3.10。
