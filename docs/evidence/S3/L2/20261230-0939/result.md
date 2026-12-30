# S3-1 WidgetSnapshot / WidgetStateStore L2/L1

- 结果：PASS（仅 L1/L2；L3/L4 待设备）
- 执行者：AI
- 时间：2026-12-30 09:39
- 构建：`a706cd2` + 本次未提交改动（TyreState/WidgetSnapshot/WidgetStateStoreImpl）
- 设备：无（桌面 JVM）
- 前置：与 `docs/evidence/S2/L2/20261230-0939/` 同一次 `test.sh` / `build.sh` / `verify.sh` 运行

## 步骤

```bash
cd /d/data/test/e03-apk
bash scripts/test.sh
bash scripts/build.sh
bash scripts/verify.sh
```

## 实际输出（节选）

```text
WidgetStateStoreTests: 9 cases passed
ALL L2 TESTS PASSED
L2 用例通过
...
构建完成：/d/data/test/e03-apk/dist/e03-app-0.1.0-a706cd2.apk
...
VERIFY PASS
```

## 覆盖点（`WidgetStateStoreTests` 9 用例）

1. 空存储 `load` 返回空快照（v1、updatedAt 0、车速 NaN、油量 -1、四轮无数据）；
2. `updateVehicle` 写入 `widget_state_json`（L→mL、tankMl、时间戳、carConnected/speed）并可回读；
3. `updateTyres` 写入四轮并净化非法值（kpa 0/-128→-1、电量 150→-1、alarm 9→0）；
4. `markServiceAlive` 切换服务存活且不刷新数据时间；
5. 车况、胎压、心跳共存互不覆盖；
6. 损坏 JSON、版本不符、根节点非对象、缺少版本均回退空快照；
7. 解码容忍非法字段（类型不符回退默认、非法轮位忽略、压力/温度/电量哨兵）；
8. NaN 车速编码为 `null`，回读为 NaN；
9. 提交失败/读取异常/提交抛异常均不崩溃且不伪造数据。

## 未执行

- `TC-S3-03` 重启保留、`TC-S3-04` 过期样式、`TC-S3-05` 无数据展示：需 S3-2/S3-3 与真机；
- RemoteViews/AppWidgetManager 相关实现未开始。

## 备注

- `WidgetStateStore` 接口与 CONTRACTS 第 6 节一致；实现类为 `WidgetStateStoreImpl`，存储经 `KeyValueStore` 隔离，Android 侧后续用 SharedPreferences 适配。
- 过期判定（行驶 60s / 驻车 300s）未纳入本任务，留给 S3-5。
