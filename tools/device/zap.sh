#!/bin/bash
# (11.0) Channels changed between two picture sizes, and a channel with two qualities, on an emulator:
#   zap.sh tv|phone app.apk outdir
# Leaves NN-name.png, logcat.txt, crash.txt and summary.txt (with the app's own steps). Provider: server.py.
set -u
FORM=$1; APK=$2; OUT=$3
PKG=app.falak.player
DIR=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$OUT"
n=0

log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$OUT/walk.txt"; }
shot() { n=$((n + 1)); f=$(printf "%02d-%s" "$n" "$1"); adb exec-out screencap -p > "$OUT/$f.png"; log "shot $f"; [ "$FORM" = phone ] && python3 "$DIR/ui.py" dump "$OUT/$f.xml" > /dev/null 2>&1; true; }
key() { adb shell input keyevent "$@"; }
keys() { local c=$1 k=$2 d=${3:-0.35}; for _ in $(seq "$c"); do adb shell input keyevent "$k"; sleep "$d"; done; }
swipe() { adb shell input swipe "$@"; }
tap() { python3 "$DIR/ui.py" tap "$1" | tee -a "$OUT/walk.txt"; }
dumpui() { :; }  # shot keeps the phone's screen elements itself
gfx_start() { adb shell dumpsys gfxinfo $PKG reset > /dev/null; }
gfx_end() { adb shell dumpsys gfxinfo $PKG > "$OUT/gfx-$1.txt"; grep -E "Total frames|Janky frames|50th|90th|95th|99th|Slow UI|Frame deadline" "$OUT/gfx-$1.txt" | sed "s/^/  [$1] /" | tee -a "$OUT/walk.txt"; }
# Frames drawn in 8 s with nobody touching anything: a page at rest should draw almost none (an endless
# animation or a redraw loop shows here). The slideshow's turn and a clock's minute are a few.
idle_frames() { sleep 2; gfx_start; sleep 8; adb shell dumpsys gfxinfo $PKG > "$OUT/idle-$n.txt"; log "frames drawn in 8 s at rest: $(grep -m1 'Total frames' "$OUT/idle-$n.txt" | sed 's/.*: //')"; }
alive() { adb shell pidof $PKG > /dev/null && return 0; log "!! the app is not running"; return 1; }

W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); SW=${W%x*}; SH=${W#*x}
log "form $FORM, screen ${SW}x${SH}"

adb install -r -g "$APK" | tail -1 | tee -a "$OUT/walk.txt"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2> /dev/null
adb logcat -c
# Android's one-time "Viewing full screen" note covers the player and takes Back: a person taps "Got it" once.
adb shell settings put secure immersive_mode_confirmations confirmed
START=$(date +%s)
adb shell am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look "${LOOK:-cinema}" | tee -a "$OUT/walk.txt"
sleep 35
play() { adb shell "am start -n $PKG/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l$1'" >> "$OUT/walk.txt"; }

# (11.0) Channels with even numbers send 1280x720, odd ones 640x360: a new decoder between them on the TV emulator.
play 60; sleep 12; shot play-even
if [ "$FORM" = tv ]; then
  for _ in 1 2 3 4; do key KEYCODE_CHANNEL_UP; sleep 5; shot zapped; done
  keys 10 KEYCODE_CHANNEL_UP 1.5; sleep 5; shot zapped-ten-times
fi
alive
key KEYCODE_BACK; sleep 1; key KEYCODE_BACK; sleep 4; shot back
# A channel with two qualities whose packets are numbered wrongly, through the live buffer.
play 75; sleep 10; shot two-qualities; sleep 20; shot two-qualities-later
alive
key KEYCODE_BACK; sleep 3; shot end

adb logcat -d > "$OUT/logcat.txt"
adb logcat -b crash -d > "$OUT/crash.txt"
{
  echo "form: $FORM, took $(( $(date +%s) - START )) s"
  echo "app running at the end: $(adb shell pidof $PKG > /dev/null && echo yes || echo NO)"
  echo "crashes (FATAL EXCEPTION, ours): $(grep -c "FATAL EXCEPTION" "$OUT/crash.txt" 2> /dev/null)"
  echo "not responding (ANR in $PKG): $(grep -c "ANR in $PKG" "$OUT/logcat.txt")"
  echo "steps:"; grep "FalakStep" "$OUT/logcat.txt" | sed 's/^\S* \(\S*\).*FalakStep: /\1 /'
} | tee "$OUT/summary.txt"
