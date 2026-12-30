# TC-S1-01 车控连接（修复提交干净构建复验）

- 结果：PASS
- 执行者：AI（L3）
- 时间：2026-12-30 11:41（车机时间）
- 构建：`4b529b4`（干净工作区，`dirty` 为未跟踪证据目录；APK `dist/e03-app-0.1.0-4b529b4.apk`，md5 `5a6be1f0d4057794b25786ce946bc271`）
- 设备：领克 E03（Android 10 / API 29），驻车、通电
- 前置：卸载旧包后全新安装；首次冷启动
- 步骤：`scripts/device-accept.sh dist/e03-app-0.1.0-4b529b4.apk build/device-accept/s0-s1-run3 --keep`
- 期望：连接成功；句柄获取；UI 显示已连接
- 实际：
  - 12 个采集步骤全部 `[OK]`（含安装、启动、崩溃、前台服务、车控日志、权限、日志导出）
  - `安装：Success`；`Status: ok`、`LaunchState: COLD`、`TotalTime: 477ms`
  - `车控连接成功 fn=CarFunctionImpl sensor=SensorImpl carInfo=CarInfo`（11:41:14.205）
  - `车控已连接`；`模式 变更: -1 -> 570491138`（舒适）；`ISS 变更: -1 -> 0`；`油箱容量=55.0L`
  - 截图显示 `已连接`、`服务运行中`、`当前模式 舒适`、`油量 22.0 L`、`续航 -- km`、`箱容 55.0 L`
  - 无 `FATAL EXCEPTION`，crash buffer 干净
- 证据文件：`env.txt`、`install.txt`、`start.txt`、`verify.txt`、`logcat-car.txt`、`shots/main-connected.png`
- 备注：修复前失败证据与修复后首轮证据见 `../20261230-1118/`
