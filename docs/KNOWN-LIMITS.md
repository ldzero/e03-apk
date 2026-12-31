# 已验证限制与负知识（KNOWN-LIMITS）

> 这些是**已确认不可用或禁止**的能力。AI 不得重试、猜测或绕过；如确需改变，先提 ADR 并请人确认。

## 1. 平台与权限

| 限制 | 证据 | 影响 |
|---|---|---|
| `BOOT_COMPLETED` 对第三方被拦截 | 开发指南、`app_ecarx_policy.xml` | 不得作为自启方案；用通知监听/无障碍/JobScheduler |
| 无 platform 签名、非系统应用 | 探针验证 | 不得调用系统私有权限 |
| 20 秒进程清理策略 | `app_ecarx_policy.xml` | 后台不保证长存；需前台服务+心跳 |
| 无 `INTERNET` 权限 | 设计红线 | 不能联网、不能下载资源 |
| 悬浮窗历史事故 | legacy 探针 | 不做默认悬浮窗 |

## 2. 车辆信号

| 信号 | 状态 | 影响 |
|---|---|---|
| 挡位 `SENSOR_TYPE_GEAR` | `notavailable` | 用车速判定驻车，UI 不出现“P 挡” |
| 点火 / 手刹 | `notavailable` | 不作为功能依赖 |
| 环境温度 `1051392` | `notavailable` | 不采集、不展示 |
| 转速 `1050880` | `notavailable` | 不实现 |
| 冷却液温度 `1052416` | `notavailable` | 不实现 |
| 瞬时/平均油耗、油门深度 | 未开放 | 不实现 |
| 续航 `1050624` | `active` 但实测 0.0 | 0 且油量>5L 显示 `--` |
| 车窗控制 | 无验证、风险高 | 不写 |

## 3. TPMS

| 限制 | 说明 |
|---|---|
| 真实协议未知 | UUID/广播/通知格式待实车测试；正式包不得 Mock |
| 4 路 GATT 容量未知 | `status=133` 是对端问题，不能判定车机容量 |
| 传感器驻车休眠 | 驻车数据可能长时间不更新；300s 显示“停车休眠” |
| 低功耗策略未定 | 本期不实现具体策略；禁止常驻扫描 |
| 不同协议 profile | 配置可指定 protocol，未知回退默认 |

## 4. 小工具

| 限制 | 说明 |
|---|---|
| 只能用户手动添加 | 不能写入系统默认布局；`XCLauncher3` 未实现 `requestPinAppWidget`（仅 `requestPinShortcut`），S3-6 按钮需回退手动引导 |
| OEM 1×2 category=97 | 第三方使用标准 `home_screen`(=1)，不要照抄 OEM 私有标记 97；launcher 的 `ScalesLauncherAppWidgetHostView`/`updateInitLayout` 仅作用于 OEM 自定义小工具 |
| 桌面网格与比例 | E03 为 3 列 × 2 行小工具页（4 列为其它变体）；下部 91px 为 SystemUI 任务栏，上部可用约 586px（状态栏 43px）；跨度按 launcher 下取整：`minWidthPx/120`、`minHeightPx/80`（基准 cell 120×80dp=3:2）；1×2 满高=3:4（3 个），1×1 半高=3:2（6 个，`resizeMode=vertical` 可调） |
| Provider 不保证常驻 | 刷新由前台服务推送，不依赖广播拉起 |
| RemoteViews 限制 | 不支持自定义 View/Canvas；只用 TextView/ImageView/ProgressBar/LinearLayout |

## 5. 工程限制

| 限制 | 说明 |
|---|---|
| Java 8，无 lambda | dx 不 desugar invokedynamic；用匿名类 |
| 无 AndroidX/Kotlin/Gradle | 仅 android.jar + ecarx.adaptapi.jar |
| 仓库体积较大 | `tools/`（约 305MB）与车机提取大文件随库分发，clone 需预留空间；单文件 `jdk/lib/modules` 80.4MB（GitHub 建议 <50MB，未超 100MB 硬限） |
| 发布密钥由人保管 | AI 不接触 `.jks` |
| 远程推送需人工确认 | `main` 当前已推送 `origin`；后续推送按人工确认执行 |
| 构建路径纯 ASCII | 避免 dx/aapt2 路径问题 |

## 6. 不可对外宣称的能力

- “已支持真实 TPMS”（协议未闭环前）
- “已支持低功耗策略”
- “支持车窗/空调控制”
- “可替代原车 TPMS 报警”
- “可缩短车机启动时间 / 实现 2~5 秒快速启动”
- “已通过全部实车验收”（未执行 L4 前）

## 7. 车机启动时序与优化边界（2026-12-30 证据）

冷启动实测（内核 uptime/墙钟换算，证据 `E03-APK-DevKit/extracted/dumps/dmesg.txt`、`logcat-full.txt`）：

| 时刻 | 事件 |
|---|---|
| 0~4.6s | 内核启动、10+ 分区 e2fsck/recovery、WLAN 驱动 |
| 5.19~5.62s | VPU/JPU、camera-provider、cameraserver、`avm_daemon_server`（360 环影）就绪 |
| 5.32s | zygote 启动 |
| 9.26s | bootanim 开始播放 |
| 17.4~17.5s | `sys.boot_completed=1` |
| 18.85s | `finishUserUnlockedCompleted`，置 `service.bootanim.exit=1` |
| 19.7~19.9s | `startHomeActivity` → Launcher resumed |
| 25.26s | bootanim 进程退出（开机动画真正结束） |
| 23~30s | 原厂三框 AppWidget 陆续刷新完成 |

结论与限制：

- **360 环影 2~5s 出画面**是 init 直接拉起的 native 守护 + Camera/VPU 直通，不经 zygote/system_server/bootanim/Launcher，普通 APK 无法复制；
- **普通 APK 无法缩短整体开机时间**：内核分区 fsck 与约 16 秒开机动画占绝大部分，且不在应用可控范围；
- **本 APK 最早可运行时机**受 system_server/用户解锁/Launcher 约束，约在上电后 19~25s；应优先用通知监听/无障碍等系统绑定通道（S5），JobScheduler 可能被明显延后；
- **本 APK 不增加开机负担**：不注册 `BOOT_COMPLETED` Receiver、无 native 服务、无开机扫描，`CoreService` 仅启动前台通知与轻量车控会话；
- **对现有逻辑的影响**：ECU 默认模式/ISS 状态在 1~2s 已确定，Android 连接时已稳定约 18~24s；v1.6 的 ECU 基线忽略、上电首次运动采纳、120 秒上电会话判定与中途启动保护正是为此设计；120 秒窗口覆盖开机风暴（实测 `app_ecarx_policy.xml` 106 项 `autostart="1"`）下的自启延迟。S5 若用可能延迟的通道启动服务，应通过 Intent 标记“开机触发”（见 TASKS S5 备注），避免被误判为中途启动而跳过恢复；
- **不做的优化**：修改系统策略/白名单、native 守护、开机动画/桌面替换、默认悬浮窗均违反红线或不可行。
