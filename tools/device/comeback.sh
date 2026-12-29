#!/bin/bash
# Leaving the app and coming back to it (11.7; the owner: something else was open, and Back led to what he had left).
#
#   comeback.sh tv|phone <apk> <out dir>
#
# The app is first opened another way than by its icon (as after an update: the installer's "Open"), a channel plays,
# Home, then the icon. What must be there: one MainActivity in the task, and the player in front.
set -u
FORM=$1; APK=$2; OUT=$3
PKG=app.falak.player
DIR=$(cd "$(dirname "$0")" && pwd)
mkdir -p "$OUT"
n=0
log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$OUT/walk.txt"; }
shot() { n=$((n + 1)); f=$(printf "%02d-%s" "$n" "$1"); adb exec-out screencap -p > "$OUT/$f.png"; log "shot $f"; }
key() { adb shell input keyevent "$@"; }
tap() { python3 "$DIR/ui.py" tap "$1" | tee -a "$OUT/walk.txt"; }
stack() {
  adb shell dumpsys activity activities > "$OUT/stack-$n.txt"
  mains=$(grep -E "\* Hist +#" "$OUT/stack-$n.txt" | grep -c "$PKG/.ui.MainActivity")
  players=$(grep -E "\* Hist +#" "$OUT/stack-$n.txt" | grep -c "$PKG/.ui.PlayerActivity")
  front=$(grep -m1 -oE "(mResumedActivity|topResumedActivity|ResumedActivity)[:=].*" "$OUT/stack-$n.txt" | grep -oE "$PKG/[A-Za-z.]+" | head -1)
  log "$1: MainActivity x$mains, PlayerActivity x$players, in front: ${front:-another app}"
}
# As a launcher opens an app: MAIN + the launcher's category, a new task, reset if needed.
icon() { adb shell am start -a android.intent.action.MAIN -c android.intent.category."$1" -f 0x10200000 -n $PKG/.ui.MainActivity > /dev/null; sleep 6; }

adb install -r -g "$APK" | tail -1 | tee -a "$OUT/walk.txt"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2> /dev/null
adb logcat -c
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look "${LOOK:-cinema}" > /dev/null
sleep 35; shot start; stack "opened by another app"
OTHER=LAUNCHER; [ "$FORM" = tv ] && OTHER=LEANBACK_LAUNCHER

# A page of the lists: left and come back to.
key KEYCODE_HOME; sleep 3; icon $OTHER; shot lists-back; stack "lists, back by the icon"

# A live channel.
if [ "$FORM" = tv ]; then
  for _ in 1 2 3; do key KEYCODE_DPAD_UP; sleep 0.5; done; key KEYCODE_DPAD_RIGHT; sleep 4
  key KEYCODE_DPAD_DOWN; sleep 1; key KEYCODE_DPAD_LEFT; sleep 1; key KEYCODE_DPAD_CENTER; sleep 9
else
  tap Live; sleep 3; tap Watch; sleep 9
fi
shot live-playing; stack "a channel"
# (A TV: no small window. A phone goes to its small window by itself: turned off, so this is the plain way.)
[ "$FORM" = phone ] && adb shell appops set $PKG PICTURE_IN_PICTURE ignore
key KEYCODE_HOME; sleep 4; shot at-home; stack "Home pressed"
icon $OTHER; shot live-back; stack "back by the icon"
key KEYCODE_HOME; sleep 4; icon LAUNCHER; shot live-back-again; stack "back by the other icon"
# Something chosen outside (a TV's home row, a notification): one copy still.
key KEYCODE_HOME; sleep 4
adb shell am start -f 0x10000000 -n $PKG/.ui.MainActivity --es "$(sed -n 's/.*const val EXTRA_OPEN = "\(.*\)".*/\1/p' "$DIR"/../../app/src/main/java/app/falak/player/data/Notifier.kt)" SETTINGS > /dev/null; sleep 6
shot asked-for-settings; stack "Settings asked for from outside"
key KEYCODE_BACK; sleep 3; shot asked-then-back; stack "then Back"
key KEYCODE_HOME; sleep 4; icon $OTHER; shot asked-back-by-icon; stack "Home, then the icon"
# The TV's home screen asks for the app only (its row's name): what was open stays.
key KEYCODE_HOME; sleep 4; adb shell am start -f 0x10000000 -n $PKG/.ui.MainActivity > /dev/null; sleep 6; shot asked-for-nothing; stack "opened with nothing asked for"
adb logcat -d > "$OUT/logcat.txt"; adb logcat -d -b crash > "$OUT/crash.txt"
{ echo "== $FORM"; grep -E "MainActivity x" "$OUT/walk.txt"; echo "crashes (FATAL EXCEPTION, ours): $(grep -c "Process: $PKG" "$OUT/crash.txt")"; } | tee "$OUT/summary.txt"
