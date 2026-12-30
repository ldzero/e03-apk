# 开发环境（ENV）

> 目标：任意一台 Windows 机器 + 本仓库 + 离线工具链即可构建。禁止依赖 Gradle、Android Studio、外网依赖。

## 1. 已验证环境

| 项 | 版本/路径 | 说明 |
|---|---|---|
| OS | Windows + Git Bash | 命令均在 Git Bash 下执行 |
| JDK | 24.0.2，`E03-APK-DevKit/tools/jdk` | 使用 `javac --release 8` |
| Android build-tools | 29.0.3（aapt2 2.19），`E03-APK-DevKit/tools/android-sdk/build-tools/android-10` | 含 dx.jar、zipalign、apksigner |
| android.jar | API 29，`E03-APK-DevKit/tools/android-sdk/platforms/android-10/android.jar` | compileOnly |
| ecarx.adaptapi.jar | `E03-APK-DevKit/extracted/framework/ecarx.adaptapi.jar` | compileOnly，车控接口 |
| adb | 37.0.3 | 真机调试 |
| Python | 3.10.10（`python`） | 校验/注入脚本 |
| Git | 2.31+ | 版本管理 |

实际路径以 `E03-APK-DevKit/env.sh` 导出的变量为准：

```bash
source E03-APK-DevKit/env.sh
echo "$E03_JAVA_BIN"
echo "$E03_BUILD_TOOLS"
echo "$E03_ANDROID_JAR"
```

`ecarx.adaptapi.jar` 未由 `env.sh` 导出，构建脚本按上表路径直接引用。

## 2. 工具链不在 Git 中

`E03-APK-DevKit/tools/` 约 306MB，已从 Git 排除，磁盘保留。异地 clone 后必须单独恢复：

- 从原机器复制整个 `E03-APK-DevKit/tools/`；
- 或使用团队离线压缩包解压到同一路径；
- 恢复后执行第 3 节检查。

> 不要把 tools 重新加入 Git；如确需远程完整复现，先与负责人确认（ADR-0006）。

## 3. 自检命令

```bash
source E03-APK-DevKit/env.sh
"$E03_JAVA_BIN/javac" -version
"$E03_BUILD_TOOLS/aapt2.exe" version
"$E03_ADB" version
python --version
```

期望：javac 24.x、aapt2 2.19、adb 37.x、Python 3.10.x。

## 4. 已知环境问题

| 问题 | 处理 |
|---|---|
| `python3` 指向 WindowsApps 3.14 | 使用 `python`（3.10）；env.sh 已优先回退 |
| `env.sh` 里 Python38 路径不存在 | 正常，使用 `python` 即可 |
| 路径含空格/中文 | 构建目录必须纯 ASCII，仓库路径当前为 `D:\test\E03-APK-DevKit` |
| `tools/` 缺失 | 按第 2 节恢复，不要尝试联网下载 |
| 本机 tools 不在仓库内 | 实际位于 `D:\E03-APK-DevKit\tools`；仓库内用目录 junction `E03-APK-DevKit/tools` 指向它（已 gitignore），`env.sh` 相对路径即可生效 |
| Git Bash 不在 PATH | 直接调用 `D:\Program Files\Git\bin\bash.exe -lc '...'` |
| `adb devices` 为空 | 检查 USB 调试、车机授权、驱动 |
| 车机重启后 ADB 调试自动关闭（ADB 无法常驻） | 日志 `dmesg.txt:858` 显示 init 启动把 `persist.sys.usb.config` 从 `adb` 覆盖为 `host`，普通 APK 无法保证常驻，且红线不允许 root/改系统分区（I-014）。每次重启后需人工重新打开 ADB 调试；下次在线可尝试 `adb shell settings put global adb_enabled 1` 后 `adb reboot` 验证，若仍被覆盖则记录为平台限制 |

## 5. 构建与签名

- 构建命令：`bash scripts/build.sh`（S0-2 创建）
- 校验命令：`bash scripts/verify.sh`
- L2 用例：`bash scripts/test.sh`（S0-2 创建）
- 输出：`dist/e03-app-<version>-<shortsha>.apk`
- 调试签名：`build/debug.jks`（本地生成，Git 忽略）
- 发布签名：`%USERPROFILE%\.e03-keys\e03-release.jks`，密码由人通过环境变量提供
- **AI 不接触发布密钥**；签名失败按 RUNBOOK 请人处理

## 6. Git

```bash
git config user.name "E03 Dev"
git config user.email "1203729984@qq.com"
git remote -v   # origin https://github.com/ldzero/e03-apk.git
```

- 当前远程未推送；需要时由人执行 `git push -u origin main`
- 分支：`main`、`feature/sx-*`、`fix/*`
- 不提交 `dist/`、`build/`、`*.jks`、日志、缓存

## 7. 离线原则

- 不新增 Maven/Gradle/npm 依赖；
- 不下载字体、图片、SDK；
- 所有资源内置或本地生成；
- 构建失败先检查工具链，不要改为在线方案。
