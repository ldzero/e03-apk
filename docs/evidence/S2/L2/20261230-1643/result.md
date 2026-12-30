# S2-4 导入预览/审计模型 L1/L2 证据

- 时间：2026-12-30 16:43
- 范围：`TpmsImportPreview`（Result → 预览行/中文警告/确认应用）、`TpmsPairingAudit`（配对审计行）
- 设备：暂无 ADB 设备（L3/L4 待设备；`TpmsPairingController`/URI/预览对话框待实现）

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
TpmsImportPreviewTests: 97 assertions passed
UnitConverterTests: 22 assertions passed
WidgetStateStoreTests: 9 cases passed
WidgetStatusResolverTests: 28 assertions passed
WidgetPublishPolicyTests: 27 assertions passed
ALL L2 TESTS PASSED
```

新增 `TpmsImportPreviewTests` 覆盖：

- 预览 4 行（轮位中文标签、显示名缺省回退标签、MAC 归一化、协议与回退标记）；
- 中文警告：未知协议回退提示、车型不一致提示、未知警告码保留为 `警告：<code>`；
- 非法/`null` Result 不可预览（返回 `null`）；
- 确认应用：驻车（<1 km/h）成功写入 4 轮、来源 `quick`、配置版本 1，审计 `before/target/accepted/after/elapsedMs` 完整且摘要按 FL/FR/RL/RR 固定顺序；
- 非驻车/车速不可读（12、1、null、NaN、-1）拒绝：`reason=notParked`，旧绑定/来源/版本不变，审计 `accepted=false` 且 `before==after`；
- 提交失败回滚：`reason=storage`，旧绑定/来源/版本不变；
- `settings=null` 拒绝且负耗时钳制为 0；审计空摘要为 `none`、空值/`null` 跳过。

### L1 构建与静态检查

```text
构建完成：dist/e03-app-0.1.0-28368e0.apk（103870 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名）
```

### 待人工/待设备（L3/L4）

- `TpmsPairingController` + `ACTION_OPEN_DOCUMENT` 读取 ≤64KB、预览对话框、`getFilesDir()/tpms/imported-config.json` 副本与 `TC-S2-06/07/09/10` 接线：待设备/实现；
- `TC-S2-08` 手动配对真机绑定：随 S4 后置（I-001）。
