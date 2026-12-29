#!/usr/bin/env bash
# 离线体检与本地 zip 恢复（全程不访问网络）
#   bash offline-check.sh check     体检整条探测链路
#   bash offline-check.sh restore   从 .build-tools-cache/*.zip 恢复 SDK / build-tools / ADB
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/common.sh"

ROOT="$E03_ROOT"
PASS=0
FAIL=0

ok()   { echo "  [PASS] $*"; PASS=$((PASS + 1)); }
bad()  { echo "  [FAIL] $*"; FAIL=$((FAIL + 1)); }
warn() { echo "  [WARN] $*"; }

do_check() {
  echo "=== E03 探针离线体检 ==="
  echo "工程目录: $ROOT"
  echo "缓存目录: $E03_CACHE"
  echo ""

  echo "--- 1. 本地工具链自动发现 ---"
  local jdk jar bt py adb
  jdk="$(find_jdk_bin || true)"
  [ -n "$jdk" ] && ok "JDK: $jdk" || bad "JDK 未找到（javac/java/keytool）"
  jar="$(find_android_jar || true)"
  [ -n "$jar" ] && ok "android.jar: $jar" || bad "android.jar 未找到"
  bt="$(find_build_tools || true)"
  [ -n "$bt" ] && ok "build-tools: $bt" || bad "build-tools 不完整"
  py="$(find_python || true)"
  [ -n "$py" ] && ok "Python: $py" || bad "Python 3 未找到"
  adb="$(find_adb || true)"
  [ -n "$adb" ] && ok "ADB: $adb" || warn "ADB 未找到（仅影响真机采集，不影响编译）"
  echo ""

  echo "--- 2. 脚本语法 ---"
  local s
  for s in common.sh build-lightweight.sh debug-adb.sh offline-check.sh; do
    if [ -f "$ROOT/$s" ] && bash -n "$ROOT/$s"; then ok "$s 语法"
    else bad "$s 语法或文件缺失"; fi
  done
  if [ -n "$py" ] && [ -f "$ROOT/digest.py" ]; then
    if "$py" -c "import ast,sys; ast.parse(open(sys.argv[1],encoding='utf-8').read())" "$ROOT/digest.py"; then
      ok "digest.py 语法"
    else bad "digest.py 语法"; fi
  else bad "digest.py 缺失"; fi
  echo ""

  echo "--- 3. 源码离线与只读边界 ---"
  if [ -n "$py" ]; then
    res="$("$py" - "$ROOT" <<'PY'
import glob, re, sys
root = sys.argv[1]
# 全局禁止：BLE 写特征值/CCCD、配对、按键拦截、安装 API、发广播、网络
bad_calls = ['writeCharacteristic','writeDescriptor',
             'setCharacteristicNotification','requestKeysInterception','createBond',
             'installPackage','sendBroadcast','sendOrderedBroadcast',
             # v3：DIM 只读边界——禁止任何向仪表推送/改显示的方法
             'updateNavigationInfo','updateTurnByTurnArrow','updateNextGuidancePointName',
             'updatePlaybackInfo','updateCallList','notifyVrTTSText','notifyVoiceToTextCompleted',
             'setPresentationToDimSwitch','updateAvgFuleRanking',
             # v6：浮窗边界——禁止 2024/系统内部窗口、禁止虚拟屏/ActivityView、禁止碰原厂 launcher 数据
             'TYPE_NAVIGATION_BAR_PANEL','INTERNAL_SYSTEM_WINDOW','VirtualDisplay','ActivityView',
             'launcher.db','ecarx.launcher3']
# v2 受控写入：setFunctionValue / setCustomizeFunctionValue 只允许出现在 WriteProbe.java
write_calls = ['setFunctionValue','setCustomizeFunctionValue']
net_calls = ['java.net','HttpURLConnection','Socket','URL(','OkHttp','HttpClient']
errors = []
write_probe_seen = False
for f in sorted(glob.glob(root + '/app/src/main/java/**/*.java', recursive=True)):
    name = f.replace('\\', '/').split('/')[-1]
    s = open(f, encoding='utf-8').read()
    t = re.sub(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', '', s)
    for b in bad_calls + net_calls:
        if b in t: errors.append('%s: %s' % (name, b))
    if name == 'WriteProbe.java':
        write_probe_seen = True
    else:
        for b in write_calls:
            if b in t: errors.append('%s: %s（仅 WriteProbe.java 允许）' % (name, b))
if not write_probe_seen:
    errors.append('缺少 WriteProbe.java（受控写入模块）')
manifest = open(root + '/app/src/main/AndroidManifest.xml', encoding='utf-8').read()
if 'android.permission.INTERNET' in manifest or 'ACCESS_NETWORK_STATE' in manifest:
    errors.append('Manifest 含网络权限')
print('PASS' if not errors else 'FAIL')
for e in errors: print('  ', e)
PY
)"
    if [ "${res%%$'\n'*}" = "PASS" ]; then ok "无 BLE 写入/发广播/网络调用/网络权限；set* 仅限 WriteProbe.java"
    else bad "源码边界异常：$(printf '%s' "$res" | tr '\n' ' ')"; fi
    # dx 不做 lambda desugar，Android 10 运行时不支持 LambdaMetafactory，
    # 因此源码禁止出现 Java 8 lambda 与方法引用
    res2="$("$py" - "$ROOT" <<'PY'
import glob, re, sys
root = sys.argv[1]
hits = []
for f in sorted(glob.glob(root + '/app/src/main/java/**/*.java', recursive=True)):
    s = open(f, encoding='utf-8').read()
    t = re.sub(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', '', s)
    for i, line in enumerate(t.splitlines(), 1):
        if '->' in line or re.search(r'::\s*\w+', line):
            hits.append('%s:%d' % (f.split('/')[-1], i))
print('PASS' if not hits else 'FAIL')
for h in hits: print('  ', h)
PY
)"
    if [ "${res2%%$'\n'*}" = "PASS" ]; then ok "无 lambda/方法引用（兼容 dx 与 Android 10）"
    else bad "发现 Java 8 lambda/方法引用：$(printf '%s' "$res2" | tr '\n' ' ')"; fi
  else
    warn "跳过源码检查（无 Python）"
  fi
  echo ""

  echo "--- 4. Gradle 配置一致性（仅参考，构建不依赖 Gradle） ---"
  for kv in "namespace 'com.lynkco.e03probe'" "applicationId 'com.lynkco.e03probe'" \
            "compileSdk 29" "targetSdk 29" "minSdk 26"; do
    if grep -qF "$kv" "$ROOT/app/build.gradle"; then ok "$kv"
    else bad "$kv 不一致"; fi
  done
  echo ""

  echo "--- 5. APK 产物与签名 ---"
  APK="$ROOT/e03-probe-v9-debug.apk"
  if [ -s "$APK" ] && [ -n "$bt" ] && [ -n "$jdk" ]; then
    if [ -f "$jdk/java.exe" ]; then JEXE=".exe"; else JEXE=""; fi
    "$bt/aapt2.exe" dump badging "$APK" | grep -q "name='com.lynkco.e03probe'" && ok "包名正确" || bad "包名错误"
    "$jdk/java$JEXE" -jar "$(to_win_path "$bt/lib/apksigner.jar")" verify --verbose "$(to_win_path "$APK")" \
      | grep -q "APK Signature Scheme v2" && ok "v2/v3 签名有效" || bad "签名校验失败"
    "$jdk/java$JEXE" -jar "$(to_win_path "$bt/lib/apksigner.jar")" verify --print-certs "$(to_win_path "$APK")" \
      | grep "SHA-256" | sed 's/^/  /'
  else
    bad "APK 或校验工具缺失"
  fi
  echo ""

  echo "--- 6. 车机连接状态（非阻塞） ---"
  if [ -n "$adb" ]; then
    dev="$("$adb" devices 2>/dev/null || true)"
    if printf '%s\n' "$dev" | grep -qE '^[^[:space:]]+[[:space:]]+device([[:space:]]|$)'; then
      ok "已连接车机"
      printf '%s\n' "$dev" | grep -E 'device' | sed 's/^/  /'
    else
      warn "当前无已授权车机（不影响离线构建与源码修改）"
    fi
  fi
  echo ""
  echo "=== 体检结束：PASS=$PASS FAIL=$FAIL ==="
  [ "$FAIL" -eq 0 ]
}

do_restore() {
  echo "=== 从本地 zip 离线恢复工具链 ==="
  local z1="$E03_CACHE/platform-29_r05.zip"
  local z2="$E03_CACHE/build-tools_r29.0.3-windows.zip"
  local z3="$E03_CACHE/platform-tools-latest-windows.zip"
  local missing=0
  for z in "$z1" "$z2" "$z3"; do
    if [ -f "$z" ]; then echo "  [OK] $(basename "$z")"
    else echo "  [缺失] $z"; missing=1; fi
  done
  [ "$missing" -eq 0 ] || die "本地 zip 不全；离线状态下无法凭空生成，请从备份拷贝这三个 zip 到 $E03_CACHE"

  mkdir -p "$E03_CACHE/sdk/platforms" "$E03_CACHE/sdk/build-tools" "$E03_CACHE/platform-tools"
  unzip -q -o "$z1" -d "$E03_CACHE/sdk/platforms"
  unzip -q -o "$z2" -d "$E03_CACHE/sdk/build-tools"

  # Windows 下正在运行的 adb.exe 无法覆盖；已存在且可用则跳过，避免恢复失败
  if [ -f "$E03_CACHE/platform-tools/adb.exe" ]; then
    echo "  [跳过] platform-tools 已存在，避免覆盖可能正在运行的 adb.exe"
  else
    local tmp="$E03_CACHE/.pt-restore"
    rm -rf "$tmp"
    mkdir -p "$tmp"
    unzip -q -o "$z3" -d "$tmp"
    if [ -d "$tmp/platform-tools" ]; then
      cp -r "$tmp/platform-tools/." "$E03_CACHE/platform-tools/"
    else
      cp -r "$tmp/." "$E03_CACHE/platform-tools/"
    fi
    rm -rf "$tmp"
  fi

  for f in "$E03_CACHE/sdk/platforms/android-10/android.jar" \
           "$E03_CACHE/sdk/build-tools/android-10/aapt2.exe" \
           "$E03_CACHE/sdk/build-tools/android-10/lib/dx.jar" \
           "$E03_CACHE/sdk/build-tools/android-10/lib/apksigner.jar" \
           "$E03_CACHE/platform-tools/adb.exe"; do
    [ -f "$f" ] || die "恢复后仍缺少：$f"
  done
  echo "=== 恢复完成，可继续离线构建与采集 ==="
}

case "${1:-check}" in
  check)   do_check ;;
  restore) do_restore ;;
  *)
    echo "用法: bash offline-check.sh [check|restore]"
    echo "  check    离线体检工具链、脚本语法、源码边界、APK 签名与设备状态"
    echo "  restore  从 .build-tools-cache/*.zip 离线恢复 SDK / build-tools / ADB"
    echo "环境变量覆盖：E03_CACHE / E03_JAVA_BIN / E03_ANDROID_JAR / E03_BUILD_TOOLS / E03_ADB / E03_PYTHON"
    ;;
esac
