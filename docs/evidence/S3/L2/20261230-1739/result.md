# 本地可测任务审计与补充 L2 证据（2026-12-30 17:39）

- 设备状态：`adb devices -l` 无设备（车机离线，L3/L4 全部待设备）
- 审计范围：`docs/TASKS.md` + `docs/STATUS.md`，确认当前没有仅靠桌面环境即可完成的新功能任务；其余待办（S2-5 真机绑定、S2-7 模拟协议联调、S2-8/S3-7 真机验收、S4 传感器、S5 自启/发布、Tag）均依赖车机或传感器。
- 可本地执行并补齐的测试：纯逻辑 L2 + 静态构建校验；重点为 I-016 新增的双形态尺寸判定尚未被 L2 覆盖、两套小工具布局共用 id 缺少本地一致性保护。

## 新增/调整

- 新增 `data/WidgetSizeResolver`（纯逻辑）：`isCompact(minW,minH,maxW,maxH)`，min 优先/缺失取 max/无有效值默认满高/高度 < 宽度判为半高；`WidgetRenderer.isCompact` 改为调用该纯逻辑（行为不变、可桌面测试）。
- 新增 `WidgetSizeResolverTests`（12 断言）：1×2 满高（405×519 / 120×160）、1×1 半高（405×250 / 120×80）、min 缺失回退 max、逐维回退、高=宽边界、无 options/非法/宽缺失默认满高。
- 新增 `WidgetLayoutConsistencyTests`（静态一致性）：
  - 1×2 `widget_tpms_fuel.xml` 与 1×1 `widget_tpms_fuel_compact.xml` 均包含 `WidgetRenderer` 绑定的全部 11 个 id 且两套 id 集合完全一致；
  - 两套布局仅使用 RemoteViews 支持控件（LinearLayout/TextView/ProgressBar/ImageView）；
  - `tpms_widget_info.xml` 满足 `minWidth=120dp/minHeight=160dp/minResizeWidth=120dp/minResizeHeight=80dp/resizeMode=vertical/widgetCategory=home_screen/updatePeriodMillis=0`。
- 未发现需修复的功能缺陷；`scripts/test.sh`/`build.sh`/`verify.sh` 均通过。

## 执行结果

```text
LogTests: 4 cases passed
CarRepositoryTests: 4 cases passed
FuelReaderTests: 5 cases passed
FreshnessTests: 9 assertions passed
DriveModeGuardTests: 13 cases passed
DriveLockPolicyTests: 65 assertions passed
IssGuardTests: 9 cases passed
JsonTests: 6 cases passed
SettingsTests: 9 cases passed
TpmsConfigImporterTests: 16 cases passed
TpmsImportPreviewTests: 97 assertions passed
UnitConverterTests: 22 assertions passed
WidgetStateStoreTests: 9 cases passed
WidgetStatusResolverTests: 28 assertions passed
WidgetSizeResolverTests: 12 assertions passed
WidgetPublishPolicyTests: 30 assertions passed
WidgetLayoutConsistencyTests: all checks passed
ALL L2 TESTS PASSED
构建完成：dist/e03-app-0.1.0-cd458e6.apk（120642 字节）
VERIFY PASS（权限白名单 7 项、无 INTERNET、无 AndroidX、无 lambda、v2/v3 签名、组件基线通过）
```

## 待设备（无本地替代）

- 真机 L3/L4：`TC-S0-04`、`TC-S2-03/06/07/08/09/10`、`TC-S2-01/02/04/04b/05/11/12`、`TC-S3-01~07`（含 I-016 3 满高/6 半高、长按调高切换、引导对话框）；
- 需真机/真实传感器：S2-5 验收、S2-7、S4、S5、Tag `v0.4.0`/`v1.0.0`。
