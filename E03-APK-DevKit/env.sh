#!/usr/bin/env bash
# E03 APK 开发环境（Git Bash / MSYS）
# 用法： source /d/E03-APK-DevKit/env.sh
E03_KIT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
export E03_KIT_ROOT
export JAVA_HOME="$E03_KIT_ROOT/tools/jdk"
export ANDROID_HOME="$E03_KIT_ROOT/tools/android-sdk"
export E03_JAVA_BIN="$JAVA_HOME/bin"
export E03_ANDROID_JAR="$ANDROID_HOME/platforms/android-10/android.jar"
export E03_BUILD_TOOLS="$ANDROID_HOME/build-tools/android-10"
export E03_ADB="$ANDROID_HOME/platform-tools/adb.exe"
if [ -x "/d/Programs/Python/Python38/python.exe" ]; then
  export E03_PYTHON="/d/Programs/Python/Python38/python.exe"
else
  export E03_PYTHON="$(command -v python3 || command -v python || true)"
fi
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/android-10:$PATH"
echo "E03 kit env ready: $E03_KIT_ROOT"
echo "  E03_ANDROID_JAR=$E03_ANDROID_JAR"
echo "  E03_BUILD_TOOLS=$E03_BUILD_TOOLS"
echo "  E03_ADB=$E03_ADB"
