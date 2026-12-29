#!/bin/bash
# How long a live channel takes to show its picture, in several versions of the app on the same emulator (the owner, Dec 2026:
# "live channels load slowly now"). livetime.sh tv|phone <folder of <version>.apk> <out>. Each version twice, in turn and back.
# The provider sends at the speed of a real channel (PACE=1, server.py).
set -u
FORM=$1; APKS=$2; OUT=$3; PKG=app.falak.player
mkdir -p "$OUT"
one() { # name apk extras compile
  adb uninstall $PKG > /dev/null 2>&1; adb install -r -g "$2" | tail -1
  [ "$4" = yes ] && adb shell cmd package compile -m speed-profile -f $PKG
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look cinema $3 > /dev/null
  sleep 45; adb logcat -c
  adb shell "am start -n $PKG/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l60'" > /dev/null; sleep 14
  for _ in $(seq 14); do adb shell "log -t FalakLive press; input keyevent KEYCODE_CHANNEL_UP"; sleep 6; done
  adb logcat -d -v epoch > "$OUT/log-$1.txt"
  adb exec-out screencap -p > "$OUT/end-$1.png"
}
round=1
for order in "10.9 11.4 11.6 11.7 11.7c 11.7d" "11.7d 11.7c 11.7 11.6 11.4 10.9"; do
  for v in $order; do
    case $v in
      11.7c) one "$v-$round" "$APKS/11.7.apk" "" yes;;
      11.7d) one "$v-$round" "$APKS/11.7.apk" "--es buffer off" no;;
      *) one "$v-$round" "$APKS/$v.apk" "" no;;
    esac
  done
  round=$((round + 1))
done
python3 "$(dirname "$0")/livetime.py" "$OUT" | tee "$OUT/summary.txt"
