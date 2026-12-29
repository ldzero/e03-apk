#!/usr/bin/env bash
# 一条命令构建签名 APK：aapt2 -> javac -> dx -> 注入 dex -> zipalign -> apksigner
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/common.sh"
resolve_build_env
cd "$ROOT"

VERSION_NAME="$(read_version versionName)"
VERSION_CODE="$(read_version versionCode)"
case "$VERSION_CODE" in
  ''|*[!0-9]*) die "versionCode 必须为整数：$VERSION_CODE" ;;
esac

require_file "$ROOT/app/src/main/AndroidManifest.xml"
[ -d "$ROOT/app/src/main/res" ] || die "缺少资源目录 app/src/main/res"
[ -d "$ROOT/app/src/main/java" ] || die "缺少源码目录 app/src/main/java"

SHORT_SHA="$(git -C "$ROOT" rev-parse --short HEAD 2>/dev/null || echo nogit)"
OUT_APK="$ROOT/dist/e03-app-${VERSION_NAME}-${SHORT_SHA}.apk"
BUILD="$ROOT/build"

echo "== 1/9 检查工具链 =="
echo "  JAVA   : $JAVA_EXE"
echo "  ANDROID: $ANDROID_JAR"
echo "  TOOLS  : $BUILD_TOOLS"
echo "  PYTHON : $PYTHON"
echo "  VERSION: $VERSION_NAME ($VERSION_CODE)"

rm -rf "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/res.zip" \
  "$BUILD/base.apk" "$BUILD/aligned.apk" "$BUILD/sources.txt"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$ROOT/dist"

echo "== 2/9 aapt2 compile 资源 =="
"$BUILD_TOOLS/aapt2.exe" compile --dir "$ROOT/app/src/main/res" -o "$BUILD/res.zip"

echo "== 3/9 aapt2 link 生成基础 APK 与 R.java =="
"$BUILD_TOOLS/aapt2.exe" link \
  -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest "$ROOT/app/src/main/AndroidManifest.xml" \
  -R "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 29 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  --auto-add-overlay

echo "== 4/9 javac --release 8 =="
find app/src/main/java build/gen -name '*.java' | sort > "$BUILD/sources.txt"
"$JAVAC_EXE" --release 8 -encoding UTF-8 \
  -cp "$(to_win_path "$ANDROID_JAR");$(to_win_path "$ECARX_JAR")" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "== 5/9 dx 转换 classes.dex =="
"$JAVA_EXE" -cp "$(to_win_path "$BUILD_TOOLS/lib/dx.jar")" com.android.dx.command.Main \
  --dex --min-sdk-version=26 \
  --output "$(to_win_path "$BUILD/dex/classes.dex")" \
  "$(to_win_path "$BUILD/classes")"
[ -s "$BUILD/dex/classes.dex" ] || die "dx 未生成有效的 classes.dex"

echo "== 6/9 注入 classes.dex =="
"$PYTHON" -c 'import sys, zipfile; zf = zipfile.ZipFile(sys.argv[1], "a", zipfile.ZIP_DEFLATED); zf.write(sys.argv[2], "classes.dex"); zf.close()' \
  "$(to_win_path "$BUILD/base.apk")" "$(to_win_path "$BUILD/dex/classes.dex")"

echo "== 7/9 zipalign =="
"$BUILD_TOOLS/zipalign.exe" -f -p 4 \
  "$(to_win_path "$BUILD/base.apk")" "$(to_win_path "$BUILD/aligned.apk")"

echo "== 8/9 调试签名 =="
KEYSTORE="$BUILD/debug.jks"
if [ ! -f "$KEYSTORE" ]; then
  "$KEYTOOL_EXE" -genkeypair \
    -keystore "$(to_win_path "$KEYSTORE")" \
    -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
[ -s "$KEYSTORE" ] || die "调试密钥 build/debug.jks 生成失败"

"$JAVA_EXE" -jar "$(to_win_path "$BUILD_TOOLS/lib/apksigner.jar")" sign \
  --ks "$(to_win_path "$KEYSTORE")" \
  --ks-pass pass:android --key-pass pass:android \
  --out "$(to_win_path "$OUT_APK")" "$(to_win_path "$BUILD/aligned.apk")"

echo "== 9/9 校验产物 =="
[ -s "$OUT_APK" ] || die "APK 未生成：$OUT_APK"
"$JAVA_EXE" -jar "$(to_win_path "$BUILD_TOOLS/lib/apksigner.jar")" verify --verbose --print-certs \
  "$(to_win_path "$OUT_APK")" > "$BUILD/signing.txt"
"$BUILD_TOOLS/aapt2.exe" dump badging "$(to_win_path "$OUT_APK")" > "$BUILD/badging.txt"
"$BUILD_TOOLS/aapt2.exe" dump permissions "$(to_win_path "$OUT_APK")" > "$BUILD/permissions.txt"
grep -E "^package:|^sdkVersion:|^targetSdkVersion:" "$BUILD/badging.txt"
grep -E "Verified using|SHA-256" "$BUILD/signing.txt" | head -5
ls -lh "$OUT_APK"
echo "构建完成：$OUT_APK"
