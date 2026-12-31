# E03 车机第三方 APK 开发设计文档（SDD）

| 项目 | 内容 |
|---|---|
| 项目名称 | 领克 E03 车机助手（`com.lynkco.e03app`） |
| 文档版本 | v1.10（设计基线，修订版） |
| 编写日期 | 2026-12-29 |
| 对应需求 | [E03-APK-需求规格说明书](E03-APK-需求规格说明书.md) v1.10 |
| 平台 | Android 10（API 29），1280×720 横屏，普通签名 APK |
| 参考工程 | `E03-APK-DevKit/reference/probe-v9`（已真机验证的探针） |

**修订记录**

| 版本 | 日期 | 说明 |
|---|---|---|
| v1.0 | 2026-12-29 | 初版设计基线 |
| v1.1 | 2026-12-29 | 阶段编号改为 S0–S5；补全 `ServiceFacade`/`TpmsConfig`/`PermissionGuide`；按抓包校正传感器与油箱容量读数；补充 BLE 参数、驻车写入限制、仓库瘦身方案 |
| v1.2 | 2026-12-29 | 执行工具链排除：重建单提交历史，`.git` 降至约 25MB，待推送约 89MB；更新资源策略与风险 |
| v1.3 | 2026-12-29 | 新增蓝牙传感器配对（快速配置导入/手动逐轮扫描）设计；新增 `TpmsPowerPolicy` 可替换低功耗策略框架，参数待实车标定 |
| v1.4 | 2026-12-29 | 撤回具体低功耗策略/参数/接口设计，仅保留“策略待实车测试后补充”的约束；配对流程保持不变 |
| v1.5 | 2026-12-30 | 驾驶模式记忆改为单开关恢复 + 上电启动保护窗口重试；ISS 守护限定经济/舒适并支持上电强制关闭；油箱默认 50L + 标定覆盖开关；车速口径明确为 km/h 直用不乘 3.6 |
| v1.6 | 2026-12-30 | 适配 ECU 1~2s / Android 约 15s 启动时序：上电会话判定（Android 开机 120s 内）、首连基线/运动采纳、窗口内用户切换采纳并停止恢复、中途启动跳过自动恢复与上电 ISS 关闭（ADR-0010） |
| v1.7 | 2026-12-30 | 校正冷启动实测口径（`boot_completed` 17.5s、Launcher 20s、bootanim 退出 25.3s、桌面卡片 23~30s）；明确普通 APK 最早约 19~25s 由系统绑定通道拉起、无法缩短整体开机时间；S5 自启须通过 Intent 标记开机触发（见 KNOWN-LIMITS 第 7 节） |
| v1.8 | 2026-12-30 | 阶段依赖调整：S2-5 真机绑定验收与 S4 后置至传感器到位后；S2-7 与 S5-1~S5-5 提前；补充 `UnitConverter.formatPressure` 非法值口径、小工具纯逻辑 `WidgetStatusResolver`/`WidgetPublishPolicy` 职责（S3-4/S3-5 逻辑侧先行）、S2-4 预览/审计纯逻辑 `TpmsImportPreview`/`TpmsPairingAudit` |
| v1.9 | 2026-12-30 | 按 I-015 决议（方案 A）统一行车锁定口径：新增纯逻辑 `DriveLockPolicy`（锁定 = `!DriveModeGuard.isParked`，车速 ≥1 km/h 或不可读）；`LockMaskView`、写入预检查、配对入口共用该判定；不可读时文案“无法确认驻车状态 / 停车后即可操作”；补充 S2-4 `TpmsPairingController` 读取/确认/副本/审计实现说明与日志导出入口；补充 S3-4 `WidgetPublisher` 服务推送接线与 `WidgetPublishPolicy.markPublished` |
| v1.10 | 2026-12-30 | 按 I-016 适配车机桌面（`XCLauncher3` 3 列×2 行小工具页、下部 91px SystemUI 任务栏、下取整跨度）：小工具支持 `1×2` 满高（3:4）与 `1×1` 半高（3:2，`resizeMode="vertical"`，`minResizeWidth/Height=120/80dp`）；新增紧凑布局 `widget_tpms_fuel_compact.xml`，Provider 按 `appWidgetOptions` 选择布局并在 `onAppWidgetOptionsChanged` 重绘；S3-6 引导改按 launcher 实际入口 |

> 本文档定义架构、模块、接口、状态机、数据结构、构建与协作方式，是分步开发的施工图。需求口径以 SRS 为准；本文档中的类名、接口、键名在开发中保持稳定，变更需同步更新本文档。

---

## 1. 设计目标与原则

### 1.1 目标

1. 在普通签名、无 root、无网络权限的前提下，稳定实现 SRS 全部 P0/P1 优先级需求；
2. 先主界面、后小工具，TPMS 真实协议作为独立阶段接入；
3. 模块边界清晰，可在无车、无传感器环境下用模拟实现开发与测试；
4. 构建全程离线、可复现，一条命令产出可安装 APK；
5. 代码与资料纳入 Git，支持异地协作与回溯。

### 1.2 设计原则

| 原则 | 落地方式 |
|---|---|
| 单一职责 | UI 只消费状态与发命令；车控、BLE、缓存、自启各自独立 |
| 依赖倒置 | 车控与胎压通过接口暴露，真实实现与模拟实现可替换 |
| 只读优先 | 所有车控写入集中在 Guard/Controller，UI 不直接写 |
| 数据单一来源 | `VehicleSnapshot` + `WidgetStateStore` 统一缓存，主界面与小工具同源 |
| 失败降级 | 任何连接失败只降级展示，不阻塞启动、不崩溃、不伪造数据 |
| 安全默认 | 记忆/守护默认关闭；悬浮窗不做；车窗不写；无网络权限 |
| 可验证 | 每个模块都有桌面单测或真机验收项 |

### 1.3 技术约束

- Java 8 字节码（`javac --release 8`），**禁止 lambda / 方法引用**（dx 不 desugar `invokedynamic`）；
- 不引入 AndroidX、Kotlin、Gradle、第三方库；仅用 `android.jar` + `ecarx.adaptapi.jar`（compileOnly）；
- UI 使用框架控件与自绘 View；网络图片/字体一律不用；
- 包名 `com.lynkco.e03app`；`minSdk 26`、`targetSdk 29`；固定横屏。

---

## 2. 总体架构

### 2.1 部署视图

```text
┌──────────────────────────── E03 车机（Android 10） ────────────────────────────┐
│                                                                              │
│  ┌──────────────┐     bind/反射      ┌──────────────────────────────┐          │
│  │ ECARX 车控服务 │◄──────────────────│ com.lynkco.e03app 进程        │          │
│  │ CarService /  │                   │  ┌────────────┐  ┌─────────┐ │          │
│  │ AdaptAPI      │                   │  │ MainActivity│  │CoreService│ │       │
│  └──────────────┘                   │  └─────┬──────┘  └────┬────┘ │          │
│                                     │        │ 同进程 Binder │      │          │
│  ┌──────────────┐   BLE GATT/Scan   │  ┌─────▼──────────────▼────┐ │          │
│  │ 蓝牙栈        │◄──────────────────│  │ 模块层：Car/Tpms/Data/… │ │          │
│  └──────────────┘                   │  └───────────┬────────────┘ │          │
│                                     │              │ 缓存/推送     │          │
│  ┌──────────────┐   AppWidgetHost   │  ┌───────────▼────────────┐ │          │
│  │ XCLauncher3  │◄──────────────────│  │ TpmsWidgetProvider     │ │          │
│  │ （HOME）      │   RemoteViews     │  └────────────────────────┘ │          │
│  └──────────────┘                   └──────────────────────────────┘          │
│                                                                              │
│  系统自启通道：NotificationListener / AccessibilityService / JobScheduler      │
└──────────────────────────────────────────────────────────────────────────────┘
```

### 2.2 分层架构

```text
┌─────────────────────────────────────────────────────────────┐
│ 表现层 UI                                                    │
│  MainActivity / 自定义 View / WidgetProvider（只读缓存）      │
├─────────────────────────────────────────────────────────────┤
│ 应用服务层                                                   │
│  CoreService（生命周期、调度、心跳、推送）                     │
│  DriveModeGuard / IssGuard / WidgetPublisher                 │
├─────────────────────────────────────────────────────────────┤
│ 领域层                                                       │
│  CarRepository / FuelReader / TpmsManager / Settings         │
├─────────────────────────────────────────────────────────────┤
│ 适配层                                                       │
│  AdaptApiClient（反射）/ BleGattSession / TpmsParser          │
│  BootChannels / NotificationHelper / FileLog                 │
├─────────────────────────────────────────────────────────────┤
│ 平台层                                                       │
│  android.jar / ecarx.adaptapi.jar / 蓝牙栈 / AppWidget 框架   │
└─────────────────────────────────────────────────────────────┘
```

### 2.3 依赖规则

1. 单向依赖：`UI → Core/Service → Domain → Adapter → Platform`；
2. `WidgetProvider` 只依赖 `WidgetStateStore` 与 `WidgetRenderer`，**禁止**依赖 `CarRepository`、`TpmsManager`；
3. `UI` 不直接调用 AdaptAPI/BluetoothGatt，只调用 Domain 接口；
4. `Adapter` 不依赖 `UI`；
5. 纯逻辑类（单位换算、协议解析、守护判定）不依赖 Android 类，便于桌面 JVM 测试；
6. 所有模块共享 `AppPrefs`、`AppLog`、`TimeSource` 三个基础设施模块。

---

## 3. 工程与仓库结构

### 3.1 仓库根目录（`d:\test\E03-APK-DevKit`）

```text
/
├─ app/                         # 正式 APK 工程（S0 创建）
│  ├─ src/main/AndroidManifest.xml
│  ├─ src/main/java/com/lynkco/e03app/
│  ├─ src/main/res/
│  └─ src/test/java/            # 桌面 JVM 测试（无 JUnit，main 驱动）
├─ scripts/                     # 构建/安装/采集脚本（S0 创建）
│  ├─ build.sh                  # 构建 APK
│  ├─ install.sh                # 安装 + 启动
│  ├─ verify.sh                 # 静态检查（无 lambda/无 INTERNET）
│  ├─ test.sh                   # L2 桌面 JVM 用例（编译并运行 TestMain）
│  └─ device-check.sh           # 真机采集与验收辅助
├─ docs/                        # 需求、设计、验收记录
├─ dist/                        # 构建产物（Git 忽略）
├─ E03-APK-DevKit/              # 只读资料包：tools/extracted/reference/docs
├─ 领克03 车机 UI 设计（小组件 + 主界面，可交互）.html
├─ E03-APK-开发指南.md          # 指南副本（历史入口）
├─ .gitignore
└─ .gitattributes
```

> `E03-APK-DevKit/` 为**只读参考**：不修改其源码、脚本、抓包；正式代码只写在 `app/` 与 `scripts/`。

### 3.2 Java 包结构

```text
com.lynkco.e03app
├─ MainActivity.java                # 唯一 Activity，横屏
├─ ui/                              # 视图与交互
│  ├─ MainViewBinder.java           # 状态 → 控件绑定
│  ├─ TyreReadoutView.java          # 单轮胎压自绘
│  ├─ CarSilhouetteView.java        # 车模剪影自绘（无网络图片）
│  ├─ FuelBarView.java              # 油量条
│  ├─ SegmentedControl.java         # 分段选择（bar/psi/kPa、三模式）
│  ├─ LockMaskView.java             # 行车锁定遮罩
│  ├─ PermissionCardView.java       # 权限引导卡片
│  ├─ PermissionGuide.java          # 权限状态检测/跳转
│  └─ LogPanelView.java             # 日志面板
├─ core/
│  ├─ CoreService.java              # 前台服务
│  ├─ ServiceFacade.java            # Binder 暴露给 Activity 的门面
│  ├─ ServiceController.java        # 启动/停止/健康检查
│  ├─ Heartbeat.java                # 30s 心跳
│  ├─ NotificationHelper.java       # 常驻/异常通知
│  ├─ WidgetPublisher.java          # 缓存 → 小工具推送（节流）
│  └─ BootChannels.java             # 自启通道统一入口
├─ car/
│  ├─ AdaptApiClient.java           # 反射连接与调用
│  ├─ CarGateway.java               # 车控接口（可替换模拟）
│  ├─ CarRepository.java            # 车况状态聚合
│  ├─ CarInfoReader.java            # ICarInfo 油箱容量等读取
│  ├─ DriveModeGuard.java           # 模式记忆状态机
│  ├─ DriveLockPolicy.java          # 行车锁定判定/遮罩文案（纯逻辑）
│  ├─ IssGuard.java                 # 启停守护状态机
│  ├─ FuelReader.java               # 油量/续航/里程
│  └─ CarConstants.java             # 功能号/传感器号/模式值
├─ tpms/
│  ├─ TpmsManager.java              # 扫描/绑定/调度/整体状态
│  ├─ TpmsPairingController.java    # 快速导入/手动逐轮配对流程
│  ├─ TpmsConfigImporter.java       # 配置文件解析/校验/原子应用
│  ├─ TpmsScanner.java              # BLE 扫描
│  ├─ TpmsGattSession.java          # 单路 GATT 状态机
│  ├─ TpmsConfig.java               # 扫描/连接/重连参数
│  ├─ TpmsProtocol.java             # 协议接口
│  ├─ MockTpmsProtocol.java         # 模拟实现（无传感器时）
│  ├─ BleTpmsProtocol.java          # 真实协议实现（S4）
│  ├─ TpmsParser.java               # 纯解析逻辑
│  └─ TpmsPosition.java             # FL/FR/RL/RR 枚举
├─ data/
│  ├─ AppPrefs.java                 # SharedPreferences 封装
│  ├─ Settings.java                 # 用户设置读写
│  ├─ VehicleSnapshot.java          # 车况快照
│  ├─ TyreState.java                # 单轮状态
│  ├─ WidgetSnapshot.java           # 小工具快照
│  ├─ WidgetStateStore.java         # 小工具缓存（JSON）
│  ├─ UnitConverter.java            # bar/psi/kPa、mL/L
│  └─ Freshness.java                # 过期判定
├─ widget/
│  ├─ TpmsWidgetProvider.java       # AppWidgetProvider
│  ├─ WidgetRenderer.java           # RemoteViews 组装
│  └─ WidgetActions.java            # PendingIntent/刷新 Action
├─ boot/
│  ├─ BootNotificationListener.java
│  ├─ BootAccessibilityService.java
│  └─ BootJobService.java
└─ util/
   ├─ AppLog.java                   # 内存环形 + 文件日志
   ├─ FileLog.java                  # 5MB 轮转
   ├─ Threads.java                  # 线程池/Handler 封装
   └─ Clock.java                    # 可注入时间源（测试）
```

### 3.3 资源结构

```text
res/
├─ layout/
│  ├─ activity_main.xml             # 主界面骨架
│  ├─ card_vehicle.xml              # 车辆状态卡
│  ├─ card_drive_mode.xml           # 驾驶模式卡
│  ├─ card_settings.xml             # 设置卡
│  ├─ row_tyre.xml                  # 轮胎读数
│  ├─ row_sensor.xml                # 传感器绑定行
│  ├─ dialog_sensor_pick.xml        # 扫描选择对话框
│  └─ widget_tpms_fuel.xml          # 小工具布局（RemoteViews 兼容）
├─ drawable/                        # 纯 shape/selector，无网络图
├─ values/
│  ├─ colors.xml / dimens.xml / strings.xml / styles.xml
│  └─ arrays.xml
├─ xml/
│  ├─ tpms_widget_info.xml          # 1×2 小工具声明
│  └─ boot_accessibility_service.xml
└─ mipmap/                          # 应用图标（本地生成）
```

---

## 4. 模块清单与职责

| 模块 ID | 模块 | 关键类 | 职责 | 依赖 | 阶段 |
|---|---|---|---|---|---|
| M-01 | 主界面 | `MainActivity`、`ui/*` | 状态展示、设置交互、快速/手动配对入口、日志面板、权限卡片 | M-04/05/06/07/08/13/14 | S0–S2 |
| M-02 | 前台服务 | `CoreService`、`ServiceController`、`Heartbeat` | 生命周期、定时任务、心跳、模块编排 | M-03/04/05/06/07/08/10/16 | S0 |
| M-03 | 车控适配 | `AdaptApiClient`、`CarGateway` | 反射连接、读写、监听、句柄管理 | 平台 | S1 |
| M-04 | 车况聚合 | `CarRepository` | 合并模式/ISS/油量/车速为快照，通知 UI | M-03/07/09 | S1 |
| M-05 | 驾驶模式记忆 | `DriveModeGuard` | 校验、写前读、写入、回读、限次 | M-03/04/13/14 | S2 |
| M-06 | 启停守护 | `IssGuard` | 窗口判定、写回、冷却、限次 | M-03/04/13/14 | S2 |
| M-07 | 油量读取 | `FuelReader` | ISensor 读取、换算、缓存 | M-03/10 | S1 |
| M-08 | TPMS 管理 | `TpmsManager`、`TpmsPairingController`、`TpmsConfigImporter`、`TpmsScanner`、`TpmsGattSession` | 快速/手动配对、扫描、绑定、连接调度、重连、状态广播 | M-09/10/13/14 | S2/S4 |
| M-09 | TPMS 协议 | `TpmsProtocol`、`TpmsParser` | 协议解析抽象与实现 | M-10 | S2/S4 |
| M-10 | 数据与设置 | `AppPrefs`、`Settings`、`WidgetStateStore`、`UnitConverter` | 持久化、快照、单位换算、过期 | 平台 | S0–S1 |
| M-11 | 小工具 | `TpmsWidgetProvider`、`WidgetRenderer` | RemoteViews 渲染、点击、缓存只读 | M-10 | S3 |
| M-12 | 自启通道 | `Boot*Service`、`BootChannels` | 通知监听/无障碍/JobScheduler 触发服务 | M-02 | S5 |
| M-13 | 日志诊断 | `AppLog`、`FileLog` | 环形缓冲、文件轮转、审计、导出 | 平台 | S0 |
| M-14 | 通知 | `NotificationHelper` | 常驻通知、异常通知、渠道 | 平台 | S0 |
| M-15 | 权限引导 | `PermissionCardView`、`PermissionGuide` | 状态检测、跳转、刷新 | 平台 | S1 |
| M-16 | 构建与环境 | `scripts/*`、`env.sh` | 编译、签名、安装、校验、采集 | 资料包工具链 | S0 |

### 4.1 工作流分工（可并行/异地）

| 工作流 | 负责模块 | 输入 | 输出 | 可并行条件 |
|---|---|---|---|---|
| A 工程与构建 | M-16、M-13、M-14 | 资料包工具链、SRS | 构建脚本、日志、通知、基线 APK | 最先启动，其他流依赖 |
| B 车控与守护 | M-03、M-04、M-05、M-06、M-07 | 探针源码、功能号 | 车控接口与守护状态机 | A 完成后；可用模拟 Gateway |
| C 界面 | M-01、M-15 | UI 设计稿、SRS 第 9 节 | 主界面、权限引导 | 与 B 并行，基于接口桩 |
| D 数据与小工具 | M-10、M-11 | SRS 第 8 节、接口 | 缓存、RemoteViews、推送 | 与 B/C 并行 |
| E TPMS | M-08、M-09 | 真实传感器协议（S4） | 配对、扫描/连接/解析/重连 | 先做扫描与模拟协议，协议资料到位后闭环 |
| F 自启与稳定 | M-02、M-12 | 探针自启实现 | 三通道自启、保活、心跳 | A/B 完成后 |

> 单人或小团队时按 S0→S5 顺序串行；多人协作时按 B/C/D 并行，E 在协议资料齐备后插入。

---

## 5. 详细设计

### 5.1 主界面（M-01）

#### 5.1.1 布局实现

- 采用 `Activity` + XML 布局（`Theme.Material.NoActionBar.Fullscreen`），固定横屏；
- 以 1280×720 为基准：顶栏 64dp，内容区左右 20dp/上 8dp/下 16dp，三列权重 `1.05 : 1 : 1.05`（车辆 / 驾驶模式 / 设置），卡片间距 12dp；左侧静态导航已于 2026-12-30 移除（无交互、冗余），内容区改为全宽三列；
- 三列在 1280 宽下使用 `LinearLayout weight`，不使用 `RecyclerView`（无 AndroidX）；传感器行最多 4 条，直接 `LinearLayout` 添加；
- 自绘 View：
  - `TyreReadoutView`：绘制轮位、数值、单位、温度；支持 `normal/alarm/stale/empty` 四态；
  - `CarSilhouetteView`：用 `Path` 绘制俯视车模剪影，不依赖图片；
  - `FuelBarView`：油量百分比条 + 刻度；
  - `LockMaskView`：半透明遮罩 + 锁图标 + 两行文案（显隐与文案取 `DriveLockPolicy.resolve(speedKph)`）；
- 所有文案走 `strings.xml`，颜色/尺寸走资源，禁止硬编码散落。

#### 5.1.2 状态绑定

`MainViewBinder` 每 500ms 从 `CarRepository`/`TpmsManager` 拉取快照（或接收回调）并刷新：

| 区域 | 数据源 | 空态 | 过期态 | 告警态 |
|---|---|---|---|---|
| 顶栏胶囊 | `VehicleSnapshot` | “未连接”灰 | 灰 | 胎压异常橙色 |
| 四轮胎压 | `TyreState[4]` | `--` | 灰 + 时间 | `#FF7A45` |
| 油量条 | `fuelMl/tankCapacity` | `--` | 灰 + 时间 | 低于 10% 橙色 |
| 驾驶模式 | `driveMode` | “未知” | 灰 | — |
| 启停 | `iss` | “未知” | 灰 | 开启且守护中绿色 |
| 服务状态 | `Heartbeat` | “未运行” | 心跳>90s 标红 | — |

#### 5.1.3 交互

- 模式切换：点击三模式按钮 → 先检查锁定状态（`DriveLockPolicy.isLocked(speedKph)`），锁定时拒绝并提示“请停车后切换”；驻车时发送 `DriveModeGuard.requestApply(mode)`；写入中按钮禁用；结果以回读为准，失败 Toast + 日志；
- 记忆开关：`Switch` → `Settings.setDriveMemoryEnabled()`，开启时要求选择目标模式；
- 启停守护：`Switch` → `Settings.setIssGuardEnabled()`，开启时提示“仅在驾驶模式切换窗口内拦截”；
- 单位切换：`SegmentedControl` → `Settings.setTpmsUnit()`，立即重绘所有压力值；
- 阈值：`SeekBar` 1.8~3.0 bar，步长 0.1；
- 传感器行：显示轮位、MAC 后 4 位、连接状态、电量；“重新配对”打开扫描对话框；
- 蓝牙传感器配对：设置卡提供“快速设置（导入配置）”与“手动设置（逐轮扫描）”两个入口，展示上次来源（快速/手动）与四轮绑定摘要；行驶中入口置灰；
- 快速设置：`ACTION_OPEN_DOCUMENT`（`application/json`/`text/plain`）选择文件 → 解析 → 校验 → 预览对话框（轮位/MAC/名称/协议）→ 确认应用；失败展示具体原因；
- 手动设置：按 FL→FR→RL→RR 逐轮向导，每轮单独扫描 10 秒，选择设备、冲突检查、二次确认；支持跳过/重扫/取消；
- 扫描对话框：`AlertDialog` + `ListView`（框架），10 秒倒计时，点击设备绑定到当前轮位；
- 行车锁定（I-015 方案 A）：锁定判定统一为**非驻车**，即 `DriveLockPolicy.resolve(speedKph)` 的 `locked = !DriveModeGuard.isParked(speedKph)`；车速 `0 ≤ speed < 1` 为 `UNLOCKED`（不锁）；车速 `≥1 km/h` 为 `LOCKED_DRIVING`（文案“行驶中不可操作 / 停车后即可操作”）；车速不可读（`null`/`NaN`/`Infinite`/负值）为 `LOCKED_SPEED_UNKNOWN`（文案“无法确认驻车状态 / 停车后即可操作”）。锁定时驾驶模式卡与设置卡（记忆/守护/油箱/单位/配对入口等控件）覆盖 `LockMaskView`，拦截触摸；车辆状态只读卡不遮挡（行车中仍可查看胎压/油量/续航，SC-06）；文案不出现“P 挡”。`LockMaskView` 为自定义 `FrameLayout`（半透明圆角遮罩 `bg_lock_mask` + Canvas 自绘锁图标 + 两行文案），显隐与文案由 `DriveLockPolicy` 驱动；纯逻辑 `DriveLockPolicy` 可桌面 JVM 测试（与写入/导入门禁同源）；小工具展示过期阈值仍按行驶 `>1 km/h` 60s / 驻车 300s（SRS L337），不在锁定口径内；
- 服务开关：启动/停止 `CoreService`，按钮状态随心跳刷新。

#### 5.1.4 主界面刷新策略

- 车况变化：`CarRepository` 回调 → 主线程 `post` → 局部刷新（避免整页重绘）；
- 胎压变化：节流 ≥500ms 合并刷新；
- 过期检查：每 5 秒统一检查一次时间戳；
- 页面不可见（`onStop`）时停止 UI 刷新定时器，服务继续运行。

### 5.2 前台服务（M-02）

#### 5.2.1 生命周期

```text
STOPPED ──start──► STARTING ──startForeground成功──► RUNNING
   ▲                   │                              │
   │                   └──异常──► DEGRADED ◄──────────┘
   └──────stop──────── STOPPING ◄──onDestroy/停止──────┘
```

- `onCreate`：初始化日志、Prefs、通知渠道、模块对象；
- `onStartCommand`：幂等；`START_STICKY`；解析启动来源（通知监听/无障碍/Job/小工具/用户）并记日志；
- 5 秒内 `startForeground()`（通知 ID 固定 1001，渠道 `e03_core`，importance LOW）；
- 启动顺序：日志 → Prefs → CarGateway 连接（异步）→ TpmsManager（若已绑定）→ 定时任务 → 心跳；
- `onDestroy`：取消所有定时器、断开 BLE、保存缓存、停止前台；
- `onTaskRemoved`：有限重启（3 次/分钟），避免死循环。

#### 5.2.2 定时任务表

| 任务 | 周期 | 线程 | 说明 |
|---|---|---|---|
| 驾驶模式轮询 | 1000ms | car 单线程 | 回调兜底 |
| ISS 轮询 | 2000ms | car 单线程 | 回调兜底 |
| 油量/续航/里程 | 30000ms | car 单线程 | 首次连接立即读 |
| 心跳 | 30000ms | scheduled | 写内存 + 节流持久化 |
| 过期检查 | 5000ms | scheduled | 更新快照过期标志 |
| 小工具推送 | 事件驱动，节流 1000ms | main | 胎压变化时 |
| 服务健康检查 | 60000ms | scheduled | 车控重连、BLE 重连触发 |

#### 5.2.3 与 UI 通信

- 同进程：使用 `LocalBroadcastManager` 不可用（AndroidX），改用 **应用内 Binder + 回调注册表** 或 `SharedPreferences` 变更监听；
- 简化方案：`CoreService` 提供 `LocalBinder`，`MainActivity` `bindService` 获取 `ServiceFacade`，注册/注销 `StateListener`；
- 小工具不使用 Binder，直接读 `WidgetStateStore`。

### 5.3 车控适配（M-03）

#### 5.3.1 连接流程

```text
connect()
  ├─ Car.create(context)                     // 反射
  ├─ registerConnectWatcher(proxy)           // IConnectable$IConnectWatcher
  ├─ connect()
  ├─ 轮询 getICarFunction() / getSensorManager()  // 100ms 间隔，最多 3s
  └─ 成功 → CONNECTED，通知监听者；失败 → 退避重连
```

- 反射缓存 `Method`/`Class`，避免每次查找；
- 所有调用包 `try/catch (Throwable)`，记录根因；
- 断开/异常时置 `CONNECTED=false`，清空句柄，触发重连；
- `compileOnly` 引用 `ecarx.adaptapi.jar` 仅用于编译期常量；运行期仍以反射为主。

#### 5.3.2 功能号与常量（`CarConstants`）

```java
static final int FUNC_DRIVE_MODE = 570491136;
static final int FUNC_ENGINE_STOP_START = 537002240;
static final int MODE_ECO = 570491137;
static final int MODE_COMFORT = 570491138;
static final int MODE_SPORT = 570491139;
static final int MODE_UNKNOWN = -1;

static final int SENSOR_FUEL_LEVEL = 1050112;      // SENSOR_TYPE_FUEL_LEVEL，mL
static final int SENSOR_ENDURANCE = 1050624;       // SENSOR_TYPE_ENDURANCE_MILEAGE，km
static final int SENSOR_ODOMETER = 1050368;        // SENSOR_TYPE_ODOMETER，km
static final int SENSOR_CAR_SPEED = 1048832;       // SENSOR_TYPE_CAR_SPEED，km/h
static final int SENSOR_AMBIENT_TEMP = 1051392;    // 实测 supported=notavailable，不采集

static final int INFO_FUEL_CAPACITY = 2097408;     // ICarInfo.FLT_INFO_FUEL_CAPACITY，mL（实测 55000）
```

> 传感器号优先通过 `Class.getField("SENSOR_TYPE_*")` 动态解析，失败再回退到以上实测常量；环境温度不可用，不要纳入 UI 展示。

#### 5.3.3 读写契约

- `readInt(func)`：先一参 `getFunctionValue(func)`，失败再两参 `(func, zone=1)`；返回 `null` 表示不可读；
- `writeInt(func, value)`：先两参 `setFunctionValue(func,value)`，失败降级 `(func,value,2)`、`(func,value,1)`；返回是否被接受；
- `readFloatSensor(type)`：`getSensorLatestValue(type)`，`null`/`NaN` 视为不可用；
- `readCarInfo(infoId)`：`getCarInfoManager()` → `getCarInfoFloat(infoId)`；用于油箱容量（`INFO_FUEL_CAPACITY`），失败返回 `null`；
- 回调线程不直接写车控，统一投递到 `carExecutor`。

#### 5.3.4 实测信号核对（2026-12-29 抓包）

| 信号 | ID/常量 | 实测 supported | 原始值 | 结论 |
|---|---|---|---|---|
| 驾驶模式 | `570491136` | true | 570491138 | 三模式可读写 |
| 自动启停 | `537002240` | true | 0 | 0/1 可读写 |
| 车速 | `1048832` | active | 0.0 | 可读，用于驻车判定 |
| 发动机转速 | `1050880` | notavailable | 0.0 | 不实现 |
| 冷却液温度 | `1052416` | notavailable | 0.0 | 不实现 |
| 续航 | `1050624` | active | 0.0 | `0` 视为暂不可用 |
| 总里程 | `1050368` | active | 25976.0 | 可读 |
| 油量 | `1050112` | active | 22000.0 | mL，22.0L |
| 环境温度 | `1051392` | notavailable | 0.0 | 不展示 |
| 油箱容量 | `2097408` (`ICarInfo`) | true | 55000.0 | mL，55.0L |
| 挡位/点火/手刹 | `SENSOR_TYPE_GEAR` 等 | notavailable | — | 不作为依赖 |

> 数据来源：`reference/probe-v9/captures/20261229-173738-pre-reboot-v9/digest.md`。`supported=active` 不代表数值一定有效，仍需做 0/NaN 哨兵判定。
>
> **车速口径（v1.5 明确）**：`ISensor.getSensorLatestValue(1048832)` 在 E03 上直接返回 **km/h**，`CarRepository` 原样写入 `speedKph`，**禁止再乘 3.6**，仅做 NaN/负值/哨兵过滤；驻车判定 `speedKph < 1`。与 `lynkco-oem-enhancer` 的 m/s 口径不同，不得混用（ADR-0009）。

### 5.4 驾驶模式恢复（M-05）

#### 5.4.1 状态机

```text
DISABLED ──用户开启「恢复上次驾驶模式」──► IDLE
IDLE ──首次连接（上电会话）──► onStartup(true): 记录首次合法模式为 ECU 基线；基线=运动视为用户选择并采纳（结束）；否则打开启动保护窗口(15s)
IDLE ──首次连接（非上电会话，Android 开机>120s）──► onStartup(false): 跳过自动恢复，仅运行期跟随
IDLE ──窗口内重试(每1s)──► EVALUATING
EVALUATING ──当前值偏离基线 / 首次合法即为运动──► 采纳为用户模式（last_drive_mode=当前值，结束恢复）
EVALUATING ──当前值==last_drive_mode──► IDLE（结束恢复）
EVALUATING ──当前值合法且!=last──► PARK_CHECK
PARK_CHECK ──车速<1 km/h──► WRITING
PARK_CHECK ──车速>=1或不可读──► IDLE（保留 pending，窗口内每1s重试；窗口结束放弃并记录 notParked）
WRITING ──回读一致──► IDLE（startupPending=false，记录成功）
WRITING ──回读不一致──► RETRY(最多1次) ──仍失败──► SUSPENDED（至下次上电/重连）
SUSPENDED ──重连──► IDLE
任意 ──用户关闭──► DISABLED（取消未完成写入）
```

#### 5.4.2 触发与规则

1. **单开关**：`restore_last_drive_mode`（默认 true）；旧 `drive_memory_enabled`/`drive_target_mode` 废弃，仅 `last_drive_mode` 读取时对旧 `drive_target_mode` 做一次性迁移兜底；
2. **持续记录**：运行期每次合法模式变化（车机手动或应用手动按钮成功）更新 `last_drive_mode`；应用自身写入后 2 秒回声窗口内忽略；上电首次读到的 ECU 基线值不得覆盖 `last_drive_mode`；
2.1 **时序适配**：ECU 1~2 秒启动即输出默认模式（舒适/经济），Android 约 15 秒完成启动；保护窗口以**车控首次连接**为起点。窗口内首次合法读数记为 `startupBaselineMode` 并忽略；此后模式偏离基线，或首次合法读数即为运动模式（ECU 默认不会落到运动），视为用户在启动期间手动选择：采纳 `last_drive_mode` 并结束恢复，不再覆盖；
2.2 **中途启动保护**：`CarSession` 以 `SystemClock.elapsedRealtime() < 120000ms` 判定“上电会话”；非上电会话调用 `onStartup(false)`，跳过自动恢复，直接运行期跟随。冷启动实测 `boot_completed` 约 17.5s、Launcher 约 20s、bootanim 退出 25.3s、桌面卡片 23~30s，普通 APK 最早约 19~25s 由系统绑定通道拉起；S5 自启通道须在启动 Intent 中标记开机触发（延迟超过 120s 时仍按上电会话处理）；
3. 触发：上电会话且 `CoreService`/车控首次连接成功时 `onStartup(true)` 打开 **15 秒启动保护窗口**并立即评估；窗口内每 1 秒重试一次（信号未就绪/非驻车不放弃）；窗口结束调用 `onStartupWindowEnd()` 停止恢复；
4. 写前校验：当前模式必须为三个合法 ID 之一；记忆值必须合法；
4.1 **驻车校验**：`speedKph < 1` 才允许写入；车速不可读或 ≥1 时保留 pending 并在窗口内重试，窗口结束放弃并记录 `notParked`，UI 提示“请停车后恢复模式”；
4.2 窗口结束后用户在车机上主动切换模式只更新 `last_drive_mode`，应用不写回、不拉回；
5. 写入冷却 3 秒，单次评估最多 1 次重试；写入失败暂停至下次上电/重连；
6. 写入审计字段：`before/target/accepted/after/elapsedMs/trigger`（trigger=connect/startup_retry/manual）；
7. 关闭开关时立即停止恢复流程；
8. 端到端“点火即恢复”依赖 S5 自启通道，当前 S5 未实现时由服务/应用启动触发。

#### 5.4.3 伪代码（不使用 lambda）

```java
void onStartup(boolean powerOnCycle) {
    if (!settings.isRestoreEnabled()) return;
    if (!powerOnCycle) { log.i("skipRestore:notPowerOnCycle"); return; }
    Integer raw = gateway.readFunction(FUNC_DRIVE_MODE);
    int baseline = raw == null ? MODE_UNKNOWN : normalize(raw);
    if (isValidMode(baseline)) {
        startupBaselineMode = baseline;
        if (baseline == MODE_SPORT) { // ECU 默认不会运动，视为用户启动期间选择
            settings.setLastMode(baseline); log.i("adoptSportAtBoot"); return;
        }
    }
    startupPending = true;
    startupWindowUntilMs = clock.now() + STARTUP_WINDOW_MS; // 15000
    evaluate("connect");
}
void evaluate(String trigger) {
    if (!settings.isRestoreEnabled()) return;
    if (!startupPending) return; // 中途启动/已完成/已采纳
    if (now > startupWindowUntilMs) { startupPending = false; log.i("startupWindowExpired"); return; }
    Integer current = gateway.readFunction(FUNC_DRIVE_MODE);
    if (current == null || !isValidMode(current)) return;
    if (startupBaselineMode == MODE_UNKNOWN) startupBaselineMode = current;
    if (current != startupBaselineMode) { adoptUserMode(current); return; }
    int target = settings.getLastMode();
    if (!isValidMode(target)) return;
    Float speed = gateway.readSensor(SENSOR_CAR_SPEED);
    if (speed == null || speed >= 1f) { log.w("notParked"); return; } // 保留 pending
    if (current == target) { startupPending = false; return; }
    apply(target, current, trigger);
}
void onModeObserved(int mode) {
    if (!isValidMode(mode) || isEcho()) return;
    if (startupPending) {
        if (startupBaselineMode == MODE_UNKNOWN) { startupBaselineMode = mode; return; }
        if (mode != startupBaselineMode) adoptUserMode(mode); // 用户切换优先
        return;
    }
    settings.setLastMode(mode);
}
```

### 5.5 启停守护（M-06）

#### 5.5.1 状态机

```text
DISABLED ──开启──► MONITOR
MONITOR/任意 ──模式=经济/舒适（含上电首次合法）──► WINDOW_OPEN(8s) → 若当前 ISS==1 立即按干预流程处理
WINDOW_OPEN ──ISS==1──► INTERVENING
INTERVENING ──写0成功/回读0──► COOLDOWN(2s) ──► MONITOR
INTERVENING ──失败──► FAIL_COUNT+1；连续2次──► SUSPENDED
WINDOW_OPEN ──8s超时──► MONITOR
任意 ──模式=运动──► MONITOR（关闭窗口，不写 ISS）
任意 ──关闭──► DISABLED
```

#### 5.5.2 规则

- **作用域**：仅经济/舒适模式生效；切到运动模式关闭窗口、不写 ISS；不记忆/不恢复 ISS 偏好；
- **窗口**：进入经济/舒适、经济↔舒适变化、上电后首次合法经济/舒适都会开启 8 秒窗口；窗口内 ISS=1（含切换时已为 1 或上电默认 1）即写回 0；
- **上电时序**：ECU 早于 Android 约 13~15 秒输出默认模式与 ISS 状态，因此上电关闭由 `CarSession` 在车控首次连接时读取当前实际模式后触发；仅在“上电会话”（Android 开机 120 秒内）执行，服务中途启动不主动关闭已开启的 ISS，避免误关用户手动开启；
- **只写 `0`，绝不写 `1`**；ISS 关闭动作允许在行驶中执行（与驾驶模式写入的安全等级不同），但必须用户显式开启并受冷却/限次约束；
- 写前回读确认 ISS==1；写 `0` 后 1 秒回读；
- 冷却 2 秒；单轮最多 3 次写回；失败 2 次暂停至下次模式变化/上电；
- 窗口外 ISS 变化只记录，不干预（尊重用户手动开启）；
- 所有判断在 `carExecutor`/guard 单线程串行执行，避免并发写。

### 5.6 油量/续航/里程（M-07）

- 首次连接成功立即读一次，之后 30 秒周期；
- 油箱容量：`Settings.tank_capacity_override`（默认 true）为真时优先用 `Settings.tank_capacity_l`（默认 50L，范围 40~80）；为假时优先 `CarInfoReader.readTankCapacityMl()`（`INFO_FUEL_CAPACITY`，实测 55000mL），读不到回退标定值；标定值/开关变更后重置容量缓存立即重算；
- `fuelMl` → `fuelL = round(fuelMl/1000, 1)`；百分比 = `fuelL / tankCapacity * 100`，限制 0~100（默认 22L/50L = 44%）；
- 读数 `<=0` 或 `NaN` 视为不可用，保留上次有效值并更新时间戳；
- 续航 `rangeKm` 取整；若 `rangeKm==0 && fuelL>5`，判为“暂不可用”显示 `--`，不得显示 0 km；
- 总里程保留 1 位；
- 油量变化 >0.5L 时立即推送小工具，否则跟随 30 秒推送节流。

### 5.7 TPMS（M-08/M-09）

#### 5.7.1 内部分层

```text
TpmsManager（调度/四路聚合/对外状态）
   ├─ TpmsScanner（BLE 扫描，仅前台页面）
   ├─ TpmsGattSession[4]（每路连接状态机）
   └─ TpmsProtocol（接口）
        ├─ MockTpmsProtocol（S2：随机/固定模拟值，仅 debug 构建）
        └─ BleTpmsProtocol（S4：真实 UUID 与通知解析）
```

#### 5.7.2 单路状态机

```text
UNBOUND ──绑定MAC──► IDLE
IDLE ──调度器启动──► CONNECTING ──onConnectionStateChange(CONNECTED)──► DISCOVERING
DISCOVERING ──onServicesDiscovered──► SUBSCRIBING ──CCCD写入成功──► CONNECTED
CONNECTED ──通知数据──► CONNECTED（更新缓存）
CONNECTED ──断开/超时──► BACKOFF ──退避到期──► CONNECTING
任意 ──错误/协议不支持──► ERROR（保留原因，指数退避重试）
任意 ──解绑/服务停止──► UNBOUND/IDLE（关闭 GATT）
```

#### 5.7.3 扫描与匹配

- 扫描仅当页面可见且用户点击；`ScanSettings.SCAN_MODE_LOW_LATENCY`、无过滤器（TPMS 广播格式未知），10 秒后自动停止；
- 扫描前检查定位权限与系统定位开关；关闭时提示用户，不发起扫描；
- 实测 10 秒可扫到 38~39 个 BLE 设备；对非 TPMS 设备 0/4 建连、`status=133`，属对端问题，不能据此判断车机 GATT 容量；
- 结果去重（MAC），按 RSSI 排序；
- 绑定校验：MAC 合法、未被其他轮位占用；
- 绑定写入 `AppPrefs`，并通知 `TpmsManager` 重建会话；
- 行车锁定由 `DriveLockPolicy.resolve(CarRepository.speedKph)` 判定（非驻车即锁定，与 `DriveModeGuard.isParked` 同源），UI 与 Manager 双重校验。

#### 5.7.4 连接调度

- 默认串行：按 FL→FR→RL→RR 依次建连，每路间隔 1.5 秒，单路超时 10 秒；
- 建连调用 `device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)`；直连失败时用 `autoConnect=true` 做一次 12 秒对照；
- `status=133` 表示对端设备拒绝/未提供 GATT Server，**不能据此判定车机 GATT 容量**；
- TPMS 传感器驻车可能休眠：行驶（车速>1 km/h）或用户手动刷新时优先重连；驻车时每 5 分钟尝试一次，避免高频唤醒耗电；
- 若真机验证 4 路并发可行，`TpmsConfig.concurrent=true` 切换并发；
- 重连退避：1/2/5/10/30 秒，上限 30 秒；连续失败 10 次后降为 60 秒；
- 蓝牙关闭/开启监听 `BluetoothAdapter.ACTION_STATE_CHANGED`，恢复后重置会话；
- 服务停止/页面销毁时关闭所有 GATT。

#### 5.7.5 协议接口与解析

```java
public interface TpmsProtocol {
    boolean isAvailable();
    UUID serviceUuid();
    UUID notifyCharUuid();
    TyreState parse(byte[] payload, int position, long now);
}
```

- 解析只做纯字节 → 物理量换算，禁止访问 Android/BLE；
- 压力统一存 kPa，展示时换算；
- 解析异常/长度不符返回 `null`，记录十六进制原文（限速）；
- 真实协议未确认前，正式包必须使用“未接入”状态，不得启用 Mock 数据；Mock 仅 `debug` 构建且 UI 明确标注“模拟数据”。

#### 5.7.6 蓝牙传感器配对（快速/手动）

**目标**：让用户在不接触 ADB 的情况下完成四轮绑定，并支持批量导入与逐轮精配。

```text
快速：选择 JSON → 读取(≤64KB) → 解析(schema/version) → 校验轮位/MAC 唯一 → 预览
      → 用户确认 → 备份旧绑定 → 原子写入 → 通知 TpmsManager 重建会话
手动：FL → 扫描10s → 选择设备 → 冲突/覆盖确认 → 保存 → FR → RL → RR（可跳过）
```

- `TpmsPairingController` 负责流程编排；`TpmsConfigImporter` 只做解析与校验（纯逻辑，可桌面测试）；
- 配置字段与约束见 SRS 8.5；未知扩展字段忽略，不影响绑定；低功耗策略不在配置中定义，待实车测试后补充；
- 原子应用：先保存旧 4 轮 MAC 快照，写入失败或异常时回滚；
- 配对全程不写 CCCD、不建立 GATT 数据连接；仅扫描与持久化；
- 仅驻车（车速 <1 km/h）可进入；UI 与 Controller 双重校验；
- 导入文件复制到 `getFilesDir()/tpms/imported-config.json`，便于复现与诊断；
- 日志：来源、轮位、MAC、结果、耗时；不记录文件全文。
- 纯逻辑辅助（可桌面测试）：`TpmsImportPreview` 将 `TpmsConfigImporter.Result` 转为预览行（轮位中文标签/显示名/MAC/协议回退标记）与中文警告（未知协议回退、车型不一致、未知警告码保留），`confirm(Settings, speedKph, elapsedMs)` 经 `TpmsConfigImporter.apply` 应用并返回 `TpmsPairingAudit`；审计行格式 `AUDIT_PAIR source=<quick|manual> before=<轮位=MAC 摘要> target=... accepted=<bool> after=... elapsedMs=<ms> reason=<none|notParked|storage>`，摘要按 FL/FR/RL/RR 固定顺序、空为 `none`；`TpmsPairingController`（Android 侧）负责 `ACTION_OPEN_DOCUMENT` URI 读取（上限 `MAX_BYTES+1`，后台线程）、预览对话框（框架 `AlertDialog`）、确认后在后台线程调用上述纯逻辑以补齐耗时，成功时保存 `getFilesDir()/tpms/imported-config.json` 副本并输出审计日志；入口先按 `DriveLockPolicy` 判定锁定。`TpmsImportPreview.rawJson` 仅用于诊断副本，不写日志。

#### 5.7.7 低功耗策略（暂不设计，待实车测试）

- 本期**不定义**具体策略、参数、阈值或接口，避免在测试前固化；
- 仅保留两条底线：禁止常驻 BLE 扫描；扫描/连接调度与 GATT、配对实现解耦，便于后续接入；
- 实车测试完成后，再补充策略文档与实现；新增策略不得影响已实现的配对、解析和 UI。

### 5.8 数据与设置（M-10）

#### 5.8.1 快照模型

```java
final class VehicleSnapshot {
    int driveMode;          // MODE_* / MODE_UNKNOWN
    int iss;                // -1 未知 / 0 / 1
    int fuelMl;             // -1 未知
    int rangeKm;
    float odometerKm;
    float speedKph;
    float ambientTempC;
    long updatedAt;
    boolean carConnected;
}
```

```java
final class TyreState {
    int position;           // 0..3
    String mac;
    int pressureKpa;        // -1 无数据
    int temperatureC;       // -128 无数据
    int batteryPct;         // -1 未知
    int alarm;              // 0 正常/1 低压/2 高压/3 丢信号
    int linkState;
    long lastSeenAt;
}
```

#### 5.8.2 小工具缓存 JSON（`widget_state_json`）

```json
{
  "v": 1,
  "updatedAt": 1767000000000,
  "carConnected": true,
  "serviceAlive": true,
  "speedKph": 0,
  "fuelMl": 22000,
  "tankMl": 55000,
  "rangeKm": 431,
  "tyres": [
    {"p": 0, "mac": "AA:BB:CC:DD:EE:01", "kpa": 240, "c": 32, "b": 92, "alarm": 0, "seen": 1767000000000},
    {"p": 1, "mac": "AA:BB:CC:DD:EE:02", "kpa": 241, "c": 33, "b": 88, "alarm": 0, "seen": 1767000000000},
    {"p": 2, "mac": "AA:BB:CC:DD:EE:03", "kpa": 232, "c": 31, "b": 76, "alarm": 0, "seen": 1767000000000},
    {"p": 3, "mac": "AA:BB:CC:DD:EE:04", "kpa": 240, "c": 32, "b": 81, "alarm": 0, "seen": 1767000000000}
  ]
}
```

- 写入加锁（`synchronized`），先写临时键再提交，避免半包；
- 读取失败/版本不符回退空快照并记录；
- `WidgetStateStore` 不持有 Context 泄漏，使用 `applicationContext`。

#### 5.8.3 单位换算（`UnitConverter`）

```java
static float kpaToBar(int kpa)  { return kpa / 100f; }
static float kpaToPsi(int kpa)  { return kpa / 100f * 14.5038f; }
static float barToKpa(float bar){ return bar * 100f; }
static String formatPressure(int kpa, String unit); // bar/psi 1 位小数，kpa 整数，无数据 "--"
```

- 展示统一走 `formatPressure`，避免各处四舍五入不一致；
- `formatPressure`：压力 ≤0 或 `-128`（无数据哨兵）返回 `--`；单位只接受 `bar/psi/kpa`（大小写不敏感），非法/空回退 `bar`；`kpa` 单位输出整数 kPa（如 `240`），`bar/psi` 固定 1 位小数（如 `2.4`/`34.8`）；
- 换算函数非法输入（NaN/Infinite/≤0 的 bar）返回 `NaN`，不抛异常；
- 阈值内部统一 bar，比较前换算。

#### 5.8.4 配对配置存储与原子应用

- 绑定关系仍写 `tpms_mac_fl/fr/rl/rr`，并写 `tpms_pairing_source`（quick/manual）、`tpms_config_version`；
- 快速配置副本保存到 `getFilesDir()/tpms/imported-config.json`，用于复现与诊断；
- 原子应用：读取旧 4 轮绑定 → 校验新配置 → 一次性提交 → 失败恢复旧值 → 通知 `TpmsManager` 重建会话；
- 低功耗策略参数本期不持久化，待实车测试后另行设计存储。

### 5.9 小工具（M-11）

#### 5.9.1 声明

```xml
<appwidget-provider
    android:minWidth="120dp"
    android:minHeight="160dp"
    android:minResizeWidth="120dp"
    android:minResizeHeight="80dp"
    android:initialLayout="@layout/widget_tpms_fuel"
    android:previewImage="@drawable/widget_preview"
    android:resizeMode="vertical"
    android:widgetCategory="home_screen"
    android:updatePeriodMillis="0" />
```

车机桌面（`XCLauncher3`）适配约束（I-016）：

- 桌面为 **3 列 × 2 行**小工具页（本机 pcode 走 `launcher3_ecarx_workspace_3x2`；`launcher.db` container=-100 screen=0 仅 x=0..2；`widgetpage_default.xml` 的 4 列为其它变体）；下部 91px 为 `com.android.systemui/CarNavigationBar` 任务栏，顶部可用区域约 586px（另有顶部状态栏 43px），小工具不得占用底部任务栏；
- launcher 的 `LauncherAppWidgetProviderInfo` 使用**整数下取整**计算跨度：`spanX=max(0,minWidthPx/workspaceCellWidthPx)`、`spanY=max(0,minHeightPx/workspaceCellHeightPx)`（资源基准 `workspace_cell=120×80dp`，无 AOSP 的 gap/ceil）；本声明 → `spanX=1,spanY=2`（3 个 1×2 满高，约 3:4）；`minResizeHeight=80dp` → `minSpanY=1`，允许纵向缩小到 1×1 半高（6 个，约 3:2）；
- launcher 仅展示 `widgetCategory=1`（`home_screen`）或 `97`（OEM 私有）；本应用必须使用 1，避免进入 OEM 特化宿主（`ScalesLauncherAppWidgetHostView`/`updateInitLayout` 仅用于 97）；
- 本 launcher 未实现 `requestPinAppWidget`（仅 `requestPinShortcut`），添加引导以 launcher 实际入口为准。

#### 5.9.2 RemoteViews 布局

```text
┌──────────────────────────┐
│ 领克 03          14:26   │
│ 左前 2.4   右前 2.4      │
│ 左后 2.3   右后 2.4      │
│ 燃油 62% [██████----]    │
│ 22.0 L · 续航 431 km     │
│ 刚刚更新 / 已过期 14:20   │
└──────────────────────────┘
```

- 仅使用 `TextView`、`LinearLayout`、`ProgressBar`、`ImageView`（本地 PNG）；
- 背景用 `shape` drawable；圆角 16dp；
- 双布局共用同一组 view id，由 `WidgetRenderer.build(..., compact)` 按槽位选择：
  - `widget_tpms_fuel.xml`（1×2 满高，3:4）：竖排、行用 `layout_weight` 撑满槽位；标题 20sp、轮位 15sp、压力 38sp、燃油 19sp、状态 15sp、内边距 20dp（适配 launcher 实际约 400×520px 槽位）；
  - `widget_tpms_fuel_compact.xml`（1×1 半高，3:2）：横向紧凑，左侧四轮 2×2、右侧油量/进度/续航/状态；标题 13sp、轮位 11sp、压力 23sp、燃油 14sp、状态 11sp、内边距 12dp（适配约 400×250px 槽位）；
- 四轮 2×2 用两个横向 `LinearLayout`；
- 状态行显示“实时 / 已过期 HH:mm / 停车休眠 / 未连接”；
- 点击整体 `PendingIntent` → `MainActivity`（`FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE`）。

#### 5.9.3 更新流程

```text
CoreService 数据变化
  → WidgetPublisher.throttle(1000ms)
  → 读取最新快照
  → 写 WidgetStateStore
  → AppWidgetManager.getAppWidgetIds(...)
  → 逐个 updateAppWidget(id, WidgetRenderer.build(ctx, snapshot))
```

- `onUpdate`：只读缓存渲染，不启动服务、不做 BLE；每个实例按 `WidgetRenderer.isCompact(context, appWidgetId)`（读取 `AppWidgetManager.getAppWidgetOptions` 的 min/max 宽高，高度小于宽度判为半高 1×1）选择布局；
- `onAppWidgetOptionsChanged`：用户纵向调整高度（1×2 ↔ 1×1）后按新 options 重渲染该实例（只读缓存）；
- `onEnabled`：尝试 `startForegroundService(CoreService)`（try/catch），失败仅记录；
- 自定义 Action `com.lynkco.e03app.action.REFRESH_WIDGET`：重渲染缓存；
- 数据过期：行驶中 `speedKph>1 && now-updatedAt>60000` → 灰色 + “已过期 HH:mm”；驻车 `now-updatedAt>300000` → “停车休眠”；
- 服务心跳停止：`serviceAlive=false` → “服务未运行”。

纯逻辑辅助（不依赖 Android，L2 可测）：

- `WidgetStatusResolver`（S3-5 逻辑侧）：输入 `WidgetSnapshot` 与 `now`，输出展示态与状态行文案；优先级 `NO_DATA`（无有效更新，文案“暂无数据”）→ `SERVICE_STOPPED`（`serviceAlive=false`，“服务未运行”）→ `DISCONNECTED`（`carConnected=false`，“未连接”）→ 行驶过期 `STALE`（`speedKph>1 && age>60000`，文案“已过期 HH:mm”）→ 驻车休眠 `PARKED_SLEEP`（`age>300000`，文案“停车休眠”）→ `REALTIME`（“实时”）；`STALE`/`PARKED_SLEEP`/`SERVICE_STOPPED`/`DISCONNECTED`/`NO_DATA` 均需灰显（`isGrey=true`），仅 `REALTIME` 非灰显；NaN 车速按驻车阈值处理；时钟回拨视为新鲜；
- `WidgetPublishPolicy`（S3-4 逻辑侧）：胎压与车况各自维护上次推送时间（首次立即推送）；胎压变化距上次胎压推送 `<1000ms` 抑制、`>=1000ms` 放行；车况/油量变化时，油量与上次推送基准差 `>0.5L` 立即推送，否则距上次车况推送 `>=30s` 才推送；油量不可用（NaN/Infinite）按时间节流；决策为推送时更新对应来源的上次推送时间，车况推送同时更新油量基准；时钟回拨按到期处理；外部强制推送（连接变化/油量由未知变已知/服务启停）后可调用 `markPublished(nowMs, fuelL)` 同步基准。
- `WidgetPublisher`（S3-4 Android 侧，SDD 5.9.3）：由 `CarSession` 持有；`onVehicleState` 合并 `VehicleSnapshot.withFuel(fuelReading)`，经 `WidgetPublishPolicy` 节流（连接变化、油量由未知变已知时强制立即推送），写 `WidgetStateStore.updateVehicle` 后主线程渲染推送；`onTyresChanged` 1000ms 节流写 `updateTyres`（待 S4/S2-7 胎压源接入）；`onServiceAlive` 写 `markServiceAlive` 并立即推送；无 AppWidget 实例时只写缓存不构建 RemoteViews。
- 重启/重装体验（S3-6）：`TpmsWidgetProvider` 读取缓存时若 `serviceAlive=true` 但 `CoreService.isRunning()==false`（重启/进程重建），先修正 `markServiceAlive(false)` 再渲染，避免旧会话误显示实时；设置卡“桌面小工具”区块给出重装/清数据后重新添加说明与“添加桌面小工具”按钮（`requestPinAppWidget` 优先，不支持/失败回退手动路径 Toast）；小工具实例由系统 Launcher 保留，不注册 `BOOT_COMPLETED`；小工具顶栏显示当前压力单位（`单位 · HH:mm`，满足 FR-11 含单位）。

### 5.10 自启动通道（M-12）

| 通道 | 类 | 触发点 | 处理 |
|---|---|---|---|
| 通知监听 | `BootNotificationListener` | `onListenerConnected()` | `ServiceController.ensureRunning("notification")` |
| 无障碍 | `BootAccessibilityService` | `onServiceConnected()` | `ensureRunning("accessibility")` |
| JobScheduler | `BootJobService` | `onStartJob()` | `ensureRunning("job")`，`jobFinished` |
| 小工具 | `TpmsWidgetProvider.onEnabled` | 添加小工具 | 尝试 `ensureRunning("widget")` |
| 开机广播 | 不实现 | — | 已确认被策略拦截 |

- `ensureRunning` 幂等：服务已运行则只做健康检查；
- Android 10 后台启动限制：`startForegroundService` 后 5 秒内必须 `startForeground`；
- 所有通道记录来源与时间，便于验收。

**Manifest 权限与组件（S0 落地）**

| 权限/组件 | 用途 | 注意 |
|---|---|---|
| `BLUETOOTH` / `BLUETOOTH_ADMIN` | 扫描/GATT | API 29 口径，不使用 `BLUETOOTH_SCAN` |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | BLE 扫描前置 | 运行时请求，并检查定位开关 |
| `FOREGROUND_SERVICE` | 前台服务 | 常驻通知 |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | 电池白名单 | 用户确认后跳系统弹窗 |
| `RECEIVE_BOOT_COMPLETED` | 仅用于 `JobInfo.setPersisted(true)` | **不注册 BOOT_COMPLETED Receiver** |
| `BootNotificationListener` | 自启通道 1 | `BIND_NOTIFICATION_LISTENER_SERVICE` |
| `BootAccessibilityService` | 自启通道 2 | `BIND_ACCESSIBILITY_SERVICE` + `res/xml/boot_accessibility_service.xml` |
| `BootJobService` | 自启通道 3 | `BIND_JOB_SERVICE` |
| `TpmsWidgetProvider` | 1×2 小工具 | `APPWIDGET_UPDATE` + `tpms_widget_info.xml` |

> 不声明 `INTERNET`、`SYSTEM_ALERT_WINDOW`、`PACKAGE_USAGE_STATS`；不声明开机广播 Receiver。

### 5.11 日志与诊断（M-13）

- `AppLog`：内存 `ArrayDeque<LogEntry>` 最多 2000 条；同时写 `FileLog`；
- 文件路径：`getFilesDir()/logs/app.log`，单文件 5MB，轮转 `app.log.1`；
- 级别与标签：`D/I/W/E`，标签 `CORE/CAR/TPMS/WIDGET/UI/BOOT`；
- 写审计：`AppLog.audit(func, before, target, accepted, after, elapsedMs)`；
- 导出：复制到 `getExternalFilesDir(null)/export/`，返回路径提示；
- UI 日志面板按级别过滤、自动滚动、清空；
- 日志写入异步单线程，避免主线程 IO。

### 5.12 权限引导（M-15）

| 权限 | 检测方式 | 跳转 |
|---|---|---|
| BLE/定位 | `checkSelfPermission` + `LocationManager.isLocationEnabled` | 运行时请求 / 定位设置 |
| 通知使用权 | `Settings.Secure.enabled_notification_listeners` | `ACTION_NOTIFICATION_LISTENER_SETTINGS` |
| 无障碍 | `Settings.Secure.enabled_accessibility_services` | `ACTION_ACCESSIBILITY_SETTINGS` |
| 电池优化 | `PowerManager.isIgnoringBatteryOptimizations` | `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` |
| 通知 | `NotificationManager.areNotificationsEnabled` | `ACTION_APP_NOTIFICATION_SETTINGS` |

- 每项卡片：名称、状态、用途、按钮；状态在 `onResume` 刷新；
- 跳转失败捕获 `ActivityNotFoundException`，展示手动路径文案；
- 不申请悬浮窗、使用情况访问、网络。

---

## 6. 接口设计

> 以下为设计契约，S0/S1 逐步落地；接口不依赖 Android 类型，便于桌面测试。

### 6.1 车控接口

```java
public interface CarGateway {
    void connect();
    void disconnect();
    boolean isConnected();

    Integer readFunction(int func);                  // null = 不可读
    boolean writeFunction(int func, int value);      // 内部降级 zone
    Float readSensor(int sensorType);                // null = 不可用
    Float readCarInfo(int infoId);                   // ICarInfo，油箱容量等

    void registerFunctionWatcher(FunctionWatcher watcher);
    void unregisterFunctionWatcher(FunctionWatcher watcher);
}

public interface FunctionWatcher {
    void onFunctionChanged(int func, int zone, int value);
}
```

**契约**：
- `readFunction` 不抛异常；内部异常返回 `null` 并记录；
- `writeFunction` 返回“服务端是否接受”，不代表生效；调用方必须回读；
- `readCarInfo` 失败返回 `null`，由调用方回退配置值；
- 回调在 Binder 线程触发，调用方自行切换线程。

### 6.2 驾驶模式与启停

```java
public interface DriveModeController {
    int readMode();                       // MODE_* / MODE_UNKNOWN
    boolean requestApply(int mode);       // UI 手动切换，内部校验+回读
    void onStartup(boolean powerOnCycle); // 首次连接：仅上电会话打开启动保护窗口并评估
    void evaluate(String trigger);        // 启动窗口内重试/评估
    void onStartupWindowEnd();            // 启动保护窗口结束，停止恢复
    void onModeObserved(int mode);        // 运行期模式观察（窗口外更新 last_drive_mode）
    void setRestoreEnabled(boolean enabled);
    boolean isStartupPending();
}

public interface IssGuard {
    void setEnabled(boolean enabled);
    void onDriveModeChanged(int mode);    // 仅经济/舒适开窗口；运动关窗口不写
    void onIssChanged(int iss);
    boolean isIntervening();
}
```

### 6.3 胎压

```java
public interface TpmsSource {
    void start();
    void stop();
    void scan(int timeoutMs, ScanCallback callback);
    void stopScan();
    void bind(int position, String mac);
    void unbind(int position);
    TyreState getTyre(int position);
    void refreshConnections();
}

public interface ScanCallback {
    void onDevice(String name, String mac, int rssi);
    void onFinished();
    void onError(int code, String message);
}

public interface TpmsPairing {
    void importConfig(String uri, ImportCallback callback); // 快速设置
    void startManual(int position, ScanCallback callback);  // 手动逐轮
    void confirmBind(int position, String mac);             // 冲突检查+原子写入
    void cancelManual();
}

public interface ImportCallback {
    void onPreview(ImportPreview preview); // 轮位/MAC/协议
    void onApplied(int count);
    void onRejected(String reason);        // 具体原因，原绑定不变
}

final class ImportPreview {
    int count;
    String[] positions;
    String[] macs;
}
```

- 低功耗策略本期不定义接口与实现，待实车测试后另行设计；实现上仅要求扫描/连接调度与 GATT 解耦。
- 策略实现不得直接操作 `BluetoothGatt`。

### 6.4 状态分发

```java
public interface StateListener {
    void onVehicleChanged(VehicleSnapshot snapshot);
    void onTyreChanged(TyreState[] tyres);
    void onServiceStateChanged(boolean running, long lastHeartbeat);
}
```

### 6.5 小工具

```java
public interface WidgetStateStore {
    void updateVehicle(VehicleSnapshot snapshot);
    void updateTyres(TyreState[] tyres);
    WidgetSnapshot load();
    void markServiceAlive(boolean alive, long now);
}
```

**线程约束**：所有接口线程安全；内部通过 `synchronized` 或单线程执行器串行化。

---

## 7. 线程、定时与并发

| 执行器 | 线程数 | 承担 |
|---|---|---|
| `main` | 1 | UI、RemoteViews 更新、Handler 定时 |
| `carExecutor` | 1 | AdaptAPI 所有读写/轮询/守护 |
| `tpmsExecutor` | 1 | BLE 扫描控制、GATT 回调处理、解析 |
| `logExecutor` | 1 | 文件日志写入、导出 |
| `scheduler` | 2 | 心跳、过期检查、健康检查 |

规则：

1. 任何 Binder/BLE 回调只投递任务，不直接做耗时操作；
2. 不在持锁状态调用车控/BLE；
3. UI 通过 `Handler.post` 更新；
4. 服务停止时 `shutdownNow` 所有执行器并等待 1 秒；
5. 定时任务使用 `ScheduledExecutorService`，捕获所有异常，避免任务链中断。

---

## 8. 关键流程时序

### 8.1 服务启动与车控连接

```text
BootChannel → CoreService.onStartCommand
  → startForeground(通知)
  → AppLog 初始化
  → CarGateway.connect()（carExecutor）
      → Car.create → watcher → connect → 轮询句柄
  → 成功：CarRepository 首次读取 → powerOnCycle = SystemClock.elapsedRealtime() < 120s
                → DriveModeGuard.onStartup(powerOnCycle)（仅上电会话开 15s 启动保护窗口，窗口内每1s重试；首次运动/偏离基线视为用户选择采纳）
                → powerOnCycle 时 IssGuard.onDriveModeChanged(实际模式)（经济/舒适开8s窗口并检查 ISS；运动关闭；中途启动跳过）
                → FuelReader.refresh()
                → TpmsManager.start()（已绑定）
  → 失败：DEGRADED，退避重连，UI 显示未连接
```

### 8.2 驾驶模式恢复

```text
首次连接/重连 → DriveModeGuard.onStartup(powerOnCycle)
  → restoreEnabled? 且 powerOnCycle? → 读首次合法模式作为 ECU 基线
      → 基线=运动（非 ECU 默认）→ 采纳为 last_drive_mode，跳过恢复
      → 否则打开 15s 启动保护窗口，目标 = last_drive_mode
  → 每 1s 重试 evaluate("startup_retry")（窗口内）
  → 驻车且 current 合法且 != last? → write(last) → 等待 1s → read back
  → 一致：audit 成功，startupPending=false；不一致：重试 1 次 → 失败 SUSPENDED
  → 窗口内模式偏离基线 → 采纳为用户模式并停止恢复
  → 窗口结束：onStartupWindowEnd() 停止恢复；运行期模式变化只更新 last_drive_mode，不写回
```

### 8.3 启停守护

```text
onFunctionChanged(FUNC_DRIVE_MODE) 或首次连接
  → 回调值不可信 → 延时 100ms 回读
  → mode 合法且为经济/舒适 → IssGuard.onDriveModeChanged(mode)
      → 开启 8s 窗口 → 若当前 ISS==1 立即回读确认 → write(0) → 回读
  → mode=运动 → 关闭窗口，不写 ISS
onFunctionChanged(FUNC_ENGINE_STOP_START) 或 2s 轮询
  → iss==1 且在窗口内 → 回读确认 → write(0) → 回读（失败按 2.2s 延迟复核重试）
  → 成功：COOLDOWN 2s；失败计数；超限 SUSPENDED
```

### 8.4 胎压更新到小工具

```text
BLE notification
  → TpmsGattSession.onCharacteristicChanged
  → tpmsExecutor：TpmsParser.parse → TyreState
  → TpmsManager 更新缓存 + 过期时间
  → CoreService：WidgetPublisher.schedule(1000ms 节流)
  → WidgetStateStore.save
  → AppWidgetManager.updateAppWidget
```

---

## 9. 数据与状态机汇总

| 状态机 | 状态 | 持久化 |
|---|---|---|
| CoreService | STOPPED/STARTING/RUNNING/DEGRADED/STOPPING | 心跳时间 |
| AdaptApi | DISCONNECTED/CONNECTING/CONNECTED/RECONNECTING | 否 |
| DriveModeGuard | DISABLED/IDLE/EVALUATING/PARK_CHECK/WRITING/RETRY/SUSPENDED（+ 启动保护窗口 pending） | 恢复开关/last_drive_mode |
| IssGuard | DISABLED/MONITOR/WINDOW_OPEN/INTERVENING/COOLDOWN/SUSPENDED | 开关（无 ISS 偏好记忆） |
| TpmsGattSession | UNBOUND/IDLE/CONNECTING/DISCOVERING/SUBSCRIBING/CONNECTED/BACKOFF/ERROR | 绑定 MAC |
| TpmsPairing | IDLE/QUICK_PREVIEW/APPLYING/MANUAL_SCAN/MANUAL_CONFIRM/DONE/ERROR | 绑定 MAC/来源 |
| UI 数据态 | LIVE/STALE/EMPTY/ERROR | 时间戳 |

---

## 10. UI 设计规范与实现映射

### 10.1 设计令牌

| 令牌 | 值 | 用途 |
|---|---|---|
| `bg` | `#06070A` | 页面背景 |
| `card` | `#0C0E13` + 1px `rgba(255,255,255,.085)` | 卡片 |
| `ink` | `#F0F2F4` | 主文字 |
| `dim` | `rgba(240,242,244,.58)` | 次要文字 |
| `dimmer` | `rgba(240,242,244,.36)` | 弱化/过期/占位 |
| `accent` | `#2FE3C8` | 正常/强调/开关 |
| `warn` | `#FF7A45` | 告警 |
| 圆角 | 16dp（卡片）/ 999dp（胶囊） | — |
| 数字字体 | `sans-serif-condensed` | 数值 |
| 字号阶梯 | caption 13 / body 15 / section 16 / title 18 / status 15 / button 19 / mode 34 / value 40 / value_small 24sp（小工具栏见 10.5） | 车机可读性 |

### 10.2 尺寸映射（1280×720）

| 区域 | 尺寸/权重 |
|---|---|
| 顶栏 | 高 64dp，左右 20dp；品牌 20sp，状态胶囊高 44dp、文字 15sp、圆点 10dp |
| 内容区 | 左右 20dp，上 8dp，下 16dp；无左侧导航，全宽三列 |
| 三列 | weight 1.05 / 1 / 1.05（车辆 / 驾驶模式 / 设置），间距 12dp |
| 车辆状态卡 | 自适应高度，最小 420dp；车模区用 `CarSilhouetteView` 本地自绘剪影，按权重自适应高度；胎压格高 104dp、胎压值 40sp，油量/续航主值 24sp |
| 驾驶模式卡 | 自适应高度；当前模式 34sp、启停 24sp、三模式按钮高 76dp/19sp、设置行最小 56dp |
| 设置卡 | 上半 300dp，下半 240dp（可滚动）；权限引导默认折叠为单行标题（≥48dp 触控高度，点按展开/收起） |
| 触控目标 | ≥48dp |

### 10.3 组件与状态

| 组件 | 正常 | 告警 | 过期 | 空/错误 |
|---|---|---|---|---|
| 胎压读数 | 白色数值 + 青色单位 | 橙色数值 + 橙色轮位 | 灰色数值 + 时间 | `--` |
| 油量条 | 青色填充 | <10% 橙色 | 灰色 | 空槽 |
| 模式胶囊 | 青色点 + 文字 | — | “未连接”灰 | “未知” |
| 服务状态 | 青点“运行中” | 心跳>90s 红点 | — | “未运行” |

### 10.4 与设计稿的落地差异

1. 删除雪地/自定义模式与模式参数滑杆；
2. 顶栏“P 挡”改为车速判定的“驻车中/行驶中”；
3. “需驻车操作”改为“停车后操作”；
4. 删除启停子开关、统计类“节省燃油/本箱已驶”；
5. 3D 网络车模改为 `CarSilhouetteView` 自绘俯视剪影（纯 Canvas 车身 + 地面光环，无图片/网络资源，不拦截触摸）；
6. 删除车外温度（环境温度 `notavailable`），不显示 `22°`；
7. 驾驶模式卡副标题由“行驶中可切换”改为“停车后可切换”，行驶中按钮置灰；
8. 设计稿 1600×900 等比压缩到 1280×720，间距按 0.8 系数取整；
9. 删除左侧静态导航（无交互/无页面切换，2026-12-30 确认），内容区改为全宽三列，三列权重按内容量重排为 `1.05 : 1 : 1.05`。

### 10.5 小工具视觉

- 背景 `#0C0E13`，圆角 16dp；满高内边距 20dp、半高内边距 12dp；
- 满高（1×2，3:4）：顶部品牌 22sp + `单位 · HH:mm` 17sp；中部四轮 2×2 卡片网格（每格 `bg_surface_box` 圆角 12dp、内边距 16dp，轮位 17sp、压力值 52sp `sans-serif-condensed` + 每轮单位 17sp），网格行列间距 12dp 并按权重填满约 400×520px 槽位；底部燃油 24sp、油量/续航 17sp、油量条高 12dp、状态行 17sp；
- 半高（1×1，3:2）：横向布局，左右权重各 1，左四轮 2×2（压力 29sp + 每轮单位 12sp、轮位 13sp），右油量/状态（燃油 18sp、油量/续航 13sp、状态 13sp、油量条高 8dp）；品牌 15sp + 时间 12sp（适配约 400×250px 槽位）；
- 压力值旁单位随设置单位（bar/psi/kPa）变化；油量条青色，轨道 `rgba(255,255,255,.08)`；过期整卡灰显/弱化，状态行青色/灰色。

---

## 11. 构建、签名与发布

### 11.1 构建流程（`scripts/build.sh`）

```text
source E03-APK-DevKit/env.sh
检查 java/aapt2/dx/zipalign/apksigner/python
清理 build/
aapt2 compile --dir app/src/main/res -o build/res.zip
aapt2 link --manifest ... --java build/gen --min-sdk 26 --target-sdk 29 -I android.jar
javac --release 8 -encoding UTF-8 -cp android.jar:ecarx.adaptapi.jar -d build/classes <sources>
dx --dex --min-sdk-version=26 --output build/dex/classes.dex build/classes
python 注入 classes.dex 到 base.apk
zipalign -f -p 4
apksigner sign（密钥来自 $E03_KEYSTORE 或 build/debug.jks）
apksigner verify
aapt2 dump badging / dump permissions
输出 dist/e03-app-<version>-<shortsha>.apk
```

`ecarx.adaptapi.jar` 位于 `E03-APK-DevKit/extracted/framework/`，编译期加入 classpath。

### 11.2 签名策略

- 调试：`build/debug.jks`（`android/android`，本地生成，Git 忽略）；
- 发布：`%USERPROFILE%\.e03-keys\e03-release.jks`，密码通过环境变量 `E03_STORE_PASS`/`E03_KEY_PASS` 传入；
- 密钥**绝不入库**；记录证书 SHA-256 指纹到 `docs/release.md`（S5 创建）；
- 覆盖安装必须使用同一密钥，否则先卸载（会丢失设置与绑定）。

### 11.3 版本规则

- `versionName`：`0.1.0`（S0）、`0.2.0`（S1）、`0.3.0`（S2）、`0.4.0`（S3）、`0.5.0`（S4）、`1.0.0`（S5）；
- `versionCode`：整数递增，记录在 `app/version.properties`；
- Git Tag：`v0.2.0` 等，与 APK 一一对应。

### 11.4 构建校验（`scripts/verify.sh`）

- `aapt2 dump permissions` 必须**不含** `android.permission.INTERNET`；
- `javap -v` 或 `dexdump` 检查无 `invokedynamic`；
- `apksigner verify --print-certs` 指纹记录；
- 包名/SDK 版本断言；
- Manifest 组件基线：禁止 `android.intent.action.BOOT_COMPLETED`；仅允许一个 receiver（`TpmsWidgetProvider`，须含 `APPWIDGET_UPDATE` intent-filter）；禁止 `android:process`；仅一个 `MainActivity` 且 `exported=true`；
- APK 大小 ≤5MB（不含调试符号）。

---

## 12. Git、资源管理与异地协作

### 12.1 仓库与分支

- 仓库根：`d:\test\E03-APK-DevKit`；
- 主分支：`main`，保护，始终可构建；
- 功能分支：`feature/<模块>-<简述>`，例如 `feature/car-gateway`；
- 修复分支：`fix/<简述>`；发布：`release/x.y.z` + Tag；
- 合并前必须：构建通过、无 INTERNET、阶段验收记录更新。

### 12.2 提交规范

```text
feat(car): 实现 AdaptAPI 连接与模式读取
fix(iss): 修正守护窗口边界判断
docs(srs): 补充胎压过期阈值
chore(build): 增加 apksigner 校验
test(tpms): 增加解析纯逻辑用例
```

### 12.3 资源策略（2026-12-30 更新：工具链入库）

当前状态：`main` 跟踪 1208 个文件；`E03-APK-DevKit/tools/`（JDK 24 + Android SDK，474 文件约 305MB）自 2026-12-30 起纳入 Git（提交 `f6da289`），`.gitattributes` 标记 `tools/**` 为二进制原样保存；车机提取文件 `extracted/`（38 文件约 74MB）与 `reference/`（349 文件约 13MB）随库分发；clone 后可直接构建，无需另行恢复工具链。

| 内容 | 当前处理 |
|---|---|
| `app/`、`scripts/`、`docs/` | 入库 |
| `E03-APK-DevKit/tools/`（JDK/SDK，约 305MB） | **入库**（`.gitattributes` 二进制原样保存）；单文件 `jdk/lib/modules` 80.4MB，GitHub 建议 <50MB 但未超 100MB 硬限 |
| `extracted/`、`reference/`（含大 tar/日志，单文件 24~40MB） | 入库；如需进一步压缩可再排除大 tar |
| UI 设计稿 HTML | 入库 |
| `dist/`、`build/`、`*.jks`、`__pycache__`、IDE 配置 | `.gitignore` 排除 |

> 历史：2026-12-29 曾按 ADR-0006 排除 tools 并重建干净历史（`.git` 约 25MB）；2026-12-30 负责人决定改为把离线工具链纳入仓库，ADR-0006 已被取代。以下为历史瘦身步骤，仅作记录：

**历史瘦身步骤（2026-12-29，已被上述入库策略取代）**

> `git rm --cached` 只影响下一次提交，不会把 `tools/` 从已有提交中移除；由于远程尚未成功推送，本次采用重建干净历史。

```bash
# 1) .gitignore 增加 E03-APK-DevKit/tools/
# 2) 重建单提交历史（-f 用于处理已暂存的 .gitignore）
git checkout --orphan clean-main
git rm -r --cached . -f
git add -A
git commit -m "chore: 初始化 E03 车机 APK 工程与需求/设计基线（不含工具链）"
git branch -D main
git branch -m main
git reflog expire --expire=now --all
git gc --prune=now
```

> 若后续仍需进一步减小体积，可把 `framework-jars.tar`、`logcat-full.txt`、`XCLauncher3.tar` 移出并重建历史；已推送后应改用 `git filter-repo` 或 Git LFS，不要直接改写共享历史。

### 12.4 远程同步流程

```bash
git init -b main
git config user.name "E03 Dev"
git config user.email "1203729984@qq.com"
git add -A
git commit -m "chore: 初始化 E03 车机 APK 工程与需求/设计基线"
git remote add origin <仓库地址>
git push -u origin main
```

> `main` 已推送至 `origin`（含工具链与车机提取文件，2026-12-30 `f6da289`）。

异地开发：

```bash
git clone <仓库地址>
source E03-APK-DevKit/env.sh
bash scripts/build.sh
```

### 12.5 分支与阶段对应

| 阶段 | 分支 | Tag |
|---|---|---|
| S0 | `feature/s0-skeleton` | `v0.1.0` |
| S1 | `feature/s1-main-readonly` | `v0.2.0` |
| S2 | `feature/s2-main-control` | `v0.3.0` |
| S3 | `feature/s3-widget` | `v0.4.0` |
| S4 | `feature/s4-tpms` | `v0.5.0` |
| S5 | `release/1.0.0` | `v1.0.0` |

---

## 13. 测试策略

### 13.1 桌面 JVM 测试（无车、无 Android）

`app/src/test/java/.../TestMain.java`，用 `javac --release 8` 编译纯逻辑类并运行：

| 用例 | 覆盖 |
|---|---|
| `UnitConverterTest` | bar/psi/kPa、mL/L、四舍五入 |
| `FuelReaderTest` | 容量 55000mL→55L、续航 0 判不可用、异常值保留旧值 |
| `IssGuardTest` | 窗口内/外、冷却、限次、暂停 |
| `DriveModeGuardTest` | 非法值、相同值、回读失败、重试、非驻车拒绝写入 |
| `TpmsParserTest` | 正常包/短包/异常值/哨兵值 |
| `TpmsConfigImporterTest` | 合法/非法 JSON、重复 MAC、非法轮位、超大文件 |
| `WidgetJsonTest` | 序列化/反序列化/版本回退/过期判定 |

### 13.2 静态检查

- 无 lambda：`javap -v` 输出无 `invokedynamic`；
- 无网络权限：`aapt2 dump permissions`；
- 无 AndroidX：`grep` 源码无 `androidx.`；
- 无 `BOOT_COMPLETED` 依赖：Manifest 不声明该 action。

### 13.3 真机测试（每阶段）

| 阶段 | 关键用例 |
|---|---|
| S0 | 安装/启动/卸载；日志导出；服务手动启动 |
| S1 | 车控连接；三模式/ISS/油量读取；断线重连；权限跳转 |
| S2 | 记忆恢复；3 次模式切换守护；快速/手动配对；行车锁定 |
| S3 | 小工具添加/刷新/重启保留/过期/点击 |
| S4 | 真实 TPMS 四路连接/解析/重连/熄火恢复（低功耗策略待测试后补充） |
| S5 | 三通道自启；5 分钟保活；全量验收 |

### 13.4 采集脚本（`scripts/device-check.sh`）

```bash
adb devices
adb install -r dist/e03-app-*.apk
adb logcat -c
adb logcat -v time | grep -E "E03|AndroidRuntime"
adb shell dumpsys activity services com.lynkco.e03app
adb shell dumpsys appwidget | grep com.lynkco.e03app
adb shell dumpsys deviceidle whitelist | grep com.lynkco.e03app
adb pull /sdcard/Android/data/com.lynkco.e03app/files ./captures
```

---

## 14. 分步开发计划与模块分工

> 严格顺序（v1.8 调整，负责人批准）：S0 骨架 → S1 主界面只读 → S2 主界面控制（S2-1~S2-4、S2-6、S2-7，不含 S2-5 真机绑定验收）→ S3 小工具 → S5-1~S5-5 自启与保活 → S4 TPMS 真机闭环（含 S2-5 真机绑定验收 TC-S2-08，传感器到位后启动）→ S5-6 发布与 `v1.0.0`。S2-5 真机绑定验收与 S4 依赖真实传感器（I-001），后置收尾；S2-7 模拟协议（debug）与 S5-1~S5-5 不依赖真实传感器，提前执行。每个任务完成后提交一次 Git，并更新阶段验收记录。

### 14.1 S0 工程骨架（M-16/13/14/02）

| 任务 | 内容 | 产出 | 验收 |
|---|---|---|---|
| S0-1 | 创建 `app/` 工程、Manifest、资源骨架、图标 | 可编译空壳 | aapt2/javac/dx 通过 |
| S0-2 | 编写 `scripts/build.sh`、`install.sh`、`verify.sh`、`test.sh`、`device-check.sh` | 一键构建 | `dist/` 生成签名 APK |
| S0-3 | 实现 `AppLog`/`FileLog` | 日志内存+文件 | ADB 可 pull |
| S0-4 | 实现 `NotificationHelper` + `CoreService` 空壳 | 前台服务+常驻通知 | 手动启动 5 秒内前台 |
| S0-5 | 主界面静态骨架（顶栏/三列/导航） | 可启动界面 | 1280×720 无截断 |
| S0-6 | 真机安装与卸载验证 | 阶段记录 | 无崩溃、无残留 |
| S0-7 | Git 基线提交与 `v0.1.0` Tag | 远程同步 | 异地可 clone 构建 |

### 14.2 S1 主界面只读（M-01/03/04/07/15）

| 任务 | 内容 | 产出 | 验收 |
|---|---|---|---|
| S1-1 | `AdaptApiClient` 连接/重连/句柄 | 车控连接模块 | 日志显示连接成功 |
| S1-2 | `CarRepository` 读模式/ISS/车速/总里程 | 车况快照 | 值与车机一致 |
| S1-3 | `FuelReader` 油量/续航/里程 + 油箱容量 | 能耗数据 | 容量 55L、22.0L/40% 正确；续航 0 显示 `--` |
| S1-4 | 主界面状态绑定（四轮/油量/模式/ISS/服务） | 可读界面 | 1.5s 内跟随 |
| S1-5 | `PermissionGuide` 权限卡片 | 授权引导 | 状态实时刷新 |
| S1-6 | 过期/空态/未连接样式 | 降级展示 | 断连后正确降级 |
| S1-7 | 真机只读验收 + Tag `v0.2.0` | 阶段记录 | S1 门禁通过 |

### 14.3 S2 主界面控制（M-05/06/08/09/17）

| 任务 | 内容 | 产出 | 验收 |
|---|---|---|---|
| S2-1 | `DriveModeGuard` 校验/写入/回读/限次 | 模式记忆 | 重启恢复、不抢占 |
| S2-2 | `IssGuard` 窗口/冷却/限次 | 启停守护 | 3 次切换均写回 0 |
| S2-3 | 写入审计与 UI 结果提示 | 审计日志 | 字段完整 |
| S2-4 | `TpmsPairingController` + `TpmsConfigImporter` 快速配置 | 导入/校验/预览/原子应用 | 合法 4 轮导入成功，非法拒绝且原绑定不变 |
| S2-5 | 手动逐轮扫描配对向导 | 逐轮绑定/跳过/重扫/取消 | 4 轮分别绑定，无脏数据 |
| S2-6 | 车速驻车锁定（模式写入/设置/配对） | 锁定遮罩 | 行车不可写/不可操作 |
| S2-7 | 模拟协议联调（debug 专用，UI 标注） | 数据链路 | 主界面胎压可刷新 |
| S2-8 | 真机控制验收 + Tag `v0.3.0` | 阶段记录 | S2 门禁通过 |

### 14.4 S3 桌面小工具（M-10/11）

| 任务 | 内容 | 产出 | 验收 |
|---|---|---|---|
| S3-1 | `WidgetSnapshot` + `WidgetStateStore` JSON | 缓存层 | 读写/版本回退 |
| S3-2 | `widget_tpms_fuel.xml` + `tpms_widget_info.xml` | 1×2 布局 | 120×160dp 不溢出 |
| S3-3 | `WidgetRenderer` + `TpmsWidgetProvider` | 渲染与点击 | 数据正确 |
| S3-4 | `WidgetPublisher` 节流推送 | 服务推送 | 1~5 秒刷新 |
| S3-5 | 过期/空态/服务停止样式 | 降级 | 过期/休眠后灰显 |
| S3-6 | 重启保留/重装引导/点击打开 | 体验闭环 | 车机重启后仍在 |
| S3-7 | 真机小工具验收 + Tag `v0.4.0` | 阶段记录 | S3 门禁通过 |

### 14.5 S4 TPMS 真机闭环（M-08/09）

| 任务 | 内容 | 产出 | 验收 |
|---|---|---|---|
| S4-1 | 收集真实传感器协议（UUID/广播/通知格式） | 协议说明 | 文档记录来源 |
| S4-2 | `BleTpmsProtocol` + `TpmsParser` | 真实解析 | 与手持表一致 |
| S4-3 | `TpmsGattSession` 建连/订阅/超时 | 单路稳定 | 8~10s 内订阅 |
| S4-4 | 四路调度（串行/并发）、休眠唤醒与重连 | 多路稳定 | 4 路持续更新 |
| S4-5 | 熄火/重启/蓝牙重启恢复 | 自恢复 | 自动重连 |
| S4-6 | 主界面与小工具真实数据联调 | 全链路 | 两端一致 |
| S4-7 | 真机 TPMS 验收 + Tag `v0.5.0` | 阶段记录 | S4 门禁通过 |

### 14.6 S5 自启动、保活与发布（M-02/12）

| 任务 | 内容 | 产出 | 验收 |
|---|---|---|---|
| S5-1 | 通知监听自启 | 通道 1 | 重启后服务启动 |
| S5-2 | 无障碍自启 | 通道 2 | 重启后服务启动 |
| S5-3 | JobScheduler 自启 | 通道 3 | 周期任务触发 |
| S5-4 | 心跳/电池白名单/有限重启 | 保活 | 熄屏 5 分钟存活 |
| S5-5 | 全量验收清单逐项验证 | 验收报告 | SRS 12.2 全通过（TPMS 真实传感器项由 S4 收尾补齐） |
| S5-6 | 发布构建、Tag `v1.0.0`、远程同步 | 发布 APK | 签名/指纹记录（待 S4 闭环后） |

> 14.5 S4 与 14.6 S5-6 为后置收尾；S5-1~S5-5 不依赖真实传感器，可在 S3 完成后提前执行。S2-5 真机绑定验收（TC-S2-08）在传感器到位后随 S4-1 采集一并验证，S2-7 模拟协议联调（debug 专用）在设备在线后即可执行。

---

## 15. 需求追踪矩阵

| 需求 | 模块 | 阶段 | 验证方式 |
|---|---|---|---|
| FR-01 安装启动 | M-16/M-01 | S0 | aapt2 dump + 真机 |
| FR-02 车控连接 | M-03 | S1 | 日志 + 断连重连 |
| FR-03 模式读取 | M-03/04 | S1 | 三模式切换 |
| FR-04 模式记忆 | M-05 | S2 | 重启恢复 + 审计 |
| FR-05 ISS 读取 | M-03/04 | S1 | 车机开关对照 |
| FR-06 ISS 守护 | M-06 | S2 | 3 次切换测试 |
| FR-07 油量续航 | M-07 | S1 | 实测对照 |
| FR-08 扫描匹配 | M-08 | S2 | 绑定持久化 |
| FR-09 TPMS 连接解析 | M-08/09 | S4 | 真实传感器 |
| FR-10 告警过期 | M-10/01 | S1/S2 | 阈值/时间测试 |
| FR-11 小工具 | M-11 | S3 | 添加/刷新/重启 |
| FR-12 主界面 | M-01 | S1/S2 | 1280×720 验收 |
| FR-13 权限引导 | M-15 | S1 | 跳转/刷新 |
| FR-14 自启动 | M-12 | S5 | 三通道重启 |
| FR-15 保活心跳 | M-02 | S5 | 5 分钟测试 |
| FR-16 日志诊断 | M-13 | S0 | ADB pull |
| FR-17 设置持久化 | M-10 | S0–S2 | 重启保留 |
| FR-18 卸载清理 | M-02 | S5 | 卸载检查 |
| FR-19 关于诊断 | M-01/13 | S5 | 信息一致 |
| FR-20 快速/手动配对 | M-01/08 | S2 | 导入/逐轮绑定/非法拒绝 |
| NFR-10 低功耗（策略待定） | M-08 | S4 后 | 仅验收无常驻扫描；策略待实车测试后补充 |

---

## 16. 技术风险与降级方案

| 风险 | 触发点 | 降级方案 |
|---|---|---|
| AdaptAPI 反射失败/版本差异 | S1 | 多方法名/参数组合回退；保留探针路径；UI 显示不可用 |
| 驾驶模式回调丢失 | S2 | 1 秒轮询兜底；重连重注册 |
| 写入被拒/不生效 | S2 | 回读判定；限次；记录错误码；不无限重试 |
| TPMS 协议未知 | S4 | 接口+Mock+“未接入”状态；不伪造数据 |
| 4 路 GATT 容量不足 | S4 | 串行错峰；降低连接频率；按轮询轮换 |
| 小工具刷新延迟 | S3 | 服务主动推送；过期样式；点击打开 App |
| 服务被 20 秒清理 | S5 | 前台服务+通知+白名单；心跳检测；自启通道恢复 |
| 自启通道被拦 | S5 | 三通道冗余；记录被拦日志；引导用户手动授权 |
| 无 AndroidX 开发量大 | S0/S1 | 框架控件+自绘；按设计稿简化；不做复杂动画 |
| 仓库体积/推送中断 | S0 | 已排除 tools，`.git` 约 25MB；弱网下仍推荐分次推送；必要时再排除大 tar |
| 签名密钥丢失 | 发布 | 本地备份 + 指纹记录；必要时卸载重装 |
| 续航 0/环境温度不可用 | S1 | 续航 0 显示 `--`；环境温度不展示，禁止伪造 |
| 导入配置格式错误/重复 MAC | S2 | 严格校验 + 预览 + 原子写入/回滚；失败不落盘 |
| 低功耗策略尚未设计 | S4 后 | 本期不实现具体策略；仅禁止常驻扫描、保持调度解耦，测试后补充 |
| 不同 TPMS 协议 profile | S4 | 配置可指定 `protocol`；未知回退默认并提示；协议层独立 |
| TPMS 驻车休眠 | S4 | 行驶/手动触发重连；驻车 5 分钟重试；300 秒“停车休眠” |

---

## 17. 编码规范

1. 源文件 UTF-8，Java 8 语法，**禁止 lambda/方法引用**；
2. 类名 PascalCase，方法/变量 camelCase，常量全大写下划线；
3. 所有车控/蓝牙异常必须捕获并记录根因，禁止空 `catch`；
4. 禁止在 UI 线程做 IO/Binder/BLE；
5. 禁止硬编码功能号/键名/阈值，统一放 `CarConstants`/`Settings`/`res/values`；
6. 日志使用 `AppLog`，禁止 `System.out`；
7. 新增模块必须同步更新本文档第 4 节与第 15 节；
8. 每个阶段结束必须打 Tag，并在 `docs/` 记录验收结果；
9. 提交前运行 `scripts/verify.sh`，确保无 INTERNET、无 lambda、可构建；
10. 不修改 `E03-APK-DevKit/` 内任何文件（只读参考）。

---

## 18. 阶段交付检查表

- [ ] S0：构建脚本可一键产出签名 APK；服务可手动启动；日志可导出；Git 基线已提交（远程推送按需）
- [ ] S1：主界面只读数据正确；权限引导可用；断连降级正常
- [ ] S2：模式记忆重启恢复；ISS 守护 3 次切换通过；快速/手动配对可用；行车锁定
- [ ] S3：小工具可添加、刷新、重启保留、过期降级、点击打开
- [ ] S4：真实 TPMS 四路数据稳定；重连恢复；主界面/小工具一致；低功耗策略待测试后补充
- [ ] S5：三通道自启通过；5 分钟保活；全量验收；发布 Tag
