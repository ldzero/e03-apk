# S3-4/S3-5 逻辑侧 + UnitConverter 压力换算 L1/L2 证据

- 时间：2026-12-30 16:30
- 范围：`UnitConverter` 压力换算（SDD 5.8.3）、S3-5 `WidgetStatusResolver`、S3-4 `WidgetPublishPolicy`
- 设备：暂无 ADB 设备（L3/L4 待设备）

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
UnitConverterTests: 22 assertions passed
WidgetStateStoreTests: 9 cases passed
WidgetStatusResolverTests: 28 assertions passed
WidgetPublishPolicyTests: 27 assertions passed
ALL L2 TESTS PASSED
```

新增覆盖要点：

- `UnitConverterTests`：`kpaToBar/kpaToPsi/barToKpa` 精度；`<=0`、`-1`、`-128` 哨兵返回 `NaN`；`formatPressure` 的 bar/psi 1 位小数、kpa 整数、单位大小写不敏感、空/非法单位回退 bar、无数据 `--`；
- `WidgetStatusResolverTests`：实时/行驶过期 60s/驻车休眠 300s 边界（恰好等于不算过期）、车速 `1.0` 与 `NaN` 按驻车、`NO_DATA`/`SERVICE_STOPPED`/`DISCONNECTED` 优先级、时钟回拨视为新鲜、灰显口径、状态行文案（含 `已过期 HH:mm`）；
- `WidgetPublishPolicyTests`：胎压 1000ms 节流、车况 30s 节流、油量变化 `>0.5L` 立即/恰好 `0.5L` 不立即/下降立即、NaN 与负油量按时间节流、时钟回拨按到期、胎压与车况计时相互独立。

### L1 构建与静态检查

```text
构建完成：dist/e03-app-0.1.0-e6a683b.apk（99774 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

### 待人工/待设备（L3/L4）

- `TC-S3-04` 过期/休眠样式、`TC-S3-05` 无数据展示：待 S3-2/S3-3 与设备；
- `TC-S3-02` 小工具 1~5 秒刷新：待 `WidgetPublisher` 接线与设备；
- `UnitConverter` 展示接线：待 S3-3/S4。
