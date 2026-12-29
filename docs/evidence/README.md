# 测试证据（EVIDENCE）

> 所有 L3/L4 测试必须留证据；无证据视为未执行。

## 1. 目录结构

```text
docs/evidence/
└─ Sx/
   └─ TC-Sx-yy/
      └─ YYYYMMDD-HHmm/
         ├─ result.md
         ├─ logcat.txt
         ├─ dumpsys.txt
         ├─ screenshot.png
         └─ notes.md
```

## 2. result.md 模板

```markdown
# TC-Sx-yy 用例名

- 结果：PASS / FAIL / BLOCKED
- 执行者：AI / 人（姓名）
- 时间：
- 构建：versionName / commit
- 设备：E03（Android 10）
- 前置：
- 步骤：
- 期望：
- 实际：
- 证据文件：
- 备注：
```

## 3. 采集命令

```bash
adb logcat -c
adb logcat -v time > logcat.txt
adb shell dumpsys activity services com.lynkco.e03app > dumpsys-service.txt
adb shell dumpsys appwidget | grep -i lynkco > dumpsys-appwidget.txt
adb exec-out screencap -p > screenshot.png
adb pull /sdcard/Android/data/com.lynkco.e03app/files/export ./export
```

## 4. 规则

- 一次任务一个目录；不覆盖历史结果；
- 只保留必要日志，避免超大文件；
- 不记录账号、位置轨迹、密钥等敏感信息；
- 证据可复现：记录 commit、版本、前置条件；
- 失败证据同样保留，便于定位。

## 5. 索引

在 `docs/STATUS.md` 的“最近证据”中登记；阶段结束时在 `docs/TRACEABILITY.md` 更新状态。
