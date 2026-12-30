# S2-6 LockMaskView 行驶遮罩 L1 证据（L3/L4 待设备）

- 时间：2026-12-30 17:05
- 任务：S2-6 `LockMaskView` 实现并接入主界面（驾驶模式卡 + 设置卡），统一使用 `DriveLockPolicy`
- 设备：暂无 ADB 设备（`TC-S2-03` 行驶拒绝/遮罩待设备 L4）

## 变更

- 新增 `ui/LockMaskView.java`（自定义 `FrameLayout`）：
  - 半透明圆角遮罩（`bg_lock_mask.xml` + `lock_mask_bg`）+ 自绘锁图标（Canvas，无图片/网络资源）+ 两行文案；
  - `applyState(DriveLockPolicy.State)`：未锁定隐藏；锁定显示并写入 `state.title`/`state.subtitle`；可见时 `onInterceptTouchEvent`/`onTouchEvent` 一律消费触摸；
  - 文案不出现“P 挡”（文案来自 `DriveLockPolicy`：行驶中不可操作 / 停车后即可操作；无法确认驻车状态 / 停车后即可操作）。
- `activity_main.xml`：驾驶模式卡、设置卡分别包一层 `FrameLayout` 并叠放 `LockMaskView`（`lock_mask_drive_mode`、`lock_mask_settings`）；车辆状态只读卡不遮挡，保证行车中仍可查看胎压/油量/续航（SC-06）。
- `MainViewBinder`：`tick()` 调用 `updateLockMasks(snapshot)`，按 `DriveLockPolicy.resolve(speedKph)` 同步刷新两处遮罩；模式按钮点击预检查改用 `DriveLockPolicy.isLocked`（与遮罩/写入同源）；配对入口此前已使用 `DriveLockPolicy`。
- 未新增权限/依赖/组件；无 lambda。

## L1/L2 结果

```bash
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

```text
ALL L2 TESTS PASSED（DriveLockPolicyTests: 65 assertions passed）
构建完成：dist/e03-app-0.1.0-777b671.apk（116461 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名、组件基线通过）
```

## 待设备（L3/L4）

- `TC-S2-03`：车速 ≥1（含 1.0）时模式按钮/设置卡/配对入口被遮罩拦截，`notParked` 日志与无写入；
- 车速不可读（未连接/NaN）时遮罩显示“无法确认驻车状态 / 停车后即可操作”；
- 驻车（0~0.9）遮罩隐藏、各入口可操作；行车中车辆状态卡仍可见可读；
- 遮罩视觉/触控拦截/无 ANR 截图取证。
