# S2-9 v1.6 上电时序适配 L1/L2 证据

- 时间：2026-12-30 15:50
- 背景：ECU 约 1~2s 启动并显示默认模式，Android 车机约 15s 启动；启动保护窗口以车控首连为起点，需区分上电会话与中途启动（ADR-0010）
- 设备：暂无 ADB 设备（L3/L4 待设备在线）

## 执行命令

```bash
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

## 结果

### L2（`scripts/test.sh`）

```text
LogTests: 4 cases passed; artifacts in build/test-tmp/
CarRepositoryTests: 4 cases passed
FuelReaderTests: 5 cases passed
FreshnessTests: 9 assertions passed
DriveModeGuardTests: 13 cases passed
IssGuardTests: 9 cases passed
JsonTests: 6 cases passed
SettingsTests: 9 cases passed
TpmsConfigImporterTests: 16 cases passed
WidgetStateStoreTests: 9 cases passed
ALL L2 TESTS PASSED
```

v1.6 新增/更新覆盖：

- `testMidSessionStartSkipsRestore`：服务中途启动（`onStartup(false)`）不自动写回，仍跟随当前模式；
- `testSportAtBootAdopted`：上电首次即为运动 → 采纳为 `last_drive_mode`，不用上次记忆覆盖；
- `testUserChangeDuringWindowAdopted`：窗口内模式偏离 ECU 基线 → 采纳用户切换并停止恢复，后续不再写回旧记忆；
- `testStartupWindowIgnoresDefaultObservation`：窗口内重复 ECU 基线保持忽略，窗口结束后正常跟随。

### L1 构建与静态检查

```text
构建完成：dist/e03-app-0.1.0-0c89d55.apk
package: name='com.lynkco.e03app' versionCode='1' versionName='0.1.0'
sdkVersion:'26' targetSdkVersion:'29'
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

### 待人工/待设备（L3/L4）

- 上电 15s 期间用户在车机切运动 → 首次连接 `adoptSportAtBoot`，不用上次记忆覆盖；
- 行程中途（Android 开机 >120s）手动启动服务 → 不恢复、不主动关闭已开启的 ISS；
- 上电会话经济/舒适 + ISS 默认 1 → 写回 0；切运动不写。
