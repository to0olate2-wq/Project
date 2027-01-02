#!/bin/bash
# Crash report check (8.67): the app dies by a signal (as in a native crash in the video engine), then is
# opened again, and its crash report is read from the system log (the bench build logs it as FalakCrash).
# On Android 11 (the TV emulator, like the owner's Formuler) the details come from the system log's crash
# part (CrashLog); on Android 12+ (the phone emulator) from Android's crash record (Tombstone).
#
#   crash.sh tv|phone <out dir>
set -u
FORM=$1; OUT=$2
PKG=app.falak.player
mkdir -p "$OUT"
log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$OUT/crash.txt"; }

adb shell am force-stop $PKG
log "crash check ($FORM, Android $(adb shell getprop ro.build.version.release))"
adb shell am start -n $PKG/app.falak.player.ui.MainActivity > /dev/null
sleep 8
# (12.6) Started afresh, and the seed page in a task of its own: after the walks Android only brought the app's task to the
# front ("intent has been delivered"), no signal was sent, and the check said "no details" for versions on end.
pid=$(adb shell pidof $PKG | tr -d '\r')
log "app running as pid $pid; sending it SIGABRT"
adb shell am start -f 0x18000000 -n $PKG/.BenchSeedActivity --ei crash 6
sleep 6
log "after the signal: $(adb shell pidof $PKG | tr -d '\r') (was $pid)"
adb logcat -d -b crash > "$OUT/crash-buffer.txt"
[ "$(adb shell pidof $PKG | tr -d '\r')" = "$pid" ] && log "!! the app was not stopped: this check says nothing"
log "crash part of the system log: $(wc -l < "$OUT/crash-buffer.txt") lines, $(grep -c 'DEBUG' "$OUT/crash-buffer.txt") from the crash dump"
adb shell dumpsys activity exit-info $PKG 2>/dev/null | head -40 > "$OUT/exit-info.txt"
# (Not cleared: the crash part of the log is what the app reads on this start.)
adb shell am start -n $PKG/app.falak.player.ui.MainActivity > /dev/null
sleep 10
adb logcat -d -s FalakCrash:I | sed 's/^.*FalakCrash: //' > "$OUT/crash-report.txt"
log "crash report on the next start ($(wc -l < "$OUT/crash-report.txt") lines):"
cat "$OUT/crash-report.txt" | head -60 | tee -a "$OUT/crash.txt"
if grep -q "^Crash details" "$OUT/crash-report.txt" && grep -qE "#0[0-9] pc |signal 6|SIGABRT" "$OUT/crash-report.txt"; then
  log "RESULT: the report says where it crashed"
else
  log "RESULT: !! the report has no crash details"
fi
