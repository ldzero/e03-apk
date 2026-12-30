# 追踪矩阵（TRACEABILITY）

> 需求 → 模块 → 任务 → 测试 → 状态。任务完成时更新状态。
> 最后更新：2026-12-30（S2-1/S2-2/S2-4 Importer/S2-6 逻辑侧/S3-1 代码与 L2 完成；L3/L4 待设备）

## 功能需求

| 需求 | 模块 | 任务 | 测试 | 状态 |
|---|---|---|---|---|
| FR-01 安装启动 | M-16/M-01 | S0-1/S0-2 | TC-S0-02 | PARTIAL |
| FR-02 车控连接 | M-03 | S1-1 | TC-S1-01/02 | PARTIAL |
| FR-03 模式读取 | M-03/04 | S1-2 | TC-S1-03 | PARTIAL |
| FR-04 模式记忆 | M-05 | S2-1 | TC-S2-01/02/03 | PARTIAL |
| FR-05 ISS 读取 | M-03/04 | S1-2 | TC-S1-04 | PARTIAL |
| FR-06 ISS 守护 | M-06 | S2-2 | TC-S2-04/05 | PARTIAL |
| FR-07 油量续航 | M-07 | S1-3 | TC-S1-05/06 | PARTIAL |
| FR-08 扫描匹配 | M-08 | S2-4/5 | TC-S2-06~09 | PARTIAL |
| FR-09 TPMS 连接解析 | M-08/09 | S4 | TC-S4-01~06 | TODO |
| FR-10 告警过期 | M-10/01 | S1-6/S4 | TC-S1-08、TC-S4-04 | PARTIAL |
| FR-11 小工具 | M-11 | S3 | TC-S3-01~07 | PARTIAL |
| FR-12 主界面 | M-01 | S0-5/S1-4/S1-6 | TC-S0-06、TC-S1-09、TC-S1-08 | PARTIAL |
| FR-13 权限引导 | M-15 | S1-5 | TC-S1-07 | PARTIAL |
| FR-14 自启动 | M-12 | S5 | TC-S5-01~03 | TODO |
| FR-15 保活心跳 | M-02 | S5 | TC-S5-04/05 | TODO |
| FR-16 日志诊断 | M-13 | S0-3 | TC-S0-04 | PARTIAL |
| FR-17 设置持久化 | M-10 | S0-1/S1/S2 | TC-S2-06、TC-S3-03 | PARTIAL |
| FR-18 卸载清理 | M-02 | S5 | TC-S5-06 | TODO |
| FR-19 关于诊断 | M-01/13 | S5 | TC-S5-07 | TODO |
| FR-20 快速/手动配对 | M-01/08 | S2-4/5 | TC-S2-06~09 | PARTIAL |

## 非功能需求

| 需求 | 模块 | 任务 | 测试 | 状态 |
|---|---|---|---|---|
| NFR-01 兼容性 | M-16 | S0-1/2 | TC-S0-02、TC-S0-06 | PARTIAL |
| NFR-02 安全合规 | 全局 | S0/S2 | TC-S0-03、TC-S2-04 | PARTIAL |
| NFR-03 性能资源 | M-01/02 | S1/S3 | TC-S1-09、TC-S3-02 | TODO |
| NFR-04 可靠性 | M-02/08 | S1/S5 | TC-S1-02、TC-S5-04 | TODO |
| NFR-05 可维护性 | 全局 | 全阶段 | 代码评审 | TODO |
| NFR-06 可测试性 | 全局 | S0-3 起 | 各 L2 用例 | PARTIAL |
| NFR-07 构建可复现 | M-16 | S0-2 | TC-S0-01 | DONE |
| NFR-08 隐私 | M-13 | S0-3 | TC-S0-03/04 | PARTIAL |
| NFR-09 安装体验 | M-16 | S0 | TC-S0-02 | TODO |
| NFR-10 低功耗（待定） | M-08 | S4 后 | TC-S4-04（部分） | TODO |

## 阶段门禁

| 阶段 | 门禁 | 状态 |
|---|---|---|
| S0 | 构建/安装/服务/日志/布局/卸载 | TODO |
| S1 | 车控/模式/ISS/油量/权限/降级 | PARTIAL |
| S2 | 记忆/守护/配对/驻车锁定 | TODO |
| S3 | 小工具添加/刷新/重启/过期 | TODO |
| S4 | 真实 TPMS 四路闭环 | TODO |
| S5 | 三通道自启/保活/全量验收 | TODO |

## 更新规则

1. 任务开始：状态改 `DOING`；
2. 用例通过：对应需求状态改 `DONE`（部分通过写 `PARTIAL`）；
3. 需求变更：同步 SRS/SDD/本表；
4. 未执行 L4：不得标 `DONE`。
