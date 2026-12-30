# TC-S2-10 写入审计

- 结果：PARTIAL（驾驶模式与 ISS 写入审计 PASS；配对审计待 S2-4 配对 UI 实现）
- 执行者：AI（L3）
- 时间：2026-12-30 12:08–12:33（车机时间）
- 构建：`71ad6bb` ~ `617cde6`
- 设备：领克 E03（Android 10 / API 29），驻车
- 步骤：执行模式写入（手动/记忆恢复）、ISS 回写，检查审计日志字段
- 期望：日志含 before/target/accepted/after/耗时
- 实际：
  - 写入原始返回：`写入 func=570491136 target=570491139 两参 返回=true`、`写入 func=537002240 target=0 两参 返回=true`
  - 审计：`AUDIT func=570491136 before=570491138 target=570491139 accepted=true after=570491139 elapsedMs=1002`
  - 上下文：`AUDIT_CTX trigger=manual attempt=1 accepted=true`、`AUDIT_CTX trigger=connect attempt=1 accepted=true`
  - ISS 审计：`AUDIT func=537002240 before=1 target=0 accepted=true after=0 elapsedMs=1001`
  - 失败场景亦记录：`AUDIT ... after=1 elapsedMs=1004` + `ISS 写回失败 failCount=1 after=1`（I-013）
  - 覆盖 trigger：manual（手动切换）、connect（记忆恢复）
- 证据文件：`audit-log.txt`
- 备注：配对/导入类审计需在 S2-4 配对 UI 完成后补充（`TC-S2-04` 中配对写审计待实现）
