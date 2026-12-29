#!/usr/bin/env bash
# 车机调试与全链路采集脚本（本地最小 platform-tools，全程离线）
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
source "$SCRIPT_DIR/common.sh"

ROOT="$E03_ROOT"
PKG="com.lynkco.e03probe"
REMOTE_DIR="/sdcard/Android/data/$PKG/files"
REMOTE_REPORT="$REMOTE_DIR/probe-report.txt"
REMOTE_SUMMARY="$REMOTE_DIR/probe-summary.txt"
REMOTE_BOOTLOG="$REMOTE_DIR/boot-events.txt"
REMOTE_OVERLAY="$REMOTE_DIR/E03Probe"
REMOTE_OVERLAY_SUMMARY="$REMOTE_OVERLAY/summary.txt"
REMOTE_OVERLAY_COORDS="$REMOTE_OVERLAY/coords.txt"
APK="$ROOT/e03-probe-v9-debug.apk"
print_help() {
  cat <<'EOF'
用法: bash debug-adb.sh <命令>
  devices             列出已连接车机
  connect <ip:port>   无线 ADB 连接车机
  disconnect          断开无线 ADB
  info                查看系统版本与蓝牙配对信息
  install             安装探针 APK（-r -g 自动授权）
  launch              启动探针
  probe [ext...]      启动并通过 Intent extras 触发指定探测（不等待、不拉取）
                      例：--es e03_action voice_listen --ei e03_repeat 3
                      v3 只读示例：dim_inspect / dim_observe --ei e03_seconds 60 / map_inspect
                      v4 只读示例：vehicle_info（快照）/ vehicle_watch --ei e03_seconds 15（动态采样）
                      v5 只读示例：fuel_info（剩余油量专项探测）
                      v6 浮窗示例：overlay_status / overlay_start / overlay_stop / overlay_export /
                                   overlay_mode --es e03_mode calibrate /
                                   overlay_coords --es e03_coords "media=x,y,w,h; nav=x,y,w,h; info=x,y,w,h"
  run <action> [超时秒] [ext...]
                      端到端：触发探测 → 等待结果落盘 → 自动 collect 到本机 captures/
                      例：run fuel_info 60
                          run vehicle_watch 60 --ei e03_seconds 15
                          run overlay_start 60
                          run all 240
  logcat              实时过滤 E03Probe 日志（Ctrl+C 退出）
  report              拉取报告/摘要/boot-events/浮窗 summary 到工程根目录
  boot-log            拉取开机事件与心跳日志 boot-events.txt 到工程根目录
  collect [标签]      一键归档报告/摘要/boot-events/E03Probe 浮窗诊断/logcat/设备与浮窗状态/
                      截图/摘要判据到 captures/<时间戳>[-标签]/，并更新 captures/LATEST.txt
  pull [标签]         同 collect
  latest              打印最近一次 collect 的本机目录
  run-all [超时秒]    安装 + 触发一键全部探测（e03_action=all）+ 等待 ALL_DONE + 自动 collect
  uninstall           卸载探针
  shell               进入车机 shell
环境变量覆盖：E03_ADB / E03_PYTHON / E03_CACHE
EOF
}

action="${1:-help}"
if [ "$action" = "help" ] || [ "$action" = "--help" ]; then
  print_help
  exit 0
fi
resolve_adb_env
ADB="$ADB"
# 注意：Git Bash/MSYS 会把 /sdcard/... 自动改写成 Windows 路径，
# 因此所有含车机远程路径的 adb 调用必须局部设置 MSYS_NO_PATHCONV=1，
# 同时本地目标路径用 to_win_path 显式转换（不能全局关闭路径转换，否则 /c/... 本地路径失效）。

# 统计车机报告中的 ALL_DONE 行数，用于 run-all / run all 判断「新一轮」是否完成
done_count() {
  local n
  n="$(MSYS_NO_PATHCONV=1 "$ADB" shell "grep -c ALL_DONE $REMOTE_REPORT 2>/dev/null || true" 2>/dev/null | tr -d '\r' | head -1 || true)"
  if [[ "${n:-}" =~ ^[0-9]+$ ]]; then echo "$n"; else echo 0; fi
}

# 统计「结果块」数量：每次 record()/runAsync() 都会写 === 结果结束：TAG ===
block_count() {
  local n
  n="$(MSYS_NO_PATHCONV=1 "$ADB" shell "grep -c '=== 结果结束：' $REMOTE_REPORT 2>/dev/null || true" 2>/dev/null | tr -d '\r' | head -1 || true)"
  if [[ "${n:-}" =~ ^[0-9]+$ ]]; then echo "$n"; else echo 0; fi
}

# 一键归档：把车机端所有探针产物拉回本机 captures/<时间戳>[-标签]/
do_collect() {
  local LABEL="${1:-}"
  require_device || return 1
  local STAMP DIR N
  STAMP=$(date +%Y%m%d-%H%M%S)
  DIR="$ROOT/captures/$STAMP"
  [ -n "$LABEL" ] && DIR="$DIR-$LABEL"
  N=2
  while [ -e "$DIR" ]; do DIR="$ROOT/captures/$STAMP-$LABEL-$N"; N=$((N + 1)); done
  mkdir -p "$DIR"

  echo "=== 采集到 $DIR ==="
  if MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_REPORT" "$(to_win_path "$DIR/probe-report.txt")" >/dev/null 2>&1; then
    echo "  [OK] probe-report.txt ($(wc -c < "$DIR/probe-report.txt") bytes)"
  else
    echo "  [WARN] 车机端报告文件不存在，请先在 App 内运行探测或用 run <action>"
  fi
  if MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_SUMMARY" "$(to_win_path "$DIR/probe-summary.txt")" >/dev/null 2>&1; then
    echo "  [OK] probe-summary.txt ($(wc -c < "$DIR/probe-summary.txt") bytes)"
  else
    echo "  [WARN] 车机端摘要文件不存在"
  fi
  if MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_BOOTLOG" "$(to_win_path "$DIR/boot-events.txt")" >/dev/null 2>&1; then
    echo "  [OK] boot-events.txt ($(wc -c < "$DIR/boot-events.txt") bytes)"
  else
    echo "  [WARN] 车机端 boot-events.txt 不存在（尚未收到开机广播或服务未写入）"
  fi
  mkdir -p "$DIR/E03Probe/logs"
  local overlay_any=0
  for pair in "summary.txt:summary.txt" "coords.txt:coords.txt" \
              "logs/boot-events.txt:logs/boot-events.txt" \
              "logs/probe-report.txt:logs/probe-report.txt" \
              "logs/probe-summary.txt:logs/probe-summary.txt"; do
    local rfile="${pair%%:*}" lfile="${pair##*:}"
    if MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_OVERLAY/$rfile" "$(to_win_path "$DIR/E03Probe/$lfile")" >/dev/null 2>&1; then
      overlay_any=1
    fi
  done
  if [ "$overlay_any" -eq 1 ]; then
    echo "  [OK] E03Probe/（浮窗诊断：summary.txt / coords.txt / logs/）"
  else
    echo "  [WARN] 车机端无 E03Probe/（未执行浮窗导出或尚未生成；可先 run overlay_export 60）"
  fi

  # logcat 环形缓冲中的探针日志单独落盘（带超时保护，避免设备卡住时挂起）
  if command -v timeout >/dev/null 2>&1; then
    timeout 30 "$ADB" logcat -d -v time 2>/dev/null | grep "E03Probe" > "$DIR/logcat-E03Probe.txt" || true
  else
    "$ADB" logcat -d -v time 2>/dev/null | grep "E03Probe" > "$DIR/logcat-E03Probe.txt" || true
  fi
  echo "  [OK] logcat-E03Probe.txt ($(wc -l < "$DIR/logcat-E03Probe.txt") 行)"

  # 设备与包信息快照
  {
    echo "采集时间: $(date '+%Y-%m-%d %H:%M:%S')"
    echo "=== adb devices ==="
    "$ADB" devices -l
    echo "=== getprop ==="
    for p in ro.build.version.release ro.build.version.sdk ro.product.manufacturer \
             ro.product.model ro.build.display.id ro.build.id ro.hardware; do
      printf "%s=" "$p"
      "$ADB" shell getprop "$p" | tr -d '\r'
    done
    echo "=== 探针包信息 ==="
    "$ADB" shell dumpsys package "$PKG" | grep -E "versionCode|versionName|firstInstallTime|lastUpdateTime" | head -10
    echo "=== 关键 appops / 开机计数 ==="
    "$ADB" shell appops get "$PKG" SYSTEM_ALERT_WINDOW 2>&1 || true
    "$ADB" shell appops get "$PKG" GET_USAGE_STATS 2>&1 || true
    "$ADB" shell settings get global boot_count 2>&1 || true
  } > "$DIR/device.txt" 2>&1 || true
  echo "  [OK] device.txt"

  # 浮窗/服务/权限状态快照（H1-H6 的车机侧证据）
  {
    echo "采集时间: $(date '+%Y-%m-%d %H:%M:%S')"
    echo "=== appops ==="
    "$ADB" shell appops get "$PKG" SYSTEM_ALERT_WINDOW 2>&1 || true
    "$ADB" shell appops get "$PKG" GET_USAGE_STATS 2>&1 || true
    echo "=== services ==="
    "$ADB" shell dumpsys activity services "$PKG" 2>&1 | grep -E "ServiceRecord|OverlayService|ProbeService|isForeground|startRequested" | head -60 || true
    echo "=== windows (e03probe / overlay) ==="
    "$ADB" shell dumpsys window windows 2>&1 | grep -iE "e03probe|TYPE_APPLICATION_OVERLAY|mCurrentFocus|mFocusedApp" | head -100 || true
    echo "=== boot_count / elapsed ==="
    "$ADB" shell settings get global boot_count 2>&1 || true
    "$ADB" shell cat /proc/uptime 2>&1 || true
  } > "$DIR/overlay-state.txt" 2>&1 || true
  echo "  [OK] overlay-state.txt"

  # 截图（浮窗覆盖/标定模式证据；失败不阻塞）
  if command -v timeout >/dev/null 2>&1; then
    timeout 25 "$ADB" exec-out screencap -p > "$DIR/screenshot.png" 2>/dev/null || true
  else
    "$ADB" exec-out screencap -p > "$DIR/screenshot.png" 2>/dev/null || true
  fi
  if [ -s "$DIR/screenshot.png" ] && [ "$(wc -c < "$DIR/screenshot.png")" -gt 1000 ]; then
    echo "  [OK] screenshot.png ($(wc -c < "$DIR/screenshot.png") bytes)"
  else
    rm -f "$DIR/screenshot.png"
    echo "  [WARN] screenshot 获取失败（可忽略）"
  fi

  if [ -f "$DIR/probe-report.txt" ] && [ -f "$ROOT/digest.py" ]; then
    if "$PYTHON" "$ROOT/digest.py" "$DIR" "$DIR/digest.md" >/dev/null 2>&1; then
      echo "  [OK] digest.md"
    else
      echo "  [WARN] digest.md 生成失败，可手动运行：$PYTHON digest.py \"$DIR\""
    fi
  fi

  # 文件清单与校验和，便于后续开发定位/复现
  {
    echo "采集时间: $(date '+%Y-%m-%d %H:%M:%S')"
    echo "目录: $DIR"
    echo "=== 文件清单（bytes  path） ==="
    find "$DIR" -type f -printf "%s\t%p\n" 2>/dev/null | sort -k2 || true
    echo "=== sha256 ==="
    (cd "$DIR" && find . -type f ! -name manifest.txt -print0 2>/dev/null | sort -z | xargs -0 sha256sum 2>/dev/null) || true
  } > "$DIR/manifest.txt" 2>&1 || true
  echo "  [OK] manifest.txt"

  mkdir -p "$ROOT/captures"
  printf '%s\n' "$DIR" > "$ROOT/captures/LATEST.txt"
  echo "归档完成：$DIR"
  echo "最新目录指针：$ROOT/captures/LATEST.txt"
  echo "快速查看：cat \"$DIR/digest.md\"（若生成）或直接打开目录"
}

# 端到端：触发 action → 等待结果落盘 → 自动 collect
run_action() {
  local ACTION="${1:-}"
  if [ -z "$ACTION" ]; then
    echo "用法: bash debug-adb.sh run <e03_action> [超时秒] [ext...]"
    echo "示例: bash debug-adb.sh run fuel_info 60"
    echo "      bash debug-adb.sh run vehicle_watch 60 --ei e03_seconds 15"
    echo "      bash debug-adb.sh run all 240"
    return 1
  fi
  shift
  local TIMEOUT=120
  if [ $# -gt 0 ] && [[ "${1:-}" =~ ^[0-9]+$ ]]; then
    TIMEOUT="$1"
    shift
  fi
  require_device || return 1
  local BASE
  if [ "$ACTION" = "all" ]; then
    BASE="$(done_count)"
  else
    BASE="$(block_count)"
  fi
  "$ADB" shell am force-stop "$PKG" >/dev/null 2>&1 || true
  "$ADB" shell am start -n "$PKG/.MainActivity" --es e03_action "$ACTION" "$@" >/dev/null
  echo "已触发 e03_action=$ACTION（基线标记=$BASE，等待结果落盘，超时 ${TIMEOUT}s）..."
  local DEADLINE FOUND CUR
  DEADLINE=$(( $(date +%s) + TIMEOUT ))
  FOUND=0
  while [ "$(date +%s)" -lt "$DEADLINE" ]; do
    if [ "$ACTION" = "all" ]; then
      CUR="$(done_count)"
    else
      CUR="$(block_count)"
    fi
    if [ "$CUR" -gt "$BASE" ]; then
      FOUND=1
      break
    fi
    sleep 2
  done
  if [ "$FOUND" -eq 1 ]; then
    echo "检测到结果落盘（$ACTION），开始归档"
    sleep 1
  else
    echo "[警告] 等待超时（${TIMEOUT}s），仍归档当前已有报告；请检查车机是否卡住、权限未授或该 action 无结果块"
  fi
  do_collect "run-$ACTION"
}

run_all() {
  local TIMEOUT="${1:-240}"
  require_device || exit 1
  bash "$SCRIPT_DIR/debug-adb.sh" install
  bash "$SCRIPT_DIR/debug-adb.sh" run all "$TIMEOUT"
}

action="${1:-help}"
case "$action" in
  devices)
    "$ADB" devices -l
    ;;
  connect)
    if [ -z "${2:-}" ]; then
      echo "用法: bash debug-adb.sh connect <车机IP:端口>，例：connect 192.168.1.50:5555"
      exit 1
    fi
    "$ADB" connect "$2"
    "$ADB" devices -l
    ;;
  disconnect)
    "$ADB" disconnect
    ;;
  info)
    require_device || exit 1
    echo "=== 车机系统信息 ==="
    for p in ro.build.version.release ro.build.version.sdk ro.product.model ro.build.display.id; do
      printf "%-28s " "$p"
      "$ADB" shell getprop "$p" | tr -d '\r'
    done
    echo "=== 已配对蓝牙设备 ==="
    "$ADB" shell dumpsys bluetooth_manager | grep -iE "Bonded|Address:" | head -20 || true
    ;;
  install)
    require_device || exit 1
    [ -f "$APK" ] || die "未找到 APK：$APK，请先运行 bash build-lightweight.sh"
    "$ADB" install -r -g "$APK"
    ;;
  uninstall)
    require_device || exit 1
    "$ADB" uninstall "$PKG"
    ;;
  launch)
    require_device || exit 1
    # 车机 monkey 因无物理按键会报 SYS_KEYS 错误退出，改用显式组件启动
    "$ADB" shell am force-stop "$PKG" >/dev/null 2>&1 || true
    "$ADB" shell am start -n "$PKG/.MainActivity"
    ;;
  probe)
    require_device || exit 1
    shift
    "$ADB" shell am force-stop "$PKG" >/dev/null 2>&1 || true
    "$ADB" shell am start -n "$PKG/.MainActivity" "$@"
    echo "提示：probe 只触发不等待；需要自动等待并拉回本机请用：bash debug-adb.sh run <action> [超时秒] [ext...]"
    ;;
  run)
    shift || true
    run_action "$@"
    ;;
  logcat)
    require_device || exit 1
    "$ADB" logcat -v time | grep --line-buffered "E03Probe"
    ;;
  report)
    require_device || exit 1
    MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_REPORT" "$(to_win_path "$ROOT/probe-report.txt")" || echo "[警告] 车机端报告文件不存在"
    MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_SUMMARY" "$(to_win_path "$ROOT/probe-summary.txt")" >/dev/null 2>&1 || true
    MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_BOOTLOG" "$(to_win_path "$ROOT/boot-events.txt")" >/dev/null 2>&1 || true
    MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_OVERLAY_SUMMARY" "$(to_win_path "$ROOT/overlay-summary.txt")" >/dev/null 2>&1 || true
    MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_OVERLAY_COORDS" "$(to_win_path "$ROOT/overlay-coords.txt")" >/dev/null 2>&1 || true
    ;;
  boot-log)
    require_device || exit 1
    MSYS_NO_PATHCONV=1 "$ADB" pull "$REMOTE_BOOTLOG" "$(to_win_path "$ROOT/boot-events.txt")" || echo "[警告] 车机端 boot-events.txt 不存在（尚未收到开机广播或服务未写入）"
    ;;
  collect|pull)
    shift || true
    do_collect "${1:-}"
    ;;
  latest)
    if [ -f "$ROOT/captures/LATEST.txt" ]; then
      cat "$ROOT/captures/LATEST.txt"
    else
      echo "暂无采集记录（先执行 bash debug-adb.sh collect 或 run <action>）"
    fi
    ;;
  run-all)
    shift || true
    run_all "${1:-240}"
    ;;
  shell)
    require_device || exit 1
    "$ADB" shell
    ;;
  *)
    print_help
    ;;
esac
