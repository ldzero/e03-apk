# S2-1 / S2-2 L2 单元测试 + L1 构建校验

- 结果：PASS（仅 L1/L2；L3/L4 待设备）
- 执行者：AI
- 时间：2026-12-30 09:18（真实脚本复跑）
- 构建：`a706cd2` + 本次未提交改动（S2-1/S2-2 代码、任务卡、验收脚本）
- 设备：无（桌面 JVM）
- 前置：Git Bash `D:\Program Files\Git\bin\bash.exe`；`E03-APK-DevKit/tools` 通过目录 junction 指向 `D:\E03-APK-DevKit\tools`

## 步骤

```bash
cd /d/data/test/e03-apk
bash -n scripts/device-accept.sh
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

## 实际输出

`bash -n scripts/device-accept.sh`：退出码 0。

`bash scripts/test.sh`：

```text
LogTests: 4 cases passed; artifacts in build/test-tmp/
CarRepositoryTests: 3 cases passed
FuelReaderTests: 4 cases passed
FreshnessTests: 9 assertions passed
DriveModeGuardTests: 9 cases passed
IssGuardTests: 7 cases passed
ALL L2 TESTS PASSED
L2 用例通过
```

`bash scripts/build.sh`：

```text
VERSION: 0.1.0 (1)
构建完成：/d/data/test/e03-apk/dist/e03-app-0.1.0-a706cd2.apk
```

`bash scripts/verify.sh`：

```text
-- 包名 / SDK / 版本 --  package: name='com.lynkco.e03app' ... sdkVersion:'26' targetSdkVersion:'29'
-- 权限白名单 / 禁止 INTERNET --  7
-- 无 AndroidX --
-- 无 invokedynamic / lambda --
-- APK 大小 --  75198 字节（<= 5MB）
VERIFY PASS
```

## 覆盖点

| 类 | 用例 |
|---|---|
| `DriveModeGuardTests` | 记忆关闭不写、目标非法不写、同值不写、行车/车速不可读拒绝、写入成功与回读、回读失败重试后暂停、3 秒冷却、2 秒回声窗口跟随手动切换、记忆关闭时手动切换仍生效 |
| `IssGuardTests` | 守护关闭不写、窗口内写回 0、窗口外不干预、2 秒冷却、单轮 3 次上限、连续失败 2 次暂停、回读非 1 放弃 |

## 未执行

- L3/L4：无车机（I-008），`TC-S2-01`~`TC-S2-05` 仍为待人工；
- `scripts/device-accept.sh` 仅有 `bash -n` 语法校验，真机运行待设备。

## 备注

- 结论仅代表纯逻辑层与静态校验；真实功能号、写入生效语义与回读时序需在车机复核。
- 审计字段由 `AppLog.audit` 输出，另追加 `AUDIT_CTX trigger=...` 行，需在 L3/L4 时核对日志样例。
- 编译期 javac 对 `--release 8` 给出过时选项提示，不影响产物；`MainViewBinder` 有废弃 API 提示，为既有代码。
