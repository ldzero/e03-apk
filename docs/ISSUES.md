# 问题与缺陷（ISSUES）

> 状态：`OPEN` / `DOING` / `BLOCKED` / `RESOLVED` / `WONTFIX`
> 新问题用下方模板追加；AI 不得自行关闭需要人工确认的问题。

## 当前问题

| ID | 类型 | 描述 | 影响 | 责任 | 状态 |
|---|---|---|---|---|---|
| I-001 | 外部依赖 | 真实 TPMS 品牌/型号/MAC/UUID/数据格式未提供 | S4 无法闭环 | 人 | BLOCKED |
| I-002 | 设计待定 | 低功耗策略与参数待实车测试 | S4 后补充 | 人 | OPEN |
| I-003 | 同步 | GitHub 远程未推送 | 异地协作受阻 | 人 | RESOLVED（2026-12-30 已推送 `main` 至 `origin`，`a706cd2..e3bf1e3`） |
| I-004 | 环境 | `E03-APK-DevKit/tools/` 不在 Git | clone 后无法构建 | 人/AI | RESOLVED（2026-12-30 负责人决定纳入 Git：`.gitignore` 移除排除规则、`.gitattributes` 标记 `tools/**` 二进制；474 文件约 305MB，提交 `f6da289` 已推送 `origin/main`；仅 `jdk/lib/modules` 80.4MB 触发 GitHub >50MB 建议警告，未超 100MB 上限） |
| I-005 | 工具 | `python3` 指向 WindowsApps 3.14 | 脚本可能行为不一致 | AI | RESOLVED（用 `python` 3.10） |
| I-006 | 外部依赖 | 发布签名密钥与证书指纹未提供/未记录 | 无法发布、不能覆盖升级 | 人 | OPEN |
| I-007 | 流程 | 实车 L4 测试（模式/ISS/胎压/自启）未执行 | 阶段验收无法完成 | 人 | BLOCKED |
| I-008 | 环境 | 当前无已连接 ADB 设备/模拟器 | S0-3/S0-4/S0-5 的 L3 证据待补，S0-6 阻塞 | 人 | RESOLVED（2026-12-30 车机 `1EC8DD8A702` 已连接；S0/S1 L3 证据已归档，仅 TC-S0-04 导出待 UI 入口） |
| I-009 | 环境 | 本机无 Git Bash，且 `E03-APK-DevKit/tools`（jdk、android-sdk）缺失，`scripts/*.sh` 无法执行 | L1/L2 只能手工等价执行（javac/java），构建与 verify 结论需在具备工具链的机器复跑 | AI/人 | RESOLVED（Git Bash 在 `D:\Program Files\Git\bin\bash.exe`；tools 实际在 `D:\E03-APK-DevKit\tools`，仓库内用 junction 指向；`test.sh`/`build.sh`/`verify.sh` 已实跑通过） |
| I-010 | 需求 | SRS 8.2 第 5 条括号列“协议未知”为失败原因；SRS 8.5 表、R-17 与 CONTRACTS 第 4 节要求“未知 protocol 回退默认并提示” | S2-4 导入校验行为可能存在歧义；当前按 8.5/契约实现：回退 `ble_tpms_v1` 并记录 `unknown_protocol` 警告、不拒绝 | 人 | OPEN（待确认；若需改为拒绝，只改 `TpmsConfigImporter` 与测试） |
| I-011 | 缺陷（P0，已修复） | S1-1 车控连接线程 `e03-car` 未准备 Looper，真机首次连接抛 `RuntimeException: Can't create handler inside thread ... that has not called Looper.prepare()`，连接 100% 失败 | S1-01~S1-09、S2 全部车控读取/写入不可用 | AI | RESOLVED（`AdaptApiClient.attemptConnect()` 开头 `Looper.myLooper()==null` 时 `Looper.prepare()`，与探针 v9 实测一致；真机复测 `车控连接成功 fn=CarFunctionImpl sensor=SensorImpl carInfo=CarInfo`） |
| I-012 | 缺陷（P1，已修复） | S1-4 主界面未展示 ISS 状态（SDD 5.1.2 要求“启停 开/关/未知”、SRS FR-05 要求“展示开/关/未知”），TC-S1-04 无法在 UI 验收 | FR-05、TC-S1-04 | AI | RESOLVED（`card_drive_mode.xml` 增加“启停”行 + `iss_current_value`，`MainViewBinder` 按 `snapshot.iss` 绑定 开/关/未知，未知/非实时灰色；真机复验通过） |
| I-013 | 缺陷（P1，已修复） | ISS 守护写回 0 偶发回读仍为 1（车机模式切换后二次置 1 或写后生效延迟），事件驱动下失败后无重试，ISS 停留在开 | TC-S2-04 可靠性 | AI | RESOLVED（`CarSession.scheduleIssCheck` 对 ISS=1 追加 2.2s 延迟复核，仍为 1 时再次调用 `IssGuard.onIssChanged`；提交 `617cde6`；真机复测 2/2 写回成功，延迟复核分支未在真机触发） |
| I-014 | 环境/平台限制 | 车机每次重启后 ADB 调试自动关闭，希望 ADB 常驻 | 真机调试不便 | 人/AI | OPEN（普通 APK 无法保证：`dmesg.txt:858` 显示 init 启动把 `persist.sys.usb.config` 从 adb 覆盖为 host，且不 root/不改系统分区；每次重启需人工重新打开 ADB。下次设备在线时可尝试 `adb shell settings put global adb_enabled 1` 后 `adb reboot` 验证是否保留，结论记录到 ENV/RUNBOOK；不得通过 root 或修改系统属性实现） |
| I-015 | 需求边界 | 行车锁定阈值边界不一致：SRS 3.1/8.5（约 L216/L501）为“车速 <1 km/h 才允许写入/进入配对，≥1 或不可读拒绝”，而 SRS（约 L230/L296/L381）与 SDD 5.1/5.7.3/5.9.3 写“车速 >1 km/h 锁定/过期”；车速恰为 1.0 km/h 时写入被拒但遮罩可能不显示 | S2-6 锁态模型与 `LockMaskView` 阈值需统一；影响 TC-S2-03 / 行车锁定边界验收 | 人 | RESOLVED（2026-12-30 负责人确认方案 A：锁定 = 非驻车 `!DriveModeGuard.isParked(speed)`，车速 ≥1 km/h 或不可读即锁定；已同步 SRS/SDD v1.9 锁定阈值与文案，新增纯逻辑 `DriveLockPolicy` 与 L2 `DriveLockPolicyTests`；小工具过期阈值保持 SRS L337 的行驶 `>1 km/h` 60s / 驻车 300s，不在本问题范围） |
| I-016 | 需求/适配 | 小工具尺寸与交互需适配车机桌面 `XCLauncher3`（实车实测存在两种长宽比）：反查 APK/窗口 dump 得**下部 dock 为 `com.android.systemui/CarNavigationBar`（[0,629]-[1280,720]，高 91px）、上部可用区域约 586px（另有顶部状态栏 43px）**；小工具页为本机 pcode 选中的 **3 列 × 2 行**（`widgetpage_default_3x2` 3 个 `spanX=1,spanY=2` 组件；`launcher.db` container=-100 screen=0 仅 x=0..2；另一 `widgetpage_default` 4 列为非本机变体）；launcher 的 `addWidgetPlus` 同时支持 `1×2`（3 个竖向长条）与 `1×1`（高度减半、3×2=6 个）槽位；跨度用整数下取整 `spanX=minWidthPx/cellW`、`spanY=minHeightPx/cellH`（资源 cell 120×80dp=3:2 → 1×2=3:4、1×1=3:2）；launcher 仅展示 `widgetCategory` 1/97，无 `requestPinAppWidget`（仅 `requestPinShortcut`），S3-6 按钮必走手动回退 | SRS FR-11/9.4、SDD 5.9/10.5 仍按 4×2/固定 120×160dp 描述；当前仅固定 1×2(3:4)，未支持 1×1(3:2) 半高形态；布局按 120×160 像素预算设计，若 launcher 实际按 3 列动态分配槽位（约 400×550px）则字号偏小；S3-6 引导文案与 launcher 实际入口（“长按背景→小部件→添加小工具”、小工具页 `+`）不一致 | 人 | RESOLVED（2026-12-30 负责人确认：**同时支持 1×2 满高（3 个）与 1×1 半高（6 个），允许纵向调整高度**；已同步 SRS/SDD v1.10：`minResizeWidth/Height=120/80dp`、`resizeMode=vertical`；新增紧凑布局 `widget_tpms_fuel_compact.xml` 与按 `appWidgetOptions` 选择/`onAppWidgetOptionsChanged` 重绘；调整双布局字号以适配约 400×520 / 400×250px 槽位；S3-6 按钮不支持固定时弹 launcher 实际入口引导；L4 目检/调高刷新待设备） |

## 模板

```markdown
## I-xxx 标题

- 类型：缺陷 / 需求 / 环境 / 外部依赖
- 发现时间：
- 影响版本/任务：
- 状态：
- 责任：

### 现象
### 复现步骤
### 期望
### 证据
### 处理记录
```

## 处理规则

1. P0/P1 缺陷立即停止当前任务，记录并修复；
2. 需要实车/传感器/密钥的，标 `BLOCKED` 并发起人工测试；
3. 修复后补测试用例，更新 TRACEABILITY 与 STATUS；
4. 关闭前必须有证据。
