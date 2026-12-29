# E03 车机第三方 APK 开发指南

> **只读副本**：内容以 `E03-APK-DevKit/docs/E03-APK-开发指南.md` 为准，请勿在本副本上修改。

> 目标读者：后续接手开发的 AI 工具或工程师。  
> 目标：在 **不 root、不修改系统分区、不依赖 platform 签名** 的前提下，从零开发一个普通第三方 APK，实现：
> - 驾驶模式记忆
> - 自动启停不随驾驶模式变化
> - BLE TPMS 胎压读取与传感器匹配
> - 油量/续航读取
> - 桌面小工具只展示胎压和油量
> - APK 主界面负责设置、匹配和状态展示
> - APK 后台服务自启动并保持核心功能运行

---

## 0. 开发资料包位置与目录

资料包根目录：

```text
D:\E03-APK-DevKit
```

目录结构：

```text
D:\E03-APK-DevKit
├─ README.md                          # 快速开始与索引
├─ env.ps1                            # PowerShell 环境变量脚本
├─ env.sh                             # Git Bash / MSYS 环境变量脚本
├─ docs
│  ├─ E03-APK-开发指南.md             # 本文档
│  └─ legacy-E03-浮窗探针APK-开发指导.md  # 历史浮窗探针开发指导（参考）
├─ tools
│  ├─ jdk                             # OpenJDK 24.0.2（javac/java/keytool）
│  └─ android-sdk
│     ├─ build-tools/android-10       # aapt2 / dx.jar / zipalign / apksigner / dexdump 等
│     ├─ platforms/android-10/android.jar
│     └─ platform-tools               # adb.exe
├─ extracted
│  ├─ framework
│  │  ├─ ecarx.adaptapi.jar           # ECARX AdaptAPI（已解出，可直接反编译/编译引用）
│  │  └─ framework-jars.tar           # ecarx.adaptapi.jar + services.jar + framework.jar
│  ├─ launcher
│  │  ├─ XCLauncher3.tar              # HOME APK + oat + lib
│  │  ├─ launcher-data.tar            # ecarx.launcher3 数据（launcher.db/shared_prefs）
│  │  └─ data-ecarx.launcher3.tar     # 同上，来自 next 批次
│  ├─ config
│  │  ├─ app_ecarx_policy.xml         # 自启动/广播/进程清理策略
│  │  ├─ appblocklist.xml
│  │  ├─ ecarx-adaptapi-whitelist.xml
│  │  ├─ framework-sysconfig.xml
│  │  └─ data-com.ecarx.*.tar         # 车机 OEM 应用数据样本
│  ├─ dumps
│  │  ├─ car-service-full.txt         # VHAL 全量属性
│  │  ├─ package-ecarxcar.txt
│  │  ├─ package-dim.txt
│  │  ├─ package-amap.txt
│  │  ├─ activity-services.txt
│  │  ├─ window-dumpsys.txt
│  │  ├─ bluetooth-dumpsys.txt
│  │  ├─ logcat-full.txt              # 开机/OEM 日志样本
│  │  └─ ...
│  └─ reference
│     ├─ XCLauncher3-manifest-tree.txt
│     ├─ XCMyCar-manifest-tree.txt
│     ├─ XCMyCar-widget-info1x1.txt
│     ├─ XCMyCar-widget-info1x2.txt
│     ├─ launcher-db-widgets.txt
│     └─ README.md
└─ reference
   └─ probe-v9                        # 已真机验证的探针 APK v9 源码/脚本/抓包
      ├─ app/src/main/java/com/lynkco/e03probe/*
      ├─ build-lightweight.sh
      ├─ common.sh
      ├─ debug-adb.sh
      ├─ offline-check.sh
      ├─ digest.py
      ├─ e03-probe-v9-debug.apk
      └─ captures/                    # 真机探测证据（digest.md/probe-report/logcat）
```

> 说明：原始抓包目录 `d:\data\test\聊天记录导出\temp_20261229_01\e03-readonly-probe-v2\e03-system-capture\20261229-170931\` 中还有约 1.1GB 的 `apk/selected-system-apks.tar`、217MB 的 `apk/autonavi-amap.tar`、`next/vendor/*` 等大文件，未全部复制进资料包；如确实需要分析 OEM APK 内部实现，可直接回到原始抓包目录取用。

---

## 1. 快速开始

### 1.1 加载环境

PowerShell：

```powershell
. D:\E03-APK-DevKit\env.ps1
```

Git Bash / MSYS：

```bash
source /d/E03-APK-DevKit/env.sh
```

加载后关键变量：

```text
JAVA_HOME       = D:\E03-APK-DevKit\tools\jdk
ANDROID_HOME    = D:\E03-APK-DevKit\tools\android-sdk
E03_ANDROID_JAR = D:\E03-APK-DevKit\tools\android-sdk\platforms\android-10\android.jar
E03_BUILD_TOOLS = D:\E03-APK-DevKit\tools\android-sdk\build-tools\android-10
E03_ADB         = D:\E03-APK-DevKit\tools\android-sdk\platform-tools\adb.exe
E03_PYTHON      = D:\Programs\Python\Python38\python.exe
```

工具版本：

- JDK：OpenJDK 24.0.2（`javac --release 8` 生成 Java 8 字节码）
- aapt2：Android build-tools 29 系列（`Android Asset Packaging Tool (aapt) 2.19-SOONG ...`）
- dx：`tools/android-sdk/build-tools/android-10/lib/dx.jar`
- adb：Android Debug Bridge 1.0.41 / 37.0.3
- Python：`D:\Programs\Python\Python38\python.exe`（未打包，需本机已有；也可换用任意 Python 3）

### 1.2 编译已有参考工程（可选）

参考探针 v9 是已经真机跑通的完整示例，可用来验证工具链：

```bash
source /d/E03-APK-DevKit/env.sh
cd /d/E03-APK-DevKit/reference/probe-v9
bash offline-check.sh check
bash build-lightweight.sh
```

注意：原始 `common.sh` 会优先使用 `E03_*` 环境变量；`env.sh` 已经设置好这些变量，因此无需依赖原机器 `C:\Users\admin\WorkBuddy\...` 缓存。  
如果 `offline-check.sh` 仍提示路径问题，直接看 `common.sh` 顶部的 `E03_CACHE/E03_JAVA_BIN/E03_ANDROID_JAR/E03_BUILD_TOOLS/E03_ADB/E03_PYTHON` 覆盖项。

### 1.3 安装与日志

```powershell
adb devices
adb install -r D:\path\to\app-debug.apk
adb logcat -c
adb logcat -s E03Probe:* E03App:* AndroidRuntime:E
adb shell dumpsys activity services com.lynkco.e03app
adb shell dumpsys appwidget | Select-String "你的包名"
```

> 重要：如果 APK 会把探测/运行日志写入应用私有目录，**先 `adb pull` 采集日志，再执行 `am force-stop` 或卸载**，否则会丢失现场。

---

## 2. E03 平台事实与硬约束

### 2.1 设备信息

从真机采集确认：

- 车型：Lynk & Co E03
- 硬件平台：`telechips` / `tcc805x`
- Android：10（API 29）
- Build：`20.01.01.233740.240512`
- 屏幕：仅一块 1280×720 物理主屏
- `ro.debuggable=1`、`test-keys`、`SELinux=Permissive`
- ADB shell 为 `uid=0(root)`（这是调试权限，**不是普通 APK 的权限**）
- 系统存在 ECARX 车控服务与 `ecarx.adaptapi.jar`
- 内置高德：`com.autonavi.amapauto`，版本 `6.1.7.604191`，系统特权应用

### 2.2 不可违反的约束

1. **不 root、不 remount、不修改 `/system`、`/vendor`、`/product` 分区。**
2. **不要求 platform 签名。** 已验证的驾驶模式/启停读写、BLE 扫描、通知、悬浮窗等能力普通签名即可。
3. **不卸载、不替换、不破坏 OEM 应用**（尤其 Launcher、Settings、高德、车控服务）。
4. **不做行驶中的危险写入测试**（车窗、驾驶模式、启停等），必须在驻车、发动机启动/熄火状态明确、有人看守的情况下做受控验证。
5. **悬浮窗必须安全默认**：默认关闭、不能全屏覆盖、必须能从通知栏/App/ADB 隐藏或卸载；参考 v9 全屏浮窗导致车机无法点击卸载的教训。
6. **不申请网络权限**，除非明确需要；当前功能均可离线完成。

### 2.3 E03 的特殊系统限制

| 限制 | 事实 | 应对 |
|---|---|---|
| 开机广播被拦截 | `BOOT_COMPLETED` / `LOCKED_BOOT_COMPLETED` 对非系统应用被 `AppPolicyManager` 拦截，日志可见 `not allowed delivery ... ACTION_BOOT_COMPLETED in third part app`、`ecarx forbite start` | 不要依赖 `BOOT_COMPLETED`；使用 `NotificationListenerService` / `AccessibilityService` / `JobScheduler` + 前台服务 |
| 无副屏/仪表盘副屏 | 仅 1 块 1280×720 主屏，无 Presentation 副屏；仪表盘只能通过 ECARX DIM 接口接收固定字段 | 不要复用 820A 的“副屏 Presentation + 悬浮窗”方案；DIM 只做可选增强，不做核心依赖 |
| 进程清理 | `/system/etc/app_ecarx_policy.xml` 中 `ecarx.process.clean.on=1`，`ecarx.loop.clean.interval=20000`（20 秒轮询清理），阈值约 250MB/512MB | 正式 APK 使用前台服务 + 常驻通知 + 电池优化白名单；不要假设后台进程永久存活 |
| 第三方开机自启白名单 | `app_ecarx_policy.xml` 的 `autostart`/`bgstart` 名单只列 OEM 包；普通第三方不在其中 | 用系统绑定型服务通道（通知监听/无障碍/JobScheduler） |
| 小工具广播白名单 | `brwhitelist` 包含 `APPWIDGET_UPDATE/ENABLED/CONFIGURE` | 小工具可作为辅助唤醒点，但第三方 Provider 进程能否被拉起仍需真机验证 |
| 语音广播 | `ecarx.intent.action.ECARX_KEY_RVOICEASSIST_EVENT` 可被动监听，但 `keyType=-1 actionType=-1`，不含指令文本；`com.android.systemui.permission.PLUGIN` 未授 | 不依赖语音按键监听/主动唤起助手 |
| 车窗写入 | 原厂语音服务可执行车窗写入；普通 APK 调用 `setCustomizeFunctionValue` 是否被放行未验证，且 AOSP `CONTROL_CAR_WINDOWS` 为 `signature|privileged` | 默认不实现车窗写入；如必须做，需用户明确同意、确认车内无人/无夹伤风险，并先做受控单窗测试 |

---

## 3. 已验证能力矩阵

> 证据来源：`reference/probe-v9/captures/` 下真机抓包，重点看 `20261229-170225-run-all/digest.md`、`20261229-172754-run-iss_guard/digest.md`、`20261229-173738-pre-reboot-v9/digest.md`。

| 能力 | 状态 | 关键结论 |
|---|---|---|
| ECARX AdaptAPI 类可见 | 已验证 PASS | `com.ecarx.xui.adaptapi.car.Car`、`ICarFunction` 普通 APK 可见 |
| `ICarFunction` 句柄 | 已验证 PASS | `Car.create(ctx)` → `registerConnectWatcher` → `connect()` → `getICarFunction()`，返回 `com.ecarx.xui.adaptapi.Car.CarFunctionImpl` |
| 驾驶模式读取 | 已验证 PASS | `func=570491136`，`getFunctionValue(func)` 可读到模式 ID：经济 `570491137`、舒适 `570491138`、运动 `570491139` |
| 驾驶模式写入 | 已验证 PASS | 普通第三方 APK 调用 `setFunctionValue(func, value)` 两参放行；三参 `zone=2` / `zone=1` 可作降级 |
| 驾驶模式值变化回调 | 已验证 PASS | `registerFunctionValueWatcher` 返回 true；`onFunctionValueChanged(func=570491136, zone=1, value=570491137)` 可收到；回调比 500ms 轮询早约 0.2s |
| 驾驶模式回调值语义 | 已验证有坑 | `func=570491136` 回调 value **混合 0/1 状态与模式 ID**，不能直接把回调 value 当模式 ID；必须“回调触发 + `getFunctionValue` 复核” |
| 自动启停读取 | 已验证 PASS | `func=537002240`，值 0/1；`getFunctionValue(func)` 可读 |
| 自动启停写入 | 已验证 PASS | `setFunctionValue(537002240, 0/1)` 两参写入被服务端接受 |
| 自动启停不随驾驶模式变化 | 已验证闭环 | 60 秒守护测试：3 次驾驶模式切换触发的启停联动全部被拦截并写回 0；写入次数上限/冷却需正式实现保留 |
| 车速/总里程/续航/保养里程 | 已验证可读 | ECARX ISensor 返回可用 |
| 剩余油量 | 已验证可读 | 返回 mL；实测换算 22.0L，油箱 55.0L，占比 40.0% |
| 发动机转速/冷却液温度/瞬时油耗/平均油耗/挡位/油门深度 | 不可用 | ECARX ISensor 标记 `notavailable`；VHAL `car_service` 交叉验证同样未填充/不存在，普通 APK 无法读取，不要在这些信号上浪费开发时间 |
| BLE 广播扫描 | 已验证 PASS | 10 秒扫描到 38~39 个设备；BLE 扫描前置条件满足；蓝牙栈已配对 3 台，A2DP/HFP/HID 未连接 |
| BLE GATT 4 路常连/重连 | 未闭环 UNKNOWN | 对普通 BLE 设备 0/4 建连、全部 8s 超时 `status=133`；这些设备多为不提供 GATT Server 的信标/车钥匙/手机，**不能据此判定车机 GATT 栈容量**；需真实 TPMS 传感器 MAC + Service/Characteristic UUID 复测 |
| TPMS 传感器匹配/解析 | 未闭环 | 需要实际传感器协议；当前仅有扫描能力，不能声称已支持具体 TPMS |
| 通知通道 | 已验证 PASS | 通知可发起；前台服务权限可用；通知监听自启可用 |
| 悬浮窗 `SYSTEM_ALERT_WINDOW` | 已验证可用 | 需用户手动授予；v9 三框浮窗重启后可出现，但全屏覆盖导致无法操作/卸载，必须安全默认 |
| 无障碍服务自启 | 已验证可用 | v9 重启验证成功（浮窗出现）；需用户在设置中开启 |
| 通知监听自启 | 已验证可用 | v9 重启验证成功；需用户授予通知使用权 |
| JobScheduler 自启 | 已验证可用 | v9 中作为备用通道 |
| 开机广播自启 | 不可行 | `BOOT_COMPLETED` 被策略拦截，不要使用 |
| 小工具挂 HOME | 静态分析可行，运行时待验证 | XCLauncher3 标准 AppWidgetHost；`EcarxAppFilter` 黑名单不含普通第三方；第三方用标准 `widgetCategory="home_screen"`；手动添加后绑定关系持久化；能否成为默认预置布局不行 |
| DIM 仪表通道 | 只验证到接口/绑定面 | `com.ecarx.xui.adaptapi.diminteraction` 在 `ecarx.adaptapi.jar` 中，6 个通道可绑定；第三方实际推送/写入、方向盘切换回调未闭环；无副屏；仅固定槽位 |
| 车窗只读 | 不可靠 | `func=553845504` 四窗 zone 16/32/256/512；读失败返回 `0.0f` 会伪装成“关窗”，`raw supported=false` 必须按“读不到”处理 |
| 车窗写入 | 未验证普通 APK | 原厂语音服务写入成功；普通 APK `setCustomizeFunctionValue` 未做受控实测；有夹伤风险，默认禁止 |
| 电池优化白名单 | 未加入 | 探针未加入白名单；正式 APK 需请求 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 并由用户确认 |
| 前台服务 5 分钟心跳 | 未完整验证 | 需正式 APK 在后台/熄屏下实测 |

---

## 4. ECARX AdaptAPI 接入规范

### 4.1 连接流程

参考实现：`reference/probe-v9/app/src/main/java/com/lynkco/e03probe/AdaptApiProbe.java`、`WriteProbe.java`。

```java
// 伪代码，实际使用反射或直接编译引用 ecarx.adaptapi.jar
Object car = Class.forName("com.ecarx.xui.adaptapi.car.Car")
        .getMethod("create", Context.class)
        .invoke(null, context);

Class<?> watcherCls = Class.forName(
        "com.ecarx.xui.adaptapi.binder.IConnectable$IConnectWatcher");
Object watcher = Proxy.newProxyInstance(...);
car.getClass().getMethod("registerConnectWatcher", watcherCls).invoke(car, watcher);
car.getClass().getMethod("connect").invoke(car);

// 轮询等待 100~500ms，直到拿到 ICarFunction
Object fn = car.getClass().getMethod("getICarFunction").invoke(car);
```

关键类名：

```text
com.ecarx.xui.adaptapi.car.Car
com.ecarx.xui.adaptapi.car.base.ICarFunction
com.ecarx.xui.adaptapi.binder.IConnectable$IConnectWatcher
com.ecarx.xui.adaptapi.car.base.ICarFunction$IFunctionValueWatcher
```

建议：正式 APK 可直接把 `extracted/framework/ecarx.adaptapi.jar` 作为 `compileOnly` 依赖；但考虑到车机版本差异和隐藏 API，关键调用仍建议保留反射 + 异常兜底。

### 4.2 功能号与常量

```java
static final int FUNC_DRIVE_MODE = 570491136;
static final int FUNC_ENGINE_STOP_START = 537002240;
static final int FUNC_WINDOW_POS = 553845504;

static final int MODE_ECO = 570491137;
static final int MODE_COMFORT = 570491138;
static final int MODE_SPORT = 570491139;

static final int ZONE_ALL_WINDOWS = 816;
static final int[] WINDOW_ZONES = new int[]{16, 32, 256, 512};
static final String[] WINDOW_NAMES = new String[]{"左前", "右前", "左后", "右后"};
```

### 4.3 读取

- 优先 `getFunctionValue(func)` 一参；部分实现需要 `getFunctionValue(func, zone)`。
- `isFunctionSupported` 可能返回 `null`（未知），不要因为 `null` 就判定不可用；以 `getFunctionValue` 实际结果为准。
- 驾驶模式读取后校验值必须在 `{570491137, 570491138, 570491139}` 中；非法值不要写入。
- 启停值只认 `0/1`。

### 4.4 写入（只允许受控写入）

驾驶模式：

```java
// 1) 优先两参
fn.setFunctionValue(FUNC_DRIVE_MODE, targetModeId);
// 2) 失败再降级三参：zone=2 -> zone=1
fn.setFunctionValue(FUNC_DRIVE_MODE, targetModeId, 2);
fn.setFunctionValue(FUNC_DRIVE_MODE, targetModeId, 1);
```

自动启停：

```java
fn.setFunctionValue(FUNC_ENGINE_STOP_START, 0); // 关闭
fn.setFunctionValue(FUNC_ENGINE_STOP_START, 1); // 开启
```

安全规则（从 `WriteProbe.java` 继承）：

1. 只允许写入合法模式 ID；拒绝 ADB/UI 传入的任意整数。
2. 写入前读取原模式；原模式读不到或非法时拒绝写入，保证可恢复。
3. 目标值与原值相同则跳过。
4. 写入后回读确认；失败记录日志，不要无限重试。
5. 守护写入设置上限/冷却，避免与 OEM 状态机死循环竞争。
6. 所有写入操作必须由用户显式开启功能或确认，不要静默执行危险写入。

### 4.5 事件监听

```java
Object valueWatcher = Proxy.newProxyInstance(
        watcherCls.getClassLoader(),
        new Class<?>[]{Class.forName(
                "com.ecarx.xui.adaptapi.car.base.ICarFunction$IFunctionValueWatcher")},
        handler);

// 注册
fn.getClass()
  .getMethod("registerFunctionValueWatcher", watcherCls)
  .invoke(fn, valueWatcher);
```

回调方法：

- `onFunctionValueChanged(int func, int zone, int value)`
- `onCustomizeFunctionValueChanged(int func, int zone, float value)`（车窗浮点通道）

驾驶模式监听要点：

- 回调 `value` 混合 `0/1` 状态和模式 ID，**不能直接使用**；
- 收到回调后延迟 50~150ms 调用 `getFunctionValue(FUNC_DRIVE_MODE)` 复核，再更新内部状态；
- 保留 500ms~1s 轮询作为兜底（回调偶发丢失或服务未连接时）；
- 监听注册成功不代表永久有效，服务重连后需要重新注册。

---

## 5. 推荐 APK 架构

### 5.1 模块划分

```text
com.lynkco.e03app
├─ MainActivity                 # 设置/状态/匹配/权限引导
├─ CoreService                  # 前台服务：自启动、车控守护、TPMS、油量、缓存、推送小工具
├─ AdaptApiClient               # ECARX 连接、读取、监听、写入封装
├─ DriveModeGuard               # 驾驶模式记忆 + 自动启停守护状态机
├─ TpmsManager                  # BLE 扫描、匹配、GATT 连接、通知解析、重连
├─ FuelReader                   # 油量/续航/里程读取与缓存
├─ WidgetStateStore             # 小工具数据缓存 + 时间戳 + SharedPreferences
├─ TpmsWidgetProvider           # 桌面小工具，只负责渲染
├─ BootEntryService             # NotificationListenerService 自启动入口
├─ BootAccessibilityService     # AccessibilityService 备用自启动入口
├─ BootJobService               # JobScheduler 备用入口
└─ NotificationHelper           # 常驻通知/异常通知
```

### 5.2 数据流

```text
ECARX AdaptAPI ──> AdaptApiClient ──> DriveModeGuard ──> 写回驾驶模式/启停
       │
       └──────────> FuelReader ──┐
                                 ├──> WidgetStateStore ──> TpmsWidgetProvider(RemoteViews)
BLE TPMS ──> TpmsManager ────────┘
                                 └──> MainActivity 实时展示
```

**原则：小工具只读缓存，不直接访问 ECARX、不做 BLE 连接、不做传感器匹配。**

### 5.3 自启动链路

优先级建议：

1. **NotificationListenerService**（已实测可用）
   - Manifest 声明 `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE`
   - 用户需在“设置 → 通知使用权”中授权
   - `onListenerConnected()` 中启动/确认 `CoreService`
2. **AccessibilityService**（已实测可用）
   - Manifest 声明 `BIND_ACCESSIBILITY_SERVICE` + `res/xml/accessibility_config.xml`
   - 用户需在“设置 → 无障碍”中开启
   - `onServiceConnected()` 中启动/确认 `CoreService`
3. **JobScheduler**（已实测可用）
   - `JobService` 声明 `BIND_JOB_SERVICE`
   - 周期任务或 `JobInfo` 触发时检查服务
4. **桌面小工具 `APPWIDGET_*`（辅助）**
   - `app_ecarx_policy.xml` 的 `brwhitelist` 包含 `APPWIDGET_UPDATE/ENABLED/CONFIGURE`
   - Provider 的 `onEnabled/onUpdate` 可尝试 `startForegroundService(CoreService)` 或发本地广播请求刷新
   - **只能作为辅助，不可替代前三条**；第三方 Provider 进程能否被 `APPWIDGET_*` 拉起需真机验证
5. **`BOOT_COMPLETED`：不要使用**
   - 已实测被 `AppPolicyManager` 拦截

> Android 10 后台启动限制：从 BroadcastReceiver 调 `startForegroundService()` 后，Service 必须在 5 秒内调用 `startForeground()` 并创建通知，否则 ANR/崩溃。OEM 可能还有额外拦截，需实测。

### 5.4 前台服务与保活

- `CoreService` 使用 `startForeground()` + 常驻通知（通知渠道 importance 低）。
- 请求 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`，引导用户加入电池优化白名单；可用：
  ```powershell
  adb shell dumpsys deviceidle whitelist +com.lynkco.e03app
  ```
- 监听 `onTaskRemoved()` / `onDestroy()` 尝试重启（注意不要形成死循环）。
- 定期写入心跳日志/时间戳，便于验证存活。
- E03 存在 20 秒轮询清理（`ecarx.process.clean.on=1`），前台服务/通知是必需的，但**仍需真机 5 分钟/熄屏实测**。

---

## 6. 功能实现细节

### 6.1 驾驶模式记忆

建议行为：

1. 用户在主界面选择“驾驶模式记忆”开关，并选择期望模式（经济/舒适/运动），保存到 `SharedPreferences`。
2. 监听 `FUNC_DRIVE_MODE` 回调 + 500ms~1s 轮询兜底。
3. 当检测到实际模式与期望模式不同：
   - 先判断是否为用户主动切换：用户通过车机物理按键/屏幕切换时，应该更新期望值，而不是强行拉回；
   - 若为开机初始化、系统复位、模式丢失等情况，写回期望模式。
4. 写入后回读确认；失败重试上限 1~2 次，记录日志。
5. 避免在 `onFunctionValueChanged` 回调线程直接执行耗时写入，使用单线程 Handler/Executor 串行化。

注意：

- 不要每次回调都写；必须“回调触发 + 读值复核 + 防抖”。
- 模式值只允许三个合法 ID。
- 测试时记录：写前模式、目标模式、写入返回值、写后回读值。

### 6.2 自动启停不随驾驶模式变化

已验证现象：切换驾驶模式时，OEM 状态机会把启停联动设置为 1（开启）。

推荐状态机：

1. 用户设置“保持启停关闭”开关（默认关闭功能，用户显式开启）。
2. 监听 `FUNC_ENGINE_STOP_START` 和 `FUNC_DRIVE_MODE` 变化。
3. 若功能开启且检测到 `ISS == 1`：
   - 记录触发来源（驾驶模式变化/手动开启）；
   - 若为驾驶模式联动触发，写入 `0`；
   - 写入后回读；60 秒测试中最多 3 次写回，正式版加冷却时间（例如 1~2 秒）和最大连续写入次数，防止死循环。
4. 用户手动在车机上开启启停时，是否要强制关闭需由用户设置决定；默认策略应尊重用户手动操作，只拦截“驾驶模式切换导致的联动”。

测试用例（参考探针 60 秒守护）：

- 开启守护 → 依次切换 3 次驾驶模式 → 每次切换后读 ISS，确认被写回 0；
- 记录每次写入耗时、返回值、回读值；
- 观察是否出现连续写入/抖动。

### 6.3 油量与续航

已验证数据：

- 剩余油量：ECARX 信号返回 mL；实测 22.0L，油箱 55.0L，占比 40.0%。
- 总里程：25976.0km（实测样本）
- 续航：可用
- 车速：可用
- 保养里程：可用

实现建议：

- `CoreService` 每 30~60 秒读取一次油量/续航/总里程；
- 油量变化超过阈值（如 0.5L）或用户打开 App 时立即刷新；
- 小工具显示 `L`、百分比、续航、最后更新时间；
- 油箱容量默认 55L（来自实测样本），最好做成可配置项；
- 发动机熄火时油量是否可读需实测确认；若不可读，保留上次值并标记时间。

### 6.4 TPMS 胎压

当前状态：**BLE 扫描已验证，但具体 TPMS 的 GATT 连接/4 路常连/解析未验证。** 这是正式开发前必须闭环的项。

实现建议：

1. **权限（API 29 口径）**：
   ```xml
   <uses-permission android:name="android.permission.BLUETOOTH" />
   <uses-permission android:name="android.permission.BLUETOOTH_ADMIN" />
   <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
   <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
   ```
   后台扫描在 Android 10 上还可能涉及后台位置权限/厂商限制，需实测。
2. **传感器匹配界面**：
   - `MainActivity` 提供“扫描传感器”按钮；
   - 列出 BLE 设备名称/MAC/RSSI；
   - 用户为左前/右前/左后/右后分别绑定 MAC；
   - 保存到 `SharedPreferences`（或 Room，但轻量方案 SharedPreferences 足够）。
3. **GATT 连接**：
   - 已知 MAC 后使用 `BluetoothDevice.connectGatt(context, false, callback, TRANSPORT_LE)`；
   - 若 `autoConnect=false` 失败，可对照 `autoConnect=true`；
   - 每个轮位独立状态机：`IDLE → CONNECTING → DISCOVERING → SUBSCRIBING → CONNECTED → RECONNECTING`；
   - 4 路同时连接容量未验证，若失败可尝试串行建连/错峰；
   - 断线指数退避重连（如 1s/2s/5s/10s，上限 30s），避免高频重连拖垮蓝牙栈；
   - 使用 `writeDescriptor(CCCD, ENABLE_NOTIFICATION_VALUE)` 开启通知（注意：仅 TPMS 协议确认后执行）。
4. **数据解析**：
   - 需要传感器厂商的 Service UUID / Characteristic UUID / 广播格式；
   - 解析压力（kPa/bar）、温度（℃）、电量、报警状态；
   - 写入缓存并节流刷新小工具（1~5 秒）。
5. **Widget 展示**：
   - 只展示 `TpmsManager` 缓存；
   - 数据过期（例如 > 60 秒未更新）显示灰色/“--”/时间戳；
   - 不把 BLE 操作放进 `AppWidgetProvider.onUpdate()`。

### 6.5 桌面小工具设计

E03 HOME 静态分析结论（见 `extracted/launcher/`、`extracted/reference/`）：

- HOME 包：`ecarx.launcher3`，`/system/priv-app/XCLauncher3/XCLauncher3.apk`
- 标准 Launcher3 + AppWidgetHost 架构，声明 `BIND_APPWIDGET`
- `WidgetsModel.setWidgetsAndShortcuts` 通过 `AppWidgetManager.getInstalledProviders()` 枚举 Provider，只过滤：
  1. 尺寸放不下（`can't fit on this device`）
  2. `EcarxAppFilter.shouldShowApp()` 黑名单包
- `mSkipApps` 黑名单：`ecarx.launcher3`、`com.ximalaya.ting.android.car`、`com.baidu.car.input`、`com.iflytek.cutefly.speechclient`、`com.huawei.hicar.demoapp`、条件性 `ecarx.xcgoncall`。普通第三方包不在其中。
- `mSkipWidgets` 仅高德 AutoWidget / 图库 PhotoAppWidget；`mProtectWidgets` 仅 OEM 导航/日历/会员中心，用于 OEM 缩放映射，不是第三方白名单门槛。
- 默认布局 `res/xml/nl3b_widgetpage_default.xml`、`res/xml/dcy11_widgetpage_default.xml` 是预置到桌面的静态布局，普通 APK 无法修改；第三方只能安装后由用户手动从小工具列表添加。
- 当前桌面数据库 `launcher.db` 的 `favorites` 表：`container=-100`、`itemType=4`、`appWidgetProvider` 记录绑定；screen 0 有 3 个 1×2 小工具（x=0/1/2），x=3 列空闲，另有 screen 1~3 页面。
- 网格：4 列 × 2 行；单元格约 `120dp × 80dp`；OEM `XCMyCar` 1×2 小工具声明 `minWidth=120dp`、`minHeight=160dp`。
- OEM `XCMyCar` 小工具使用 `widgetCategory=97`（OEM 自定义 View 路径，由 Launcher 进程直接 inflate `initialLayout`）；**第三方应使用标准 `widgetCategory="home_screen"`（1）**，走标准 `AppWidgetHostView` + `RemoteViews`。
- `app_ecarx_policy.xml` 的 `brwhitelist` 包含 `APPWIDGET_UPDATE/ENABLED/CONFIGURE`。

第三方小工具 Manifest 示例：

```xml
<receiver
    android:name=".TpmsWidgetProvider"
    android:exported="true">
    <intent-filter>
        <action android:name="android.appwidget.action.APPWIDGET_UPDATE" />
    </intent-filter>
    <meta-data
        android:name="android.appwidget.provider"
        android:resource="@xml/tpms_widget_info" />
</receiver>
```

`res/xml/tpms_widget_info.xml`：

```xml
<appwidget-provider
    xmlns:android="http://schemas.android.com/apk/res/android"
    android:minWidth="120dp"
    android:minHeight="160dp"
    android:initialLayout="@layout/widget_tpms_fuel"
    android:previewImage="@drawable/widget_preview"
    android:resizeMode="horizontal|vertical"
    android:widgetCategory="home_screen"
    android:updatePeriodMillis="0" />
```

布局建议（1×2 竖排）：

```text
┌─────────────────────┐
│ 左前 2.4  右前 2.4  │
│ 左后 2.3  右后 2.4  │
│ 油量 22.0L / 40%    │
│ 续航 320km  10:32   │
│ 状态: 已更新/过期   │
└─────────────────────┘
```

更新机制：

- `updatePeriodMillis="0"`，由 `CoreService` 主动调用：
  ```java
  AppWidgetManager mgr = AppWidgetManager.getInstance(context);
  int[] ids = mgr.getAppWidgetIds(new ComponentName(context, TpmsWidgetProvider.class));
  for (int id : ids) {
      mgr.updateAppWidget(id, buildRemoteViews(context));
  }
  ```
- `onEnabled/onUpdate` 只做：读取 `WidgetStateStore` 缓存渲染 + 请求 `CoreService` 刷新；不要在 Provider 里连接 BLE/长时间轮询。
- 数据过期显示时间戳/“请打开 App”；点击小工具用 `PendingIntent` 打开 `MainActivity`。
- 小工具绑定关系重启后一般保留；但以下情况会失效：卸载/重装、清除 Launcher 数据、强行停止 App、禁用 App、Provider 类名变化。
- 小工具不是持续运行组件；不要依赖它保活。

### 6.6 主界面（MainActivity）

建议包含：

- 权限状态卡片：通知使用权、无障碍、悬浮窗（可选）、电池优化白名单、BLE/定位权限
- 驾驶模式记忆开关 + 当前模式/目标模式
- 自动启停守护开关 + 当前 ISS 状态
- TPMS 四轮状态 + 传感器匹配入口 + 上次更新时间
- 油量/续航/里程
- 后台服务状态（运行中/已停止/PID/最后心跳）
- 一键启动/停止 `CoreService`
- 日志导出/清空（便于 ADB 拉取）

UI 必须支持横屏（E03 主屏 1280×720 横屏），建议固定 `screenOrientation="landscape"`，适配大字体/点击区域，避免悬浮窗遮挡。

### 6.7 悬浮窗（可选，默认关闭）

如果确实需要悬浮窗：

- 默认关闭，由用户在设置中手动开启；
- 仅显示小尺寸区域，不做全屏/大面积覆盖；
- 必须提供“隐藏悬浮窗”的明显入口，且通知栏/App/ADB 均可停止；
- 不要在 `BOOT_COMPLETED` 中自动弹出；
- 参考 `docs/legacy-E03-浮窗探针APK-开发指导.md` 的 v6/v9 教训。

---

## 7. 从零构建 APK（无 Gradle 轻量流程）

参考脚本：`reference/probe-v9/build-lightweight.sh`。核心流程：

### 7.1 准备目录

```powershell
. D:\E03-APK-DevKit\env.ps1
cd D:\E03-APK-DevKit\work\myapp   # 必须是纯 ASCII 路径，避免 aapt2 处理中文路径失败
```

### 7.2 aapt2 编译资源

```powershell
& "$env:E03_BUILD_TOOLS\aapt2.exe" compile --dir app\src\main\res -o build\res.zip
```

### 7.3 aapt2 link

```powershell
& "$env:E03_BUILD_TOOLS\aapt2.exe" link `
  -o build\base.apk `
  -I "$env:E03_ANDROID_JAR" `
  --manifest app\src\main\AndroidManifest.xml `
  --java build\gen `
  --min-sdk-version 26 `
  --target-sdk-version 29 `
  --auto-add-overlay `
  build\res.zip
```

如果引用 `ecarx.adaptapi.jar` 编译（非反射）：

```powershell
# 作为额外 compileOnly 依赖加入 javac -cp，不要打进 APK
```

### 7.4 javac 编译 Java 8

```powershell
$sources = @(
  (Get-ChildItem -Recurse app\src\main\java\*.java | ForEach-Object FullName)
  (Get-ChildItem -Recurse build\gen\*.java | ForEach-Object FullName)
)
& "$env:E03_JAVA_BIN\javac.exe" --release 8 -encoding UTF-8 `
  -cp "$env:E03_ANDROID_JAR" `
  -d build\classes $sources
```

注意：

- 使用 `--release 8`，不要用 Java 9+ API；
- **禁止使用 Java 8 lambda / 方法引用**：当前工具链用 `dx.jar`，不保证 desugar `invokedynamic`，Android 10 运行时会崩；
- 内部类/匿名类写法最稳。

### 7.5 dx 生成 classes.dex

```powershell
& "$env:E03_JAVA_BIN\java.exe" -cp "$env:E03_BUILD_TOOLS\lib\dx.jar" `
  com.android.dx.command.Main `
  --dex --min-sdk-version=26 `
  --output build\dex `
  build\classes
```

为什么用 `dx.jar` 而不是 `d8`：本机 JDK 为 24，旧版 build-tools 自带 d8 与 JDK 24 存在兼容问题；`dx.jar` 已验证可稳定产出 dex。若未来换用兼容 JDK，可再评估 d8。

### 7.6 把 classes.dex 打进 APK

可用 Python（跨平台稳定）：

```powershell
& "$env:E03_PYTHON" -c "import zipfile; z=zipfile.ZipFile(r'build\base.apk','a',zipfile.ZIP_DEFLATED); z.write(r'build\dex\classes.dex','classes.dex'); z.close()"
```

### 7.7 zipalign 与签名

```powershell
& "$env:E03_BUILD_TOOLS\zipalign.exe" -f -p 4 build\base.apk build\aligned.apk
& "$env:E03_JAVA_BIN\java.exe" -jar "$env:E03_BUILD_TOOLS\lib\apksigner.jar" sign `
  --ks build\debug.keystore --ks-pass pass:android --key-pass pass:android `
  --out build\app-debug.apk build\aligned.apk
& "$env:E03_JAVA_BIN\java.exe" -jar "$env:E03_BUILD_TOOLS\lib\apksigner.jar" verify --verbose build\app-debug.apk
```

如无 keystore：

```powershell
& "$env:E03_JAVA_BIN\keytool.exe" -genkeypair -keystore build\debug.keystore `
  -storepass android -keypass android -alias androiddebugkey `
  -dname "CN=Android Debug,O=Android,C=US" -keyalg RSA -keysize 2048 -validity 10000
```

### 7.8 校验

```powershell
& "$env:E03_BUILD_TOOLS\aapt2.exe" dump badging build\app-debug.apk
```

确认 `package:`、`sdkVersion`、`targetSdkVersion` 正常。

---

## 8. 真机调试与采集

### 8.1 常用命令

```powershell
adb devices
adb install -r build\app-debug.apk
adb shell pm list packages | Select-String "你的包名"
adb shell dumpsys package com.lynkco.e03app
adb shell dumpsys activity services com.lynkco.e03app
adb shell dumpsys appwidget | Select-String "你的包名"
adb shell dumpsys notification --noredact | Select-String "你的包名"
adb shell dumpsys deviceidle whitelist | Select-String "你的包名"
adb shell settings get secure enabled_notification_listeners
adb shell settings get secure enabled_accessibility_services
adb shell appops get com.lynkco.e03app SYSTEM_ALERT_WINDOW
adb logcat -c
adb logcat -v time | Select-String "你的包名|E03"
adb shell am force-stop com.lynkco.e03app
adb uninstall com.lynkco.e03app
```

### 8.2 授予权限（调试辅助，正式版仍应引导用户在 UI 中授权）

```powershell
# 通知使用权（不同 Android 版本命令可能不同，失败则手动在设置中开启）
adb shell cmd notification allow_listener com.lynkco.e03app/.BootEntryService

# 无障碍
adb shell settings put secure enabled_accessibility_services com.lynkco.e03app/.BootAccessibilityService
adb shell settings put secure accessibility_enabled 1

# 悬浮窗（可选）
adb shell appops set com.lynkco.e03app SYSTEM_ALERT_WINDOW allow

# 使用情况访问（如需要）
adb shell appops set com.lynkco.e03app GET_USAGE_STATS allow

# 电池优化白名单
adb shell dumpsys deviceidle whitelist +com.lynkco.e03app
```

### 8.3 抓取重启证据

1. 安装并配置好 APK；
2. 重启车机；
3. 等待 30~60 秒；
4. 采集：
   ```powershell
   adb logcat -d -v time > logcat-boot.txt
   adb shell dumpsys activity services com.lynkco.e03app > services.txt
   adb shell dumpsys appwidget > appwidget.txt
   adb pull /sdcard/Android/data/com.lynkco.e03app/files ./app-files
   ```
5. 重点检查：
   - 是否出现 `CoreService` 启动日志
   - 是否有 `ecarx forbite start com.lynkco.e03app`
   - 小工具 Provider 是否收到 `APPWIDGET_ENABLED/UPDATE`
   - 桌面小工具是否还在、是否显示最新值

---

## 9. 真机验收清单

### 9.1 基础功能

- [ ] 普通签名 APK 可安装、可启动、可卸载
- [ ] 主界面横屏布局正常，1280×720 无遮挡
- [ ] `Car.create()` / `ICarFunction` 句柄就绪
- [ ] 驾驶模式读取正确（经济/舒适/运动）
- [ ] 驾驶模式写入后回读一致
- [ ] 自动启停读取正确
- [ ] 启停写回 0 成功
- [ ] 油量 L/%/续航读取正确
- [ ] 不申请网络权限

### 9.2 驾驶模式/启停闭环

- [ ] 开启驾驶模式记忆，切换模式后能恢复目标模式
- [ ] 开启启停守护，连续切换 3 次驾驶模式，ISS 始终被写回 0
- [ ] 记录写入次数、回读值、耗时，无死循环
- [ ] 用户手动关闭守护后不再干预

### 9.3 自启动

- [ ] 授予通知使用权后重启车机，`CoreService` 自动启动
- [ ] 授予无障碍后重启车机，`CoreService` 自动启动
- [ ] JobScheduler 备用触发有效
- [ ] 不依赖 `BOOT_COMPLETED`
- [ ] 后台/熄屏 5 分钟服务仍在运行（需实测）
- [ ] 电池优化白名单请求流程正常

### 9.4 小工具

- [ ] 安装后小工具出现在 HOME“小工具”列表
- [ ] 可手动拖到桌面空位并绑定
- [ ] 小工具显示 4 轮胎压、油量、续航、更新时间
- [ ] 后台服务更新数据后小工具刷新（1~5 秒级胎压，30~60 秒级油量）
- [ ] 重启车机后小工具仍在桌面
- [ ] 服务未运行时显示“数据过期/请打开 App”，点击可打开主界面
- [ ] 卸载/强制停止后的异常行为符合预期

### 9.5 TPMS

- [ ] 能扫描到目标 TPMS 传感器
- [ ] 能绑定 4 个轮位 MAC
- [ ] 4 路 GATT 建连成功（或确定可行的连接策略）
- [ ] 能解析压力/温度/电量/报警
- [ ] 断线后自动重连
- [ ] 小工具/主界面数据刷新及时
- [ ] 熄火/重启车机后自动恢复连接

---

## 10. 常见坑与避坑清单

1. **不要用 `BOOT_COMPLETED` 做自启动**：E03 第三方包被策略拦截；用通知监听/无障碍/JobScheduler + 前台服务。
2. **不要直接使用驾驶模式回调 value**：`func=570491136` 回调值混合 0/1 和模式 ID；必须 `getFunctionValue` 复核。
3. **不要只信 `isFunctionSupported`**：可能返回 `null`；以实际读值为准。
4. **写入前校验目标值和原值**：只允许三个模式 ID；原值非法拒绝写入；写后回读。
5. **启停守护要防抖/限次**：不要无限写 0；保留冷却和最大写入次数。
6. **TPMS 0/4 GATT 失败不是车机结论**：被测设备可能不支持 GATT；必须用真实 TPMS 传感器复测。
7. **小工具不执行业务**：Provider 是短生命周期广播接收器；BLE/轮询/车控守护放 `CoreService`。
8. **小工具 `updatePeriodMillis` 最小约 30 分钟**：实时刷新必须由服务 `updateAppWidget()` 推送；设为 0。
9. **第三方小工具用 `widgetCategory="home_screen"`**：不要用 OEM 的 97 自定义 View 类别。
10. **不能修改默认预置小工具 XML**：普通 APK 只能让用户手动添加，不能进入系统默认布局。
11. **悬浮窗不能全屏覆盖**：否则车机无法点击、无法卸载；默认关闭、小区域、可隐藏。
12. **aapt2 不要放在中文路径构建**：用 `D:\E03-APK-DevKit\work\...` 纯 ASCII 路径；中文路径会导致资源编译/反编译失败。
13. **JDK 24 不要用旧版 d8**：用 `dx.jar` + `javac --release 8`；不要使用 lambda/方法引用。
14. **不要默认实现车窗写入**：有夹伤风险，普通 APK 权限未验证；如必须做，需用户明确同意并先做受控单窗测试。
15. **采集日志要赶在 force-stop/卸载之前**：`am force-stop` 后进程和部分日志会丢失。
16. **不要依赖仪表副屏**：E03 只有一块物理主屏；DIM 是固定槽位数据通道，不是自定义界面投屏。
17. **不要把 `adb root` 当作 APK 权限**：APK 仍是普通 uid；普通签名已验证可用的能力见第 3 节。
18. **进程会被清理**：E03 有 20 秒轮询清理策略；前台服务 + 通知 + 电池优化白名单是正式版必备，且仍需实测 5 分钟存活。
19. **小工具广播拉起第三方进程未最终验证**：`APPWIDGET_*` 在 `brwhitelist` 中是有利证据，但必须真机验证 `onEnabled/onUpdate` 是否送达、是否被 `ecarx forbite start` 拦截。
20. **不要申请网络权限**：当前需求不需要；也避免破坏“离线/隐私”约束。

---

## 11. 关键证据文件索引

| 文件 | 用途 |
|---|---|
| `extracted/config/app_ecarx_policy.xml` | 自启动白名单、`brwhitelist`、进程清理参数 |
| `extracted/config/appblocklist.xml` | 应用黑名单/限制 |
| `extracted/config/ecarx-adaptapi-whitelist.xml` | AdaptAPI hidden API 白名单说明 |
| `extracted/framework/ecarx.adaptapi.jar` | ECARX AdaptAPI 类与 DIM 接口 |
| `extracted/framework/framework-jars.tar` | 完整 framework/services/adaptapi jar |
| `extracted/dumps/car-service-full.txt` | VHAL 属性全量，证明转速/水温/油耗/挡位等未开放 |
| `extracted/dumps/package-ecarxcar.txt` | ECarXCarService 包信息 |
| `extracted/dumps/package-dim.txt` | DIM 相关包信息 |
| `extracted/dumps/logcat-full.txt` | 开机策略/OEM 小工具启动日志样本 |
| `extracted/launcher/XCLauncher3.tar` | HOME APK，可重新反编译分析 `EcarxAppFilter`/`WidgetsModel` |
| `extracted/launcher/launcher-data.tar` | `launcher.db`/shared_prefs 样本 |
| `extracted/reference/launcher-db-widgets.txt` | 当前桌面小工具绑定记录 |
| `extracted/reference/XCMyCar-widget-info1x2.txt` | OEM 1×2 小工具尺寸/类别声明样本 |
| `reference/probe-v9/app/src/main/java/com/lynkco/e03probe/*` | 已真机验证的读取/监听/写入/自启动实现 |
| `reference/probe-v9/captures/*/digest.md` | 真机探测结论与证据链 |

---

## 12. 建议的开发顺序

1. 用 `reference/probe-v9` 跑通工具链（编译、安装、日志）。
2. 搭 `MainActivity` + `CoreService` 最小骨架，接入 `AdaptApiClient`，先只读驾驶模式/ISS/油量。
3. 实现驾驶模式记忆 + ISS 守护，驻车状态做 60 秒闭环测试。
4. 实现通知监听/无障碍自启动 + 前台服务，重启车机验证。
5. 实现小工具 `TpmsWidgetProvider`，先显示假数据/油量，验证小工具列表、手动添加、重启保留、服务推送刷新。
6. 接入真实 TPMS 传感器，闭环 BLE 扫描、匹配、4 路 GATT、解析、重连、小工具刷新。
7. 最后补权限引导、电池优化白名单、异常处理、日志导出、卸载清理。
8. 全量验收清单逐项打勾后再交付。

---

## 13. 交付前检查

- [ ] 不包含 `INTERNET` 权限
- [ ] 不包含 root/系统分区操作
- [ ] 不包含默认开启的悬浮窗
- [ ] 不包含车窗写入（除非明确需求并完成安全评审）
- [ ] 不依赖 `BOOT_COMPLETED`
- [ ] 所有危险写入有用户开关、校验、回读、限次
- [ ] 小工具只读缓存，不直接做 BLE/ECARX 读取
- [ ] 日志可导出，便于后续 ADB 采集
- [ ] 卸载后不残留常驻通知/悬浮窗/无障碍占用
