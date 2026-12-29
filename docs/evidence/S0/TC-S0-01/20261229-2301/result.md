# TC-S0-01 构建可复现

- 结果：PASS（桌面构建；实机安装待 S0-6）
- 执行者：AI
- 时间：2026-12-29 23:01
- 构建：versionName 0.1.0 / versionCode 1（父提交 695722b + S0-2 脚本）
- 设备：桌面构建环境（无已连接设备）
- 前置：`E03-APK-DevKit/tools/` 工具链可用；`scripts/` 已创建
- 步骤：删除 `build/` 与 `dist/` → `bash scripts/build.sh` → `bash scripts/verify.sh` → `bash scripts/test.sh`
- 期望：退出码 0；`dist/` 生成签名 APK；静态校验通过；L2 入口可运行
- 实际：构建退出码 0；生成 `dist/e03-app-0.1.0-695722b.apk`（21727 字节）；`verify.sh` 输出 `VERIFY PASS`；`test.sh` 正常退出（S0-2 尚无 L2 用例）
- 证据文件：`build-output.txt`、`verify-output.txt`、`test-output.txt`、`badging.txt`、`permissions.txt`、`apksigner-verify.txt`
- 备注：`adb install -r` 实机安装由 S0-6 执行；当前无 ADB 设备
