# AGENTS.md — AI 开发入口

本文件是 AI 编码代理的**唯一入口**。开始任何任务前先读本文件，再按第 1 节加载最少上下文。

## 0. 项目

- 项目：领克 E03 车机助手，包名 `com.lynkco.e03app`
- 平台：Android 10（API 29），1280×720 横屏，普通签名 APK
- 目标：驾驶模式记忆、ISS 守护、BLE TPMS 四轮、油量/续航、1×2 小工具、主界面、自启保活
- 约束：无 root、不改分区、无 platform 签名、无 `INTERNET`、不写车窗、不做默认悬浮窗
- 当前阶段与下一步：看 [docs/STATUS.md](docs/STATUS.md)

## 1. 每次会话的阅读顺序（≤5 份）

1. 本文件 `AGENTS.md`
2. `docs/STATUS.md`
3. 当前任务卡（`docs/tasks/Sx.md` 中对应小节）
4. `docs/CONTRACTS.md` 中与任务相关的章节
5. 对应测试用例（`docs/testcases/Sx.md`）

**不要**每次通读 SRS/SDD。只有任务卡明确要求，或契约冲突时，才按 `docs/INDEX.md` 的锚点读取相关章节。

## 2. 事实源优先级

`SRS > SDD > CONTRACTS > TASKS > 代码注释`

发生冲突时：**停止编码**，在 `docs/ISSUES.md` 记录冲突并向人确认。禁止自行选择一方继续。

## 3. 红线（违反即回滚）

- 不申请 `INTERNET`、不引入网络库、不上传任何数据
- 不 root、不 remount、不修改 `/system`、`/vendor`、`/product`
- 不使用 platform 签名、不卸载/替换 OEM 应用
- 不实现车窗写入、不做默认悬浮窗
- 驾驶模式写入只在车速 <1 km/h 时执行；ISS 守护只写 0
- 所有车控写入必须：用户开关、合法性校验、写前读、写后回读、冷却/限次
- 不伪造数据：不可用信号显示 `--`，正式包不得启用 Mock 胎压
- 不声称未验证的能力（TPMS 真实协议、低功耗策略、自启通道）
- 不提交 `*.jks`、密钥、`dist/`、`build/`

## 4. 任务工作流

1. 从 `docs/TASKS.md` 取**一个**任务；确认依赖已完成。
2. 读任务卡，确认允许修改的文件；超出范围先停下询问。
3. 最小实现，不做顺手重构、不新增无关功能。
4. 运行 `bash scripts/build.sh` 与 `bash scripts/verify.sh`（S0-2 之后可用）。
5. 运行该任务的 L1/L2 测试；需要实车的 L4 测试，按 `docs/RUNBOOK.md` 发起人工测试请求。
6. 更新 `docs/STATUS.md`、任务状态、`docs/ISSUES.md`、证据索引。
7. 一次提交只对应一个任务，提交信息用 `feat(模块): ...` / `fix(...)` / `test(...)`。

## 5. 完成定义（DoD）

- 代码可编译，`verify.sh` 通过（无 INTERNET、无 lambda、包名/SDK 正确）
- 任务卡列出的自动化用例通过
- 无新增红线问题
- 证据写入 `docs/evidence/`，路径记录在任务与 STATUS
- 文档/契约如有变化，已同步并说明原因
- 未执行的实车测试明确标为“待人工”，不得标通过

## 6. 必须停止并询问的情况

- 需要新增权限、依赖、系统能力
- 需要修改 `CONTRACTS.md` 中的常量/接口/Prefs 键/JSON 字段
- 需要实车、真实传感器、签名密钥、远程推送
- 需求/设计/契约冲突，或验收标准不明确
- 需要执行破坏性操作（卸载、清数据、重启、改写历史）
- 单个任务改动预计超过 1 个模块或 400 行

## 7. 测试分工

| 层级 | 执行者 | 内容 |
|---|---|---|
| L1 静态/构建 | AI | 编译、无 INTERNET、无 lambda、包名/SDK |
| L2 桌面 JVM | AI | 纯逻辑单测（换算、解析、状态机、过期） |
| L3 ADB 自动化 | AI | 安装、启动、权限、dumpsys、logcat、截图 |
| L4 实车人工 | 人 | 模式/ISS 真车读写、TPMS 真实传感器、重启自启、保活 |

AI 不得代替人执行 L4，也不得把 L4 标为通过。

## 8. 常用命令（S0-2 之后）

```bash
source E03-APK-DevKit/env.sh
bash scripts/build.sh
bash scripts/verify.sh
bash scripts/test.sh
bash scripts/install.sh
bash scripts/device-check.sh
```

详细环境与真机操作见 `docs/ENV.md`、`docs/RUNBOOK.md`。

## 9. 仓库布局

```text
app/                 正式 APK 源码（S0 创建）
scripts/             构建/安装/校验/采集脚本（S0 创建）
docs/                需求、设计、协作、测试、证据
E03-APK-DevKit/      只读资料包（tools 工具链与 extracted 车机提取文件均已入库）
dist/                构建产物（Git 忽略）
```

## 10. 交接协议

任务结束时更新 `docs/STATUS.md`：

- 当前阶段/任务、已完成、未完成
- 阻塞与待人工项
- 最近证据路径
- 下一步任务 ID
- 本次会话新增/变更的契约（如有）

详细模板见 `docs/templates/HANDOFF.md`。下一次会话只读本文件 + STATUS + 新任务卡即可继续。
