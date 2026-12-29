#!/usr/bin/env bash
# 真机采集：安装最新 APK、启动、截图、dumpsys、logcat
# 用法：bash scripts/device-check.sh [apk] [out-dir]
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/common.sh"
resolve_build_env
resolve_adb_env
cd "$ROOT"

require_device || exit 1
APK="${1:-$(find_latest_apk)}"
OUT="${2:-$ROOT/build/device-check/$(date +%Y%m%d-%H%M%S)}"
[ -f "$APK" ] || die "APK 不存在：$APK"
mkdir -p "$OUT"
OUT="$(cd "$OUT" && pwd)"

echo "== 安装 $APK =="
"$ADB" install -r "$(to_win_path "$APK")" | tee "$OUT/install.txt"

echo "== 启动主界面 =="
"$ADB" logcat -c || true
"$ADB" shell am start -n com.lynkco.e03app/.MainActivity | tee "$OUT/start.txt"
sleep 3

echo "== 采集截图 / dumpsys / logcat =="
"$ADB" exec-out screencap -p > "$OUT/screenshot.png"
"$ADB" shell dumpsys activity activities > "$OUT/dumpsys-activity.txt"
"$ADB" shell dumpsys activity services com.lynkco.e03app > "$OUT/dumpsys-service.txt"
"$ADB" shell dumpsys window windows \
  | grep -E "mCurrentFocus|mFocusedApp" > "$OUT/dumpsys-window.txt" || true
"$ADB" shell dumpsys package com.lynkco.e03app > "$OUT/dumpsys-package.txt" || true
"$ADB" logcat -d -v time | grep -E "E03|AndroidRuntime|lynkco" > "$OUT/logcat.txt" || true

echo "采集完成：$OUT"
