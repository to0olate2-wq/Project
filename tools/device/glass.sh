#!/bin/bash
# The Glass look (12.1) on an emulator: the channel playing behind Live TV's list, going full screen and back, the groups,
# films and Home; a phone's one page with its swipes. A picture of every step.
#
#   glass.sh tv|phone|tablet <apk> <out dir>
set -u
DIR=$(cd "$(dirname "$0")" && pwd)
# (walk.sh's own steps: shot, key, swipe, frames…)
eval "$(sed -n '/^FORM=/,/^START=/p' "$DIR/walk.sh")"
streams() { log "  [$1] channels open: $(curl -s -m 2 http://127.0.0.1:8080/streams)"; }
# (Another app's "isn't responding" window covered the whole first walk on the phone.)
adb shell settings put global hide_error_dialogs 1
adb shell am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look glass | tee -a "$OUT/walk.txt"
sleep 40; [ "$FORM" = phone ] && tap Wait; sleep 1; shot start; alive
if [ "$FORM" = tv ]; then
  keys 3 KEYCODE_DPAD_UP 0.5; shot menu
  keys 2 KEYCODE_DPAD_DOWN 0.7; sleep 1; shot home-rows
  keys 5 KEYCODE_DPAD_UP 0.4; key KEYCODE_DPAD_RIGHT; sleep 6; shot live-from-the-menu; streams live
  key KEYCODE_DPAD_DOWN; sleep 1; shot live-down-1; key KEYCODE_DPAD_DOWN; sleep 6; shot live-down-2; streams down
  keys 2 KEYCODE_DPAD_DOWN 0.5; sleep 0.3; shot live-moving; sleep 5; shot live-rested; streams rested
  gfx_start; keys 12 KEYCODE_DPAD_DOWN 0.4; keys 10 KEYCODE_DPAD_UP 0.4; gfx_end live-list
  sleep 4; key KEYCODE_DPAD_CENTER; sleep 8; shot full-screen; streams full
  key KEYCODE_CHANNEL_UP; sleep 7; shot next-channel; key KEYCODE_BACK; sleep 1; shot back-at-once; sleep 6; shot back-list; streams back
  key KEYCODE_DPAD_DOWN; sleep 5; shot back-down; streams back-down
  key KEYCODE_DPAD_LEFT; sleep 2; shot groups; keys 3 KEYCODE_DPAD_DOWN 0.4; key KEYCODE_DPAD_CENTER; sleep 5; shot group-picked
  key KEYCODE_DPAD_LEFT; sleep 1.5; key KEYCODE_DPAD_RIGHT; sleep 1.5; shot groups-closed; key KEYCODE_DPAD_DOWN; sleep 1; shot groups-closed-down
  keys 6 KEYCODE_DPAD_UP 0.4; shot up-tabs-or-menu
  key KEYCODE_DPAD_DOWN; sleep 1; keys 2 KEYCODE_DPAD_RIGHT 0.4; sleep 3; shot tab-rested; streams tab
  key KEYCODE_DPAD_DOWN; sleep 4; shot tab-into-list; key KEYCODE_BACK; sleep 1.5; shot back-to-menu
  key KEYCODE_DPAD_RIGHT; sleep 1.5; key KEYCODE_DPAD_RIGHT; sleep 4; shot films-from-menu
  keys 2 KEYCODE_DPAD_DOWN 0.7; sleep 2; shot films-down
  gfx_start; keys 6 KEYCODE_DPAD_DOWN 0.5; keys 8 KEYCODE_DPAD_RIGHT 0.3; shot films-rows; keys 8 KEYCODE_DPAD_LEFT 0.3; keys 7 KEYCODE_DPAD_UP 0.5; gfx_end films
  shot films-top; key KEYCODE_DPAD_DOWN; sleep 0.6; keys 3 KEYCODE_DPAD_RIGHT 0.4; sleep 1; shot films-tab; key KEYCODE_DPAD_CENTER; sleep 4; shot films-category
  keys 3 KEYCODE_DPAD_DOWN 0.5; keys 2 KEYCODE_DPAD_RIGHT 0.5; sleep 2; shot films-category-down
  key KEYCODE_DPAD_CENTER; sleep 4; shot film-page; key KEYCODE_DPAD_CENTER; sleep 45; key KEYCODE_BACK; sleep 1; key KEYCODE_BACK; sleep 2; shot film-back; key KEYCODE_BACK; sleep 3; shot category-back
  key KEYCODE_BACK; sleep 2; shot films-again; key KEYCODE_BACK; sleep 1; shot menu-by-back; key KEYCODE_BACK; sleep 3; shot home-again
  key KEYCODE_HOME; sleep 5; streams app-left; reopened
else
  for page in Live; do tap $page; sleep 7; shot live; streams live; done
  swipe $((SW * 4 / 5)) $((SH / 5)) $((SW / 5)) $((SH / 5)) 250; sleep 6; shot swiped-next; streams swiped
  swipe $((SW / 5)) $((SH / 5)) $((SW * 4 / 5)) $((SH / 5)) 250; sleep 6; shot swiped-back
  swipe $((SW * 4 / 5)) $((SH * 3 / 4)) $((SW / 5)) $((SH * 3 / 4)) 250; sleep 4; shot next-group; streams group
  tap "Sound off"; sleep 1; shot sound-off
  gfx_start; for _ in 1 2 3 4; do swipe $((SW / 2)) $((SH * 3 / 4)) $((SW / 2)) $((SH / 2)) 300; sleep 0.8; done; shot scrolled; for _ in 1 2 3 4; do swipe $((SW / 2)) $((SH / 2)) $((SW / 2)) $((SH * 3 / 4)) 300; sleep 0.8; done; gfx_end live
  tap "All groups"; sleep 2; shot groups; key KEYCODE_BACK; sleep 1
  tap "Full screen"; sleep 8; shot full-screen; streams full; key KEYCODE_BACK; sleep 6; shot back; streams back
  tap Search; sleep 3; shot search; key KEYCODE_BACK; sleep 1; key KEYCODE_BACK; sleep 2
  tap Films; sleep 4; shot films; for _ in 1 2; do swipe $((SW / 2)) $((SH * 3 / 4)) $((SW / 2)) $((SH / 3)) 300; sleep 0.8; done; shot films-scrolled
  for _ in 1 2 3; do swipe $((SW / 2)) $((SH / 3)) $((SW / 2)) $((SH * 3 / 4)) 300; sleep 0.8; done
  tap "All films"; sleep 4; shot all-films; tap Play; sleep 50; shot film-playing; key KEYCODE_BACK; sleep 3; shot film-back; key KEYCODE_BACK; sleep 2; shot films-again
  tap Series; sleep 4; shot series; tap Home; sleep 4; shot home
  adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 4; shot side-home; tap Live; sleep 6; shot side-live; tap Films; sleep 4; shot side-films
  adb shell settings put system user_rotation 0; sleep 3; shot upright
fi
alive
eval "$(sed -n '/^adb shell dumpsys meminfo/,$p' "$DIR/walk.sh")"
# Then the arrows through every page of it, looking for a stuck or lost remote (remote.sh; TV only).
[ "$FORM" = tv ] && LOOKS=glass bash "$DIR/remote.sh" tv "$APK" "$OUT/remote"
exit 0
