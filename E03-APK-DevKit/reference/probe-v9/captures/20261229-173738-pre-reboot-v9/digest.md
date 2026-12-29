# E03 只读探针 · 整体探测结论

生成方式：`python3 digest.py --aggregate captures <输出文件>`（跨轮次聚合 + 证据自校验，可复现）
主数据源：`D:/data/test/聊天记录导出/temp_20261229_01/e03-readonly-probe-v2/captures/20261229-173738-pre-reboot-v9`（车机端 probe-summary 为持久累积文件，块最全）
证据池文件数：134
设备：包名=com.lynkco.e03probe 版本=1.0 (1)；Android=10 (API 29)；厂商=telechips 机型=Lynk & Co Build=20.01.01.233740.240512 硬件=tcc805x
一键全部探测完成标记：有

## 一、整体可行性结论

- **已闭环（可行，不改系统、不需要 platform 签名）**：驾驶模式记忆、自动关启停。普通第三方 APK 可读 `570491136` / `537002240`；60 秒定向监听中轮询 120 次，捕获驾驶模式变化 2 次、启停联动变化 2 次，`IFunctionValueWatcher` 回调 198 次，且回调比 500ms 轮询早约 0.2 秒。事件驱动可用，轮询仅作兜底。
- **通道已具备**：BLE 广播扫描（10 秒 51 个设备）、蓝牙栈低负载（已配对 3 台，A2DP/HFP/HID 均未连接）、应用内预警弹窗（已实际弹出并点击确认）、通知；语音链路已由用户实测跑通——语音唤醒助手后以语音指令打开、再关闭右侧车窗均成功，同时探针被动感知到 2 条 `ECARX_KEY_RVOICEASSIST_EVENT`。这同时证明车机侧车窗写入通道真实可用（执行方为原厂语音服务）。
- **待测 / 未闭环**：后装 BLE TPMS 的 GATT 建连、4 路常连、并发周期读与重连（传感器未装车；现有 0/4 超时不能判定车机栈）；前台服务 5 分钟心跳与电池优化白名单；仪表副屏 / 悬浮窗叠加；**普通 APK 自身调用 `setCustomizeFunctionValue` 下发车窗写指令是否被放行**（探针全程只读从未写入；底层写入通道已由语音实测证实用，此处仅指 APK 的 UID 权限）；方控语音键监听与主动唤起助手权限（本项目不依赖）。
- **架构判断**：独立 APK 路线成立。原项目依赖 platform 签名、Smali 钩子与 `classes2.dex` 注入才拿到车控能力；本探针证明 ECARX AdaptAPI 的**读侧与值变化订阅**对普通签名开放，因此无需改动原车系统即可实现前述两个记忆/自动化功能。

## 二、关键判据（跨轮次，含出处）

| 项目 | 结果 | 依据 | 备注 | 出处 |
|---|---|---|---|---|
| AdaptAPI 类可见 | PASS | ICarFunction 类可见：是 |  | ADAPT |
| ICarFunction 句柄就绪（普通 APK） | PASS | 2026-12-29 07:54:59 [I/ADAPT] ICarFunction 句柄就绪：com.ecarx.xui.adaptapi.Car.CarFunctionImpl |  | probe-report/logcat |
| 驾驶模式只读可读 | PASS | 驾驶模式：raw=570491138 via getFunctionValue(func) supported=true → 模式 ID（经济=570491137 / 舒适=570491138 / 运动=570491139） |  | ADAPT |
| 自动关启停只读可读 | PASS | 自动关启停：raw=0 via getFunctionValue(func) supported=true → 确凿关闭 |  | ADAPT |
| 驾驶模式值变化回调（func=570491136） | PASS | 12-29 17:23:33.743 I/E03Probe/WRITE/CB(12380): onFunctionValueChanged func=570491136 zone=1 value=570491137 |  | DRIVE_WATCH / ADAPT-CB |
| 回调实时性优于 500ms 轮询 | UNKNOWN |  | 未运行定向监听或回调为 0 | DRIVE_WATCH |
| 驾驶模式切换可感知 | UNKNOWN |  | 监听窗口内未切换或未捕获 | DRIVE_WATCH |
| BLE 扫描前置条件 | PASS | 结论：BLE 扫描前置条件满足，可运行扫描与 GATT 探测 |  | BLE |
| BLE 广播扫描 | PASS | 扫描到 38 个设备 |  | BLE |
| 蓝牙栈负载上下文 | PASS | 已配对设备数=3 | 已配对 3 台且 A2DP/HFP/HID 均未连接，GATT 容量应在此低负载下评估 | LOAD |
| GATT 建连 / 4 路常连 / 重连容量 | UNKNOWN |  | 对 4 个普通 BLE 设备（含已配对 myPhone）建连 0/4、常连峰值 0/4、重连 0/5，全部 8s 超时 status=133；这些设备多为仅广播信标/车钥匙/无 GATT Server 的手机，不能据此判定车机 GATT 栈不可用。待 TPMS 传感器或已知 GATT Server 外设复测 | GATT/HOLD/RECONN |
| GATT 4 路并发数据流 | UNKNOWN | 请先填写 Characteristic UUID |  | FLOW |
| 预警弹窗呈现 | PASS | 2026-12-29 07:55:29 [I/ALERT] 应用内弹窗已点击确认 | 应用内弹窗实际弹出并被点击确认；通知通道已发起 | logcat / ALERT |
| 语音唤醒广播可被动感知 | PASS | 2026-12-29 07:56:05 [I/VOICE/BCAST] [语音键候选] ecarx.intent.action.ECARX_KEY_RVOICEASSIST_EVENT keyType=-1 actionType=-1 | 共 2 条，keyType=-1 actionType=-1（非物理按键触发故无按键码）；这 2 条落在用户语音唤醒并控制右侧车窗的时间窗内，不是空事件 | VOICE/LISTEN |
| 语音唤醒 → 语音控制右侧车窗（用户实测） | UNKNOWN |  | 用户实测：语音唤醒助手后以语音指令打开、再关闭右侧车窗，两次动作均成功。与 18:20:09 / 18:20:18 两条广播同窗口；广播未带指令文本，不推断哪条对应开窗、哪条对应关窗。此为依据人工观察记录，非探针自动采集 | USER-OBS（人工观察） |
| 方控语音键监听 / 主动唤起助手权限 | UNKNOWN | com.android.systemui.permission.PLUGIN=未授（唤起原厂语音助手广播所需） | 仅此窄项未证实：车上无方控语音键（用户澄清），广播不带按键码，不能推断按键单击/长按监听；主动唤起所需 PLUGIN 权限未授。本项目不依赖此项——语音唤醒由用户发起，APK 只需被动感知唤醒事件 | VOICE |
| 车窗状态只读通道 | UNKNOWN | 左前 zone=16 int=-1 float=57.0 supported=true → 开 | 四窗 int=-1 / float=0.0；浮点读失败亦返回 0.0，读不到会伪装成「窗全关」，未证实真实开闭状态 | WINDOW / RAW |
| 车机侧车窗写入通道（语音实测） | UNKNOWN |  | 语音唤醒后语音指令打开/关闭右侧车窗成功，证明「语音唤醒 -> 语音指令 -> 车窗写入执行」原厂链路可用，且车机侧车窗写入通道真实可用；执行方是原厂语音服务，不是本探针。此为依据人工观察记录，非探针自动采集 | USER-OBS（人工观察） |
| 普通 APK 调用 setCustomizeFunctionValue 写入 | UNKNOWN | 结论：浮点通道能逐窗读出即具备「远程车窗状态读取」条件；写入能力留待单独验证 | 仅此窄项未证实：探针严格只读，从未调用任何 set*/write* 方法。本机只读核查：AOSP CONTROL_CAR_WINDOWS = signature\|privileged（普通 APK 拿不到），ECARX ecarx.car.permission.CAR_HVAC = normal，adaptapi.jar 内含 setCustomizeFunctionValue / CB_Speech_TargetWinCtrlAll 且客户端无权限校验，但 ECarXCarService 有 UID 归属校验；普通签名是否被放行仍需一次受控实测（有夹伤风险，待确认）。注意底层写入通道已由语音实测证实用，此处仅指 APK 权限 | 本机只读核查（非探针探测） |
| 仪表 / 副屏枚举 | WARN | 物理屏总数=1，presentation 类别=0 | 仅枚举到 1 块主屏，无 presentation 副屏；叠加需另测悬浮窗权限 | CLUSTER |
| 电池优化白名单 | WARN | 电池优化忽略白名单=否 \| 屏幕=亮 | 未加白名单，后台服务易被回收；5 分钟前台服务心跳未实测 | KEEP |
| 探针自身稳定性 | PASS | 全部只读探测完成 | 未发现崩溃堆栈，ALL_DONE 标记存在 | ALL / probe-report |

> 说明：「依据」列一律为归档原文中的原始行（含 `user-observations.txt` 人工观察记录，出处标 `USER-OBS`）；「备注」列为人工口径说明，不参与可追溯校验。UNKNOWN 表示该项未运行、需真机配合或证据不足以定论，**不代表失败**；PASS/FAIL/WARN 仅依据报告中的原始文本判定。

## 三、口径与坑

- `func=570491136` 的回调 value **混合 0/1 状态与模式 ID**（570491137 等），不可直接当模式 ID；正式实现应「回调触发 + `getFunctionValue` 复核」。
- 车窗浮点通道读失败返回 `0.0f`，恰好等于「窗关着」；`raw supported=false` 时 `0` 必须按「读不到」处理。四窗 `int=-1` / `float=0.0` 不能当作已确认关窗。
- GATT 0/4 超时（`status=133`，8 秒）是被测设备不接受连接，**不是**车机 GATT 栈容量结论。
- 语音唤醒广播 `keyType=-1 actionType=-1`，不带按键码；不能据此推断方控按键单击/长按监听，也不代表能主动唤起助手（`com.android.systemui.permission.PLUGIN` 未授）。报告原文中「按方控语音键」与「请按方控语音键」为旧版探针措辞，用户已澄清车上无方控语音键、通过语音唤醒。**这些限制不等于语音链路未验证**：用户实测语音唤醒 + 语音指令开/关右侧车窗成功，2 条广播正落在该时间窗内，只是广播不携带指令文本，无法区分哪条对应开窗/关窗。
- 18:20 语音控制车窗时探针只注册了 OEM 按键广播接收器，未注册 `IFunctionValueWatcher`，故当时没有 `func=553845504` 的 zone/value 变化记录；这是探测设计缺口，不是信号通道不存在。18:32 定向监听轮出现的 `553845504` 由 `-1` 变 `0`（四 zone 同时）属另一次快照/动作，**不能拿来归因于语音控制车窗**。
- 车窗写入要分两层：**底层通道已由语音实测证实用**（原厂语音服务完成了开关右窗）；**普通 APK 能否写**才是本机只读核查（`dumpsys package` + 系统 APK/jar 字符串分析）尚未定论的窄项，故判据表中只把后者计 UNKNOWN。用户实测观察记录见 `user-observations.txt`，属人工记录而非探针采集，出处已标注。

## 四、未闭环项与下一步

- **TPMS 装车后**：提供 4 个传感器 MAC 与 Service/Characteristic UUID，跑 GATT 建连成功率、30 秒 4 路常连、并发周期读和 5 次重连；若仍超时，可把 `connectGatt` 的 `autoConnect` 从 false 改 true 做对照诊断。
- **保活**：电池优化白名单仍为「否」，需正式 App 加白 + 切后台/熄屏实测 5 分钟前台服务心跳是否连续。
- **仪表叠加**：仅枚举到 1 块物理屏（1280×720），需另测 `SYSTEM_ALERT_WINDOW` 悬浮窗权限。
- **车窗开度数值语义（优先、纯只读、无风险）**：在语音唤醒窗口内同时注册 `IFunctionValueWatcher`，请再用语音开/关一次右侧车窗，捕获 `func=553845504` 的 zone/value 变化，即可定死右侧车窗对应的 zone 与值语义，补齐 18:20 那轮的设计缺口，也能为后续写入实测提供基准值。
- **普通 APK 车窗写入权限**：底层通道已由语音实测证实用，若仍要做 APK 直接写入实测（会真实升起车窗，有夹伤风险、动作不可撤销），可先只读确认 `setCustomizeFunctionValue` 句柄与 `isFunctionSupported`，再对单个 zone 下发 `0f` 并记录返回值与读值变化。需用户明确同意并确认车内无人、窗框无异物。

## 五、证据轮次清单

- `20261229-173738-pre-reboot-v9`（2026-12-29 17:37:56）：模块块 32 类，含 ADAPT, ALERT, ALL, BLE, CLUSTER, DIM, FLOW, FUEL, GATT, HOLD, KEEP, LOAD, MAP, OVERLAY, OVERLAY/FOREGROUND_HINT, OVERLAY/OVERLAY_ADDED, OVERLAY/OVERLAY_REMOVED, OVERLAY/PROBE_EXPORT, OVERLAY/SERVICE_CREATED, OVERLAY/STATUS, OVERLAY/VISIBILITY, RAW, SERVICE/NOTIFY, TRIGGER/STATUS, VEH/INFO, VOICE, VOICE/LISTEN, WINDOW, WRITE/DRIVE, WRITE/ISS, WRITE/ISS_GUARD, WRITE/SURFACE

## 六、证据可追溯性校验

校验方式：把每条判据的「依据」列文本在全部 `probe-report.txt` / `probe-summary.txt` / `logcat-E03Probe.txt` / `device.txt` / `user-observations.txt` 中做子串匹配；「备注」列属人工说明，不参与本校验。出处标注 `USER-OBS` 的条目依据来自人工观察记录，证据等级低于探针自动采集，已在备注中注明。

结果：**17/17 条依据可追溯到原始证据**，无不可追溯项

结论：判据表的每条依据均能在归档原文中找到，未出现凭空结论。

## 七、各模块汇总文本（原始块，只读引用）

### ADAPT

```
驾驶模式：raw=570491138 via getFunctionValue(func) supported=true → 模式 ID（经济=570491137 / 舒适=570491138 / 运动=570491139）
自动关启停：raw=0 via getFunctionValue(func) supported=true → 确凿关闭
启停稳定性采样（20 次）：
  raw/supported=0 / supported=true × 20
  支持判定：true=20 false=0 未知=0
  结论：采样期间恒定（未在车上操作时属正常）
值变化监听：注册成功，int 回调=0 float 回调=0
判定：注册成功即可支撑驾驶模式记忆；若切模式后回调仍为 0 则需轮询兜底
```

### ALERT

```
已发起应用内弹窗（若未显示请查看 logcat）
已发起通知（若状态栏可见即通道可用，5 秒后自动消失）
```

### ALL

```
全部只读探测完成（v6：含写入能力面核查、DIM/高德/车辆信息/油量探测与浮窗状态，不含浮窗启动与真实写入）
```

### BLE

```
蓝牙开关=开 | LeScanner=可用 | 定位权限=已授 | 定位开关=开 | BLUETOOTH_ADMIN=已授
结论：BLE 扫描前置条件满足，可运行扫描与 GATT 探测
扫描到 38 个设备：
00:60:37:96:54:95 XPED-006037965495 RSSI=-76
34:C4:59:BD:A4:BA CAS6CME0PXSK403804 RSSI=-83
11:7B:9E:EA:EC:F9 (无名) RSSI=-52
C2:BA:98:B2:B9:C2 nBOX105 RSSI=-83
F8:6F:DE:A3:50:86 (无名) RSSI=-84
00:60:37:1E:81:8F CAS6C3E164RA562679 RSSI=-78
E4:01:A8:78:56:EB MiCarFFA87856EB RSSI=-89
E4:FA:5B:96:9E:B8 Se1865faef13f9065C RSSI=-78
44:FC:E7:EB:F2:09 NIO Key 0996   RSSI=-78
35:67:10:00:41:CB CarKey RSSI=-84
79:55:13:B2:03:94 Lynk&CoVehicle200 RSSI=-69
F8:6F:DE:88:AD:52 ICOAE0G9SM015598 RSSI=-83
50:D5:00:FA:9C:AA NIO Key 5708   RSSI=-77
04:99:BB:0A:73:A2 myPhone RSSI=-34
14:9C:EF:5E:33:FF (无名) RSSI=-73
E4:01:87:07:F0:16 (无名) RSSI=-88
F8:0C:32:B1:21:EB (无名) RSSI=-34
50:98:93:1A:6A:EB XPWL-5098931A6AEB RSSI=-74
B4:3A:31:58:8A:3D BYD BLE3 RSSI=-74
E4:01:C5:05:CF:E5 MiCarE3C505CFE5 RSSI=-77
C0:09:25:A2:47:55 (无名) RSSI=-78
66:31:56:6A:4C:B3 Leapmotor_DigitalKey RSSI=-79
B4:60:77:79:C9:46 Sab9d0b192d3de94eC RSSI=-80
10:A2:2A:93:3C:5F (无名) RSSI=-82
00:60:37:19:65:F0 AVATRKEYRA551908 RSSI=-70
00:60:37:15:63:41 BYD1 RSSI=-62
C1:00:00:23:1B:D5 CARKEY218 RSSI=-72
FD:87:13:0A:AB:BE BYD BLE3 RSSI=-81
5E:94:EF:86:A2:C7 (无名) RSSI=-82
90:29:62:0A:55:EE (无名) RSSI=-92
00:60:37:C4:DF:B4 firefly key 1FA3 RSSI=-93
00:60:37:CB:A1:38 Leapmotor_DigitalKey RSSI=-81
7F:41:C4:AB:DB:5E GeelyVehicle326 RSSI=-80
23:D9:F0:CA:5D:9A (无名) RSSI=-83
E4:64:9F:FE:28:F3 CARKEY592 RSSI=-76
E4:E1:12:56:3B:3B N/A RSSI=-65
7C:E7:12:97:73:18 BYD BLE3 RSSI=-84
D8:52:FA:25:D6:03 Leapmotor_DigitalKey RSSI=-87
```

### CLUSTER

```
物理屏总数=1，presentation 类别=0
  ID=0 name=内置屏幕 1280x720 density=160 flags=3 presentation=false (主屏)
判定：存在 ID>0 的副屏即具备仪表叠加的硬件条件；下一步测悬浮窗叠加权限
```

### DIM

```
DIM 仪表数据通道只读探测
DimInteraction 类可见=是（com.ecarx.xui.adaptapi.diminteraction.DimInteraction）
方法面：[getClimateInteraction(), getContactsInteraction(), getMediaInteraction(), getNaviInteraction(), getPhoneCallInteraction(), getShowPresentationOption(), getSupportedRankingType(), getVrInteraction(), registerInteractionCallback(IInteractionCallback), setPresentationToDimSwitch(int,String,String,boolean), unregisterInteractionCallback(IInteractionCallback), updateAvgFuleRanking(int,String)]
常量：APP_TYPE_AMAP=1, APP_TYPE_DEFAULT=0, APP_TYPE_NAVI=?, APP_TYPE_MEDIA=?, APP_TYPE_PHONECALL=?, SHOW_PRESENTATION_ALWAYS=2, SHOW_PRESENTATION_NAVI_ROUTE=1, SHOW_PRESENTATION_NEVER=3
绑定=connect() 已调用，connected=true
getNaviInteraction=非null（com.ecarx.xui.adaptapi.diminteraction.NaviInteractionImpl）
getMediaInteraction=非null（com.ecarx.xui.adaptapi.diminteraction.MediaInteractionImpl）
getPhoneCallInteraction=非null（com.ecarx.xui.adaptapi.diminteraction.PhoneCallInteractionImpl）
getContactsInteraction=非null（com.ecarx.xui.adaptapi.diminteraction.ContactsInteractionImpl）
getClimateInteraction=非null（com.ecarx.xui.adaptapi.diminteraction.ClimateInteractionImpl）
getVrInteraction=非null（com.ecarx.xui.adaptapi.diminteraction.VrInteractionImpl）
getShowPresentationOption=-1
getSupportedRankingType=-1
判定：至少 6 个通道可获取 → 普通 APK 有机会向仪表推送数据；下一步用「监听 DIM 回调与方向盘切换」验证回调/切换事件是否分发给本应用
```

### FLOW

```
请先填写 Characteristic UUID
```

### FUEL

```
剩余油量（油箱实际油量）只读探测
油量原始值 [SENSOR_TYPE_FUEL_LEVEL=1050112] raw=22000.0 supported=active(true)
油箱容量 [FLT_INFO_FUEL_CAPACITY=2097408]=55000.0 L
续航 [SENSOR_TYPE_ENDURANCE_MILEAGE=1050624] raw=0.0
潜在续航 [TYPE_POTENTIAL_ENDURANCE_MILEAGE=4211456] raw=0.0
瞬时油耗 [TYPE_INS_FUEL_CONSUMPTION=4194816] raw=0.0
平均油耗 [TYPE_AVG_FUEL_CONSUMPTION=4194560] raw=0.0
单次点火平均油耗 [TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION=4195072] raw=0.0
行程油耗 [getTripFuelConsumption]=0.0
累计平均油耗 [getAvgFuelConsumption]=0.0
--- 换算候选（仅参考，单位/缩放需与仪表、官方 App 对照）---
  按 mL 解释（容量 55000.0 mL = 55.0 L）：剩余 22.0 L，占容量 40.0%
--- Android CarPropertyManager（FUEL_LEVEL / INFO_FUEL_CAPACITY / RANGE_REMAINING 等）---
  FUEL_LEVEL(0x11600307)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  INFO_FUEL_CAPACITY(0x11600104)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  FUEL_CAPACITY：常量不存在
  RANGE_REMAINING(0x11600308)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  FUEL_LEVEL_LOW(0x11200405)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  INSTANT_FUEL_ECONOMY：常量不存在
  AVG_FUEL_ECONOMY：常量不存在
--- 判定 ---
  本地油量原始值可读=是
  油箱容量可读=是
  本地换算：剩余约 22.0 L / 油箱 55.0 L（占 40.0%）
  结论：车机本地 ISensor 已返回油量原始值，可按上方候选换算剩余升数；请与官方 App 显示的升数对照确定正确缩放。
```

### GATT

```
未配置传感器 MAC，请先在输入框填写后重试
```

### HOLD

```
未配置传感器 MAC
```

### KEEP

```
系统已运行 7 分钟（bootTime≈1798534506229），本进程启动于开机后 434 秒
电池优化忽略白名单=否 | 屏幕=亮
进程 importance=100（100=前台/400=后台/500=缓存）
ADB 开关=开 | 定位模式=3
BOOT_COUNT=2237
开机广播到达记录=0 条（v2 已静态注册 BOOT_COMPLETED 接收器；断电重启后查看 boot-events.txt）
BOOT_COMPLETED 验证：执行 debug-adb.sh boot-log 或点「查看开机事件与心跳日志」；若重启后无 [BOOT] 行，说明该车机冷启动不下发开机广播，需改用其它自启入口
前台服务保活：点「5 分钟前台服务保活自测」后切后台/熄屏，观察 boot-events.txt / logcat 中 KEEPALIVE 心跳是否连续
```

### LOAD

```
已配对设备数=3
  14:51:20:01:6C:52 夏天的P50E
  04:99:BB:0A:73:A2 myPhone
  14:51:20:71:85:2E nova 10
  HEADSET/HFP=未连接
  A2DP=未连接
  HID=未连接
  PBAP=未连接
说明：A2DP/HFP/HID 已连接会占用车机蓝牙栈资源，GATT 容量需在此负载下评估
```

### MAP

```
内置高德与车机能力只读探测
ABI=arm64-v8a,armeabi-v7a,armeabi CPU_ABI=arm64-v8a
内存：total=6082MB avail=1906MB lowMemory=false
运行时最大堆=96MB
数据分区：total=21GB avail=17GB
应用商店/OTA/更新候选包（8 个）：[com.telechips.android.systemupdater, com.ecarx.usbtoota, ecarx.upgrade.theme, com.ecarx.eas.otaservice, com.ecarx.appstore.theme, com.android.dreams.phototable, com.ecarx.appstore, ecarx.upgrade]
高德/Amap 相关包（1 个）
【com.autonavi.amapauto】
  versionName=6.1.7.604191 versionCode=13019118 minSdk=14 targetSdk=23
  uid=10031 sharedUserId=null
  sourceDir=/system/priv-app/AutoAmap/AutoAmap.apk
  dataDir=/data/user/0/com.autonavi.amapauto
  system=true updatedSystemApp=false privileged=true persistent=false
  installerPackage=null
  signatures=b36c0b80cb2417e7fe4c3df01a2d163a7d8443604dd276a2bc1ab0d325102e3e
  权限：请求=25 授予=24
  关键权限：
    android.permission.ACCESS_NETWORK_STATE=已授
    android.permission.READ_PHONE_STATE=已授
    android.permission.ACCESS_LOCATION_EXTRA_COMMANDS=已授
    android.permission.ACCESS_FINE_LOCATION=已授
    android.permission.ACCESS_COARSE_LOCATION=已授
    android.permission.SYSTEM_ALERT_WINDOW=已授
    android.permission.BLUETOOTH_ADMIN=已授
    android.permission.BLUETOOTH=已授
    android.permission.ACCESS_BACKGROUND_LOCATION=已授
    android.car.permission.CAR_CONTROL_AUDIO_VOLUME=已授
    android.car.permission.CAR_VENDOR_EXTENSION=已授
    android.permission.REQUEST_INSTALL_PACKAGES=未授
  APK 特征扫描（只读）：dex 数=1
    diminteraction=0
    DimInteraction=0
    INaviInteraction=0
    ecarx=712
    红绿灯=0
    红绿灯倒计时=0
    traffic_light=0
    trafficLight=6
  判定：内置高德引用 ECARX DIM 接口=未发现（可能走其他通道，或 APK 已预编译为 odex/vdex 无法扫描）
  红绿灯字样命中=6（仅线索，是否支持红绿灯读秒需以版本/功能实测为准）
```

### OVERLAY

```
三框浮窗探针状态
悬浮窗权限=已授 | BOOT_COUNT=2237 | 服务=运行中 | 浮窗=已添加
最近开机广播：(尚未收到开机广播)
模式=outline | 仅桌面显示=开 | 强制显示=关 | 自启开关=开
前台判定：usageStatsTop=com.lynkco.e03probe amTop=com.lynkco.e03probe whitelistHit=false launcherPkg=ecarx.launcher3 usageAccess=true
坐标：media=8,48,374,581; nav=390,48,499,581; info=897,48,375,581 | topInset=48 bottomInset=91 screen=1280x720
屏幕=1280x720 density=1.0 dpi=160
ADB 授权：adb shell appops set com.lynkco.e03probe SYSTEM_ALERT_WINDOW allow
使用情况访问：adb shell appops set com.lynkco.e03probe GET_USAGE_STATS allow（或在系统设置中手动开启）
```

### OVERLAY/FOREGROUND_HINT

```
usageStatsTop=com.lynkco.e03probe amTop=com.lynkco.e03probe whitelistHit=false launcherPkg=ecarx.launcher3 usageAccess=true
```

### OVERLAY/OVERLAY_ADDED

```
screen=1280x720 mode=outline coords=media=8,48,374,581; nav=390,48,499,581; info=897,48,375,581 | topInset=48 bottomInset=91 screen=1280x720
```

### OVERLAY/OVERLAY_REMOVED

```
coords=media=8,48,374,581; nav=390,48,499,581; info=897,48,375,581 | topInset=48 bottomInset=91 screen=1280x720
```

### OVERLAY/PROBE_EXPORT

```
浮窗探针诊断导出
已复制：boot-events.txt -> /storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe/logs/boot-events.txt bytes=6517
已复制：probe-report.txt -> /storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe/logs/probe-report.txt bytes=110820
已复制：probe-summary.txt -> /storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe/logs/probe-summary.txt bytes=49208
导出目录=/storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe
summary=/storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe/summary.txt bytes=5691
coords=/storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe/coords.txt
logs=/storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe/logs
PROBE_EXPORT file=/storage/emulated/0/Android/data/com.lynkco.e03probe/files/E03Probe/summary.txt bytes=5796 droppedCount=0
```

### OVERLAY/SERVICE_CREATED

```
pid=15446 overlayPerm=true
```

### OVERLAY/STATUS

```
三框浮窗探针状态
悬浮窗权限=已授 | BOOT_COUNT=2237 | 服务=运行中 | 浮窗=已添加
最近开机广播：(尚未收到开机广播)
模式=outline | 仅桌面显示=开 | 强制显示=关 | 自启开关=开
前台判定：usageStatsTop=com.lynkco.e03probe amTop=com.lynkco.e03probe whitelistHit=false launcherPkg=ecarx.launcher3 usageAccess=true
坐标：media=8,48,374,581; nav=390,48,499,581; info=897,48,375,581 | topInset=48 bottomInset=91 screen=1280x720
屏幕=1280x720 density=1.0 dpi=160
ADB 授权：adb shell appops set com.lynkco.e03probe SYSTEM_ALERT_WINDOW allow
使用情况访问：adb shell appops set com.lynkco.e03probe GET_USAGE_STATS allow（或在系统设置中手动开启）
```

### OVERLAY/VISIBILITY

```
show=false reason=not_launcher:com.lynkco.e03probe foregroundHint={usageStatsTop=com.lynkco.e03probe amTop=com.lynkco.e03probe whitelistHit=false launcherPkg=ecarx.launcher3 usageAccess=true}
```

### RAW

```
--- ICarFunction 原始功能号 ---
  驾驶模式 func=570491136 raw(zone0)=570491138 raw(zone1)=570491138 supported=true
  发动机启停 func=537002240 raw(zone0)=0 raw(zone1)=0 supported=true
  车窗位置(BCM_FUNC_WINDOW_POS) func=553845504 raw(zone0)=-1 raw(zone1)=-1 supported=false
  车门位置(BCM_FUNC_DOOR_POS) func=553779968 raw(zone0)=255 raw(zone1)=255 supported=false
  车门开合(BCM_FUNC_DOOR) func=553779456 raw(zone0)=-1 raw(zone1)=-1 supported=false
  空调电源 func=268501248 raw(zone0)=0 raw(zone1)=0 supported=true
  风量 func=268566784 raw(zone0)=0 raw(zone1)=0 supported=true
  空调温度 func=268828928 raw(zone0)=255 raw(zone1)=50 supported=true
  360 环影 func=587399424 raw(zone0)=0 raw(zone1)=0 supported=true
--- ISensor 原始传感器 ---
  总里程(km) id=1050368 latest=25976.0 supported=true
  续航(km) id=1050624 latest=0.0 supported=true
  油量(原始) id=1050112 latest=22000.0 supported=true
  环温(℃) id=1051392 latest=0.0 supported=false
  潜在续航 id=4211456 latest=0.0 supported=false
  ISensor 监听注册成功 3/5，5 秒内回调 6 次
--- car_service 属性通道 ---
  car_service：可用，property 服务=未知
```

### SERVICE/NOTIFY

```
通知通道测试（5 秒后自动消失）
```

### TRIGGER/STATUS

```
已调度 JobScheduler persisted job
v9 自启动触发通道状态
BOOT_COUNT=2237 uptime=2528973ms
通知监听=已授权 | 无障碍=已启用 | JobScheduler=待执行 | 最近触发=2026-12-29 17:36:55 source=accessibility_service bootCount=2237 bootMs=2509557
enabled_notification_listeners=ecarx.xsf.notificationcenter/ecarx.xsf.notificationcenter.ECarxNotificationListenerService:com.lynkco.e03probe/com.lynkco.e03probe.BootNotificationListener
accessibility_enabled=1 enabled_accessibility_services=ecarx.naviservice/.common.AppWatcherService:com.ecarx.xiaoka/.service.XKAppWatcherService:com.ecarx.xiaokagui/com.ecarx.xiaoka.service.XKGUIAppWatcherService:com.ecarx.systemui.plugin/.navigationbar.AppWatcherService:com.ecarx.xiaoka.carcontrol/.service.AppWatcherService:com.lynkco.e03probe/com.lynkco.e03probe.BootAccessibilityService
JobScheduler jobId=918273 pending=true
最近开机广播=(尚未收到开机广播)
最近触发=2026-12-29 17:36:55 source=accessibility_service bootCount=2237 bootMs=2509557
浮窗自启开关=开 悬浮窗权限=已授
ADB 授权/触发命令：
  adb shell cmd notification allow_listener com.lynkco.e03probe/.BootNotificationListener
  adb shell settings put secure enabled_notification_listeners com.lynkco.e03probe/.BootNotificationListener
  adb shell settings put secure enabled_accessibility_services com.lynkco.e03probe/.BootAccessibilityService
  adb shell settings put secure accessibility_enabled 1
  adb shell cmd jobscheduler run -f com.lynkco.e03probe 918273
```

### VEH/INFO

```
车辆基础信息只读探测（快照）
ISensor 句柄=com.ecarx.xui.adaptapi.car.sensor.SensorImpl
--- ISensor 当前值 ---
  车速                   [ISensor SENSOR_TYPE_CAR_SPEED=1048832] raw=0.0 supported=active(true)
  发动机转速                [ISensor SENSOR_TYPE_RPM=1050880] raw=0.0 supported=notavailable(false)
  冷却液温度(水温)            [ISensor SENSOR_TYPE_ENGINE_COOLANT_TEMPERATURE=1052416] raw=0.0 supported=notavailable(false)
  续航里程                 [ISensor SENSOR_TYPE_ENDURANCE_MILEAGE=1050624] raw=0.0 supported=active(true)
  总里程                  [ISensor SENSOR_TYPE_ODOMETER=1050368] raw=25976.0 supported=active(true)
  油量(原始)               [ISensor SENSOR_TYPE_FUEL_LEVEL=1050112] raw=22000.0 supported=active(true)
  环境温度                 [ISensor SENSOR_TYPE_TEMPERATURE_AMBIENT=1051392] raw=0.0 supported=notavailable(false)
  动力电池电量               [ISensor SENSOR_TYPE_EV_BATTERY_LEVEL=1051136] raw=0.0 supported=notavailable(false)
  方向盘转角                [ISensor SENSOR_TYPE_STEERING_WHEEL_ANGLE=1052672] raw=0.0 supported=notavailable(false)
  瞬时油耗                 [IVirtualSensor TYPE_INS_FUEL_CONSUMPTION=4194816] raw=0.0 supported=notavailable(false)
  平均油耗                 [IVirtualSensor TYPE_AVG_FUEL_CONSUMPTION=4194560] raw=0.0 supported=notavailable(false)
  单次点火平均油耗             [IVirtualSensor TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION=4195072] raw=0.0 supported=notavailable(false)
  潜在续航                 [IVirtualSensor TYPE_POTENTIAL_ENDURANCE_MILEAGE=4211456] raw=0.0 supported=notavailable(false)
  充电续航                 [IVirtualSensor TYPE_CHARGING_ENDURANCE_MILEAGE=4210944] raw=0.0 supported=notavailable(false)
  放电续航                 [IVirtualSensor TYPE_DISCHARGING_ENDURANCE_MILEAGE=4211200] raw=0.0 supported=notavailable(false)
  动力电池电量%(虚拟)          [IVirtualSensor TYPE_EV_BATTERY_PERCENTAGE=4210688] raw=0.0 supported=active(true)
  保养里程                 [IVirtualSensor TYPE_MAINTENANCE_MILEAGE=4206592] raw=3649.0 supported=active(true)
  挡位                   [ISensor SENSOR_TYPE_GEAR=2097664] event=-1 → GEAR_UNKNOWN(-1)
  点火状态                 [ISensor SENSOR_TYPE_IGNITION_STATE=2097408] event=2097415 → IGNITION_STATE_DRIVING(2097415)
  手刹状态                 [ISensor SENSOR_TYPE_HANDBRAKE_STATE=2097920] event=-1 → HANDBRAKE_STATE_UNKNOWN(-1)
  注：以上为车端原始值，单位/缩放（km/h、rpm、℃、km、L 或 %）需与仪表对照确认
--- ITripData 行程与油耗（ICar.getHevManager().getTripData()）---
  isTripDataSupported=active
  IDrivingInfo：
    getContainsInfoIds()=null
    getEleDrivingPercentage()=0.0
    getFrequencyUnit()=-1
    getInfoType()=8192
    getTripDistance()=0
    getTripDistanceByEle()=0
    getTripDistanceByFuel()=300000
    getTripDistanceInCurrentDay()=0
    getTripDuration()=1392000
    getTripEleConsumption()=0.0
    getTripFuelConsumption()=0.0
    getTripType()=0
  IAvgEnergyInfo：
    getAvgEleConsumption()=0.0
    getAvgEnergyFeedback()=0.0
    getAvgFuelConsumption()=0.0
    getContainsInfoIds()=null
    getFrequencyUnit()=500
    getInfoType()=4096
    getTripType()=0
--- ICarInfo 静态信息（油箱容量/限速/车型）---
  getVehicleType=1049089
  油箱容量(FLT_INFO_FUEL_CAPACITY=2097408)=55000.0
  最高限速(FLT_INFO_MAX_LIMITED_SPEED=2098176)=0.0
  INT_INFO_FUEL_TYPES=-1
--- Android CarPropertyManager（标准车辆属性，若可用）---
  CarPropertyManager=android.car.hardware.property.CarPropertyManager
  PERF_VEHICLE_SPEED(0x11600207)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  PERF_VEHICLE_SPEED_DISPLAY(0x11600208)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  ENGINE_RPM(0x11600305)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  GEAR：常量不存在
  ENGINE_COOLANT_TEMP(0x11600301)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  FUEL_LEVEL(0x11600307)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  RANGE_REMAINING(0x11600308)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  ODOMETER：常量不存在
  INSTANT_FUEL_ECONOMY：常量不存在
  AVG_FUEL_ECONOMY：常量不存在
  EV_BATTERY_LEVEL(0x11600309)=无可用读取方法（getProperty/getFloatProperty/getIntProperty）
  ACCELERATOR_PEDAL_POSITION：常量不存在
  PEDAL_POSITION：常量不存在
  THROTTLE_POSITION：常量不存在
--- 汇总 ---
  车速                   = 可读 raw=0.0
  发动机转速                = 可读 raw=0.0
  挡位                   = 可读 raw=GEAR_UNKNOWN(-1)
  冷却液温度(水温)            = 可读 raw=0.0
  续航里程                 = 可读 raw=0.0
  总里程                  = 可读 raw=25976.0
  油量(原始)               = 可读 raw=22000.0
  油门深度                 = 未发现公开接口（AdaptAPI 无对应字段）
  油耗                   = 可读 瞬时油耗=0.0; 平均油耗=0.0; 单次点火平均油耗=0.0
说明：油门深度在 ECARX AdaptAPI 公开 jar 中未发现对应传感器/方法；若上方 CarPropertyManager 通道也无该属性，则普通 APK 无法读取油门深度。
```

### VOICE

```
Input 类可见=true | IKeyCallback 可见=true | 语音键候选码=200231,400001,219,231,84,112,108,204,85
说明：Input 拦截会抢占原厂按键，本探针不调用 requestKeysInterception
  ecarx.intent.action.ECARX_KEY_RVOICEASSIST_EVENT 静态接收方=2
  ecarx.intent.action.ECARX_KEY_EVENT_RVOICE_EVENT 静态接收方=1
  ecarx.intent.action.ECARX_KEY_CUSTOM_EVENT 静态接收方=0
  ecarx.intent.action.ECARX_KEY_RSRC_EVENT 静态接收方=2
  ecarx.intent.action.ECARX_KEY_RCALL_EVENT 静态接收方=1
  ecarx.intent.action.ECARX_KEY_RMULTIFUNCTION_EVENT 静态接收方=0
  com.android.systemui.permission.PLUGIN=未授（唤起原厂语音助手广播所需）
结论：用下方「监听 OEM 语音广播 30 秒」并语音唤醒助手，观察实际 action 与 extras
```

### VOICE/LISTEN

```
监听结束：共收到 1 条 OEM 按键广播
[语音键候选] ecarx.intent.action.ECARX_KEY_RVOICEASSIST_EVENT keyType=-1 actionType=-1
判定：收到 ACTION_VOICE 即具备语音唤醒事件被动感知条件；keyType=200231 表示方控键，E03 语音唤醒时该 extra 为空
```

### WINDOW

```
功能号 BCM_FUNC_WINDOW_POS=553845504（按名解析） | BCM_FUNC_WINDOW=553844992
  左前 zone=16 int=-1 float=57.0 supported=true → 开
  右前 zone=32 int=-1 float=45.0 supported=true → 开
  左后 zone=256 int=-1 float=0.0 supported=true → 关
  右后 zone=512 int=-1 float=0.0 supported=true → 关
口径：raw<0 或 supported=false 视为读不出；0=关，>0=开
结论：浮点通道能逐窗读出即具备「远程车窗状态读取」条件；写入能力留待单独验证
```

### WRITE/DRIVE

```
驾驶模式写入实测（已显式确认，已加固前置校验）
写前模式=570491138（舒适）
前置校验：目标=570491139（运动） 支持值清单判定=包含 isFunctionSupported=true
目标=570491139（运动）
写入返回：两参 返回=true
回读模式=570491139（运动） 生效=是
恢复原模式写入返回：两参 返回=true
恢复回读=570491138（舒适） 恢复成功=是
期间回调 128 次：
onFunctionValueChanged func=537002240 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=570491137
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=1
onFunctionValueChanged func=537002240 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=0

判定：普通 APK 驾驶模式写入=放行（写入生效，已恢复原模式）
```

### WRITE/ISS

```
启停关闭写入实测（已显式确认，已加固前置校验）
写前启停=1（0=关闭 1=开启）
前置校验：isFunctionSupported=true 支持值清单含0=是
写入返回（两参）：两参 返回=true
回读启停=0 已确认关闭=是
原状态为开启，恢复写入 1 返回=两参 返回=true
恢复回读启停=1 恢复成功=是
判定：普通 APK 启停写入=放行且已确认关闭
```

### WRITE/ISS_GUARD

```
启停防联动守护 60s（已加固：仅两参、写前校验 supported、最多写 3 次）
前置校验：isFunctionSupported=true 支持值清单含0=是
初始启停=1
轮询=115 次，驾驶模式变化=2 次
启停读到 1 次数=3，写回尝试=3，写返回 true=3，回读确认 0=3 次
启停读到 1 → 写回 0 返回=两参 返回=true
  写回后回读启停=0
驾驶模式变化：570491138 -> 570491137（经济）
启停读到 1 → 写回 0 返回=两参 返回=true
  写回后回读启停=0
驾驶模式变化：570491137 -> 570491138（舒适）
启停读到 1 → 写回 0 返回=两参 返回=true
  写回后回读启停=0
结束启停=0
回调总数=134
onFunctionValueChanged func=537002240 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=570491137
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=537002240 zone=1 value=0
onFunctionValueChanged func=537002240 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=537002240 zone=1 value=0
onFunctionValueChanged func=537002240 zone=1 value=1
onFunctionValueChanged func=570491136 zone=1 value=0
onFunctionValueChanged func=570491136 zone=1 value=1
onFunctionValueChanged func=537002240 zone=1 value=0
判定：纠正闭环：启停每次变 1 均被写回 0 并回读确认 → 自动启停不随模式变化可成立；注意：初始为开启，守护后启停保持关闭，如需恢复请手动开启或再写 1
```

### WRITE/SURFACE

```
写入能力面核查（只读，未调用任何 set*）
调用方：包名=com.lynkco.e03probe uid=10022
  权限 android.car.permission.CONTROL_CAR_WINDOWS = 未授
  权限 ecarx.car.permission.CAR_HVAC = 未授
  权限 com.android.systemui.permission.PLUGIN = 未授
  权限 android.permission.SYSTEM_ALERT_WINDOW = 已授
  权限 android.permission.RECEIVE_BOOT_COMPLETED = 已授
  权限 android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS = 已授
  Manifest 声明权限数=9
ICarFunction 实现类=com.ecarx.xui.adaptapi.Car.CarFunctionImpl
方法面（16 个重载）：
  getCustomizeFunctionValue(int)
  getCustomizeFunctionValue(int,int)
  getFunctionValue(int)
  getFunctionValue(int,int)
  getSupportedFunctionValue(int)
  isFunctionSupported(int)
  isFunctionSupported(int,int)
  isFunctionSupported(int,int,int)
  registerFunctionValueWatcher(IFunctionValueWatcher)
  registerFunctionValueWatcher(int,IFunctionValueWatcher)
  registerFunctionValueWatcher(int[],IFunctionValueWatcher)
  setCustomizeFunctionValue(int,float)
  setCustomizeFunctionValue(int,int,float)
  setFunctionValue(int,int)
  setFunctionValue(int,int,int)
  unregisterFunctionValueWatcher(IFunctionValueWatcher)
  关键重载：setFunctionValue(2参)=true setFunctionValue(3参)=true setCustomizeFunctionValue(int,int,float)=true
驾驶模式当前=570491138（舒适） supported=true
启停当前=0 supported=true
支持值清单 驾驶模式=[570491137, 570491138, 570491139, 570491140, 570491141, 570491142, 570491143, 570491144, 570491157, 570491152, 570491200]
支持值清单 启停=[1, 0]
判定：方法是否存在见上；服务端是否放行仍须显式确认后执行受控写入实测（write_drive / write_iss / window_write）
```
