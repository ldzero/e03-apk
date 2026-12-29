# TC-S0-03 静态红线

- 结果：PASS（S0-1 静态构建阶段）
- 执行者：AI
- 时间：2026-12-29 22:59
- 构建：versionName 0.1.0 / versionCode 1（S0-1 工作区）
- 设备：桌面构建环境（无设备）
- 前置：S0-1 工程骨架、Manifest、资源已创建
- 步骤：`aapt2 compile/link` → `javac --release 8` → `dx`；`aapt2 dump badging/permissions/xmltree`；`dexdump -d`；源码 grep
- 期望：包名/SDK 正确；无 `INTERNET`；无 `androidx.`；无 `invokedynamic`/`invoke-custom`；仅白名单权限；唯一 `MainActivity`（LAUNCHER/exported=true/landscape）；`CoreService` exported=false；无 `BOOT_COMPLETED` Receiver；无 `android:process`
- 实际：全部满足，详见同目录文件
- 证据文件：`build-output.txt`、`badging.txt`、`permissions.txt`、`manifest-tree.txt`、`dexdump.txt`、`static-checks.txt`
- 备注：完整签名与 `verify.sh` 校验在 S0-2 执行；L3/L4 设备项待 S0-6
