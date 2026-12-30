# P0 基础设施 + S2-4 配置导入 + S2-6 驻车锁定（逻辑侧） L2/L1

- 结果：PASS（仅 L1/L2；L3/L4 待设备）
- 执行者：AI
- 时间：2026-12-30 09:39
- 构建：`a706cd2` + 本次未提交改动（Settings/Json/TpmsConfigImporter、任务卡、文档）
- 设备：无（桌面 JVM）
- 前置：Git Bash `D:\Program Files\Git\bin\bash.exe`；`E03-APK-DevKit/tools` junction 指向 `D:\E03-APK-DevKit\tools`

## 步骤

```bash
cd /d/data/test/e03-apk
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

## 实际输出

`bash scripts/test.sh`：

```text
LogTests: 4 cases passed
CarRepositoryTests: 3 cases passed
FuelReaderTests: 4 cases passed
FreshnessTests: 9 assertions passed
DriveModeGuardTests: 9 cases passed
IssGuardTests: 7 cases passed
JsonTests: 6 cases passed
SettingsTests: 9 cases passed
TpmsConfigImporterTests: 16 cases passed
WidgetStateStoreTests: 9 cases passed
ALL L2 TESTS PASSED
L2 用例通过
```

`bash scripts/build.sh`：

```text
构建完成：/d/data/test/e03-apk/dist/e03-app-0.1.0-a706cd2.apk
```

`bash scripts/verify.sh`：

```text
-- 包名 / SDK / 版本 --  com.lynkco.e03app / sdk 26 / targetSdk 29
-- 权限白名单 / 禁止 INTERNET --  7
-- 无 AndroidX --
-- 无 invokedynamic / lambda --
-- APK 大小 --  87486 字节（<= 5MB）
VERIFY PASS
```

## 覆盖点

| 类 | 用例 |
|---|---|
| `JsonTests` | 对象/数组/标量解析、转义与 `\u` 代理对、整数/小数/指数精度、序列化回读、26 类非法输入与深嵌套拒绝、NaN/未知类型拒绝 |
| `SettingsTests` | 12 组键默认值、读写往返、非法 setter 拒绝且保旧值、非法存储值/类型不符回退默认、`DriveModeSettings` 适配、绑定部分覆盖、提交失败回滚、非法绑定输入拒绝、存储读取/提交异常兜底 |
| `TpmsConfigImporterTests` | 合法 4 轮、最小 1 轮、未知字段+车型提示、未知协议回退并提示、schema/version/JSON/超 64KB/轮位/MAC 各类拒绝、64KB 边界接受、原子应用部分覆盖、驻车拒绝（12/1/0/-1/NaN/null）、提交失败回滚、非法结果拒绝 |
| `WidgetStateStoreTests` | 见 `docs/evidence/S3/L2/20261230-0939/`（同一次运行） |

## 未执行

- `scripts/device-accept.sh` 真机执行：无设备（I-008）；
- `TC-S2-06`/`TC-S2-09`/`TC-S2-10` L3/L4、`TC-S2-03` 驻车 UI 提示：待设备与 `TpmsPairingController`。

## 备注

- 未知 protocol 按 SRS 8.5/CONTRACTS 第 4 节回退 `ble_tpms_v1` 并记录警告；SRS 8.2 第 5 条表述有歧义，已登记 I-010 待确认。
- 配置导入未读取真实文件 URI；`TpmsPairingController`、预览 UI、`getFilesDir()/tpms/imported-config.json` 副本在真机任务中实现。
- 桌面 JVM 无 `org.json`，因此新增纯 Java `util/Json`（`test.sh` 运行期 classpath 仅 `build/test/classes`）。
