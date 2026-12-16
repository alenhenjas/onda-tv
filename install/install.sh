#!/usr/bin/env bash
# ONDA - installer for Android TV / Google TV from macOS or Linux (adb over Wi-Fi)
# (c) 2026 Alen Henjas - GPL-3.0
set -euo pipefail
TV="${1:-}"
[ -z "$TV" ] && read -rp "TV IP address: " TV
command -v adb >/dev/null || { echo "adb not found: install Android platform-tools (brew install android-platform-tools / apt install adb)"; exit 1; }
APK="${APK:-ONDA.apk}"
[ -f "$APK" ] || curl -fL -o "$APK" https://github.com/alenhenjas/onda-tv/releases/latest/download/ONDA.apk
adb connect "$TV:5555"
echo 'If the TV asks "Allow USB debugging?", choose "Always allow".'
sleep 6
adb -s "$TV:5555" install -r "$APK"
adb -s "$TV:5555" shell monkey -p com.onda.tv -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null
echo "Done. ONDA is open on your TV."
