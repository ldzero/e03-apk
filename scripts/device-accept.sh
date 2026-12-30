#!/usr/bin/env bash
# 一次性真机验收采集：静态校验 -> 安装 -> 启动 -> 前台服务 -> 车控只读日志 -> 权限 -> 日志导出 -> 卸载残留
# 覆盖 TC-S0-02 / TC-S0-04 / TC-S0-05 / TC-S0-06 / TC-S0-07 / TC-S1-01 / TC-S1-07 / TC-S1-09
# 用法：bash scripts/device-accept.sh [apk] [out-dir] [--keep]
#   --keep 跳过卸载阶段（还需继续在设备上做人工测试时使用）
# 环境变量：
#   E03_SETTLE_SECONDS  启动/服务后的静置秒数，默认 8
#   E03_STALE_SECONDS   大于 0 时额外静置并截降级图，需人工先停服务/断开车控，默认 0
# 说明：
#   - 脚本只采集证据，不判定 PASS/FAIL；结果由人审阅后在 docs/evidence 写 result.md。
#   - 单步失败不中断；末尾以 summary.md 汇总。
#   - 安装遇到旧包/签名冲突会自动卸载后重试一次。
#   - 日志导出目录为空不视为失败：AppLog.export() 当前无 UI 入口，记录为待补。
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/common.sh"
resolve_adb_env
cd "$ROOT" || exit 1
require_device || exit 1

SETTLE="${E03_SETTLE_SECONDS:-8}"
STALE="${E03_STALE_SECONDS:-0}"
KEEP=0
APK=""
OUT=""
APK_SET=0
OUT_SET=0
for arg in "$@"; do
  case "$arg" in
    --keep) KEEP=1 ;;
    *)
      if [ "$APK_SET" -eq 0 ]; then
        APK="$arg"
        APK_SET=1
      elif [ "$OUT_SET" -eq 0 ]; then
        OUT="$arg"
        OUT_SET=1
      else
        die "多余的参数：$arg"
      fi
      ;;
  esac
done
if [ "$APK_SET" -eq 0 ]; then
  APK="$(find_latest_apk)"
fi
[ -f "$APK" ] || die "APK 不存在：$APK"

TS="$(date +%Y%m%d-%H%M%S)"
if [ "$OUT_SET" -eq 0 ]; then
  OUT="$ROOT/build/device-accept/$TS"
fi
mkdir -p "$OUT/logcat" "$OUT/dumpsys" "$OUT/shots" "$OUT/export"
OUT="$(cd "$OUT" && pwd)"
SUMMARY="$OUT/summary.txt"
: > "$SUMMARY"

FAILED=0

step() {
  local name="$1"
  shift
  echo "== $name =="
  if "$@"; then
    echo "[OK]   $name" >> "$SUMMARY"
    echo "   [OK] $name"
  else
    echo "[FAIL] $name" >> "$SUMMARY"
    echo "   [FAIL] $name"
    FAILED=$((FAILED + 1))
  fi
}

capture_env() {
  "$ADB" devices -l > "$OUT/device.txt" 2>&1 || return 1
  {
    echo "time=$TS"
    echo "apk=$(to_win_path "$APK")"
    echo "settle=${SETTLE}s"
    echo "stale=${STALE}s"
    echo "commit=$(git -C "$ROOT" rev-parse --short HEAD 2>/dev/null || echo unknown)"
    echo "dirty_files=$(git -C "$ROOT" status --porcelain 2>/dev/null | wc -l | tr -d ' ')"
    echo "sdk=$("$ADB" shell getprop ro.build.version.sdk | tr -d '\r')"
    echo "release=$("$ADB" shell getprop ro.build.version.release | tr -d '\r')"
    echo "model=$("$ADB" shell getprop ro.product.model | tr -d '\r')"
    if command -v md5sum >/dev/null 2>&1; then
      echo "apk_md5=$(md5sum "$APK" | cut -d' ' -f1)"
    fi
  } > "$OUT/env.txt"
  grep -qE '^[^[:space:]]+[[:space:]]+device([[:space:]]|$)' "$OUT/device.txt"
}

static_verify() {
  bash "$SCRIPT_DIR/verify.sh" "$APK" > "$OUT/verify.txt" 2>&1
}

install_apk() {
  "$ADB" install -r "$(to_win_path "$APK")" > "$OUT/install.txt" 2>&1
  if ! grep -q "Success" "$OUT/install.txt" \
      && grep -qE "INSTALL_FAILED_UPDATE_INCOMPATIBLE|INSTALL_FAILED_VERSION_DOWNGRADE|INSTALL_FAILED_DUPLICATE_PERMISSION" "$OUT/install.txt"; then
    echo "[auto] 检测到旧包冲突，尝试卸载后重装" >> "$OUT/install.txt"
    "$ADB" uninstall com.lynkco.e03app >> "$OUT/install.txt" 2>&1 || true
    "$ADB" install -r "$(to_win_path "$APK")" > "$OUT/install-retry.txt" 2>&1 || true
    cat "$OUT/install-retry.txt" >> "$OUT/install.txt"
  fi
  "$ADB" shell dumpsys package com.lynkco.e03app > "$OUT/dumpsys/package.txt" 2>&1 || true
  grep -q "Success" "$OUT/install.txt"
}

launch_app() {
  "$ADB" logcat -c >/dev/null 2>&1 || true
  "$ADB" logcat -b crash -c >/dev/null 2>&1 || true
  "$ADB" shell am start -W -n com.lynkco.e03app/.MainActivity > "$OUT/start.txt" 2>&1
  sleep "$SETTLE"
  "$ADB" exec-out screencap -p > "$OUT/shots/01-main.png" 2>/dev/null || true
  "$ADB" shell dumpsys activity activities > "$OUT/dumpsys/activity.txt" 2>&1 || true
  "$ADB" shell dumpsys window windows 2>/dev/null \
    | grep -E "mCurrentFocus|mFocusedApp" > "$OUT/dumpsys/window.txt" || true
  grep -qE "^(Status|Activity|Starting)" "$OUT/start.txt" || return 1
  ! grep -qi "Error" "$OUT/start.txt"
}

check_crash() {
  "$ADB" logcat -d -v time > "$OUT/logcat/all.txt" 2>&1 || true
  "$ADB" logcat -b crash -d -v time > "$OUT/logcat/crash-buffer.txt" 2>&1 || true
  if grep -q "FATAL EXCEPTION" "$OUT/logcat/all.txt" \
      || grep -q "FATAL EXCEPTION" "$OUT/logcat/crash-buffer.txt"; then
    {
      grep -B2 -A20 "FATAL EXCEPTION" "$OUT/logcat/all.txt" || true
      grep -B2 -A20 "FATAL EXCEPTION" "$OUT/logcat/crash-buffer.txt" || true
    } > "$OUT/logcat/crash.txt"
    return 1
  fi
  return 0
}

capture_service() {
  sleep 5
  "$ADB" shell dumpsys activity services com.lynkco.e03app > "$OUT/dumpsys/service.txt" 2>&1 || true
  "$ADB" shell dumpsys notification --noredact 2>/dev/null \
    | grep -i -B2 -A12 "lynkco" > "$OUT/dumpsys/notification.txt" || true
  if [ ! -s "$OUT/dumpsys/notification.txt" ]; then
    "$ADB" shell dumpsys notification 2>/dev/null \
      | grep -i -B2 -A12 "lynkco" > "$OUT/dumpsys/notification.txt" || true
  fi
  "$ADB" exec-out screencap -p > "$OUT/shots/02-service.png" 2>/dev/null || true
  grep -q "com.lynkco.e03app/.core.CoreService" "$OUT/dumpsys/service.txt"
}

capture_car() {
  sleep "$SETTLE"
  "$ADB" logcat -d -v time > "$OUT/logcat/all.txt" 2>&1 || true
  grep -E "E03/(CAR|CORE|UI)|AndroidRuntime" "$OUT/logcat/all.txt" \
    > "$OUT/logcat/car.txt" || true
  "$ADB" exec-out screencap -p > "$OUT/shots/03-car.png" 2>/dev/null || true
  [ -s "$OUT/logcat/car.txt" ]
}

capture_permissions() {
  "$ADB" shell dumpsys package com.lynkco.e03app 2>/dev/null \
    | grep -E "ACCESS_FINE_LOCATION|ACCESS_COARSE_LOCATION|BLUETOOTH|granted=true" \
    > "$OUT/dumpsys/permissions.txt" || true
  [ -s "$OUT/dumpsys/permissions.txt" ]
}

capture_stale() {
  if [ "$STALE" -le 0 ]; then
    echo "跳过降级采集（E03_STALE_SECONDS=0）"
    return 0
  fi
  echo "静置 ${STALE}s 采集降级态；请此时人工停止服务或断开车控"
  sleep "$STALE"
  "$ADB" exec-out screencap -p > "$OUT/shots/04-stale.png" 2>/dev/null || true
  "$ADB" logcat -d -v time > "$OUT/logcat/stale.txt" 2>&1 || true
  return 0
}

export_logs() {
  "$ADB" shell ls /sdcard/Android/data/com.lynkco.e03app/files/export \
    > "$OUT/export-list.txt" 2>&1 || true
  "$ADB" pull /sdcard/Android/data/com.lynkco.e03app/files/export "$OUT/export" \
    >> "$OUT/export-list.txt" 2>&1 || true
  # 调试包（debuggable）时尝试直接取内部日志文件；失败则忽略
  "$ADB" shell run-as com.lynkco.e03app cat files/logs/app.log \
    > "$OUT/export/app-internal.log" 2>/dev/null || true
  if [ ! -s "$OUT/export/app-internal.log" ]; then
    rm -f "$OUT/export/app-internal.log"
  fi
  # 当前 AppLog.export() 无 UI 入口，目录为空不视为脚本失败
  return 0
}

uninstall_apk() {
  if [ "$KEEP" -eq 1 ]; then
    echo "跳过卸载（--keep）"
    return 0
  fi
  "$ADB" uninstall com.lynkco.e03app > "$OUT/uninstall.txt" 2>&1
  grep -q "Success" "$OUT/uninstall.txt"
}

check_residue() {
  if [ "$KEEP" -eq 1 ]; then
    echo "跳过残留检查（--keep）"
    return 0
  fi
  {
    echo "== pm list packages =="
    "$ADB" shell pm list packages com.lynkco.e03app 2>&1 | tr -d '\r'
    echo "== activity services =="
    "$ADB" shell dumpsys activity services com.lynkco.e03app 2>&1 | tr -d '\r'
    echo "== notification listeners =="
    "$ADB" shell cmd notification list_listeners 2>&1 | tr -d '\r'
    echo "== accessibility =="
    "$ADB" shell settings get secure enabled_accessibility_services 2>&1 | tr -d '\r'
    echo "== appwidget =="
    "$ADB" shell dumpsys appwidget 2>&1 | grep -i "lynkco" | tr -d '\r' || true
    echo "== deviceidle whitelist =="
    "$ADB" shell dumpsys deviceidle whitelist 2>&1 | grep -i "lynkco" | tr -d '\r' || true
  } > "$OUT/dumpsys/residue.txt" 2>&1
  ! grep -q "com.lynkco.e03app" "$OUT/dumpsys/residue.txt"
}

write_summary() {
  {
    echo "# 一次性真机验收采集 ${TS}"
    echo
    echo "- APK：\`$(to_win_path "$APK")\`"
    echo "- 输出目录：\`$OUT\`"
    echo "- 静置：${SETTLE}s；降级采集：${STALE}s；卸载：$([ "$KEEP" -eq 1 ] && echo 跳过 || echo 已执行)"
    echo "- 失败步骤数：${FAILED}"
    echo
    echo "## 步骤结果"
    sed 's/^/    /' "$SUMMARY"
    echo
    echo "## 与测试用例的映射"
    echo
    echo "| 用例 | 证据文件 |"
    echo "|---|---|"
    echo "| TC-S0-02 安装与启动 | install.txt、start.txt、shots/01-main.png、dumpsys/activity.txt |"
    echo "| TC-S0-04 日志导出 | export/、export-list.txt（目录为空说明 AppLog.export 无 UI 入口，标待补，不现场改代码） |"
    echo "| TC-S0-05 前台服务 | dumpsys/service.txt、dumpsys/notification.txt、shots/02-service.png |"
    echo "| TC-S0-06 布局 | shots/01-main.png |"
    echo "| TC-S0-07 卸载清理 | uninstall.txt、dumpsys/residue.txt |"
    echo "| TC-S1-01 车控连接 | logcat/car.txt、shots/03-car.png |"
    echo "| TC-S1-07 权限引导 | dumpsys/permissions.txt、shots/01-main.png |"
    echo "| TC-S1-08 降级 | shots/04-stale.png、logcat/stale.txt（需 E03_STALE_SECONDS>0） |"
    echo "| TC-S1-09 数据绑定 | shots/03-car.png、logcat/car.txt |"
    echo
    echo "## 后续"
    echo
    echo "1. 人工审阅上述文件，按 \`docs/evidence/README.md\` 模板在 \`docs/evidence/Sx/TC-Sx-yy/<时间>/\` 写 result.md；"
    echo "2. 未执行或无法判定的用例标 \`BLOCKED\`/\`待人工\`，不得标 PASS；"
    echo "3. 更新 \`docs/STATUS.md\` 的最近证据表与 \`docs/TRACEABILITY.md\`。"
  } > "$OUT/summary.md"
}

step "环境与基线" capture_env
step "APK 静态校验" static_verify
step "安装 APK" install_apk
step "启动主界面" launch_app
step "崩溃检查" check_crash
step "前台服务与通知" capture_service
step "车控只读日志" capture_car
step "权限状态" capture_permissions
step "降级态采集" capture_stale
step "日志导出" export_logs
step "卸载" uninstall_apk
step "卸载残留检查" check_residue
write_summary

echo "采集完成：$OUT"
echo "汇总：$OUT/summary.md"
if [ "$FAILED" -gt 0 ]; then
  echo "[警告] ${FAILED} 个步骤失败，详见 $SUMMARY" >&2
  exit 2
fi
