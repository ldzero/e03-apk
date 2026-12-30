# UI / 小工具界面优化（主界面信息架构 + 小工具重排 + 视觉打磨）

- 结果：L1/L2 PASS；L3/L4 真机目检与交互待设备（当前 `adb devices` 无设备，截图为按布局 XML 1dp=1px 的离线等比例渲染，非真机 screencap）
- 执行者：AI
- 时间：2026-12-30 17:47
- 构建：versionName 0.1.0；`dist/e03-app-0.1.0-caa89b5.apk`（124738 字节，工作区含本次未提交改动）
- 设备：无（离线）
- 前置：用户确认范围“小工具重排 + 主界面信息架构 + 视觉打磨”
- 步骤：
  1. 依据 `activity_main.xml` / `card_*.xml` / `widget_*.xml` 离线渲染 1280×720 主界面与 400×520 / 400×250 小工具
  2. 按确认范围修改布局、自绘车模剪影、设置卡权限引导折叠、字阶与对比度令牌、小工具布局与单位绑定
  3. 运行 `scripts/test.sh`、`scripts/build.sh`、`scripts/verify.sh`
- 变更摘要：
  - 主界面三列权重 `1.15 / 1 / 0.95` → `0.95 / 1 / 1.15`（设置列最宽、车辆列次之，与内容量匹配）
  - 车辆状态卡：移除“车模占位”文案块，改用本地 `CarSilhouetteView`（纯 Canvas 俯视车身 + 地面光环，无图片/网络资源，不拦截触摸）；连接状态副标题保留在卡片底部
  - 设置卡：`PermissionCardView` 默认折叠（标题行“权限引导（x/5 已授权） + 展开/收起”，≥48dp 触控高度），展开后仍为 5 项完整引导；删除过时底注“静态骨架 · 未接入车控 / BLE”
  - 视觉令牌：`dim` 45%→58%，`dimmer` 28%→36%；字号阶梯 title 17 / section 15 / body 14 / caption 12 / value 26 / value_small 19 / nav 13sp；行驶遮罩标题 17 / 副标题 13sp
  - 小工具 1×2 满高：改为顶部品牌 20sp + `单位 · HH:mm` 15sp，中部四轮 2×2 卡片网格（`bg_surface_box`，压力 44sp + 每轮单位 15sp、轮位 15sp，行/列间距 12dp，权重填满槽位），底部燃油 20sp / 油量+续航 15sp / 10dp 进度条 / 状态 15sp
  - 小工具 1×1 半高：压力 24sp + 每轮单位 10sp，燃油 15sp，进度条 6dp，保持左 2×2 / 右油量状态横向布局
  - `WidgetRenderer` 新增四轮单位文本绑定（`widget_*_unit`，随设置单位 bar/psi/kPa 与过期灰显值同色规则）；`WidgetLayoutConsistencyTests` 将四个单位 id 纳入必需 id
- 期望：主界面 1280×720 无截断、层级更清晰；小工具满高/半高紧凑一致、单位清晰；L1/L2 全通过
- 实际：
  - `scripts/test.sh`：ALL L2 TESTS PASSED（含 `WidgetLayoutConsistencyTests` 新增 unit id 校验）
  - `scripts/build.sh`：构建成功，`dist/e03-app-0.1.0-caa89b5.apk`
  - `scripts/verify.sh`：VERIFY PASS（无 INTERNET、无 AndroidX、无 invokedynamic、唯一 receiver、签名校验通过、124738 字节）
  - 离线渲染目检：主界面三列完整、设置列一屏内可见至“核心服务”，权限引导折叠为单行；小工具满高 2×2 卡片占满槽位，半高无溢出
- 证据文件：`main.png`、`main-settings-bottom.png`、`main-driving-lock.png`、`widget-full.png`、`widget-full-stale.png`、`widget-compact.png`、`widget-compact-stale.png`（离线渲染图，不替代真机截图）
- 备注 / 待人工：
  - 车机在线后需真机 `screencap` 复核 `CarSilhouetteView` 实际绘制效果、设置卡折叠点击与滚动、行车遮罩文案
  - 小工具 1×2/1×1 需真机目检（`TC-S3-07`）与长按调高后的布局切换（`TC-S3-01/03`）
  - 离线渲染仅覆盖静态数据态，动态刷新/过期切换以 L3/L4 为准
