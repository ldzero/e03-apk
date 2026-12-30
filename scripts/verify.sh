#!/usr/bin/env bash
# 静态校验 APK：包名/SDK、权限白名单、无 INTERNET、无 androidx、无 invokedynamic、签名、大小
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/common.sh"
resolve_build_env
cd "$ROOT"

APK="${1:-$(find_latest_apk)}"
[ -f "$APK" ] || die "APK 不存在：$APK"
APK="$(cd "$(dirname "$APK")" && pwd)/$(basename "$APK")"
TMP="$ROOT/build/verify"
rm -rf "$TMP"
mkdir -p "$TMP"

fail() {
  echo "[FAIL] $*" >&2
  exit 1
}

echo "== verify: $APK =="

"$BUILD_TOOLS/aapt2.exe" dump badging "$(to_win_path "$APK")" > "$TMP/badging.txt"
"$BUILD_TOOLS/aapt2.exe" dump permissions "$(to_win_path "$APK")" > "$TMP/permissions.txt"
"$BUILD_TOOLS/aapt2.exe" dump xmltree "$(to_win_path "$APK")" --file AndroidManifest.xml > "$TMP/manifest-tree.txt"

echo "-- 包名 / SDK / 版本 --"
grep -q "^package: name='com.lynkco.e03app'" "$TMP/badging.txt" || fail "包名不是 com.lynkco.e03app"
grep -q "^sdkVersion:'26'" "$TMP/badging.txt" || fail "minSdk 不是 26"
grep -q "^targetSdkVersion:'29'" "$TMP/badging.txt" || fail "targetSdk 不是 29"
grep -E "^package:|^sdkVersion:|^targetSdkVersion:" "$TMP/badging.txt"

echo "-- 权限白名单 / 禁止 INTERNET --"
if grep -q "android.permission.INTERNET" "$TMP/permissions.txt"; then
  fail "发现禁止权限 android.permission.INTERNET"
fi
if grep -qE "SYSTEM_ALERT_WINDOW|PACKAGE_USAGE_STATS" "$TMP/permissions.txt"; then
  fail "发现禁止权限 SYSTEM_ALERT_WINDOW / PACKAGE_USAGE_STATS"
fi
while IFS= read -r perm; do
  case "$perm" in
    android.permission.BLUETOOTH) ;;
    android.permission.BLUETOOTH_ADMIN) ;;
    android.permission.ACCESS_FINE_LOCATION) ;;
    android.permission.ACCESS_COARSE_LOCATION) ;;
    android.permission.FOREGROUND_SERVICE) ;;
    android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) ;;
    android.permission.RECEIVE_BOOT_COMPLETED) ;;
    *) fail "发现非白名单权限：$perm" ;;
  esac
done < <(grep -oE "uses-permission: name='[^']+'" "$TMP/permissions.txt" \
  | sed "s/.*name='//;s/'$//" | sort -u)
grep -c "uses-permission:" "$TMP/permissions.txt" || true

echo "-- Manifest 组件基线 --"
if grep -q "android.intent.action.BOOT_COMPLETED" "$TMP/manifest-tree.txt"; then
  fail "Manifest 不得注册 BOOT_COMPLETED 广播（含 receiver）"
fi
if grep -q "E: receiver" "$TMP/manifest-tree.txt"; then
  if [ "$(grep -c "E: receiver" "$TMP/manifest-tree.txt")" -ne 1 ]; then
    fail "Manifest 仅允许 TpmsWidgetProvider 一个 receiver"
  fi
  if ! grep -q "TpmsWidgetProvider" "$TMP/manifest-tree.txt"; then
    fail "唯一 receiver 必须是 TpmsWidgetProvider"
  fi
  if ! grep -q "android.appwidget.action.APPWIDGET_UPDATE" "$TMP/manifest-tree.txt"; then
    fail "TpmsWidgetProvider 需声明 APPWIDGET_UPDATE intent-filter"
  fi
fi
if grep -q "android:process" "$TMP/manifest-tree.txt"; then
  fail "Manifest 不应使用 android:process"
fi
if ! grep -q 'A: http://schemas.android.com/apk/res/android:exported(0x01010010)=true' "$TMP/manifest-tree.txt"; then
  fail "MainActivity 必须 exported=true"
fi
if [ "$(grep -c "E: activity " "$TMP/manifest-tree.txt")" -ne 1 ]; then
  fail "必须且只能有一个 Activity"
fi

echo "-- 无 AndroidX --"
if grep -RIn "androidx\." "$ROOT/app/src/main" > "$TMP/androidx.txt" 2>/dev/null; then
  cat "$TMP/androidx.txt" >&2
  fail "发现 androidx. 引用"
fi

echo "-- 无 invokedynamic / lambda --"
"$PYTHON" -c 'import sys, zipfile; zf = zipfile.ZipFile(sys.argv[1]); names = zf.namelist(); sys.exit("APK 缺少 classes.dex") if "classes.dex" not in names else None; open(sys.argv[2], "wb").write(zf.read("classes.dex")); zf.close()' \
  "$(to_win_path "$APK")" "$(to_win_path "$TMP/classes.dex")"
"$BUILD_TOOLS/dexdump.exe" -d "$(to_win_path "$TMP/classes.dex")" > "$TMP/dexdump.txt" 2>&1
if grep -nE "invokedynamic|invoke-custom|const-method-handle" "$TMP/dexdump.txt" > "$TMP/invokedynamic.txt"; then
  cat "$TMP/invokedynamic.txt" >&2
  fail "发现 invokedynamic / lambda 相关字节码"
fi

echo "-- 签名校验 --"
if ! "$JAVA_EXE" -jar "$(to_win_path "$BUILD_TOOLS/lib/apksigner.jar")" verify --verbose --print-certs \
  "$(to_win_path "$APK")" > "$TMP/apksigner.txt" 2>&1; then
  cat "$TMP/apksigner.txt" >&2
  fail "APK 签名校验失败"
fi
grep -E "Verified using|Signer #1 certificate SHA-256 digest" "$TMP/apksigner.txt" | head -5

echo "-- APK 大小 --"
SIZE="$(wc -c < "$APK" | tr -d ' ')"
if [ "$SIZE" -gt 5242880 ]; then
  fail "APK 超过 5MB：$SIZE 字节"
fi
echo "  $SIZE 字节（<= 5MB）"

echo "VERIFY PASS"
