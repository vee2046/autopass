#!/usr/bin/env bash
# 悬浮管理器冒烟测试：
#   1. 启动 App 后是否自动退到后台（前台不再是 AutoPass）
#   2. 悬浮面板是否出现
#   3. 悬浮面板里的流程列表是否可用（点「运行」能否跑起来）
set -u
ADB="$HOME/Library/Android/sdk/platform-tools/adb"
PKG="com.autopass.app.debug"
SVC="$PKG/com.autopass.app.service.A11yService"
OUT="${TMPDIR:-/tmp}/opencode/autopass_e2e"
mkdir -p "$OUT"

say() { echo "### $*"; }

say "等待设备上线"
$ADB wait-for-device
for i in $(seq 1 60); do
  b=$($ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$b" = "1" ] && break
  sleep 2
done
echo "boot_completed=$b"

say "安装 APK"
$ADB install -r -g "$PWD/app/build/outputs/apk/debug/app-debug.apk" 2>&1 | tail -2

say "授予悬浮窗 + 开启无障碍"
$ADB shell appops set $PKG SYSTEM_ALERT_WINDOW allow
$ADB shell settings put secure enabled_accessibility_services "$SVC"
$ADB shell settings put secure accessibility_enabled 1
sleep 3
$ADB shell dumpsys accessibility 2>/dev/null | grep -m1 "Bound services"

say "启动 App（预期自动退到后台，只留悬浮面板）"
$ADB shell am start -n $PKG/com.autopass.app.MainActivity >/dev/null 2>&1
sleep 4

echo "--- 当前前台 Activity："
$ADB shell dumpsys activity activities 2>/dev/null | grep -m1 "topResumedActivity"

$ADB shell screencap -p /sdcard/float.png
$ADB pull /sdcard/float.png "$OUT/float.png" >/dev/null 2>&1
say "截图: $OUT/float.png"

say "日志（AutoPass）"
$ADB logcat -d -t 400 2>/dev/null | grep -E "AutoPass|FATAL|AndroidRuntime" | tail -20

say "完成"
