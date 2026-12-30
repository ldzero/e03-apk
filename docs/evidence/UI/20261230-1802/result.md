# UI / 小工具第二轮重排（去左侧导航 + 按第一性原理放大字号）

- 结果：L1/L2 PASS；L3/L4 真机目检与交互待设备（当前 `adb devices` 无设备，截图为按布局 XML 1dp=1px 的离线等比例渲染，非真机 screencap）
- 执行者：AI
- 时间：2026-12-30 18:02
- 构建：versionName 0.1.0；`dist/e03-app-0.1.0-7d2fc9a.apk`（124738 字节，工作区含本次未提交改动）
- 设备：无（离线）
- 前置：用户反馈“文字太小不便于观察，按第一性原理重新设计；左侧功能菜单不能使用，建议取消”
- 步骤：
  1. 以“车机 50~70cm 观看距离优先识别关键数值”为原则重建字号阶梯与间距
  2. 移除左侧静态导航（无交互/无页面切换），内容区扩为全宽三列
  3. 放大主界面与小工具全部关键文字，更新离线渲染图目检
  4. 运行 `scripts/test.sh`、`scripts/build.sh`、`scripts/verify.sh`
- 变更摘要：
  - 左侧静态导航取消（`activity_main.xml` 移除 nav 区块，同步删除 `nav_*` 字符串、`nav_width/nav_item_*/text_nav` 尺寸、`Nav/NavActive` 样式）；内容区全宽三列，权重 `1.05 / 1 / 1.05`（车辆 / 驾驶模式 / 设置）
  - 字号阶梯重建：caption 13 / body 15 / section 16 / title 18 / status 15 / button 19 / mode 34 / value 40 / value_small 24sp
  - 顶栏：品牌 20sp，状态胶囊高 44dp、文字 15sp、圆点 10dp
  - 车辆状态卡：胎压格 104dp、胎压值 40sp + 单位 13sp、轮位/温度 13sp；油量/续航主值 24sp condensed，油量条 12dp；车模剪影框最小 160dp
  - 驾驶模式卡：当前模式 34sp、启停 24sp、三模式按钮 76dp/19sp、设置行最小 56dp、车速 24sp
  - 设置卡：分段 52dp、配对/阈值行 56dp、油箱值 24sp（minWidth 64dp）；`PermissionCardView` 标题 16 / 开关 13 / 名称 15 / 状态 13 / 按钮 13（minWidth 88dp）/ 用途与手动路径 13sp
  - 行驶遮罩：锁图标 44dp、标题 20sp、副标题 15sp
  - 小工具 1×2 满高：品牌 22sp + `单位 · HH:mm` 17sp；胎压卡片内边距 16dp，轮位 17sp、压力 52sp + 每轮单位 17sp；燃油 24sp、油量/续航 17sp、进度条 12dp、状态 17sp
  - 小工具 1×1 半高：品牌 15sp + 时间 12sp；左右权重 1:1；压力 29sp + 单位 12sp、轮位 13sp；燃油 18sp、油量/续航 13sp、状态 13sp、进度条 8dp
- 期望：去掉冗余导航后主界面信息区更宽；关键数值（胎压/模式/油量/车速）在车机距离下可一眼读取；小工具满高/半高文字清晰、不溢出
- 实际：
  - `scripts/test.sh`：ALL L2 TESTS PASSED
  - `scripts/build.sh`：构建成功，`dist/e03-app-0.1.0-7d2fc9a.apk`
  - `scripts/verify.sh`：VERIFY PASS（无 INTERNET、无 AndroidX、无 invokedynamic、唯一 receiver、签名校验通过、124738 字节）
  - 离线渲染目检：主界面无导航后三列完整（车辆 412px / 驾驶 392px / 设置 412px），车辆卡胎压/油量与设置卡权限折叠到“核心服务”均在首屏；小工具满高 52sp、半高 29sp 无溢出
- 证据文件：`main.png`、`main-settings-bottom.png`、`main-driving-lock.png`、`widget-full.png`、`widget-full-stale.png`、`widget-compact.png`、`widget-compact-stale.png`（离线渲染图，不替代真机截图）；展开态预览另见 `dist/ui-preview/main-settings-expanded.png`
- 备注 / 待人工：
  - 车机在线后真机 `screencap` 复核实际字号观感、三列/设置卡滚动、权限面板展开与点击、行车遮罩
  - 小工具 1×2/1×1 真机目检与长按调高切换（`TC-S3-01/03/07`）
  - 文档同步：SRS 9.2/9.3/FR-12（取消左侧导航）、SDD 5.1.1/10.1/10.2/10.4/10.5、testcases/S0 TC-S0-06
