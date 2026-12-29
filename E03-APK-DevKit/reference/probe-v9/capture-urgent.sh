#!/usr/bin/env bash
# 紧急只读提取：HOME/系统服务/框架/运行态/私有数据（车机即将断电时优先执行）
set -u
ROOT="$(cd "$(dirname "$0")" && pwd)"
ADB="${E03_ADB:-/c/Users/admin/WorkBuddy/2026-12-28-14-54-41/.build-tools-cache/platform-tools/adb.exe}"
STAMP="$(date +%Y%m%d-%H%M%S)"
DEST="$ROOT/e03-system-capture/$STAMP"
mkdir -p "$DEST/apk" "$DEST/framework" "$DEST/data" "$DEST/dumps" "$DEST/etc"
log() { echo "[$(date +%H:%M:%S)] $*"; }
run_shell() { MSYS_NO_PATHCONV=1 "$ADB" shell "$@" 2>&1; }
dump() { local name="$1"; shift; MSYS_NO_PATHCONV=1 "$ADB" shell "$@" > "$DEST/dumps/$name" 2>&1 || true; }

log "DEST=$DEST"
log "device: $("$ADB" get-state 2>&1)"
run_shell "id" > "$DEST/dumps/id.txt" 2>&1 || true
run_shell "getprop" > "$DEST/dumps/props.txt" 2>&1 || true
run_shell "pm list packages -s -f" > "$DEST/dumps/packages-system.txt" 2>&1 || true
run_shell "pm list packages -3 -f" > "$DEST/dumps/packages-third.txt" 2>&1 || true
run_shell "pm list packages -s -f | grep -iE 'dim|ecarx|chima|launcher|autonavi|systemui|vulcan|navi|gesture|notify|statemanager|ui_interaction|car' | head -120" > "$DEST/dumps/selected-paths.txt" 2>&1 || true
run_shell "ps -A | grep -iE 'ecarx|dim|launcher|autonavi|car|vulcan|systemui'" > "$DEST/dumps/ps-ecarx.txt" 2>&1 || true
run_shell "dumpsys activity services" > "$DEST/dumps/activity-services.txt" 2>&1 || true
run_shell "dumpsys package ecarx.launcher3" > "$DEST/dumps/launcher-package.txt" 2>&1 || true
run_shell "dumpsys car_service get-carpropertyconfig" > "$DEST/dumps/carpropertyconfig.txt" 2>&1 || true
run_shell "settings list global" > "$DEST/dumps/settings-global.txt" 2>&1 || true
run_shell "settings list secure" > "$DEST/dumps/settings-secure.txt" 2>&1 || true
run_shell "settings list system" > "$DEST/dumps/settings-system.txt" 2>&1 || true
run_shell "getenforce; ls -la /data/system | grep -iE 'policy|app|boot|white|auto|ecarx'" > "$DEST/dumps/data-system-candidates.txt" 2>&1 || true

log "1) HOME launcher dir"
MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /system/priv-app -cf - XCLauncher3" > "$DEST/apk/XCLauncher3.tar" 2>"$DEST/apk/XCLauncher3.err" || true
log "   size=$(wc -c < "$DEST/apk/XCLauncher3.tar" 2>/dev/null || echo 0)"

log "2) framework jars"
MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /system/framework -cf - ecarx.adaptapi.jar services.jar framework.jar" > "$DEST/framework/framework-jars.tar" 2>"$DEST/framework/framework-jars.err" || true
log "   size=$(wc -c < "$DEST/framework/framework-jars.tar" 2>/dev/null || echo 0)"

log "3) launcher private data"
MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /data/data -cf - ecarx.launcher3" > "$DEST/data/launcher-data.tar" 2>"$DEST/data/launcher-data.err" || true
log "   size=$(wc -c < "$DEST/data/launcher-data.tar" 2>/dev/null || echo 0)"

log "4) selected system APKs (ecarx/dim/car/launcher/navi/etc.)"
PATHS="$(run_shell "pm list packages -s -f | grep -iE 'dim|ecarx|chima|launcher|vulcan|systemui|statemanager|notify|ui_interaction|gesture|navi' | grep -v -i autonavi | sed 's/^package://' | cut -d= -f1" | tr '\n' ' ')"
log "   count=$(echo $PATHS | wc -w)"
if [ -n "$PATHS" ]; then
  MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -cf - $PATHS" > "$DEST/apk/selected-system-apks.tar" 2>"$DEST/apk/selected-system-apks.err" || true
  log "   size=$(wc -c < "$DEST/apk/selected-system-apks.tar" 2>/dev/null || echo 0)"
fi

log "5) high德 APK"
AMAP="$(run_shell "pm list packages -s -f | grep -i autonavi | sed 's/^package://' | cut -d= -f1" | tr '\n' ' ')"
if [ -n "$AMAP" ]; then
  MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -cf - $AMAP" > "$DEST/apk/autonavi-amap.tar" 2>"$DEST/apk/autonavi-amap.err" || true
  log "   size=$(wc -c < "$DEST/apk/autonavi-amap.tar" 2>/dev/null || echo 0)"
fi

log "6) data/system key files"
MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /data/system -cf - packages.xml packages-list.xml users.xml 2>/dev/null" > "$DEST/data/data-system-key.tar" 2>"$DEST/data/data-system-key.err" || true
log "   size=$(wc -c < "$DEST/data/data-system-key.tar" 2>/dev/null || echo 0)"

log "7) vendor/etc + vendor/bin/hw listing"
run_shell "ls -la /vendor/etc /vendor/bin/hw" > "$DEST/etc/vendor-listing.txt" 2>&1 || true
MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /vendor -cf - etc" > "$DEST/etc/vendor-etc.tar" 2>"$DEST/etc/vendor-etc.err" || true
log "   vendor-etc size=$(wc -c < "$DEST/etc/vendor-etc.tar" 2>/dev/null || echo 0)"

log "8) manifest"
( cd "$DEST" && find . -type f -printf '%s\t%p\n' | sort -k2 > manifest.txt 2>/dev/null || true )
log "DONE DEST=$DEST"
echo "$DEST" > "$ROOT/e03-system-capture/LATEST.txt"
