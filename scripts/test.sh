#!/usr/bin/env bash
# 桌面 JVM L2 用例：编译 app/src/main/java 与 app/src/test/java，运行 TestMain
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/common.sh"
resolve_build_env
cd "$ROOT"

TEST_SRC="$ROOT/app/src/test/java"
if [ ! -d "$TEST_SRC" ] || ! find "$TEST_SRC" -name '*.java' -print -quit | grep -q .; then
  echo "暂无 L2 用例（app/src/test/java 为空）"
  exit 0
fi

OUT="$ROOT/build/test"
rm -rf "$OUT"
mkdir -p "$OUT/classes"

find app/src/main/java app/src/test/java -name '*.java' | sort > "$OUT/sources.txt"
"$JAVAC_EXE" --release 8 -encoding UTF-8 \
  -cp "$(to_win_path "$ANDROID_JAR");$(to_win_path "$ECARX_JAR")" \
  -d "$OUT/classes" @"$OUT/sources.txt"

"$JAVA_EXE" -cp "$(to_win_path "$OUT/classes")" com.lynkco.e03app.TestMain \
  | tee "$OUT/test-output.txt"
echo "L2 用例通过"
