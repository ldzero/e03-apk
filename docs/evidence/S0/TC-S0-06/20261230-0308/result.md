# TC-S0-06 1280×720 布局

- 结果：PARTIAL（静态构建/布局校验通过；真机或模拟器截图与触控实测待设备，S0-6 补证）
- 执行者：AI（L1/L2/静态布局校验）
- 时间：2026-12-30 03:08
- 构建：versionName 0.1.0 / versionCode 1（父提交 `4ac9899` + S0-5 工作区）
- 设备：无已连接 ADB 设备（见 `adb-devices.txt`）
- 已执行步骤：
  - `bash scripts/build.sh` -> 成功
  - `bash scripts/verify.sh` -> `VERIFY PASS`（含无 lambda、无 AndroidX、签名、权限白名单）
  - `bash scripts/test.sh` -> `ALL L2 TESTS PASSED`
  - 静态布局校验（`layout-check.txt`）：4 个布局 XML 解析通过；`activity_main` 包含三列 `<include>`；`top_bar_height=64dp`、`nav_width=64dp`、`touch_target=48dp`；占位文案包含 `未连接/未运行/未配对/未知/--`；未发现伪造的胎压/车速/百分比/续航数值；含“车模占位”“未接入车控”标注
  - 尺寸核对（静态）：顶栏 64dp、左导航 64dp、三列权重 1.15/1/0.95、卡片内边距 16dp、栏间距 12dp；模式按钮 56dp、设置行 48dp、分段选择 48dp、胎压格 88dp、服务启动按钮 48dp、开关最小 48dp
  - `adb devices` -> 无设备
- 待设备在线后执行的 L3 步骤（S0-6 补证）：
  1. `adb install -r dist/e03-app-0.1.0-<sha>.apk`
  2. 1280×720 横屏启动 `MainActivity`，截图确认顶栏、左导航、三列内容无截断、无重叠
  3. 截图确认胎压/油量/车速/服务状态均为 `--`/未连接/未运行/未知，无伪造数据
  4. 核对可点击占位控件触控区 ≥48dp（必要时用 `uiautomator dump` 读取 bounds）
  5. `adb logcat` 确认无 `AndroidRuntime` 崩溃
- 证据文件：`build-output.txt`、`verify-output.txt`、`test-output.txt`、`layout-check.txt`、`adb-devices.txt`
- 备注：未将 L3 标为通过；无设备是当前唯一阻塞
