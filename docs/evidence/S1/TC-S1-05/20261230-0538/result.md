# TC-S1-05 / TC-S1-06 油量与续航

- 结果：PARTIAL（L1/L2 通过；L3 截图与 L4 实车数据待设备）
- 执行者：AI
- 时间：2026-12-30 05:38
- 父提交：`195830d`
- 已执行：
  - `bash scripts/build.sh` -> 成功
  - `bash scripts/verify.sh` -> `VERIFY PASS`
  - `bash scripts/test.sh` -> `LogTests 4 + CarRepositoryTests 3 + FuelReaderTests 4`，`ALL L2 TESTS PASSED`
- L2 覆盖：
  - mL→L（22000 -> 22.0L）、非法负值 -> NaN
  - 油箱容量优先 ICarInfo 55000mL -> 55L；不可用回退配置 60L；配置非法兜底 55L
  - 油量百分比 22/55 -> 40%；容量 60L 时约 36.7%
  - 续航 0 且油量 >5L -> 不可用 `-1`；低油量（2L）时续航 0 可显示 0
  - 读取失败保留上次有效油量/续航/总里程及各自时间戳，不填 0；断连标记“未连接”并保留旧值
  - 容量量纲按 CONTRACTS：ICarInfo 为 mL，未修改契约
- 待设备补证（L3/L4）：真车油量/续航/容量读取、仪表差异、续航 0 场景截图。
- 证据文件：`build-output.txt`、`verify-output.txt`、`test-output.txt`
