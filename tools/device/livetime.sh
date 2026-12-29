#!/bin/bash
# Does 11.8's row of the last channels cost anything (the owner, Dec 2026)? 11.7 against 11.8 on the same emulator:
# opening channels (14 changes a round, six rounds in turn), watching with nothing touched (frames the app itself draws,
# memory), then in 11.8 the row itself, by the remote. livetime.sh tv <folder of <version>.apk> <out>.
set -u
FORM=$1; APKS=$2; OUT=$3; PKG=app.falak.player
mkdir -p "$OUT"
key() { adb shell input keyevent "$1"; }
start() { # apk
  adb uninstall $PKG > /dev/null 2>&1; adb install -r -g "$1" | tail -1
  adb shell settings put secure immersive_mode_confirmations confirmed
  adb shell am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look ${2:-cinema} > /dev/null
  sleep 45; adb logcat -c
  adb shell "am start -n $PKG/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l60'" > /dev/null; sleep 14
}
one() { # name apk
  start "$2"
  for _ in $(seq 14); do adb shell "log -t FalakLive press; input keyevent KEYCODE_CHANNEL_UP"; sleep 6; done
  sleep 14
  adb shell dumpsys gfxinfo $PKG reset > /dev/null; sleep 20
  { echo "rest frames: $(adb shell dumpsys gfxinfo $PKG | grep -m1 'Total frames')"; adb shell dumpsys meminfo $PKG | grep -E 'Java Heap:|TOTAL PSS|TOTAL:' | head -3; } > "$OUT/rest-$1.txt"
  adb logcat -d -v epoch > "$OUT/log-$1.txt"
}
round=1
for order in "11.7 11.8" "11.8 11.7" "11.7 11.8" "11.8 11.7" "11.7 11.8" "11.8 11.7"; do
  for v in $order; do one "$v-$round" "$APKS/$v.apk"; done
  round=$((round + 1))
done
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
state() { echo "$1: $(adb logcat -d -s FalakStep | tail -1 | cut -c1-160)" >> "$OUT/row.txt"; }
for look in cinema classic grid; do
  start "$APKS/11.8.apk" $look
  # Four channels watched for 12 s each by the channel keys: they are the row's cards.
  for _ in 1 2 3 4; do key KEYCODE_CHANNEL_UP; sleep 16; done
  # One passed over quickly: not a card.
  key KEYCODE_CHANNEL_UP; sleep 4; key KEYCODE_CHANNEL_UP; sleep 5
  adb shell dumpsys gfxinfo $PKG reset > /dev/null
  key KEYCODE_DPAD_RIGHT; sleep 1; shot "row-$look-1-open"; state "$look open"
  for _ in 1 2 3 4 5; do key KEYCODE_DPAD_RIGHT; sleep 0.4; done; shot "row-$look-2-end"
  for _ in 1 2 3 4 5; do key KEYCODE_DPAD_LEFT; sleep 0.4; done
  adb shell dumpsys gfxinfo $PKG > "$OUT/gfx-row-$look.txt"
  key KEYCODE_DPAD_UP; sleep 1; shot "row-$look-3-up"; key KEYCODE_BACK; sleep 1
  key KEYCODE_DPAD_RIGHT; sleep 9.5; shot "row-$look-4-gone-by-itself"
  for i in 1 2 3 4 5 6; do key KEYCODE_DPAD_RIGHT; sleep 0.6; adb shell "log -t FalakLive press; input keyevent KEYCODE_DPAD_CENTER"; sleep 7; done
  shot "row-$look-5-after-six-picks"; state "$look picks"
  key KEYCODE_BACK; sleep 1; key KEYCODE_BACK; sleep 2; shot "row-$look-6-left"
  adb logcat -d -v epoch > "$OUT/rowlog-$look.txt"
  { echo "== $look"; echo "crashes: $(grep -c 'FATAL EXCEPTION' "$OUT/rowlog-$look.txt"), stalls 1.5 s+: $(grep -c FalakStall "$OUT/rowlog-$look.txt"), pictures: $(grep -c 'FalakLive: frame' "$OUT/rowlog-$look.txt")"
    grep -E 'Total frames|Janky frames:|50th|90th|99th' "$OUT/gfx-row-$look.txt" | head -5; } >> "$OUT/row.txt"
done
{ python3 "$(dirname "$0")/livetime.py" "$OUT"
  for f in "$OUT"/rest-*.txt; do echo "$(basename "$f" .txt): $(tr '\n' ' ' < "$f" | tr -s ' ')"; done
  for f in "$OUT"/log-*.txt; do echo "$(basename "$f" .txt): crashes $(grep -c 'FATAL EXCEPTION' "$f"), stalls $(grep -c FalakStall "$f"), skipped frames $(grep -o 'Skipped [0-9]* frames' "$f" | awk '{s+=$2; if($2>m)m=$2} END {print s+0" (most at once "m+0")"}')"; done
  cat "$OUT/row.txt"; } | tee "$OUT/summary.txt"
