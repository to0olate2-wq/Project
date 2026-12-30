#!/bin/bash
# How many channels does the app have open at once (11.9; the owner: Back from a live channel, and another played with
# it)? The TV emulator walks from Home into channels and back, in each look, while the made-up provider (server.py with
# PACE=1) says five times a second which live channels it is sending. A provider with one connection allows one.
#
#   onepicture.sh <apk> <out dir> <name>
set -u
APK=$1; OUT=$2; NAME=$3; PKG=app.falak.player
mkdir -p "$OUT"
key() { adb shell input keyevent "$1"; }
FEED="$OUT/feed-$NAME.txt"; : > "$FEED"
( while :; do echo "$(date +%s.%N) $(curl -s -m 1 http://127.0.0.1:8080/streams)"; sleep 0.2; done >> "$FEED" ) & FEEDER=$!
trap 'kill $FEEDER 2> /dev/null' EXIT
n=0
step() { # name, seconds: what was open since the last key
  sleep "$2"; n=$((n + 1))
  adb exec-out screencap -p > "$OUT/$NAME-$(printf %02d $n)-$1.png"
  python3 - "$FEED" "$FROM" "$1" <<'PY' | tee -a "$OUT/open-$NAME.txt"
import sys
rows = [l.split() for l in open(sys.argv[1])]
rows = [(float(r[0]), r[1:]) for r in rows if r and float(r[0]) >= float(sys.argv[2])]
two = sum(1 for _, ids in rows if len(ids) > 1)
last = rows[-1][1] if rows else []
print(f"{sys.argv[3]:28} most at once {max((len(i) for _, i in rows), default=0)}, two or more for {two * 0.21:4.1f} s, open at the end: {' '.join(last) or 'none'}")
PY
  FROM=$(date +%s.%N)
}
for look in classic cinema grid; do
  echo "== $NAME, $look" | tee -a "$OUT/open-$NAME.txt"
  adb uninstall $PKG > /dev/null 2>&1; adb install -r -g "$APK" | tail -1
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look $look > /dev/null
  sleep 45; adb logcat -c; FROM=$(date +%s.%N)
  step home 1
  # Two channels watched, so Home has a last channel and a list.
  adb shell "am start -n $PKG/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l60'" > /dev/null; step channel-60 16
  key KEYCODE_CHANNEL_UP; step channel-61 16
  key KEYCODE_BACK; step back-small-in-corner 10
  key KEYCODE_BACK; step corner-closed 8
  if [ $look = classic ]; then
    # Home's list: another channel than the one playing in Home's picture; then Watch: the same one.
    key KEYCODE_DPAD_DOWN; step down-in-the-list 3
    key KEYCODE_DPAD_CENTER; step another-from-home 12
    key KEYCODE_BACK; step back-from-another 10
    key KEYCODE_BACK; step corner-closed-2 8
    key KEYCODE_DPAD_UP; sleep 1; key KEYCODE_DPAD_UP; sleep 1; key KEYCODE_DPAD_UP; step up-in-home 4
    key KEYCODE_DPAD_DOWN; step on-watch 3
    key KEYCODE_DPAD_CENTER; step same-from-home 12
    key KEYCODE_BACK; step back-from-same 10
    key KEYCODE_BACK; step corner-closed-3 8
  fi
  # Live TV: a picture on the page, a channel, back, and on in the list.
  if [ $look != grid ]; then
    for _ in 1 2 3 4 5; do key KEYCODE_DPAD_UP; sleep 0.4; done; key KEYCODE_DPAD_RIGHT; step live-tv 6
    key KEYCODE_DPAD_DOWN; sleep 1; [ $look = cinema ] && key KEYCODE_DPAD_LEFT; step live-page 6
    key KEYCODE_DPAD_CENTER; step live-ok-1 10
  fi
  if [ $look = cinema ]; then
    key KEYCODE_BACK; step live-back 10; key KEYCODE_BACK; step live-corner-closed 8
    key KEYCODE_HOME; step app-left 4
    adb logcat -d -v epoch > "$OUT/log-$NAME-$look.txt"; echo "crashes: $(grep -c 'FATAL EXCEPTION' "$OUT/log-$NAME-$look.txt")" | tee -a "$OUT/open-$NAME.txt"
    continue
  fi
  key KEYCODE_DPAD_DOWN; step live-down 6
  key KEYCODE_DPAD_CENTER; step live-ok-2 10
  key KEYCODE_BACK; step live-back 10
  key KEYCODE_DPAD_UP; sleep 1; key KEYCODE_DPAD_UP; step live-remote-moves-on 8
  key KEYCODE_HOME; step app-left 4
  adb logcat -d -v epoch > "$OUT/log-$NAME-$look.txt"
  echo "crashes: $(grep -c 'FATAL EXCEPTION' "$OUT/log-$NAME-$look.txt")" | tee -a "$OUT/open-$NAME.txt"
done
