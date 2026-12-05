#!/bin/bash
# Smoothness check (8.69; the owner: Classic's Live TV and search feel slow on his TV box with ~300,000 items):
# the big test playlist (SCALE 34), then in the Classic look and in the Cinema look: moving fast along groups and
# channels, resting so the small picture plays and moving on, a group of every channel, and typing a search one
# letter at a time. For each: frames (gfxinfo), Android's "Skipped N frames", main-thread stalls of 1.5 s+
# (FalakStall), where the main thread was busy (FalakHot, BenchHot in the bench build) and how long searches took.
#
#   smooth.sh tv|phone <apk> <out dir>
set -u
FORM=$1; APK=$2; OUT=$3
PKG=app.falak.player
DIR=$(dirname "$0")
mkdir -p "$OUT"
n=0
log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$OUT/smooth.txt"; }
shot() { n=$((n + 1)); f=$(printf "%02d-%s" "$n" "$1"); adb exec-out screencap -p > "$OUT/$f.png"; }
key() { adb shell input keyevent "$1"; }
keys() { local c=$1 k=$2 d=${3:-0.3}; for _ in $(seq "$c"); do adb shell input keyevent "$k"; sleep "$d"; done; }
swipe() { adb shell input swipe "$@"; }
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); SW=${W%x*}; SH=${W#*x}

# One thing tried: everything measured from here …
begin() { adb logcat -c; adb shell dumpsys gfxinfo $PKG reset > /dev/null; adb shell am broadcast -a app.falak.player.BENCH_HOT --es label "(before $1)" > /dev/null; }
# … to here.
finish() {
  local label=$1
  sleep 1
  adb shell am broadcast -a app.falak.player.BENCH_HOT --es label "$label" > /dev/null
  sleep 1
  adb shell dumpsys gfxinfo $PKG > "$OUT/gfx-$label.txt"
  adb logcat -d > "$OUT/log-$label.txt"
  {
    echo "### $label"
    grep -E "Total frames|Janky frames:|50th|90th|99th" "$OUT/gfx-$label.txt" | head -5 | sed 's/^/  /'
    grep "Skipped [0-9]* frames" "$OUT/log-$label.txt" | grep -o "Skipped [0-9]*" | awk '{s+=$2; if ($2>m) m=$2; c++} END {printf "  stalls: %d, %d frames skipped, biggest %d (~%d ms)\n", c, s, m, m*16.7}'
    grep "FalakTiming: search" "$OUT/log-$label.txt" | sed 's/.*FalakTiming: /  /'
    grep -A12 "FalakStall" "$OUT/log-$label.txt" | grep -E "FalakStall|app.falak" | head -14 | sed 's/^.*FalakStall: /  STALL /; s/^.* W FalakStall: *//'
    grep "FalakHot" "$OUT/log-$label.txt" | grep -v "(before" | sed 's/.*FalakHot: /  /' | sed -n '/== '"$label"'/,$p' | head -16
  } | tee -a "$OUT/summary.txt"
}

wait_ready() {
  for _ in $(seq 600); do
    line=$(adb logcat -d -s FalakTiming:I | grep "playlist ready" | tail -1)
    [ -n "$line" ] && { log "${line#*: }"; return 0; }
    sleep 1
  done
  log "!! not ready"
}

look() {
  local L=$1
  log "=== look: $L"
  adb shell am force-stop $PKG; sleep 1
  adb logcat -c
  adb shell am start -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look "$L" --ez tidy true > /dev/null
  wait_ready
  sleep 12 # the guide, the copies and the Top 10 settle
  shot "$L-start"
}

search() {
  local L=$1
  adb shell am start -a android.intent.action.VIEW -n $PKG/.ui.MainActivity --es app.falak.player.SHORTCUT SEARCH > /dev/null
  sleep 3
  begin "$L-search"
  for c in n e w s; do adb shell input text "$c"; sleep 0.35; done
  sleep 4; shot "$L-search-news"
  for _ in 1 2 3 4; do key KEYCODE_DEL; sleep 0.3; done
  for c in s p o r t; do adb shell input text "$c"; sleep 0.35; done
  sleep 4; shot "$L-search-sport"
  finish "$L-search"
  key KEYCODE_BACK; sleep 1; key KEYCODE_BACK; sleep 2
}

log "form $FORM, screen ${SW}x${SH}"
adb install -r -g "$APK" | tail -1 | tee -a "$OUT/smooth.txt"
adb shell settings put secure immersive_mode_confirmations confirmed

if [ "$FORM" = tv ]; then
  look classic
  # Live TV's groups: the remote goes up to the menu, right to Live TV, then down into the groups (8.73: the menu is
  # along the top in every look; the remote may start anywhere in it: Left to Home first).
  keys 3 KEYCODE_DPAD_UP 0.4; keys 8 KEYCODE_DPAD_LEFT 0.3; key KEYCODE_DPAD_RIGHT; sleep 3; key KEYCODE_DPAD_DOWN; sleep 3; shot classic-groups
  begin classic-groups-fast; keys 25 KEYCODE_DPAD_DOWN 0.25; finish classic-groups-fast
  sleep 4; shot classic-groups-preview
  begin classic-groups-preview; keys 6 KEYCODE_DPAD_DOWN 2.0; finish classic-groups-preview
  key KEYCODE_DPAD_CENTER; sleep 4; shot classic-group-open
  begin classic-channels-fast; keys 25 KEYCODE_DPAD_DOWN 0.25; finish classic-channels-fast
  begin classic-channels-preview; keys 6 KEYCODE_DPAD_DOWN 2.0; finish classic-channels-preview
  # Every channel: back to the groups, up to "All channels", open it.
  # (Up past the first line reaches the menu along the top: Down comes back to the first line.)
  key KEYCODE_BACK; sleep 2; keys 40 KEYCODE_DPAD_UP 0.1; sleep 1; key KEYCODE_DPAD_DOWN; sleep 1; key KEYCODE_DPAD_CENTER; sleep 5; shot classic-all
  begin classic-all-fast; keys 30 KEYCODE_DPAD_DOWN 0.2; finish classic-all-fast
  key KEYCODE_BACK; sleep 2
  search classic

  look cinema
  # Home: rows down and along.
  begin cinema-home; keys 6 KEYCODE_DPAD_DOWN 0.5; keys 10 KEYCODE_DPAD_RIGHT 0.25; keys 6 KEYCODE_DPAD_UP 0.5; finish cinema-home
  # Live TV (the menu along the top: Up to it, Right to Live TV).
  keys 3 KEYCODE_DPAD_UP 0.4; key KEYCODE_DPAD_RIGHT; sleep 4; shot cinema-live
  begin cinema-live; keys 4 KEYCODE_DPAD_DOWN 0.5; keys 12 KEYCODE_DPAD_RIGHT 0.25; keys 4 KEYCODE_DPAD_DOWN 0.5; finish cinema-live
  keys 8 KEYCODE_DPAD_UP 0.3; key KEYCODE_DPAD_RIGHT; sleep 4; shot cinema-films
  begin cinema-films; keys 4 KEYCODE_DPAD_DOWN 0.5; keys 12 KEYCODE_DPAD_RIGHT 0.25; keys 4 KEYCODE_DPAD_UP 0.5; finish cinema-films
  search cinema

  look aura
  begin aura-home; keys 6 KEYCODE_DPAD_DOWN 0.5; keys 10 KEYCODE_DPAD_RIGHT 0.25; keys 6 KEYCODE_DPAD_UP 0.5; finish aura-home
  keys 3 KEYCODE_DPAD_UP 0.4; key KEYCODE_DPAD_RIGHT; sleep 4; key KEYCODE_DPAD_DOWN; sleep 2; shot aura-live
  begin aura-channels-fast; keys 25 KEYCODE_DPAD_DOWN 0.25; finish aura-channels-fast
  begin aura-channels-preview; keys 6 KEYCODE_DPAD_DOWN 2.0; finish aura-channels-preview
  shot aura-live-preview
  key KEYCODE_DPAD_LEFT; sleep 1
  begin aura-lists-fast; keys 25 KEYCODE_DPAD_DOWN 0.25; finish aura-lists-fast
  begin aura-lists-rest; keys 6 KEYCODE_DPAD_DOWN 1.2; finish aura-lists-rest
  shot aura-lists
  key KEYCODE_DPAD_RIGHT; sleep 1; keys 30 KEYCODE_DPAD_UP 0.1; key KEYCODE_DPAD_DOWN; key KEYCODE_DPAD_CENTER; sleep 4; shot aura-guide
  begin aura-guide; key KEYCODE_DPAD_DOWN; keys 20 KEYCODE_DPAD_DOWN 0.25; keys 6 KEYCODE_DPAD_RIGHT 0.4; keys 6 KEYCODE_DPAD_DOWN 2.0; finish aura-guide
  shot aura-guide-moved
  key KEYCODE_BACK; sleep 2
  keys 8 KEYCODE_DPAD_UP 0.3; key KEYCODE_DPAD_RIGHT; sleep 4; shot aura-series
  begin aura-series; keys 4 KEYCODE_DPAD_DOWN 0.5; keys 12 KEYCODE_DPAD_RIGHT 0.25; keys 4 KEYCODE_DPAD_UP 0.5; finish aura-series
  search aura
else
  look classic
  shot classic-phone
  begin classic-phone-scroll; for _ in 1 2 3 4 5; do swipe $((SW / 2)) $((SH * 3 / 4)) $((SW / 2)) $((SH / 4)) 300; sleep 0.6; done; finish classic-phone-scroll
  search classic
  look cinema
  begin cinema-phone-scroll; for _ in 1 2 3 4 5; do swipe $((SW / 2)) $((SH * 3 / 4)) $((SW / 2)) $((SH / 4)) 300; sleep 0.6; done; finish cinema-phone-scroll
  search cinema
  look aura
  shot aura-phone
  begin aura-phone-scroll; for _ in 1 2 3 4 5; do swipe $((SW / 2)) $((SH * 3 / 4)) $((SW / 2)) $((SH / 4)) 300; sleep 0.6; done; finish aura-phone-scroll
  search aura
fi
log "app running at the end: $(adb shell pidof $PKG > /dev/null && echo yes || echo NO)"
log "crashes: $(adb logcat -d -b crash | grep -c 'FATAL EXCEPTION')"
