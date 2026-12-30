# 运行手册（RUNBOOK）

> 构建、安装、授权、抓日志、真机测试与故障恢复。命令在仓库根目录 Git Bash 执行。

## 1. 构建

```bash
source E03-APK-DevKit/env.sh
bash scripts/build.sh          # S0-2 之后可用
bash scripts/verify.sh
bash scripts/test.sh           # L2 桌面 JVM 用例
ls -l dist/
```

若脚本尚不存在，说明还在 S0-1，先完成任务卡 `S0-2`。

## 2. 安装与启动

```bash
bash scripts/install.sh
# 或
adb install -r dist/e03-app-*.apk
adb shell am start -n com.lynkco.e03app/.MainActivity
```

覆盖安装使用同一签名；换签名需先卸载（会丢设置与绑定）。

## 3. 权限与自启（真机）

```bash
# BLE/定位运行时权限（按提示授权；也可 ADB）
adb shell pm grant com.lynkco.e03app android.permission.ACCESS_FINE_LOCATION
adb shell pm grant com.lynkco.e03app android.permission.ACCESS_COARSE_LOCATION
adb shell cmd bluetooth_manager enable

# 通知使用权（组件名以 Manifest 为准）
adb shell cmd notification allow_listener com.lynkco.e03app/.boot.BootNotificationListener

# 无障碍（组件名以 Manifest 为准；测试后建议关闭）
adb shell settings put secure enabled_accessibility_services \
  com.lynkco.e03app/com.lynkco.e03app.boot.BootAccessibilityService
adb shell settings put secure accessibility_enabled 1

# 电池白名单
adb shell dumpsys deviceidle whitelist +com.lynkco.e03app
```

> 以上是测试辅助命令；正式使用应引导用户在系统设置中授权。

## 4. 日志与证据

```bash
adb logcat -c
adb logcat -v time | grep -E "E03|AndroidRuntime|lynkco"
adb shell dumpsys activity services com.lynkco.e03app
adb shell dumpsys appwidget | grep -i lynkco
adb shell dumpsys deviceidle whitelist | grep lynkco
adb exec-out screencap -p > evidence.png
adb pull /sdcard/Android/data/com.lynkco.e03app/files ./captures
```

证据目录与命名见 `docs/evidence/README.md`。

## 4.1 一次性真机验收采集（批量 L3）

设备只在特定时机可用时，用一条命令跑完 S0/S1 的全部待补采集，避免多轮往返：

```bash
bash scripts/build.sh                                   # 先出 APK
bash scripts/device-accept.sh                           # 默认取 dist/ 最新 APK
bash scripts/device-accept.sh dist/e03-app-0.1.0.apk build/device-accept/run1 --keep
E03_STALE_SECONDS=140 bash scripts/device-accept.sh     # 额外采集 120s 过期降级态
```

- 采集内容：环境基线、安装、启动、崩溃检查、前台服务与通知、车控只读日志、权限状态、日志导出、卸载与残留；
- `--keep`：跳过卸载与残留检查，便于接着做人工 L4；
- `E03_SETTLE_SECONDS`（默认 8）：启动/服务后的静置秒数；
- `E03_STALE_SECONDS`（默认 0）：大于 0 时额外静置并截降级图，需人先在设备上停服务或断开车控；
- 输出：`build/device-accept/<时间>/`，含 `summary.md`（步骤结果 + 用例映射）；
- 脚本只采集，不判定 PASS/FAIL；审阅后按 `docs/evidence/README.md` 把文件归档到 `docs/evidence/Sx/TC-Sx-yy/<时间>/` 并写 `result.md`，未执行的用例标 `BLOCKED`。


## 5. 真机测试（L4，人工）

前置：

- 车辆驻车、车速 0；发动机熄火/启动两种状态各测一次；
- 真实 TPMS 已装车并记录 MAC；
- 手机/ADB 可用，日志开始采集。

安全规则：

- 不做行驶中的车窗、驾驶模式、启停写入测试；
- 驾驶模式写入只在 P 挡/驻车（本项目以车速<1 判定）；
- 不修改系统分区、不 root；
- 测试失败先抓日志与 dumpsys，不反复重启。

人工测试回传格式：

```text
用例：TC-S2-04
前置：驻车，ISS 初始关
步骤：切经济→舒适→运动
结果：PASS/FAIL
证据：docs/evidence/S2/TC-S2-04/20261229-1530/{logcat.txt,screenshot.png}
备注：
```

## 6. 重启/恢复

```bash
adb reboot
adb shell dumpsys activity services com.lynkco.e03app
adb shell dumpsys appwidget | grep -i lynkco
```

若应用导致桌面异常：

```bash
adb shell am force-stop com.lynkco.e03app
adb uninstall com.lynkco.e03app
```

## 7. 卸载清理

```bash
adb uninstall com.lynkco.e03app
adb shell dumpsys activity services com.lynkco.e03app
adb shell cmd notification list_listeners | grep lynkco
```

确认无残留服务、通知、无障碍占用。

## 8. 推送与远端

- 当前未推送；首次推送由人执行 `git push -u origin main`。
- 推送前确认没有密钥/大文件：
  `git status --short`、`git diff --cached --stat`。
- 推送失败不要反复全量重试；检查网络或改用更小历史（见 SDD 12.3）。

## 9. 常见故障

| 现象 | 排查 |
|---|---|
| 构建找不到 javac/aapt2 | `source E03-APK-DevKit/env.sh`；检查 tools 是否恢复 |
| `dx` 报 invokedynamic | 代码用了 lambda/方法引用，改匿名类 |
| APK 安装失败 | 签名不一致 → 卸载；SDK/包名检查 |
| 车控连接失败 | 看 AdaptAPI 日志、重连；确认不是 system 权限假设 |
| 小工具不刷新 | 看 `dumpsys appwidget`、服务是否存活、缓存时间 |
| 服务被杀 | 前台服务/通知/白名单/自启通道逐项检查 |
