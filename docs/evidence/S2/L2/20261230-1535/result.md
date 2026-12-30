# S2-9 需求修订 v1.5 桌面 L1/L2 证据

- 时间：2026-12-30 15:35
- 范围：SRS/SDD/CONTRACTS v1.5（ADR-0007/0008/0009）对应代码与 L2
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
DriveModeGuardTests: 10 cases passed
IssGuardTests: 9 cases passed
JsonTests: 6 cases passed
SettingsTests: 9 cases passed
TpmsConfigImporterTests: 16 cases passed
WidgetStateStoreTests: 9 cases passed
ALL L2 TESTS PASSED
```

覆盖要点：

- 驾驶模式恢复：单开关关闭不写、同值跳过、非驻车/信号未就绪窗口内重试、窗口过期放弃、写后回读失败重试并暂停、冷却、回声忽略、启动窗口内忽略 ECU 默认值、手动切换更新 `last_drive_mode`；
- ISS 守护：关闭不写、经济/舒适窗口内写回、进入经济/舒适时 ISS 已为 1 立即写回、运动模式关闭窗口不写、窗口外不干预、冷却 2s、单轮 3 次、失败 2 次暂停；
- 油箱：默认 50L 覆盖 ICarInfo 55L（22L→44%）、关闭覆盖回退 55L（→40%）、标定 45L 重算、ICarInfo 缺失回退、40~80 校验与非法回退 50；
- 车速口径回归：`SENSOR_CAR_SPEED=1048832` raw 40 → snapshot 40（不乘 3.6）。

### L1 构建与静态检查

```text
构建完成：dist/e03-app-0.1.0-bd39f77.apk
package: name='com.lynkco.e03app' versionCode='1' versionName='0.1.0'
sdkVersion:'26' targetSdkVersion:'29'
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

### 待人工/待设备（L3/L4）

- TC-S2-01/02/11：上电恢复、启动保护窗口重试、手动切换跟随；
- TC-S2-04/04b/05：经济↔舒适 ISS 写回、上电 ISS 默认 1 写回、运动模式不写、窗口外手动 ISS；
- TC-S2-12：设置页油箱标定/覆盖开关真机展示与持久化。
