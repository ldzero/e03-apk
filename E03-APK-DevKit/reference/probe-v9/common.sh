#!/usr/bin/env bash
# 离线环境发现与公共工具（被 build-lightweight.sh / debug-adb.sh / offline-check.sh 共用）
#
# 设计原则：
#   1. 不访问网络、不调用 Gradle/SDK Manager，只用本机已有组件；
#   2. 不写死用户目录与 JDK 路径，按环境变量 → PATH → 候选目录顺序自动发现；
#   3. 依赖缺失时给出明确的离线恢复指引，而不是含糊报错或自动下载。
#
# 可覆盖的环境变量：
#   E03_CACHE / E03_JAVA_BIN / E03_ANDROID_JAR / E03_BUILD_TOOLS / E03_ADB / E03_PYTHON
#   ANDROID_HOME / JAVA_HOME

# 脚本所在目录（不再是硬编码绝对路径）
E03_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# 缓存优先取同级目录 .build-tools-cache，兼容原工作区布局
if [ -n "${E03_CACHE:-}" ]; then
  E03_CACHE="$E03_CACHE"
elif [ -d "$E03_ROOT/../.build-tools-cache" ]; then
  E03_CACHE="$(cd "$E03_ROOT/../.build-tools-cache" && pwd)"
else
  E03_CACHE="C:/Users/admin/WorkBuddy/2026-12-28-14-54-41/.build-tools-cache"
fi

# MSYS/Git Bash 路径 → Windows 路径（供 javac -cp 等 Java 参数使用）
to_win_path() {
  if command -v cygpath >/dev/null 2>&1; then
    cygpath -m "$1"
  else
    printf '%s' "$1" | sed 's|^/\([a-zA-Z]\)/|\1:/|'
  fi
}

die() {
  echo "[错误] $*" >&2
  echo "" >&2
  offline_hint >&2
  exit 1
}

offline_hint() {
  cat >&2 <<'EOF'
离线恢复指引（全程只用本机已有文件，不联网）：
  1) 若 .build-tools-cache/ 缺失，先找本机备份中的三个 zip：
     platform-29_r05.zip / build-tools_r29.0.3-windows.zip / platform-tools-latest-windows.zip
  2) 将 zip 放进 .build-tools-cache/ 后执行：bash offline-check.sh restore
  3) 也可直接用环境变量指向已有组件：
     E03_JAVA_BIN / E03_ANDROID_JAR / E03_BUILD_TOOLS / E03_ADB / E03_PYTHON
EOF
}

find_jdk_bin() {
  local cands=() d sub j
  # 显式覆盖必须严格生效，避免静默回退到另一套 JDK
  if [ -n "${E03_JAVA_BIN:-}" ]; then
    if [ -f "$E03_JAVA_BIN/javac.exe" ] && [ -f "$E03_JAVA_BIN/java.exe" ] \
       && [ -f "$E03_JAVA_BIN/keytool.exe" ]; then
      echo "$E03_JAVA_BIN"; return 0
    fi
    if [ -f "$E03_JAVA_BIN/javac" ] && [ -f "$E03_JAVA_BIN/java" ] \
       && [ -f "$E03_JAVA_BIN/keytool" ]; then
      echo "$E03_JAVA_BIN"; return 0
    fi
    return 1
  fi
  [ -n "${JAVA_HOME:-}" ] && cands+=("$JAVA_HOME/bin" "$JAVA_HOME")
  j="$(command -v javac 2>/dev/null || true)"
  [ -n "$j" ] && cands+=("$(dirname "$j")")
  cands+=("/c/Program Files/BurpSuiteCommunity/jre/bin")
  for d in "/c/Program Files/Java" "/c/Program Files/Eclipse Adoptium" \
           "/c/Program Files/Microsoft/jdk" "/c/Program Files/Android/Android Studio/jbr"; do
    if [ -d "$d" ]; then
      for sub in "$d"/*/bin "$d"/bin; do
        [ -d "$sub" ] && cands+=("$sub")
      done
    fi
  done
  for c in "${cands[@]}"; do
    if [ -f "$c/javac.exe" ] && [ -f "$c/java.exe" ] && [ -f "$c/keytool.exe" ]; then
      echo "$c"; return 0
    fi
    if [ -f "$c/javac" ] && [ -f "$c/java" ] && [ -f "$c/keytool" ]; then
      echo "$c"; return 0
    fi
  done
  return 1
}

find_android_jar() {
  local cands=()
  if [ -n "${E03_ANDROID_JAR:-}" ]; then
    [ -f "$E03_ANDROID_JAR" ] && { echo "$E03_ANDROID_JAR"; return 0; }
    return 1
  fi
  [ -n "${ANDROID_HOME:-}" ] && cands+=(
    "$ANDROID_HOME/platforms/android-29/android.jar"
    "$ANDROID_HOME/platforms/android-10/android.jar"
  )
  cands+=(
    "$E03_CACHE/sdk/platforms/android-29/android.jar"
    "$E03_CACHE/sdk/platforms/android-10/android.jar"
  )
  local c
  for c in "${cands[@]}"; do
    [ -f "$c" ] && { echo "$c"; return 0; }
  done
  return 1
}

find_build_tools() {
  local cands=() base d
  if [ -n "${E03_BUILD_TOOLS:-}" ]; then
    if [ -f "$E03_BUILD_TOOLS/aapt2.exe" ] && [ -f "$E03_BUILD_TOOLS/lib/dx.jar" ] \
       && [ -f "$E03_BUILD_TOOLS/zipalign.exe" ] && [ -f "$E03_BUILD_TOOLS/lib/apksigner.jar" ]; then
      echo "$E03_BUILD_TOOLS"; return 0
    fi
    return 1
  fi
  for base in "${ANDROID_HOME:-}" "$E03_CACHE/sdk/build-tools"; do
    if [ -n "$base" ] && [ -d "$base" ]; then
      for d in "$base"/*; do
        [ -d "$d" ] && cands+=("$d")
      done
    fi
  done
  local c
  for c in "${cands[@]}"; do
    if [ -f "$c/aapt2.exe" ] && [ -f "$c/lib/dx.jar" ] \
       && [ -f "$c/zipalign.exe" ] && [ -f "$c/lib/apksigner.jar" ]; then
      echo "$c"; return 0
    fi
  done
  return 1
}

find_adb() {
  local cands=() a
  if [ -n "${E03_ADB:-}" ]; then
    [ -f "$E03_ADB" ] && { echo "$E03_ADB"; return 0; }
    return 1
  fi
  cands+=("$E03_CACHE/platform-tools/adb.exe" "$E03_CACHE/platform-tools/adb")
  [ -n "${ANDROID_HOME:-}" ] && cands+=(
    "$ANDROID_HOME/platform-tools/adb.exe" "$ANDROID_HOME/platform-tools/adb"
  )
  a="$(command -v adb 2>/dev/null || true)"
  [ -n "$a" ] && cands+=("$a")
  local c
  for c in "${cands[@]}"; do
    [ -f "$c" ] && { echo "$c"; return 0; }
  done
  return 1
}

find_python() {
  local cands=() p
  if [ -n "${E03_PYTHON:-}" ]; then
    [ -f "$E03_PYTHON" ] && { echo "$E03_PYTHON"; return 0; }
    return 1
  fi
  p="$(command -v python3 2>/dev/null || command -v python 2>/dev/null || true)"
  [ -n "$p" ] && cands+=("$p")
  local c
  for c in "${cands[@]}"; do
    [ -f "$c" ] && { echo "$c"; return 0; }
  done
  return 1
}

# 解析构建环境：成功返回 0 并设置全局变量；缺失则 die
resolve_build_env() {
  JAVA_BIN="$(find_jdk_bin || true)"
  [ -n "$JAVA_BIN" ] || die "未找到可用的 JDK（需 javac/java/keytool）"
  if [ -f "$JAVA_BIN/javac.exe" ]; then EXE=".exe"; else EXE=""; fi
  JAVAC="$JAVA_BIN/javac$EXE"
  JAVA="$JAVA_BIN/java$EXE"
  KEYTOOL="$JAVA_BIN/keytool$EXE"

  ANDROID_JAR="$(find_android_jar || true)"
  [ -n "$ANDROID_JAR" ] || die "未找到 android.jar（API 29 / android-10）"

  BT="$(find_build_tools || true)"
  [ -n "$BT" ] || die "未找到完整 build-tools（需 aapt2.exe / lib/dx.jar / zipalign.exe / lib/apksigner.jar）"

  PYTHON="$(find_python || true)"
  [ -n "$PYTHON" ] || die "未找到 Python 3（用于编译脚本与摘要解析）"

  export E03_ROOT E03_CACHE
}

# 解析 ADB（不强制要求 SDK / JDK）
resolve_adb_env() {
  PYTHON="$(find_python || true)"
  [ -n "$PYTHON" ] || die "未找到 Python 3"
  ADB="$(find_adb || true)"
  [ -n "$ADB" ] || die "未找到 adb.exe"
  export E03_ROOT E03_CACHE
}

# 检查至少有 1 台处于 device 状态的设备，避免后续命令全部静默失败
require_device() {
  local out
  out="$("$ADB" devices 2>/dev/null || true)"
  if ! printf '%s\n' "$out" | grep -qE '^[^[:space:]]+[[:space:]]+device([[:space:]]|$)'; then
    echo "[错误] 未检测到已授权的车机（adb devices 无 device 状态）" >&2
    printf '%s\n' "$out" | grep -v '^$' >&2 || true
    echo "" >&2
    echo "排查：1) USB 调试是否开启并已点「允许」；2) 无线连接用 bash debug-adb.sh connect <IP:端口>" >&2
    return 1
  fi
  return 0
}
