#!/usr/bin/env bash
# 不依赖 Android Studio / Gradle / 网络的最小构建脚本
# 依赖发现与离线恢复指引见 common.sh
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/common.sh"

ROOT="$E03_ROOT"
OUT="$ROOT/build"
APK="$ROOT/e03-probe-v9-debug.apk"

resolve_build_env

echo "=== 0. 离线依赖自检 ==="
echo "  JDK      : $JAVA_BIN"
echo "  android  : $ANDROID_JAR"
echo "  build-tools: $BT"
echo "  Python   : $PYTHON"
echo "  缓存目录 : $E03_CACHE"
for f in "$BT/aapt2.exe" "$BT/lib/dx.jar" "$BT/zipalign.exe" "$BT/lib/apksigner.jar"; do
  [ -f "$f" ] || die "缺少构建工具：$f"
done
[ -f "$ROOT/app/src/main/AndroidManifest.xml" ] || die "缺少 AndroidManifest.xml"
[ -d "$ROOT/app/src/main/java" ] || die "缺少源码目录 app/src/main/java"

echo "=== 1. 清理输出目录 ==="
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "=== 2. aapt2 compile 资源 ==="
"$BT/aapt2.exe" compile --dir "$ROOT/app/src/main/res" -o "$OUT/res.zip"

echo "=== 3. aapt2 link 生成基础 APK 与 R.java ==="
"$BT/aapt2.exe" link \
  -o "$OUT/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  -R "$OUT/res.zip" \
  --java "$OUT/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 29 \
  --version-code 9 \
  --version-name 9.0-probe \
  --auto-add-overlay

echo "=== 4. javac 编译 Java 8 字节码 ==="
"$PYTHON" - "$ROOT" "$OUT" "$(to_win_path "$ANDROID_JAR")" "$JAVAC" <<'PY'
import glob, subprocess, sys
root, out, android_jar, javac = sys.argv[1:5]
sources = sorted(glob.glob(root + '/app/src/main/java/**/*.java', recursive=True))
sources += sorted(glob.glob(out + '/gen/**/*.java', recursive=True))
print('  源文件数:', len(sources))
if not sources:
    raise SystemExit('未找到 Java 源文件')
cmd = [javac, '--release', '8', '-encoding', 'UTF-8', '-cp', android_jar, '-d', out + '/classes'] + sources
subprocess.run(cmd, check=True)
PY

echo "=== 5. dx  dex 转换（避开老版 d8 与 JDK 24 的兼容问题） ==="
"$JAVA" -cp "$(to_win_path "$BT/lib/dx.jar")" com.android.dx.command.Main \
  --dex --min-sdk-version=26 \
  --output "$(to_win_path "$OUT/dex/classes.dex")" "$(to_win_path "$OUT/classes")"
[ -s "$OUT/dex/classes.dex" ] || die "dx 未生成有效 classes.dex"
ls -lh "$OUT/dex/classes.dex"

echo "=== 6. 注入 classes.dex ==="
"$PYTHON" - "$OUT" <<'PY'
import sys, zipfile
out = sys.argv[1]
with zipfile.ZipFile(out + '/base.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(out + '/dex/classes.dex', 'classes.dex')
print('  已注入 classes.dex')
PY

echo "=== 7. zipalign 对齐 ==="
"$BT/zipalign.exe" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"

echo "=== 8. 生成 debug 签名密钥（固定到工程根，保证多次重编签名一致） ==="
KEYSTORE="$ROOT/debug.jks"
if [ ! -f "$KEYSTORE" ]; then
  "$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" 2>/dev/null
  [ -s "$KEYSTORE" ] || die "debug.jks 生成失败"
fi

echo "=== 9. apksigner 签名 ==="
"$JAVA" -jar "$(to_win_path "$BT/lib/apksigner.jar")" sign \
  --ks "$(to_win_path "$KEYSTORE")" --ks-pass pass:android --key-pass pass:android \
  --out "$(to_win_path "$APK")" "$(to_win_path "$OUT/aligned.apk")"

echo "=== 10. 校验产物 ==="
[ -s "$APK" ] || die "APK 未生成"
"$BT/aapt2.exe" dump badging "$APK" | grep -E "^package:|^sdkVersion:|^targetSdkVersion:" || die "APK Manifest 校验失败"
"$JAVA" -jar "$(to_win_path "$BT/lib/apksigner.jar")" verify --verbose "$(to_win_path "$APK")" \
  | grep -iE "verified using|scheme" || die "APK 签名校验失败"
"$JAVA" -jar "$(to_win_path "$BT/lib/apksigner.jar")" verify --print-certs "$(to_win_path "$APK")" \
  | grep "SHA-256" | tee "$OUT/last-build.txt"
ls -lh "$APK"
echo "=== 构建完成（全程离线） ==="
