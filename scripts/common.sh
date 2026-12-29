#!/usr/bin/env bash
# 公共环境解析与路径工具（离线构建，不访问网络）
set -euo pipefail

COMMON_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$COMMON_DIR/.." && pwd)"

if [ -f "$ROOT/E03-APK-DevKit/env.sh" ]; then
  # shellcheck disable=SC1091
  source "$ROOT/E03-APK-DevKit/env.sh" >/dev/null
fi

die() {
  echo "[错误] $*" >&2
  exit 1
}

to_win_path() {
  if command -v cygpath >/dev/null 2>&1; then
    cygpath -m "$1"
  else
    printf '%s' "$1" | sed 's|^/\([a-zA-Z]\)/|\1:/|'
  fi
}

require_file() {
  [ -f "$1" ] || die "缺少文件：$1"
}

resolve_java() {
  [ -n "${E03_JAVA_BIN:-}" ] || die "未设置 E03_JAVA_BIN（检查 E03-APK-DevKit/env.sh）"
  if [ -f "$E03_JAVA_BIN/javac.exe" ]; then
    JAVA_EXE="$E03_JAVA_BIN/java.exe"
    JAVAC_EXE="$E03_JAVA_BIN/javac.exe"
    KEYTOOL_EXE="$E03_JAVA_BIN/keytool.exe"
  else
    JAVA_EXE="$E03_JAVA_BIN/java"
    JAVAC_EXE="$E03_JAVA_BIN/javac"
    KEYTOOL_EXE="$E03_JAVA_BIN/keytool"
  fi
  require_file "$JAVA_EXE"
  require_file "$JAVAC_EXE"
  require_file "$KEYTOOL_EXE"
}

resolve_python() {
  # 优先 python（本机为 3.10），避免 env.sh 回退到 WindowsApps 的 python3
  local candidate
  candidate="$(command -v python 2>/dev/null || command -v python3 2>/dev/null || true)"
  if [ -z "$candidate" ] && [ -n "${E03_PYTHON:-}" ] && [ -f "${E03_PYTHON}" ]; then
    candidate="$E03_PYTHON"
  fi
  [ -n "$candidate" ] || die "未找到 Python 3（期望命令 python）"
  "$candidate" -c 'import sys; raise SystemExit(0 if sys.version_info >= (3, 6) else 1)' \
    || die "Python 版本过低：$candidate"
  PYTHON="$candidate"
}

resolve_build_env() {
  resolve_java
  resolve_python
  [ -n "${E03_ANDROID_JAR:-}" ] || die "未设置 E03_ANDROID_JAR（检查 E03-APK-DevKit/env.sh）"
  [ -n "${E03_BUILD_TOOLS:-}" ] || die "未设置 E03_BUILD_TOOLS（检查 E03-APK-DevKit/env.sh）"
  ANDROID_JAR="$E03_ANDROID_JAR"
  BUILD_TOOLS="$E03_BUILD_TOOLS"
  ECARX_JAR="$ROOT/E03-APK-DevKit/extracted/framework/ecarx.adaptapi.jar"
  require_file "$ANDROID_JAR"
  require_file "$BUILD_TOOLS/aapt2.exe"
  require_file "$BUILD_TOOLS/lib/dx.jar"
  require_file "$BUILD_TOOLS/zipalign.exe"
  require_file "$BUILD_TOOLS/lib/apksigner.jar"
  require_file "$BUILD_TOOLS/dexdump.exe"
  require_file "$ECARX_JAR"
}

resolve_adb_env() {
  [ -n "${E03_ADB:-}" ] || die "未设置 E03_ADB（检查 E03-APK-DevKit/env.sh）"
  ADB="$E03_ADB"
  require_file "$ADB"
}

require_device() {
  local out
  out="$("$ADB" devices 2>/dev/null || true)"
  if ! printf '%s\n' "$out" | grep -qE '^[^[:space:]]+[[:space:]]+device([[:space:]]|$)'; then
    echo "[错误] 未检测到已授权的 Android 设备（adb devices 无 device 状态）" >&2
    printf '%s\n' "$out" | grep -v '^$' >&2 || true
    return 1
  fi
  return 0
}

find_latest_apk() {
  local latest
  latest="$(ls -t "$ROOT"/dist/e03-app-*.apk 2>/dev/null | head -1 || true)"
  [ -n "$latest" ] || die "未找到 dist/e03-app-*.apk，请先运行 bash scripts/build.sh"
  printf '%s' "$latest"
}

read_version() {
  local key="$1" value
  value="$(grep -E "^${key}=" "$ROOT/app/version.properties" 2>/dev/null | head -1 | cut -d= -f2- || true)"
  [ -n "$value" ] || die "app/version.properties 缺少 ${key}"
  printf '%s' "$value"
}
