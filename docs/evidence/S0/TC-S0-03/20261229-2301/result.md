# TC-S0-03 静态红线

- 结果：PASS
- 执行者：AI
- 时间：2026-12-29 23:01
- 构建：versionName 0.1.0 / versionCode 1
- 设备：桌面构建环境
- 前置：S0-2 `scripts/verify.sh` 已创建
- 步骤：`bash scripts/verify.sh dist/e03-app-0.1.0-695722b.apk`
- 期望：无 `INTERNET`；权限仅白名单；无 `androidx.`；无 `invokedynamic`/lambda；签名通过；包名/SDK 正确；Manifest 无 receiver/process
- 实际：`VERIFY PASS`，详见 `verify-output.txt`、`permissions.txt`
- 证据文件：`verify-output.txt`、`permissions.txt`、`badging.txt`、`apksigner-verify.txt`
- 备注：S0-1 手动静态检查见 `TC-S0-03/20261229-2259/`
