#!/bin/bash
# Device check of Stremio (10.8): made-up add-ons from tools/device/server.py (lists, sources, a slow one, subtitles).
#
#   stremio.sh tv|phone <apk> <out dir>
#
# The lists and sources are there already (BenchSeedActivity); the subtitles add-on is added by hand, as the owner
# did. Then a film: its sources, a subtitle language, playing it with the subtitle on, back, a series' episode, an
# add-on switched off. Each step leaves NN-name.png and, for reading, NN-name.xml (the screen's elements).
set -u -o pipefail
FORM=$1; APK=$2; OUT=$3
PKG=app.falak.player
DIR=$(cd "$(dirname "$0")" && pwd)
S=http://10.0.2.2:8080/addon
mkdir -p "$OUT"
n=0
log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$OUT/walk.txt"; }
shot() { n=$((n + 1)); f=$(printf "%02d-%s" "$n" "$1"); adb exec-out screencap -p > "$OUT/$f.png"; log "shot $f"; python3 "$DIR/ui.py" dump "$OUT/$f.xml" > /dev/null 2>&1; true; }
# (For the player: nothing that waits for the screen to be still.)
quick() { n=$((n + 1)); f=$(printf "%02d-%s" "$n" "$1"); adb exec-out screencap -p > "$OUT/$f.png"; log "shot $f"; }
key() { adb shell input keyevent "$@"; }
keys() { local c=$1 k=$2 d=${3:-0.4}; for _ in $(seq "$c"); do adb shell input keyevent "$k"; sleep "$d"; done; }
tap() { python3 "$DIR/ui.py" tap "$1" | tee -a "$OUT/walk.txt"; }
field() { python3 "$DIR/ui.py" field | tee -a "$OUT/walk.txt"; }
alive() { adb shell pidof $PKG > /dev/null && return 0; log "!! the app is not running"; return 1; }
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); SW=${W%x*}; SH=${W#*x}
up() { adb shell input swipe $((SW / 2)) $((SH * 3 / 4)) $((SW / 2)) $((SH / 4)) 350; sleep 1.2; }
down() { adb shell input swipe $((SW / 2)) $((SH / 4)) $((SW / 2)) $((SH * 3 / 4)) 350; sleep 1.2; }

adb install -r -g "$APK" | tail -1 | tee -a "$OUT/walk.txt"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2> /dev/null
adb logcat -c
adb shell settings put secure immersive_mode_confirmations confirmed
# (The emulator's own launcher sometimes stops answering, and its window covered the whole walk; ours is still counted below.)
adb shell settings put global hide_error_dialogs 1
adb shell "am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look cinema --es addons '$S/lists $S/links $S/slow'" | tee -a "$OUT/walk.txt"
sleep 30
tap "isn't responding" > /dev/null && tap Wait && sleep 2
shot start

if [ "$FORM" = tv ]; then
  # The menu's Playlists, the Stremio line in the panel.
  tap Playlists; sleep 2; shot switcher; tap Stremio; sleep 6; shot stremio-home
  # From here with the remote alone. (After a touch the first press only brings the remote back, on Home.)
  key KEYCODE_DPAD_DOWN; sleep 1; key KEYCODE_DPAD_DOWN; sleep 2; shot first-row
  keys 3 KEYCODE_DPAD_RIGHT; sleep 2; shot along
  keys 2 KEYCODE_DPAD_DOWN 0.8; sleep 2; shot rows-down
  keys 8 KEYCODE_DPAD_UP 0.5; sleep 1; shot tabs
  key KEYCODE_DPAD_RIGHT; sleep 3; shot films-tab
  # Add-ons: along the bar to its end.
  keys 8 KEYCODE_DPAD_RIGHT 0.4; sleep 1; shot bar-end; key KEYCODE_DPAD_CENTER; sleep 2; shot addons
  key KEYCODE_DPAD_CENTER; sleep 2; shot add-window
else
  tap "Test server"; sleep 2; shot switcher; tap Stremio; sleep 6; shot stremio-home
  up; shot rows; up; shot rows-more; down; down; down; sleep 1; shot back-on-top
  tap Films; sleep 3; shot films-tab; tap Series; sleep 3; shot series-tab; tap Home; sleep 2
  tap Add-ons; sleep 2; shot addons
  tap "Add an add-on"; sleep 2; shot add-window
fi
field; sleep 1; adb shell input text "$S/subs/manifest.json"; sleep 2; key KEYCODE_ENTER; sleep 4; shot subtitles-added
grep -q "Check Subtitles" "$OUT"/*subtitles-added.xml && log "ok: the subtitles add-on was added" || log "!! the subtitles add-on isn't in the list"
key KEYCODE_BACK; sleep 2; shot home-again
alive

if [ "$FORM" = tv ]; then
  keys 8 KEYCODE_DPAD_UP 0.4; keys 8 KEYCODE_DPAD_LEFT 0.4; sleep 3; keys 1 KEYCODE_DPAD_DOWN 0.8; keys 2 KEYCODE_DPAD_RIGHT 0.6; sleep 1; shot card
  key KEYCODE_DPAD_CENTER; sleep 5; shot film
  # The slow add-on hasn't answered: Play goes with what is here after a few seconds.
  key KEYCODE_DPAD_CENTER; sleep 10; quick film-playing
  key KEYCODE_BACK; sleep 6; shot after-playing
  # The subtitles' chips: Not now, English, Arabic.
  key KEYCODE_DPAD_DOWN; sleep 1; keys 3 KEYCODE_DPAD_LEFT 0.5; keys 2 KEYCODE_DPAD_RIGHT 0.6; key KEYCODE_DPAD_CENTER; sleep 1; shot film-arabic
  key KEYCODE_DPAD_UP; sleep 0.6; keys 2 KEYCODE_DPAD_LEFT 0.5; sleep 1; shot film-top; key KEYCODE_DPAD_CENTER; sleep 10; quick film-arabic-playing; sleep 2; quick film-arabic-playing
  key KEYCODE_BACK; sleep 4; shot film-again; keys 3 KEYCODE_DPAD_DOWN 0.8; sleep 1; shot film-down; key KEYCODE_BACK; sleep 3; shot back-on-card
else
  up; sleep 1; tap "Heat"; sleep 5; shot film
  tap Play; sleep 10; quick film-playing
  key KEYCODE_BACK; sleep 6; shot after-playing
  up; shot film-sources
  tap Arabic; sleep 1; shot film-arabic
  down; down; tap Resume || tap Play; sleep 10; quick film-arabic-playing; sleep 2; quick film-arabic-playing
  adb shell input tap $((SW / 2)) $((SH / 2)); sleep 1.5; quick film-controls; sleep 6
  key KEYCODE_BACK; sleep 4; shot film-again; tap Back; sleep 2; shot back-on-home
fi
alive

# A series: an episode from its page (its sources in a window, the best one plays), then Continue watching.
if [ "$FORM" = tv ]; then
  keys 8 KEYCODE_DPAD_UP 0.5; keys 8 KEYCODE_DPAD_LEFT 0.4; keys 2 KEYCODE_DPAD_RIGHT 1.5; sleep 3; shot series-tab
  keys 1 KEYCODE_DPAD_DOWN 0.8; key KEYCODE_DPAD_CENTER; sleep 4; shot series; keys 3 KEYCODE_DPAD_DOWN 0.8; sleep 1; shot episodes
  key KEYCODE_DPAD_CENTER; sleep 15; shot episode-sources; key KEYCODE_DPAD_DOWN; sleep 1; key KEYCODE_DPAD_CENTER; sleep 9; quick episode-playing
  key KEYCODE_BACK; sleep 3; shot after-episode; keys 2 KEYCODE_BACK 2; sleep 1; keys 8 KEYCODE_DPAD_UP 0.4; keys 8 KEYCODE_DPAD_LEFT 0.4; sleep 3; shot continue-watching
else
  tap Series; sleep 3; up; tap "Friends"; sleep 4; shot series; up; shot episodes
  tap "Part 3"; sleep 15; shot episode-sources; key KEYCODE_BACK; sleep 1; tap Back; sleep 2; shot after-series
  tap Home; sleep 2; tap Search; sleep 2; field; adb shell input text "toy"; key KEYCODE_ENTER; sleep 4; shot search; key KEYCODE_BACK; sleep 1; key KEYCODE_BACK; sleep 2
  tap Add-ons; sleep 2; tap "Check Lists"; sleep 2; shot lists-off; key KEYCODE_BACK; sleep 3; shot home-without-lists
  tap Add-ons; sleep 2; tap "Check Lists"; sleep 1; key KEYCODE_BACK; sleep 4; shot home-with-lists
  adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4; shot landscape
  adb shell settings put system user_rotation 0; sleep 2
fi
alive
adb logcat -d > "$OUT/logcat.txt"
adb logcat -b crash -d > "$OUT/crash.txt"
{
  echo "form: $FORM, screen ${SW}x${SH}"
  echo "app running at the end: $(adb shell pidof $PKG > /dev/null && echo yes || echo NO)"
  echo "crashes (FATAL EXCEPTION, ours): $(grep -c "FATAL EXCEPTION" "$OUT/crash.txt" 2> /dev/null)"
  echo "not responding (ANR in $PKG): $(grep -c "ANR in $PKG" "$OUT/logcat.txt")"
  grep -E '^\[.*(ok:|!!|no element|no text box)' "$OUT/walk.txt"; grep -E '^no (element|text box)' "$OUT/walk.txt"
} | tee "$OUT/summary.txt"
