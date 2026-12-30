# 冻结契约（CONTRACTS）

> 本文件是代码必须遵守的稳定接口与常量。**修改任何一项都需要先更新 SRS/SDD、写 ADR，并通知人确认。**
> 最后更新：2026-12-30（v1.6 上电时序适配，见 ADR-0007/0008/0009/0010）

## 1. 应用身份

| 项 | 值 |
|---|---|
| applicationId / package | `com.lynkco.e03app` |
| minSdk / targetSdk | 26 / 29 |
| versionName（S0 起） | `0.1.0` |
| 屏幕 | 固定横屏，1280×720 基准 |
| 权限红线 | 禁止 `INTERNET`、`SYSTEM_ALERT_WINDOW`、`PACKAGE_USAGE_STATS` |
| 声明权限（白名单） | 仅 `BLUETOOTH`、`BLUETOOTH_ADMIN`、`ACCESS_FINE_LOCATION`、`ACCESS_COARSE_LOCATION`、`FOREGROUND_SERVICE`、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`、`RECEIVE_BOOT_COMPLETED`（仅用于 `JobInfo.setPersisted(true)`，**不注册 BOOT_COMPLETED Receiver**） |
| 构建 | aapt2 + javac `--release 8` + dx + zipalign + apksigner，无 Gradle/AndroidX |

## 2. 车控常量（`CarConstants`）

```java
// 功能号
int FUNC_DRIVE_MODE = 570491136;
int FUNC_ENGINE_STOP_START = 537002240;

// 驾驶模式
int MODE_ECO = 570491137;
int MODE_COMFORT = 570491138;
int MODE_SPORT = 570491139;
int MODE_UNKNOWN = -1;

// 传感器（实测常量，优先 Class.getField 动态解析）
int SENSOR_CAR_SPEED = 1048832;       // km/h
int SENSOR_FUEL_LEVEL = 1050112;      // mL
int SENSOR_ENDURANCE = 1050624;       // km
int SENSOR_ODOMETER = 1050368;        // km
int SENSOR_AMBIENT_TEMP = 1051392;    // notavailable，不采集

// ICarInfo
int INFO_FUEL_CAPACITY = 2097408;     // mL，实测 55000
```

规则：

- 驾驶模式回调值不可信，必须延时 50~150ms 用 `getFunctionValue` 复核。
- 驾驶模式写入仅在车速 <1 km/h；车速不可读时禁止写。
- **车速口径**：`SENSOR_CAR_SPEED=1048832` 原始值即 `km/h`，直接使用，禁止乘 3.6；仅过滤 NaN/负值/哨兵。
- 驾驶模式恢复：单开关 `restore_last_drive_mode`（默认 true）；**上电会话**（Android 开机 120 秒内启动服务，`SystemClock.elapsedRealtime() < 120000`）首次连接进入 15 秒启动保护窗口（以首连为起点，非 ECU 上电瞬间）；窗口内首次合法读数记为 ECU 基线并忽略，偏离基线或首次即为运动模式（ECU 默认不会运动）视为用户选择并采纳、停止恢复；窗口内信号未就绪/非驻车按 1 秒重试；窗口外与中途启动（非上电会话）只记录 `last_drive_mode` 不写回。
- ISS 守护只写 0，不写 1；仅经济/舒适模式生效（经济↔舒适、进入经济/舒适、上电会话保持关闭），运动模式关闭窗口不写；上电关闭仅在上电会话执行，中途启动不误关用户已开启的 ISS；无 ISS 偏好记忆。
- 油箱容量：`tank_capacity_override`（默认 true）时用户标定值 `tank_capacity_l`（默认 50L，范围 40~80）优先于 `INFO_FUEL_CAPACITY`（实测 55000mL=55L）；关闭覆盖后回退 ICarInfo 优先。
- 环境温度、挡位、点火、手刹不可用，不得作为依赖。
- 续航 0 且油量 >5L 视为不可用，显示 `--`。

## 3. 存储键（`AppPrefs`）

| 键 | 类型 | 默认 | 说明 |
|---|---|---|---|
| `restore_last_drive_mode` | bool | true | 恢复上次驾驶模式（单开关） |
| `last_drive_mode` | int | 570491138 | 通电期间最后一次有效模式；缺失时回退旧 `drive_target_mode` |
| `iss_guard_enabled` | bool | false | 启停守护（仅经济/舒适生效，只写 0） |
| `tank_capacity_l` | int | 50 | 油箱容量用户标定值（L，40~80） |
| `tank_capacity_override` | bool | true | 标定值优先于 ICarInfo（关闭后回退 ICarInfo 优先） |
| `tpms_unit` | string | bar | bar/psi/kpa |
| `tpms_low_threshold_bar` | float | 2.0 | 低压阈值 |
| `tpms_high_threshold_bar` | float | 3.2 | 高压阈值 |
| `tpms_mac_fl/fr/rl/rr` | string | 空 | 四轮 MAC |
| `tpms_pairing_source` | string | none | none/quick/manual |
| `tpms_config_version` | int | 0 | 导入配置版本 |
| `widget_state_json` | string | 空 | 小工具快照 |
| `prefs_version` | int | 1 | 配置版本 |

> 废弃键：`drive_memory_enabled`、`drive_target_mode`（仅作 `last_drive_mode` 迁移兜底，不再写入新语义；见 ADR-0007）。

## 4. 配对配置（JSON，v1）

```json
{
  "schema": "e03-tpms-config",
  "version": 1,
  "vehicle": "E03",
  "sensors": [
    {"position": "FL", "mac": "AA:BB:CC:DD:EE:01", "name": "左前", "protocol": "ble_tpms_v1"}
  ]
}
```

约束：

- UTF-8，≤64KB；`sensors` 1~4 项
- `position` ∈ `FL/FR/RL/RR`，唯一
- `mac` 格式 `AA:BB:CC:DD:EE:FF`，唯一
- 未知字段忽略；未知 `protocol` 回退默认并提示
- 校验失败不得写入任何绑定；应用为原子操作
- 低功耗策略/参数**不在本文件定义**（待实车测试后补充）

## 5. 小工具缓存 JSON（v1）

```json
{
  "v": 1,
  "updatedAt": 1767000000000,
  "carConnected": true,
  "serviceAlive": true,
  "speedKph": 0,
  "fuelMl": 22000,
  "tankMl": 50000,
  "rangeKm": 431,
  "tyres": [
    {"p": 0, "mac": "AA:BB:CC:DD:EE:01", "kpa": 240, "c": 32, "b": 92, "alarm": 0, "seen": 1767000000000}
  ]
}
```

- 写入加锁，失败回退空快照并记录
- 过期：行驶 60s / 驻车 300s
- 压力 ≤0、NaN、-128 视为无数据

## 6. 核心接口

```java
public interface CarGateway {
    void connect();
    void disconnect();
    boolean isConnected();
    Integer readFunction(int func);
    boolean writeFunction(int func, int value);
    Float readSensor(int sensorType);
    Float readCarInfo(int infoId);
    void registerFunctionWatcher(FunctionWatcher watcher);
    void unregisterFunctionWatcher(FunctionWatcher watcher);
}

public interface FunctionWatcher {
    void onFunctionChanged(int func, int zone, int value);
}

public interface DriveModeController {
    int readMode();
    boolean requestApply(int mode);
    void onStartup(boolean powerOnCycle);
    void evaluate(String trigger);
    void onStartupWindowEnd();
    void onModeObserved(int mode);
    void setRestoreEnabled(boolean enabled);
    boolean isStartupPending();
}

public interface IssGuard {
    void setEnabled(boolean enabled);
    void onDriveModeChanged(int mode);
    void onIssChanged(int iss);
    boolean isIntervening();
}

public interface TpmsSource {
    void start();
    void stop();
    void scan(int timeoutMs, ScanCallback callback);
    void stopScan();
    void bind(int position, String mac);
    void unbind(int position);
    TyreState getTyre(int position);
}

public interface TpmsPairing {
    void importConfig(String uri, ImportCallback callback);
    void startManual(int position, ScanCallback callback);
    void confirmBind(int position, String mac);
    void cancelManual();
}

public interface WidgetStateStore {
    void updateVehicle(VehicleSnapshot snapshot);
    void updateTyres(TyreState[] tyres);
    WidgetSnapshot load();
    void markServiceAlive(boolean alive, long now);
}

public interface StateListener {
    void onVehicleChanged(VehicleSnapshot snapshot);
    void onTyreChanged(TyreState[] tyres);
    void onServiceStateChanged(boolean running, long lastHeartbeat);
}
```

## 7. 状态与错误语义

| 项 | 约定 |
|---|---|
| 不可读 | `null` / `NaN` / 哨兵值 → UI `--` |
| 写入 | 返回“服务端接受”不等于生效，必须回读 |
| 过期 | 统一用 `System.currentTimeMillis()` 与时间戳比较 |
| 线程 | 车控 `carExecutor` 单线程；BLE `tpmsExecutor` 单线程；UI 主线程 |
| 日志 | 统一 `AppLog`，禁止 `System.out` |
| 异常 | 不得空 catch；记录根因与模块标签 |

## 8. 变更流程

1. 更新 SRS/SDD 对应章节与版本；
2. 新增 `docs/ADR/000x-*.md`，说明原因与影响；
3. 更新本文件；
4. 更新受影响的任务卡与测试用例；
5. 分开提交：`docs(contract): ...` 与功能提交。
