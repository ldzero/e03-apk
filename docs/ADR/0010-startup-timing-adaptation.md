# 0010 启动时序适配：上电会话判定与用户选择采纳

- 日期：2026-12-30
- 状态：接受
- 关联：SRS FR-04 / FR-06（v1.6）、SDD 5.4 / 5.5 / 6.2、CONTRACTS §2/§6、ADR-0007

## 背景

实车启动时序与旧实现假设不同：ECU 约 1~2 秒启动并让仪表显示默认驾驶模式（舒适/经济，经济下 ISS 可能自动开启）；Android 车机启动耗时更长——冷启动实测 `sys.boot_completed=1` 约 17.4~17.5s、`finishUserUnlockedCompleted` 18.85s、Launcher resumed 约 19.9s、开机动画退出 25.26s、原厂三框 AppWidget 约 23~30s 才刷新完成（证据：`E03-APK-DevKit/extracted/dumps/dmesg.txt`、`logcat-full.txt`）。旧“启动保护窗口”从车控首次连接开始，实际已是 ECU 启动后约 18~24 秒，由此带来：

1. 窗口内把 ECU 默认值当唯一需要忽略的值，若用户在这段时间手动切换模式，可能被上次记忆覆盖或忽略；
2. S5 自启未实现，`CoreService` 可能在行程中途（用户手动打开应用）才启动；此时驻车判断通过就会用上次记忆覆盖用户本轮已选模式；
3. 同样原因，ISS 上电关闭可能把用户中途手动开启的 ISS 误当上电默认值而写回 0。

## 决策

1. **保护窗口基准**：窗口仍以车控首次连接为起点（覆盖 Android 启动后的信号就绪期），不假设能感知 ECU 上电瞬间；
2. **基线 + 用户优先**：窗口内首次合法模式记为 ECU 基线并忽略；若之后模式偏离基线，或首次合法读数即为运动模式（实测 ECU 默认只会是舒适/经济），视为用户手动选择：立即采纳为 `last_drive_mode` 并结束恢复，不覆盖；
3. **上电会话判定**：`CarSession` 用 `SystemClock.elapsedRealtime() < 120000ms` 判定上电会话；仅上电会话执行自动恢复与“上电关闭 ISS”；非上电会话（服务中途启动）跳过二者，只保留运行期模式跟随与后续模式变化触发的 ISS 守护；
4. `DriveModeController.onStartup` 增加 `boolean powerOnCycle` 参数；L2 通过传 `true/false` 覆盖两种会话。

## 影响

- `DriveModeGuard.onStartup(boolean)` 及基线/采纳逻辑更新；`CarSession.beginStartupSequence` 计算上电会话并仅在此时触发 ISS 上电检查；
- SRS/SDD/CONTRACTS 升至 v1.6；新增 L2 用例覆盖“中途启动不恢复”“上电首次运动采纳”“窗口内用户切换采纳并停止恢复”；
- 时间窗口 120 秒为工程启发值，覆盖开机风暴（106 项 `autostart="1"`）下的自启延迟；普通 APK 最早约在 19~25s 才能由系统绑定通道拉起，无法早于 Launcher 或缩短开机动画（见 KNOWN-LIMITS 第 7 节）。S5 自启通道启动 `CoreService` 时须通过 Intent 标记“开机触发”，使即使通道延迟超过 120 秒仍按上电会话处理；若后续获取到点火/ACC 信号应替换此启发。

## 被否决的方案

- 继续无条件在每次服务启动时恢复：行程中途打开应用会覆盖用户当前模式/ISS；
- 拉长窗口并整体忽略模式变化：会吞掉用户在 Android 启动 15 秒期间的真实选择；
- 依赖 ECU 默认值固定为舒适：实测可能是经济或舒适，且经济下会联动 ISS，不能写死。
