#!/usr/bin/env bash
# 安卓安装包真机/模拟器冒烟自检：
# 安装 APK -> 启动 -> 检查进程存活、无启动/渲染崩溃、前台窗口正确 -> 截图
# 用法：bash android/smoke-test.sh [apk路径] [输出截图路径]
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ADB="${ADB:-/home/user/android-tools/android-sdk/platform-tools/adb}"
TOOLS="${ANDROID_TOOLS:-/home/user/android-tools}"
BT="$TOOLS/android-sdk/build-tools/34.0.0"
PKG="com.zichi.quench"
ACTIVITY="$PKG/.MainActivity"
WAIT_SEC="${SMOKE_WAIT:-12}"

APK="${1:-$(ls -t "$ROOT"/releases/android/熄QUENCH-v*.apk 2>/dev/null | head -1)}"
if [ -z "${APK:-}" ] || [ ! -f "$APK" ]; then
  echo "FAIL: 找不到 APK" >&2; exit 2
fi
SHOT="${2:-/tmp/quench-smoke.png}"

echo "== APK 冒烟自检 =="
echo "APK: $APK"
if [ -x "$BT/aapt2" ]; then
  "$BT/aapt2" dump badging "$APK" | head -1
fi

if ! "$ADB" get-state >/dev/null 2>&1; then
  echo "FAIL: 没有在线的安卓设备/模拟器（先启动模拟器再自检）" >&2
  exit 2
fi

echo "[1/5] 安装 APK"
"$ADB" install -r --no-incremental "$APK" >/dev/null

echo "[2/5] 清理旧状态并启动"
"$ADB" shell settings put global hide_error_dialogs 1 >/dev/null 2>&1 || true
"$ADB" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
"$ADB" shell wm dismiss-keyguard >/dev/null 2>&1 || true
"$ADB" shell am force-stop "$PKG" >/dev/null 2>&1 || true
"$ADB" logcat -c || true
"$ADB" shell am start -W -n "$ACTIVITY" >/tmp/quench-smoke-start.txt 2>&1 || true

echo "[3/5] 等待页面加载（${WAIT_SEC}s）"
sleep "$WAIT_SEC"
"$ADB" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true

PID="$("$ADB" shell pidof "$PKG" 2>/dev/null | tr -d '\r' || true)"
if [ -z "$PID" ]; then
  echo "FAIL: 应用启动后进程已退出（闪退）" >&2
  "$ADB" logcat -d -v time | grep -E "FATAL EXCEPTION|Process: $PKG|AndroidRuntime|crash detected|triggered application crash" | tail -40 >&2 || true
  exit 1
fi
echo "应用进程存活 PID=$PID"

FATAL="$("$ADB" logcat -d -v time | grep -E "FATAL EXCEPTION|Process: $PKG|Renderer process.*crash detected|triggering application crash" || true)"
if [ -n "$FATAL" ]; then
  echo "FAIL: 日志中发现崩溃：" >&2
  echo "$FATAL" | tail -40 >&2
  exit 1
fi

FOCUS="$("$ADB" shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus" | head -1 || true)"
if ! echo "$FOCUS" | grep -q "$PKG"; then
  echo "WARN: 当前焦点不是应用（$FOCUS），尝试再等待"
  sleep 5
  FOCUS="$("$ADB" shell dumpsys window 2>/dev/null | grep -E "mCurrentFocus" | head -1 || true)"
fi
if ! echo "$FOCUS" | grep -q "$PKG"; then
  echo "FAIL: 应用不在前台：$FOCUS" >&2
  exit 1
fi
echo "前台窗口正确：$FOCUS"

echo "[4/5] 截取当前画面"
"$ADB" exec-out screencap -p > "$SHOT"
if [ ! -s "$SHOT" ]; then
  echo "FAIL: 截图失败" >&2; exit 1
fi
echo "截图已保存：$SHOT"

echo "[5/5] 通过：应用已安装、启动、存活且无崩溃日志"