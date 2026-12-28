#!/usr/bin/env bash
# Runs both unlock scripts against a real Android and asks it afterwards what it granted
set -e
app=io.github.andreiculeva.phonoscope
granted() { adb shell dumpsys package $app | grep -cE 'permission\.(DUMP|BATTERY_STATS|PACKAGE_USAGE_STATS): granted=true' || true; }
echo "--- without the app"; bash < unlock/unlock.sh | tee out.txt; grep -q "non è installato" out.txt
adb install -r apk/*.apk
[ "$(granted)" = 0 ]
echo "--- bash"; bash < unlock/unlock.sh; [ "$(granted)" = 3 ]
for p in DUMP BATTERY_STATS PACKAGE_USAGE_STATS; do adb shell pm revoke $app android.permission.$p; done
[ "$(granted)" = 0 ]
echo "--- powershell"; LOCALAPPDATA=/tmp pwsh -NoProfile -Command "Get-Content -Raw unlock/unlock.ps1 | Invoke-Expression"; [ "$(granted)" = 3 ]
sleep 12; adb shell pidof $app
echo "--- both work"
