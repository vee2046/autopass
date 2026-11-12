#!/usr/bin/env bash
# 校验 Permissions.kt 里用到的每个系统 Intent 都能正确解析到目标页面
set -u
SDK="${SDK:-$HOME/Library/Android/sdk}"
ADB="$SDK/platform-tools/adb"
PKG="com.autopass.app.debug"
SVC="$PKG/com.autopass.app.service.A11yService"

say() { echo "### $*"; }

check() {
  local label="$1"; shift
  local out
  out=$("$ADB" shell "cmd package resolve-activity --brief -a $1 $2" 2>/dev/null | tail -1)
  echo "  $label -> ${out:-<无法解析>}"
}

say "系统 Intent 解析检查（$PKG）"
check "无障碍列表页"        android.settings.ACCESSIBILITY_SETTINGS ""
check "悬浮窗开关页"        android.settings.MANAGE_OVERLAY_PERMISSION "-d package:$PKG"
check "应用详情页"          android.settings.APPLICATION_DETAILS_SETTINGS "-d package:$PKG"
check "电池优化设置页"      android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS ""
check "电池优化一键弹窗"    android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS "-d package:$PKG"
check "应用通知设置页"      android.settings.APP_NOTIFICATION_SETTINGS "-d package:$PKG"

say "实际跳转测试（逐个打开并查看当前 Activity）"
for spec in \
  "android.settings.ACCESSIBILITY_SETTINGS|" \
  "android.settings.MANAGE_OVERLAY_PERMISSION|-d package:$PKG" \
  "android.settings.APPLICATION_DETAILS_SETTINGS|-d package:$PKG" \
  "android.settings.IGNORE_BATTERY_OPTIMIZATION_SETTINGS|" \
  "android.settings.APP_NOTIFICATION_SETTINGS|-d package:$PKG" ; do
  act="${spec%%|*}"
  extra="${spec#*|}"
  "$ADB" shell "am start -a $act $extra" >/dev/null 2>&1
  sleep 2
  resumed=$("$ADB" shell "dumpsys activity activities | grep -m1 'mResumedActivity'" 2>/dev/null | sed 's/.* u0 //; s/ .*//')
  echo "  $act -> $resumed"
  "$ADB" shell input keyevent KEYCODE_BACK >/dev/null 2>&1
  sleep 1
done

say "完成"
