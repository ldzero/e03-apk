#!/usr/bin/env bash
# 安装最新 APK 并启动主界面
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/common.sh"
resolve_adb_env
cd "$ROOT"

require_device || exit 1
APK="${1:-$(find_latest_apk)}"
[ -f "$APK" ] || die "APK 不存在：$APK"

echo "== 安装 $APK =="
"$ADB" install -r "$(to_win_path "$APK")"
echo "== 启动主界面 =="
"$ADB" shell am start -n com.lynkco.e03app/.MainActivity
echo "安装并启动完成"
