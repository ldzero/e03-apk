# S2-6 行车锁定纯逻辑（I-015 方案 A）L1/L2 证据

- 时间：2026-12-30 16:56
- 范围：`DriveLockPolicy`（锁定 = 非驻车；遮罩文案）、SRS/SDD v1.9 口径同步、I-015 关闭
- 设备：暂无 ADB 设备（L3/L4 待设备；`LockMaskView` 遮罩 UI 待实现）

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
DriveLockPolicyTests: 65 assertions passed
IssGuardTests: 9 cases passed
JsonTests: 6 cases passed
SettingsTests: 9 cases passed
TpmsConfigImporterTests: 16 cases passed
TpmsImportPreviewTests: 97 assertions passed
UnitConverterTests: 22 assertions passed
WidgetStateStoreTests: 9 cases passed
WidgetStatusResolverTests: 28 assertions passed
WidgetPublishPolicyTests: 27 assertions passed
ALL L2 TESTS PASSED
```

新增 `DriveLockPolicyTests` 覆盖：

- 驻车边界 `0 / 0.5 / 0.9 / 0.999 km/h` → `UNLOCKED`，不显示遮罩，无文案；
- 行驶锁定 `1 / 1.5 / 12 km/h` → `LOCKED_DRIVING`，文案“行驶中不可操作 / 停车后即可操作”；
- 不可读 `null / NaN / -1 / +Infinity / -Infinity` → `LOCKED_SPEED_UNKNOWN`，文案“无法确认驻车状态 / 停车后即可操作”，仍锁定；
- 全输入集合下 `DriveLockPolicy.isLocked(speed) == !DriveModeGuard.isParked(speed)`（与写入/导入门禁同源）；
- 所有状态文案不含“挡”或“P 挡”。

### L1 构建与静态检查

```text
构建完成：dist/e03-app-0.1.0-16d97ef.apk（103870 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

### 待人工/待设备（L3/L4）

- `LockMaskView` 遮罩显隐/触摸拦截、设置与配对入口锁定、`TC-S2-03` 行驶拒绝：待实现与设备；
- 主界面点击预检查后续可统一改调 `DriveLockPolicy.isLocked`。
