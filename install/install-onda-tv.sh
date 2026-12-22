#!/usr/bin/env bash
# ONDA TV (home screen) - installer from macOS or Linux (adb over Wi-Fi)
# (c) 2026 Alen Henjas - GPL-3.0
#   install-onda-tv.sh <TV-IP>            install and enable
#   install-onda-tv.sh <TV-IP> --remove   disable the service and uninstall
set -euo pipefail
TV="${1:-}"; MODE="${2:-}"
[ -z "$TV" ] && read -rp "TV IP address: " TV
command -v adb >/dev/null || { echo "adb not found: install Android platform-tools"; exit 1; }
PKG=com.onda.home
SVC=$PKG/$PKG.HomeKeyService
sh_tv() { adb -s "$TV:5555" shell "$@" </dev/null | tr -d '\r'; }

adb connect "$TV:5555"
echo 'If the TV asks "Allow USB debugging?", choose "Always allow".'
sleep 6

# other accessibility services already enabled on the TV must stay enabled
others() { sh_tv settings get secure enabled_accessibility_services | tr ':' '\n' | grep -vE "^(null)?$|^$PKG/" | paste -sd: - || true; }
KEEP="$(others)"

if [ "$MODE" = "--remove" ]; then
  if [ -n "$KEEP" ]; then sh_tv settings put secure enabled_accessibility_services "$KEEP"
  else sh_tv settings delete secure enabled_accessibility_services; fi
  adb -s "$TV:5555" uninstall $PKG
  echo "ONDA TV removed: the original home is back."
  exit 0
fi

APK="${APK:-ONDA-TV.apk}"
[ -f "$APK" ] || curl -fL -o "$APK" https://alenhenjas.github.io/onda-tv/ONDA-TV.apk
adb -s "$TV:5555" install -r "$APK"
sh_tv cmd appops set $PKG SYSTEM_ALERT_WINDOW allow || true
# TCL only: without this the system does not let the app start by itself after a power cycle
sh_tv cmd appops set $PKG AUTO_START allow >/dev/null 2>&1 || true
sh_tv cmd appops write-settings >/dev/null 2>&1 || true
sh_tv settings put secure enabled_accessibility_services "${KEEP:+$KEEP:}$SVC"
sh_tv settings put secure accessibility_enabled 1
sh_tv am start -n $PKG/.HomeActivity >/dev/null
echo "Done. Press Home on the remote: ONDA TV opens."
