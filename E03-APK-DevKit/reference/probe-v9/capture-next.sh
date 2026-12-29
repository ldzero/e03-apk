#!/usr/bin/env bash
# 第二批只读提取：权限/SELinux、init/build.prop、VHAL/车辆库、关键私有数据、运行态快照、策略搜索
set -u
ROOT="$(cd "$(dirname "$0")" && pwd)"
ADB="${E03_ADB:-/c/Users/admin/WorkBuddy/2026-12-28-14-54-41/.build-tools-cache/platform-tools/adb.exe}"
DEST="$ROOT/e03-system-capture/20261229-170931/next"
mkdir -p "$DEST"/{config,dumps,data,vendor,search}
log() { echo "[$(date +%H:%M:%S)] $*"; }
run_shell() { MSYS_NO_PATHCONV=1 "$ADB" shell "$@" 2>&1 | tr -d '\r'; }
dump() { local name="$1"; shift; MSYS_NO_PATHCONV=1 "$ADB" shell "$@" > "$DEST/dumps/$name" 2>&1 || true; }
tar_rel() { local out="$1"; shift; local paths="$*"; if [ -n "$paths" ]; then MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C / -cf - $paths" > "$out" 2>"$out.err" || true; fi; }

log "device=$("$ADB" get-state 2>&1 | tr -d '\r') DEST=$DEST"

# 1) 权限 / SELinux / init / build.prop（相对路径，避免 tar 警告污染）
log "1) permissions/selinux/init/build.prop"
PATHS=""
for p in system/etc/permissions vendor/etc/permissions product/etc/permissions system_ext/etc/permissions \
         system/etc/selinux vendor/etc/selinux system/etc/init vendor/etc/init \
         system/build.prop vendor/build.prop system/etc/prop.default vendor/default.prop; do
  if [ "$(run_shell "test -e /$p && echo yes" | head -1)" = "yes" ]; then PATHS="$PATHS $p"; fi
done
log "   paths=$PATHS"
tar_rel "$DEST/config/config-init-selinux.tar" $PATHS

# 2) 内核/系统基础信息
log "2) kernel/system info"
dump uname.txt "uname -a"
dump mount.txt "mount"
dump df.txt "df -h"
dump partitions.txt "cat /proc/partitions"
MSYS_NO_PATHCONV=1 "$ADB" exec-out "cat /proc/config.gz" > "$DEST/config/kernel-config.gz" 2>"$DEST/config/kernel-config.err" || true
log "   kernel-config size=$(wc -c < "$DEST/config/kernel-config.gz" 2>/dev/null || echo 0)"

# 3) VHAL / 车辆相关二进制与库
log "3) vendor bin/hw + vehicle libs"
tar_rel "$DEST/vendor/vendor-bin-hw.tar" vendor/bin/hw
tar_rel "$DEST/vendor/vendor-lib64-hw.tar" vendor/lib64/hw
LIBS="$(run_shell "find /vendor/lib64 -maxdepth 1 -type f 2>/dev/null | grep -iE 'vehicle|can|ecarx|car|vhal|dim|audio|bt' | sed 's#^/vendor/lib64/##'" | tr '\n' ' ')"
log "   libs count=$(echo $LIBS | wc -w)"
if [ -n "$LIBS" ]; then MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /vendor/lib64 -cf - $LIBS" > "$DEST/vendor/vendor-lib64-vehicle.tar" 2>"$DEST/vendor/vendor-lib64-vehicle.err" || true; fi

# 4) 关键服务私有数据
log "4) private data"
for pkg in com.ecarx.dim_interaction com.ecarx.car com.ecarx.mycar com.ecarx.statemanager.service ecarx.launcher3; do
  if [ "$(run_shell "test -d /data/data/$pkg && echo yes" | head -1)" = "yes" ]; then
    log "   data:$pkg"
    MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /data/data -cf - $pkg" > "$DEST/data/data-$pkg.tar" 2>"$DEST/data/data-$pkg.err" || true
  fi
done
# 高德只取 shared_prefs / databases，避开大离线地图
AMAP_DIRS=""
for d in shared_prefs databases; do
  if [ "$(run_shell "test -d /data/data/com.autonavi.amapauto/$d && echo yes" | head -1)" = "yes" ]; then AMAP_DIRS="$AMAP_DIRS $d"; fi
done
if [ -n "$AMAP_DIRS" ]; then
  MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /data/data/com.autonavi.amapauto -cf - $AMAP_DIRS" > "$DEST/data/amap-prefs-db.tar" 2>"$DEST/data/amap-prefs-db.err" || true
fi
# user_de 数据（若有）
for pkg in com.ecarx.dim_interaction com.ecarx.car com.autonavi.amapauto; do
  if [ "$(run_shell "test -d /data/user_de/0/$pkg && echo yes" | head -1)" = "yes" ]; then
    log "   user_de:$pkg"
    MSYS_NO_PATHCONV=1 "$ADB" exec-out "tar -C /data/user_de/0 -cf - $pkg" > "$DEST/data/user_de-$pkg.tar" 2>"$DEST/data/user_de-$pkg.err" || true
  fi
done

# 5) 运行态快照
log "5) runtime dumps"
dump service-list.txt "service list"
dump car-service-full.txt "dumpsys car_service"
dump dim-dumpsys.txt "dumpsys dim_interaction"
dump ecarxcar-dumpsys.txt "dumpsys ecarxcar_service"
dump bluetooth-dumpsys.txt "dumpsys bluetooth_manager"
dump window-dumpsys.txt "dumpsys window windows"
dump activity-services.txt "dumpsys activity services"
dump package-dim.txt "dumpsys package com.ecarx.dim_interaction"
dump package-ecarxcar.txt "dumpsys package com.ecarx.car"
dump package-amap.txt "dumpsys package com.autonavi.amapauto"
dump data-system-ls.txt "ls -la /data/system"
dump data-ecarx-ls.txt "ls -la /data/data | grep -iE 'ecarx|dim|amap|launcher|systemui|chima'"
dump logcat-full.txt "logcat -d -v threadtime"
dump dmesg.txt "dmesg"

# 6) 关键词搜索（仅小文件，限时）
log "6) keyword search"
run_shell "timeout 25 sh -c \"find /system/etc /vendor/etc /data/system -maxdepth 4 -type f -size -5M 2>/dev/null | xargs grep -l -iE 'AppPolicy|autostart|forbite|whitelist|third part app|dim_interaction' 2>/dev/null | head -80\"" > "$DEST/search/policy-keywords.txt" 2>&1 || true
run_shell "find /system /vendor /data -iname '*AppPolicy*' -o -iname '*autostart*' -o -iname '*whitelist*' 2>/dev/null | head -80" > "$DEST/search/policy-files.txt" 2>&1 || true

# 7) 清单
log "7) manifest"
( cd "$DEST" && find . -type f -printf '%s\t%p\n' | sort -k2 > manifest.txt 2>/dev/null || true )
log "DONE DEST=$DEST"
