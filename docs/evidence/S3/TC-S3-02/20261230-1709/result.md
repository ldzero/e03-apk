# S3-4 WidgetPublisher 服务推送接线 L1/L2 证据（L3/L4 待设备）

- 时间：2026-12-30 17:09
- 任务：S3-4 `WidgetPublisher` 接线（`CarSession`/`CoreService` 数据 → 缓存 → 节流 → 渲染推送）
- 设备：暂无 ADB 设备（`TC-S3-02` 1~5 秒刷新、`TC-S3-04/05` 过期/空态待设备）

## 变更

- 新增 `core/WidgetPublisher.java`：
  - `onVehicleState(vehicle, fuelReading)`：合并 `VehicleSnapshot.withFuel(...)`，主线程按 `WidgetPublishPolicy.onVehicleChanged(now, fuelL)` 决策（首次立即；油量变化 `>0.5L` 立即；否则 30s）；连接状态变化或油量由未知变为已知时立即推送并用 `markPublished` 同步节流基准；允许推送时写 `WidgetStateStore.updateVehicle` 并刷新；
  - `onTyresChanged(tyres)`：按 `WidgetPublishPolicy.onTyreChanged(now)`（1000ms 节流）写 `updateTyres` 并刷新（入口留待 S4/S2-7 真机胎压接入）；
  - `onServiceAlive(alive)`：写 `markServiceAlive` 并立即刷新（服务停止显示“服务未运行”）；
  - `renderAndPush(now)`：仅当存在 AppWidget 实例时读缓存、按设置单位构建 `WidgetRenderer` 并 `updateAppWidget`；异常仅记录不崩溃。
- `WidgetPublishPolicy` 增加 `markPublished(nowMs, fuelL)`（外部强制推送后同步节流时间与油量基准，避免随后 30s 内真实油量变化被误抑制）；`WidgetPublishPolicyTests` 增加 3 断言（30 断言通过）。
- `CarSession` 接线：构造持有 `WidgetPublisher`；`start()`/`stop()` 调用 `onServiceAlive(true/false)`；`repositoryListener.handleSnapshot` 与 1s 油量刷新后调用 `onVehicleState(repository.getSnapshot(), fuelReader.getReading())`。
- 未新增权限/依赖/组件；无 lambda；主线程渲染，缓存读写走 `WidgetStateStoreImpl`。

## L1/L2 结果

```bash
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

```text
WidgetPublishPolicyTests: 30 assertions passed（其余 L2 同前，ALL L2 TESTS PASSED）
构建完成：dist/e03-app-0.1.0-630b9f8.apk（116461 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名、组件基线通过）
```

## 待设备（L3/L4）

- 添加小工具并启动服务：首次数据立即刷新，之后油量稳定时 ≤30s/次、变化 >0.5L 立即刷新（`TC-S3-02`）；
- 停止服务：状态行“服务未运行”灰显；无缓存/未配对显示 `--`（`TC-S3-04/05`）；
- 胎压 1000ms 节流推送待 S4/S2-7 真机胎压接入后验证；
- 无 ANR、`dumpsys appwidget` 实例更新可见。
