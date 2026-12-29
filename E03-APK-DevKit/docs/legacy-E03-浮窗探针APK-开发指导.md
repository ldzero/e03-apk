# E03 车机「三框浮窗覆盖」探针 APK 开发指导

> 面向接手开发的 AI / 工程师。本文是自包含规格：目标、边界、架构、代码骨架、实测协议、验收判据。
> 参考工程：`D:\data\test\lynkco-oem-enhancer`（下称「原项目」），仅作设计与踩坑参考，**不修改、不注入、不复用其包名**。

---

## 0. 一句话目标与三条硬约束

**做一个独立包名、普通签名的 Android APK，在领克 E03 原厂车机上以 `TYPE_APPLICATION_OVERLAY`(2038) 浮窗覆盖原厂首页三框（多媒体 / 导航 / 其他信息），并验证「能否随车机开机自启动」。**

三条硬约束：

1. **零 root、零平台签名、零系统分区改动**。不得使用 `platform.pk8`、不得注入 Smali、不得改 `/system`、不得改原厂 `launcher.db`。
2. **这是探针，不是成品**。核心交付是「可观测证据」：每一条能力是否成立、失败原因是什么、三框实际坐标是多少，都必须能从 APK 界面和导出日志中读出来。
3. **行车安全优先**。不抢焦点、不拦截方控键与 Home 键、高德/360 全屏时自动隐藏、随时可一键关闭并卸载。

---

## 1. 为什么走浮窗（背景与证据）

原项目是 `ecarx.launcher3` 的 Smali 注入融合增强包，覆盖部署必须使用与目标 ROM 一致的 AOSP platform 签名（`tools/build-oem-enhanced-launcher.sh:77-78,1084-1088`）；配套的自研 AppWidget 还需修改原厂 `EcarxAppFilter.smali` 与 `LauncherModel.WIDGET_PACKAGE_WHITE_LIST`，真画中画依赖 `ActivityView` + `VirtualDisplay`（`@SystemApi`，需平台签名或 `sharedUserId=android.uid.system`，见 `ui/embed/ActivityEmbed.kt:28-29`）。普通 APK 是独立 uid/进程，碰不到原厂三框的 View 树与私有 `launcher.db`。

原项目里已有一条**可直接复用的无签名降级路径**：`core/dock/GlobalDockService.kt:504-519` 先尝试 `TYPE_NAVIGATION_BAR_PANEL`(2024，需平台签名)，失败后退回 `TYPE_APPLICATION_OVERLAY`(2038) + `SYSTEM_ALERT_WINDOW`。`AndroidManifest.xml:69` 明确写明模拟器验收走的就是这条降级路径。

**结论**：2038 浮窗是普通签名下唯一能在视觉上「换掉三框」的路径，属于体验层覆盖而非系统级替换——底层原厂 Widget 仍在运行，必须用不透明底板遮住，且浮窗需自己消费触摸事件，避免穿透。

---

## 2. 探针要回答的 6 个假设

每个假设都必须有明确的观测字段与通过判据，不允许「看起来可以」。

| ID | 假设 | 观测方式 | 通过判据 |
|---|---|---|---|
| **H1** | 2038 浮窗可加在原厂桌面之上，且不穿透原厂三框 | `addView` 返回值 + 截图 + 点击穿透测试 | 无异常，三框区域被半透明/不透明色块完全覆盖，点击色块不触发底层原厂卡片 |
| **H2** | E03 开机时能收到 `BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED` | `BootReceiver` 落盘日志（含 `BOOT_COUNT`、`bootMs`） | 整机断电重启后日志出现「收到开机广播」条目，且 `BOOT_COUNT` 与重启前不同 |
| **H3** | 开机广播可拉起前台服务并成功 `addView` | 服务 `onCreate` / `startForeground` / `addView` 三段落盘日志 + 重启后截图 | 三项全成功，无需人工打开 App 即出现浮窗 |
| **H4** | `SYSTEM_ALERT_WINDOW` 授权跨重启持久 | 重启后检查 `Settings.canDrawOverlays()` | 返回 `true`，无需重新授权 |
| **H5** | 显隐策略可控（仅桌面显示，高德/360 前台隐藏） | 切前台应用时的日志 + 截图 | 回桌面显示；打开高德/360 后浮窗在 500ms 内消失或收起 |
| **H6** | 前台包名判定在普通签名下是否可行 | 探针内对比 `UsageStatsManager`（若获授权）、`ActivityManager` 尽力而为、自 Activity 生命周期 | 给出 E03 上哪种判据真正可靠；不可靠则明确记录，成品改用白名单 + 用户手动开关 |

> **关于 H2 的重要纠偏**：原项目 `AdbAutoStart.kt:43-45`、`LauncherView.kt:1009,1022`、`BootReceiver.kt:171` 多处注释称「这台车机冷启动不发 `BOOT_COMPLETED`」，其唯一依据是「真车诊断包 4231 里一条『收到开机广播』都没有」。但最原始的 `vehicle/DriveModeAutoStart.kt:24-25` 自己写明「**那次是进程重启，不是设备开机**」。因此该记录**不能**证明 E03 不发开机广播，只是采样口径不对。探针必须以**整机断电重启**重新取证，不要预设结论。

---

## 3. 功能规格

### 3.1 最小可用界面（`ProbeActivity`）

一个普通启动 Activity，纯功能向，不追求视觉：

- 状态面板：实时显示 `Settings.canDrawOverlays()`、`BOOT_COUNT`、服务是否运行、浮窗是否已 addView、最近一次开机广播时间、`elapsedRealtime`、前台包名判据结果。
- 按钮组：
  1. `申请悬浮窗权限`（跳转 `ACTION_MANAGE_OVERLAY_PERMISSION`，带 `packageUri`）；
  2. `ADB 授权提示`（显示 `adb shell appops set <包名> SYSTEM_ALERT_WINDOW allow`，可复制）；
  3. `启动/停止浮窗`；
  4. `显示/隐藏三框覆盖`（切换半透明描边 ↔ 不透明底板）；
  5. `坐标标定模式`（三色半透明框，便于截图量取）；
  6. `导出诊断日志`（写至 `Download/E03Probe/` 或应用私有目录并可 pull）。
- 参数可编辑：三框的 `x/y/w/h`（dp 或 px）、避让底部 Dock 高度、避让顶部状态栏高度、是否仅桌面显示、高德/360 包名白名单。

### 3.2 浮窗内容（`OverlayView`）

- 三个矩形卡片，默认半透明描边 + 角标文字（`MEDIA` / `NAV` / `INFO`），标定完成后可切不透明底色（如 `#E8141414`）确认遮盖效果。
- 每个角落显示像素坐标，便于截图回读校准。
- 卡片消费点击（`View.setOnClickListener { }` + `isClickable = true`），不向底层穿透；但**不拦截系统 Home 键与方控**（靠 `FLAG_NOT_FOCUSABLE`）。
- 统一避让顶部状态栏与底部原厂空调 Dock（E03 常见约 91dp，以实测为准）。

### 3.3 显隐策略（默认最安全档）

- 默认 **仅桌面显示 + 导航/沉浸应用前台自动隐藏**。
- `ProbeActivity.onResume` / `onPause` 作为「自身在前台」的可靠信号；但注意：浮窗方案下探针不是 HOME，用户回桌面时探针 Activity 已 pause，因此**不能**只靠自身生命周期判「是否在桌面」。
- 实际判据组合（按可靠性降序，探针需逐项记录命中情况供 H5/H6 判断）：
  1. `UsageStatsManager.queryUsageStats(INTERVAL_DAILY, ...)` 取最近使用应用（需用户手动授予 `android.permission.PACKAGE_USAGE_STATS`，属 signature|development 权限，但普通用户可在设置中手动开启）；
  2. `ActivityManager.getRunningTasks` / `getAppTasks`：普通签名下拿不到 `REAL_GET_TASKS`，结果不可靠，仅作参考；
  3. 前台包名白名单：`com.autonavi.amapauto`、`com.autonavi.amapautp.yh`（E03 定制高德，以 `pm list packages | grep amap` 实测为准）、360 车机版包名 → 命中即隐藏；
  4. 设置页手动开关 `仅桌面显示`，允许使用者在实测时强制常驻/强制隐藏以排除判据误差。

---

## 4. 技术架构

| 组件 | 职责 | 关键约束 |
|---|---|---|
| `BootReceiver` | 接收开机广播，拉起前台服务 | Manifest 静态注册，`enabled=true`、`exported=true`；监听 `BOOT_COMPLETED`、`LOCKED_BOOT_COMPLETED`，并**记录** `USER_INITIALIZE`、`MY_PACKAGE_REPLACED` 是否到达（仅作观测，不依赖） |
| `ProbeForegroundService` | 持有 2038 浮窗，前台保活 | `onCreate` 第一句立刻 `startForeground`（`startForegroundService` 后 5 秒内必须调用，否则 `RemoteServiceException`）；`onStartCommand` 返回 `START_STICKY`；`STOP_FOREGROUND` 由停止按钮显式触发 |
| `OverlayController` | 计算三框坐标、`addView` / `updateViewLayout` / `removeView` | 固定 `TYPE_APPLICATION_OVERLAY`(2038)，**不要**尝试 2024（无平台签名必抛异常）；`PixelFormat.TRANSLUCENT`；`addView` 用 `runCatching` 包裹并记录异常类名 |
| `ProbePrefs` | 保存三框坐标、显隐开关、开关状态 | SharedPreferences；坐标更新后即时 `updateViewLayout` |
| `ProbeLog` | 结构化落盘日志 + 诊断导出 | 参考原项目 `core/log/FileLogSink.kt`：异步写盘、限大小（建议 512KB/文件、最多 4 份、总量 ≤2MB）、磁盘余量保护；每条带 `ts`、`uptimeMs`、`bootCount`、`event`、`kv...` |

---

## 5. 最小代码骨架（Kotlin）

以下为关键片段，接手 AI 可按此起手，包名自定（**不要用 `ecarx.launcher3`**）。

### 5.1 `AndroidManifest.xml`

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.PACKAGE_USAGE_STATS" />

    <application android:label="E03浮窗探针" android:allowBackup="false"
        android:theme="@style/AppTheme" android:usesCleartextTraffic="true">

        <activity android:name=".ProbeActivity" android:exported="true"
            android:screenOrientation="landscape">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>

        <service android:name=".ProbeForegroundService" android:exported="false" />

        <receiver android:name=".BootReceiver" android:enabled="true" android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
                <action android:name="android.intent.action.LOCKED_BOOT_COMPLETED" />
                <action android:name="android.intent.action.USER_INITIALIZE" />
                <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
            </intent-filter>
        </receiver>
    </application>
</manifest>
```

> `compileSdk` / `targetSdk` 建议 28 或 29（对齐 E03 的 AAOS 10 / API 29），避免引入 Android 12+ 前台服务限制与 Android 13+ 通知权限。不要声明 `CATEGORY_HOME`，避免被系统当作桌面候选影响原厂启动流程。

### 5.2 `BootReceiver.kt`

```kotlin
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext
        ProbeLog.init(app)
        val bootCount = runCatching {
            Settings.Global.getInt(app.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1)
        ProbeLog.i("BOOT_RECEIVED",
            "action" to action,
            "bootCount" to bootCount,
            "bootMs" to SystemClock.elapsedRealtime(),
            "overlayPerm" to Settings.canDrawOverlays(app))
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        runCatching {
            app.startForegroundService(Intent(app, ProbeForegroundService::class.java))
        }.onFailure { ProbeLog.e("BOOT_START_SERVICE_FAILED", "err" to it.toString()) }
    }
}
```

### 5.3 `ProbeForegroundService.kt`

```kotlin
class ProbeForegroundService : Service() {
    private lateinit var wm: WindowManager
    private var overlay: View? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onCreate() {
        super.onCreate()
        ProbeLog.init(this)
        // 必须最先调用：5 秒内未完成 startForeground 会启动即崩
        startForeground(1001, buildLowPriorityNotification())
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        ProbeLog.i("SERVICE_CREATED", "overlayPerm" to Settings.canDrawOverlays(this))
        attachOverlay()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (overlay == null) attachOverlay()
        return START_STICKY
    }

    private fun attachOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            ProbeLog.w("OVERLAY_PERMISSION_MISSING")
            return
        }
        val lp = WindowManager.LayoutParams().apply {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY // 2038
            format = PixelFormat.TRANSLUCENT
            width = MATCH_PARENT
            height = MATCH_PARENT
            gravity = Gravity.TOP or Gravity.START
            flags = FLAG_NOT_FOCUSABLE or FLAG_NOT_TOUCH_MODAL or
                FLAG_LAYOUT_IN_SCREEN or FLAG_LAYOUT_NO_LIMITS or
                FLAG_HARDWARE_ACCELERATED
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        }
        val v = OverlayView(this).also { it.isClickable = true }
        runCatching { wm.addView(v, lp) }
            .onSuccess {
                overlay = v; params = lp
                ProbeLog.i("OVERLAY_ADDED", "screen" to "${lp.width}x${lp.height}")
            }
            .onFailure { ProbeLog.e("OVERLAY_ADD_FAILED", "err" to it.toString()) }
    }

    override fun onDestroy() {
        overlay?.let { runCatching { wm.removeView(it) } }
        overlay = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
```

> 窗口 flags 照搬原项目 `core/dock/GlobalDockService.kt:535-547`：`FLAG_NOT_FOCUSABLE` 保证不抢方控/Home 键，`FLAG_NOT_TOUCH_MODAL` 保证窗口外触摸照常送达底层。

### 5.4 授权命令（无需 root）

```bash
# 方式一：车机设置中开启「显示在其他应用上层」
# 方式二：ADB 直接写 AppOps（Android 10 由 AppOps 管控，pm grant 无效）
adb shell appops set <你的包名> SYSTEM_ALERT_WINDOW allow
adb shell appops get <你的包名> SYSTEM_ALERT_WINDOW
```

---

## 6. 已知坑与禁止事项

**必须避开：**

1. **不要用 `dumpsys window policy` 的 `mLastSystemUiFlags` 判断沉浸/全屏**。原项目 `core/dock/ImmersiveDetector.kt` 记录了真机故障：当 `policy_control` 写入通配符策略后，该标志变成全局值，导致对所有 App 误判沉浸。改用前台包名白名单。
2. **2038 层级低于系统状态栏/导航栏**。原项目 `core/dock/GlobalDockPolicyGate.kt` 指出原车底部 Dock 会画在 2038 浮窗之上；三框区域必须主动避让顶部状态栏与底部 Dock，不要让不透明底板和原厂 Dock 互相压盖。
3. **普通签名下前台包名判定不可靠**。原项目 `core/HomeForeground.kt` 写明 `REAL_GET_TASKS` 拿不到；不要把它当唯一判据，见 H5/H6。
4. **日志轮转会吃掉开机最早几行**。原项目 `Diagnostics.kt:392-394` 明确提到这点；开机广播日志必须单独落一条高优先级持久化记录（或写独立文件），避免被业务日志冲掉。
5. **不要静态注册 `ACTION_SCREEN_ON` 等隐式广播**——Android 8+ 被限制，且进程未起时动态注册无从谈起。可作为兜底观测的静态广播仅 `BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED` / `USER_INITIALIZE` / `MY_PACKAGE_REPLACED` / `TIME_SET` / `TIMEZONE_CHANGED`。

**明确禁止（超出探针边界）：**

- 不尝试 `ActivityView` / `VirtualDisplay` / `TYPE_NAVIGATION_BAR_PANEL`(2024) 作为主路径；
- 不读写 `/data/data/ecarx.launcher3`、不修改 `launcher.db`、不替换为默认 HOME；
- 不申请 `INTERNAL_SYSTEM_WINDOW` / `INSTALL_PACKAGES` / `WRITE_SECURE_SETTINGS` 等系统签名权限并假设生效；
- 不拦截方控有序广播、不注入系统进程、不修改原厂 APK；
- 不常驻覆盖导航画面（高德/360 前台必须隐藏）。

---

## 7. 实测协议（按顺序执行）

### 步骤 1：安装与基线

```bash
adb install -r e03-overlay-probe-debug.apk
adb shell appops set <包名> SYSTEM_ALERT_WINDOW allow
adb shell wm size && adb shell wm density
adb shell pm list packages | grep -i amap        # 确定高德真实包名
adb shell settings get global boot_count         # 记为 BEFORE_BOOT_COUNT
adb shell uiautomator dump /sdcard/window.xml && adb pull /sdcard/window.xml
```

打开 `ProbeActivity`，点「启动浮窗」确认 H1（2038 能加、不穿透）。

### 步骤 2：三框坐标标定

1. 进入「坐标标定模式」，浮窗显示三色半透明框与坐标角标；
2. 截图，与 `window.xml` 中各 Widget 的 `bounds` 对照；
3. 在参数面板填入三框 `x/y/w/h`（px）、顶部状态栏高度、底部 Dock 高度，保存；
4. 切「不透明底板」再截一张，确认原厂三框被完全遮盖、无缝隙透出。

### 步骤 3：显隐策略验证（H5 / H6）

依次：桌面 → 高德全屏 → 360（如有）→ 音乐全屏 → 回桌面，每步截图并读日志中的 `VISIBILITY` 与 `FOREGROUND_HINT`。记录哪种前台判据在 E03 上准确。

### 步骤 4：整机冷启动验证（H2 / H3 / H4）——最关键

1. 确认 `Settings.canDrawOverlays()` 为 `true`，浮窗开关处于「开」；
2. **整机断电重启**（不是 `am force-stop`、不是杀进程、不是 `adb reboot` 之外的应用重启），确保 `BOOT_COUNT` 递增；
3. 开机后不手动打开探针 App，先截图，再导出日志；
4. 判读：

| 现象 | 结论 |
|---|---|
| 日志有 `BOOT_RECEIVED` + `OVERLAY_ADDED`，截图可见浮窗 | H2/H3/H4 全部成立，后续成品可直接沿用该自启架构 |
| 有 `BOOT_RECEIVED`，无 `OVERLAY_ADDED` | 广播可达，问题在权限或服务，查 `OVERLAY_PERMISSION_MISSING` / `SERVICE_CREATED` / `startForeground` 异常 |
| 无 `BOOT_RECEIVED`，`BOOT_COUNT` 已递增 | 广播未到达或被 OEM 拦截；查 logcat `BroadcastQueue`、`ActivityManager`、`AppPolicyManager` 与 `dumpsys package <包名>` 的 Receiver 状态；再分别重启验证 `USER_INITIALIZE` / `LOCKED_BOOT_COMPLETED` 是否到达 |
| 日志被轮转、缺开机段 | 改进日志持久化后重测，不要据此下结论 |

### 步骤 5：安全与可逆性检查

- 按 Home / 方控音量键 / 语音键，确认未被浮窗吞掉；
- 点「停止浮窗」，确认原厂三框完整恢复；
- `adb uninstall <包名>`，确认车机恢复原状。

---

## 8. 诊断日志字段规范

每条日志至少包含：`ts`、`uptimeMs`、`bootCount`、`event`、`level`。关键事件与附加字段：

| event | 附加字段 | 用途 |
|---|---|---|
| `BOOT_RECEIVED` | `action`, `bootMs`, `overlayPerm` | H2 |
| `BOOT_START_SERVICE_FAILED` | `err` | H3 失败定位 |
| `SERVICE_CREATED` | `overlayPerm`, `pid` | H3 |
| `OVERLAY_ADDED` / `OVERLAY_ADD_FAILED` | `screen` / `err` | H1 |
| `OVERLAY_PERMISSION_MISSING` | — | H4 |
| `VISIBILITY` | `show`, `reason`, `foregroundHint` | H5 |
| `FOREGROUND_HINT` | `usageStatsTop`, `amTop`, `whitelistHit` | H6 |
| `COORDS_APPLIED` | `media`, `nav`, `info`, `topInset`, `bottomInset` | 坐标回读 |
| `PROBE_EXPORT` | `file`, `bytes`, `droppedCount` | 导出完整性 |

导出格式：单个文本包 `summary.txt`（关键结论汇总）+ `logs/`（原始日志），参照原项目 `core/log/Diagnostics.kt` 的 `==== 诊断快照 ====` 结构。

---

## 9. 验收清单

- [ ] 独立包名、普通签名 builds 成功，未引用原项目任何平台签名或私有资源；
- [ ] `PROBE` 界面能读悬浮窗权限、`BOOT_COUNT`、服务状态、浮窗状态；
- [ ] 2038 浮窗可加/可移除，三框区域可完全遮盖、不穿透点击；
- [ ] Home 键与方控键未被吞掉；
- [ ] 三框坐标参数可编辑并持久化，导出截图与坐标表；
- [ ] 高德/360 前台自动隐藏，回桌面恢复；
- [ ] 整机断电重启后，日志能明确判定 H2/H3/H4 成立或给出具体失败原因；
- [ ] 诊断包可一键导出，含 `summary.txt` 与完整结构化日志；
- [ ] 停止与卸载后原厂桌面完全恢复。

---

## 10. 交付物与后续决策

**交付物**：APK、源码工程、`E03-实测记录.md`（含 H1–H6 逐项结论、三框坐标表、开机重启前后日志、关键截图）。

**依据实测结果的决策树**：

- H1–H4 全通过 → 进入正式版开发：复用 `MusicController` + `MediaNotificationListener`（无 `MEDIA_CONTENT_CONTROL` 时走通知监听）、`core/nav/` 高德 TBT 广播解析、`OemCardDesignSystem` 视觉体系，做真实三卡内容；显隐策略采用 H6 验证出的可靠判据。
- H2 不通过（广播确实不可达）→ 排查 OEM 自启白名单与从未启动限制；仍不可行则需接受「开机后手动打开一次」，或重新评估系统级方案。
- H1 不通过（2038 被系统压盖或无法遮盖三框）→ 浮窗路径在 E03 上被证伪，回到原厂布局数据库 / 平台签名融合包方向。

> 合规提示：参考工程为 CC BY-NC-SA 4.0，禁止商业使用。本探针仅用于自有车机的个人技术研究，改动前备份、注意行车安全。
