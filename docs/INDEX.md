# 文档索引（INDEX）

> AI 会话按任务加载，不要全量通读。根入口是 [AGENTS.md](../AGENTS.md)。

## 1. 必读（每次会话）

| 文档 | 用途 |
|---|---|
| [AGENTS.md](../AGENTS.md) | 入口、红线、工作流、DoD |
| [STATUS.md](STATUS.md) | 当前阶段/任务/阻塞/下一步 |
| [TASKS.md](TASKS.md) | 任务板与依赖 |
| 当前任务卡（`tasks/Sx.md`） | 允许修改的文件、验收、证据 |
| [CONTRACTS.md](CONTRACTS.md) 相关章节 | 冻结常量/接口/存储键 |
| 对应 `testcases/Sx.md` | 验收用例 |

## 2. 需求与设计（按需读取）

| 文档 | 何时读 |
|---|---|
| [需求规格说明书](E03-APK-需求规格说明书.md) | 需求歧义、验收标准、范围变化 |
| [开发设计文档](E03-APK-开发设计文档.md) | 架构/模块/状态机/构建细节 |
| [E03-APK-开发指南](../E03-APK-DevKit/docs/E03-APK-开发指南.md) | 平台事实、探针结论、避坑 |
| UI 设计稿 `../领克03 车机 UI 设计（小组件 + 主界面，可交互）.html` | 视觉与布局对照 |

常用锚点：

- 车控常量/信号：SDD 5.3、CONTRACTS 第 3 节
- 驾驶模式记忆：SDD 5.4、SRS FR-04
- ISS 守护：SDD 5.5、SRS FR-06
- 油量/续航：SDD 5.6、SRS FR-07
- TPMS/配对：SDD 5.7、SRS FR-08/FR-20
- 小工具：SDD 5.9、SRS FR-11
- 自启/保活：SDD 5.10、SRS FR-14/FR-15
- 构建/签名：SDD 第 11 节、RUNBOOK
- 阶段任务：SDD 第 14 节、TASKS

## 3. 开发协作

| 文档 | 用途 |
|---|---|
| [ENV.md](ENV.md) | 工具链、版本、环境恢复 |
| [RUNBOOK.md](RUNBOOK.md) | 构建、安装、授权、抓日志、真机测试 |
| [TESTPLAN.md](TESTPLAN.md) | 测试层级、证据规范、人工协作 |
| [TPMS-GUIDE.md](TPMS-GUIDE.md) | 传感器到位前的采集准备、记录模板与 S4/S2-5 交接 |
| [TRACEABILITY.md](TRACEABILITY.md) | 需求-任务-用例追踪 |
| [KNOWN-LIMITS.md](KNOWN-LIMITS.md) | 已验证不可用/禁止事项（负知识） |
| [ISSUES.md](ISSUES.md) | 缺陷与待决问题 |
| [evidence/README.md](evidence/README.md) | 证据目录与命名 |
| [templates/](templates/) | 任务卡、交接模板 |
| [ADR/](ADR/) | 架构决策记录 |

## 4. 按角色的阅读路径

| 场景 | 阅读顺序 |
|---|---|
| 开始新阶段 | AGENTS → STATUS → TASKS → 阶段任务卡 → 阶段测试用例 |
| 实现 S0 | AGENTS → STATUS → tasks/S0 → CONTRACTS → testcases/S0 |
| 实现 S1 | AGENTS → STATUS → tasks/S1 → CONTRACTS 车控/数据 → SDD 5.3/5.6 → testcases/S1 |
| 排查缺陷 | AGENTS → ISSUES → KNOWN-LIMITS → RUNBOOK → 相关模块设计 |
| 验收发布 | TESTPLAN → testcases/S5 → TRACEABILITY → RUNBOOK |
