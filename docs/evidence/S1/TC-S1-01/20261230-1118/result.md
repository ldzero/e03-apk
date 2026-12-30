# TC-S1-01 车控连接

- 结果：PASS（修复后）
- 执行者：AI（L3）+ AI 观察实车车控读数（L4 只读）
- 时间：2026-12-30 11:18（首次失败）→ 11:23（修复后通过）
- 构建：versionName 0.1.0；首次 `5ab4746`（dirty_files=0），修复后 `5ab4746` + `AdaptApiClient` Looper 修复（dirty_files=1）
- 设备：领克 E03（Android 10 / API 29），驻车、通电
- 前置：应用启动并自动拉起核心服务；车机通电
- 步骤：
  1. 首轮运行 `scripts/device-accept.sh --keep`，观察 `E03/CAR` 日志与主界面
  2. 发现连接失败后按探针 v9 结论修复：`AdaptApiClient.attemptConnect()` 在无 Looper 的 `e03-car` 线程调用 `Car.create()` 前 `Looper.prepare()`
  3. 重新构建安装，复跑同样采集
- 期望：连接成功；句柄获取；UI 显示已连接
- 实际：
  - 首轮（FAIL，见 `before-fix-car.txt`、`shots/before-fix-main.png`）：每次重试均抛出
    `RuntimeException: Can't create handler inside thread Thread[e03-car,5,main] that has not called Looper.prepare()`，
    退避重试 1s→2s→4s→8s→16s→30s 正常；UI 显示“读取失败/未连接”，无数据
  - 修复后（PASS，见 `after-fix-car.txt`、`shots/after-fix-main.png`）：
    - `Car.create() = com.ecarx.xui.adaptapi.Car.CarImpl`
    - `连接回调 onConnected`、`registerConnectWatcher 成功`、`registerFunctionValueWatcher 成功`
    - `车控连接成功 fn=CarFunctionImpl sensor=SensorImpl carInfo=CarInfo`（11:23:17.892）
    - 500ms 轮询读到驾驶模式（舒适 `570491138`）、ISS=1、车速 0、总里程/油量/续航；顶栏与车辆卡片显示“已连接”
    - 无崩溃、进程稳定
- 证据文件：`before-fix-car.txt`、`after-fix-car.txt`、`shots/before-fix-main.png`、`shots/after-fix-main.png`、`env.txt`
- 备注：
  - 缺陷登记为 ISSUES I-011（P0，已修复）；修复文件 `app/src/main/java/com/lynkco/e03app/car/AdaptApiClient.java`
  - 首轮连接失败期间的退避重连日志（1s/2s/4s/8s/16s/30s 上限）同时作为 TC-S1-02 退避策略证据
