# 冻结契约（CONTRACTS）

> 本文件是代码必须遵守的稳定接口与常量。**修改任何一项都需要先更新 SRS/SDD、写 ADR，并通知人确认。**
> 最后更新：2026-12-29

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
- ISS 守护只写 0，不写 1。
- 环境温度、挡位、点火、手刹不可用，不得作为依赖。
- 续航 0 且油量 >5L 视为不可用，显示 `--`。

## 3. 存储键（`AppPrefs`）

| 键 | 类型 | 默认 | 说明 |
|---|---|---|---|
| `drive_memory_enabled` | bool | false | 驾驶模式记忆 |
| `drive_target_mode` | int | 570491138 | 目标模式 |
| `iss_guard_enabled` | bool | false | 启停守护 |
| `tank_capacity_l` | int | 55 | 油箱容量兜底值 |
| `tpms_unit` | string | bar | bar/psi/kpa |
| `tpms_low_threshold_bar` | float | 2.0 | 低压阈值 |
| `tpms_high_threshold_bar` | float | 3.2 | 高压阈值 |
| `tpms_mac_fl/fr/rl/rr` | string | 空 | 四轮 MAC |
| `tpms_pairing_source` | string | none | none/quick/manual |
| `tpms_config_version` | int | 0 | 导入配置版本 |
| `widget_state_json` | string | 空 | 小工具快照 |
| `prefs_version` | int | 1 | 配置版本 |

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
  "tankMl": 55000,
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
    void evaluate(String trigger);
    void setMemoryEnabled(boolean enabled);
    void setTargetMode(int mode);
}

public interface IssGuard {
    void setEnabled(boolean enabled);
    void onDriveModeChanged(int mode);
    void onIssChanged(int iss);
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
