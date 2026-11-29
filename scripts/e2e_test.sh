#!/bin/bash
# AutoPass 端到端冒烟测试（模拟器）
set -u
SDK="$HOME/Library/Android/sdk"
ADB="$SDK/platform-tools/adb"
PKG="com.autopass.app.debug"
SVC="com.autopass.app.debug/com.autopass.app.service.A11yService"
OUT="/private/var/folders/6k/m2b9g_xx1wz5fxvzcrv0ybrr0000gn/T/opencode/autopass_e2e"

mkdir -p "$OUT"
say() { echo "### $*"; }

say "等待设备上线"
$ADB wait-for-device
for i in $(seq 1 90); do
  b=$($ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$b" = "1" ] && break
  sleep 5
done
say "boot_completed=$($ADB shell getprop sys.boot_completed | tr -d '\r')"

say "安装 APK"
# 仓库根目录由脚本自身位置推导，换台机器 clone 下来也能跑
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK="$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk"
[ -f "$APK" ] || { echo "找不到 $APK，先跑 ./gradlew assembleDebug"; exit 1; }
$ADB install -r -g "$APK" 2>&1 | tail -3

say "授予悬浮窗"
$ADB shell appops set $PKG SYSTEM_ALERT_WINDOW allow

say "首次启动 App（创建目录）"
$ADB shell am start -n $PKG/com.autopass.app.MainActivity >/dev/null 2>&1
sleep 5

say "注入测试流程 flows.json"
cat > "$OUT/flows.json" <<'JSON'
[
  {
    "id": "test-flow-1",
    "name": "E2E测试流程",
    "description": "",
    "loopMode": "ONCE",
    "loopCount": 1,
    "loopIntervalMs": 1000,
    "favorite": false,
    "createdAt": 0,
    "updatedAt": 0,
    "lastRunAt": 0,
    "runCount": 0,
    "steps": [
      {
        "id": "s1",
        "type": "TAP",
        "enabled": true,
        "delayBeforeMs": 0,
        "repeatCount": 3,
        "repeatIntervalMs": 300,
        "jitterMs": 0,
        "note": "",
        "params": {"x":0.5,"y":0.5,"x2":0.5,"y2":0.5,"holdMs":60,"durationMs":400,"curve":false,"packageName":"","keyAction":"BACK","text":""}
      },
      {
        "id": "s2",
        "type": "SWIPE",
        "enabled": true,
        "delayBeforeMs": 200,
        "repeatCount": 1,
        "repeatIntervalMs": 500,
        "jitterMs": 0,
        "note": "",
        "params": {"x":0.5,"y":0.8,"x2":0.5,"y2":0.2,"holdMs":60,"durationMs":400,"curve":false,"packageName":"","keyAction":"BACK","text":""}
      },
      {
        "id": "s3",
        "type": "WAIT",
        "enabled": true,
        "delayBeforeMs": 0,
        "repeatCount": 1,
        "repeatIntervalMs": 500,
        "jitterMs": 0,
        "note": "",
        "params": {"x":0.5,"y":0.5,"x2":0.5,"y2":0.5,"holdMs":60,"durationMs":500,"curve":false,"packageName":"","keyAction":"BACK","text":""}
      }
    ]
  }
]
JSON
$ADB push "$OUT/flows.json" /data/local/tmp/flows.json >/dev/null
$ADB shell "run-as $PKG sh -c 'cat /data/local/tmp/flows.json > files/flows.json'" 2>&1
$ADB shell "run-as $PKG ls -la files/" 2>&1

say "重启 App 让流程生效"
$ADB shell am force-stop $PKG
sleep 1
$ADB shell am start -n $PKG/com.autopass.app.MainActivity >/dev/null 2>&1
sleep 4

say "开启无障碍服务（必须在 force-stop 之后，否则服务不会自动重绑）"
$ADB shell settings put secure enabled_accessibility_services "$SVC"
$ADB shell settings put secure accessibility_enabled 1
sleep 4
echo "enabled_accessibility_services = $($ADB shell settings get secure enabled_accessibility_services)"
$ADB shell dumpsys accessibility 2>/dev/null | grep -m1 "Bound services"

say "通过 Intent 触发流程运行（autopass_run_flow=test-flow-1）"
$ADB logcat -c
$ADB shell am start -n $PKG/com.autopass.app.MainActivity --es autopass_run_flow test-flow-1 >/dev/null 2>&1
sleep 12

say "截图"
$ADB exec-out screencap -p > "$OUT/screen.png" 2>/dev/null
ls -la "$OUT/screen.png" 2>/dev/null

say "读取运行记录 runs.json"
$ADB shell "run-as $PKG cat files/runs.json" 2>&1 | tee "$OUT/runs.json"

say "读取 flows.json（确认已保存）"
$ADB shell "run-as $PKG cat files/flows.json" 2>&1 | head -20

say "logcat 崩溃检查"
$ADB logcat -d 2>/dev/null | grep -iE "FATAL EXCEPTION|AndroidRuntime|AutoPass" | tail -30

say "完成"
