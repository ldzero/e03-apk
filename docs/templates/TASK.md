# 任务卡模板（TASK）

```markdown
## Sx-yy 任务名称

- 状态：TODO | DOING | BLOCKED | DONE
- 依赖：Sx-yy, ...
- 目标：一句话，可验收。

### 上下文（只读）
- AGENTS.md
- docs/STATUS.md
- docs/CONTRACTS.md#章节
- docs/testcases/Sx.md#TC-Sx-yy

### 允许修改
- path/a.java
- path/b.xml

### 禁止
- 超范围文件、契约变更、新增依赖/权限

### 步骤
1. ...
2. ...

### 验收
- L1：`bash scripts/build.sh`、`bash scripts/verify.sh`
- L2：`...`
- L3/L4：...
- 证据：`docs/evidence/Sx/TC-Sx-yy/...`

### 停止条件
- 需要改契约/权限/依赖
- 需要实车/传感器/密钥
- 超过 1 个模块或 400 行
```
