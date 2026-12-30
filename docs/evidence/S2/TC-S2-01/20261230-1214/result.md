# TC-S2-01 驾驶模式记忆

- 结果：PASS
- 执行者：人（车机重启、手动切换）+ AI（L3 驱动/日志/截图）
- 时间：2026-12-30 12:12–12:23（车机时间）
- 构建：versionName 0.1.0；`71ad6bb`+工作区 S2 UI 接入（后续提交 `6c03537`、`617cde6`；最终重建 `dist/e03-app-0.1.0-617cde6.apk`，md5 `f2c9b8fb0354156c0cdda1563ca143ef`）
- 设备：领克 E03（Android 10 / API 29），驻车、车速 0 km/h
- 前置：驾驶模式记忆=开；ISS 守护=开；当前模式舒适
- 步骤与结果：
  1. **开启记忆并设置目标=运动**：点击“驾驶模式记忆”开关（日志 `目标模式更新: 570491138` → `模式记忆开关: true`），再点击“运动”按钮：`写入 func=570491136 target=570491139 两参 返回=true`；`AUDIT before=570491138 target=570491139 accepted=true after=570491139 elapsedMs=1002`；`AUDIT_CTX trigger=manual`；`模式写入成功`；`目标模式更新: 570491139`；界面“当前模式 运动”
  2. **重启车机（adb reboot，已获负责人授权）**：开机后因 S5 自启未实现，手动打开应用；界面显示 `当前模式 运动`（`reboot-observed-sport.png`）
  3. **连接恢复写入复测（等价重启后恢复）**：`force-stop` 应用后由人在车机原生界面把模式切到舒适，再启动应用（新进程读取持久化 `target=570491139`）：
     - `CarSession start memory=true target=570491139 issGuard=true`
     - `车控连接成功`；`模式记忆恢复可用 state=1`
     - `模式 变更: -1 -> 570491138`（当前舒适）
     - `写入 func=570491136 target=570491139 两参 返回=true`
     - `AUDIT func=570491136 before=570491138 target=570491139 accepted=true after=570491139 elapsedMs=1003`
     - `AUDIT_CTX trigger=connect attempt=1 accepted=true`
     - `模式写入成功: 570491138 -> 570491139`
     - 界面 `当前模式 运动`
- 期望：自动恢复运动；回读一致；审计完整
- 实际：满足；自动恢复写入发生在连接后约 1.1s（1s 延时回读），回读一致
- 证据文件：`setup-log.txt`、`connect-restore-log.txt`、`connect-restore-ui.txt`、`reboot-observed-sport.png`
- 备注：
  - 真实重启后的首次自动恢复日志因系统恢复任务/缓冲区滚动未留存，已用“重启后界面为运动”+“应用重启后连接自动恢复写入”完整审计闭环
  - 重启后应用不会自启动（S5 自启任务未实现），需人工打开应用触发 `evaluate("connect")`
