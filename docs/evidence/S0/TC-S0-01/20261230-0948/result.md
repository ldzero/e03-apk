# TC-S0-01 构建可复现（实机测试前预检）

- 结果：PASS（桌面 L1/L2；实机安装待 S0-6）
- 执行者：AI
- 时间：2026-12-30 09:48
- 构建：commit `1ff8eaf`；versionName 0.1.0 / versionCode 1
- 设备：桌面环境（`adb devices` 无设备，实机验收待 S0-6）
- 前置：Git Bash `D:\Program Files\Git\bin\bash.exe`；`E03-APK-DevKit/tools` junction 指向 `D:\E03-APK-DevKit\tools`
- 步骤：清理 `dist/` 旧 APK → `bash scripts/test.sh` → `bash scripts/build.sh` → `bash scripts/verify.sh`
- 期望：退出码均为 0；生成唯一签名 APK；静态校验 `VERIFY PASS`
- 实际：
  - `test.sh` 退出码 0，`ALL L2 TESTS PASSED`（含新增 Json/Settings/TpmsConfigImporter/WidgetStateStore 共 40 用例）；
  - `build.sh` 退出码 0，生成 `dist/e03-app-0.1.0-1ff8eaf.apk`（87486 字节）；
  - `verify.sh` 退出码 0，输出 `VERIFY PASS`；
  - `dist/` 仅保留该 APK；md5 `2329df15f6fbbe63b219979d392c3fef`，sha256 `e561d018f7bc2e54bb36821aee457f31b44c387725b1c833702a2950aa55bf09`
- 证据文件：`build-output.txt`、`test-output.txt`、`verify-output.txt`、`badging.txt`、`permissions.txt`、`apksigner-verify.txt`
- 备注：本产物用于紧接着的实机验收（现场按 `docs/RUNBOOK.md` 4.2 执行，不改代码）；实机安装与运行证据待设备在线后补 `TC-S0-02` 等。
