#!/bin/bash
# How the app feels on a weak device with a very big playlist, the same steps each time (BenchDriver in the bench build
# presses the keys itself, at the pace of a held remote). Two or more versions take turns on the same emulator, so what
# the machine does meanwhile falls on both.
#
#   perf.sh tv|phone <out dir> <looks, e.g. "classic cinema grid"> <rounds> name=app.apk [name=app.apk ...]
#
# LIMIT: processor time the emulator may use, in percent of one of the machine's processors (0 = all of it).
set -u
FORM=$1; OUT=$2; LOOKS=$3; ROUNDS=$4; shift 4
PKG=app.falak.player
mkdir -p "$OUT"
S="$OUT/summary.txt"
log() { echo "[$(date +%H:%M:%S)] $*" | tee -a "$S"; }
[ "$FORM" = tv ] && TV=true || TV=false

run() { # what, seconds at most, extras
  local what=$1 limit=$2; shift 2
  adb shell am broadcast -a app.falak.player.BENCH_RUN --es do "$what" --ez tv $TV "$@" > /dev/null
  for _ in $(seq "$limit"); do
    adb logcat -d -s FalakPerf:I | grep -q "DONE $what" && return 0
    adb shell pidof $PKG > /dev/null || { log "!! the app is gone during $what"; return 1; }
    sleep 2
  done
  log "!! $what didn't finish"; return 1
}
ready() { # seconds at most
  for _ in $(seq "$1"); do
    adb logcat -d -s FalakTiming:I | grep -q "playlist ready" && return 0
    sleep 1
  done
  log "!! the playlist didn't open"; return 1
}
keep() { # label: what the app wrote, and its log
  adb logcat -d > "$OUT/log-$1.txt"
  grep -E "FalakPerf|FalakTiming" "$OUT/log-$1.txt" | sed -E "s/^.*Falak(Perf|Timing) *: /  $1 | /" | tee -a "$S"
  grep "FalakHot" "$OUT/log-$1.txt" | sed 's/.*FalakHot: /  /' | grep -v "(between)" > "$OUT/hot-$1.txt"
  grep -A14 "FalakStall" "$OUT/log-$1.txt" | grep -E "FalakStall" | sed 's/^.*FalakStall *: //' > "$OUT/stall-$1.txt"
  [ -s "$OUT/stall-$1.txt" ] || rm -f "$OUT/stall-$1.txt"
  { echo -n "  $1 | skipped: "; grep "Skipped [0-9]* frames" "$OUT/log-$1.txt" | grep -o "Skipped [0-9]*" | awk '{s+=$2; if ($2>m) m=$2; c++} END {printf "%d stalls, biggest %d ms\n", c, m*16.7}'; } | tee -a "$S"
  { echo -n "  $1 | "; adb logcat -d | grep -E "GC freed" | grep -oE "total [0-9.]+(ms|s)" | awk '{v=$2; if (v ~ /ms$/) {sub(/ms/,"",v)} else {sub(/s/,"",v); v=v*1000}; s+=v; c++} END {printf "GC: %d, %d ms", c, s}'; echo ", blocking: $(grep -c 'Waiting for a blocking GC' "$OUT/log-$1.txt"), ANR: $(grep -c "ANR in $PKG" "$OUT/log-$1.txt"), crash: $(adb logcat -d -b crash | grep -c 'FATAL EXCEPTION'), low memory: $(grep -c 'OutOfMemoryError' "$OUT/log-$1.txt")"; } | tee -a "$S"
}

adb shell settings put secure immersive_mode_confirmations confirmed
adb shell settings put global package_verifier_enable 0
log "form $FORM $(adb shell wm size | tail -1) $(adb shell wm density | tail -1), Android $(adb shell getprop ro.build.version.release), $(adb shell cat /proc/meminfo | head -1), heap $(adb shell getprop dalvik.vm.heapsize), cores $(adb shell nproc), abi $(adb shell getprop ro.product.cpu.abi)"
if [ "${LIMIT:-0}" != 0 ]; then
  sudo mkdir -p /sys/fs/cgroup/slow
  echo "$((LIMIT * 40)) 4000" | sudo tee /sys/fs/cgroup/slow/cpu.max > /dev/null
  slow() { for p in $(pgrep -f qemu-system); do echo "$p" | sudo tee /sys/fs/cgroup/slow/cgroup.procs > /dev/null; done; }
  fast() { for p in $(pgrep -f qemu-system); do echo "$p" | sudo tee /sys/fs/cgroup/cgroup.procs > /dev/null 2>&1 || echo "$p" | sudo tee /sys/fs/cgroup/system.slice/cgroup.procs > /dev/null 2>&1; done; }
else
  slow() { :; }; fast() { :; }
fi

first=1
for round in $(seq "$ROUNDS"); do
  for look in $LOOKS; do
    for v in "$@"; do
      name=${v%%=*}; apk=${v#*=}; id="$name-$look-$round"
      log "=== $id"
      fast
      adb shell am force-stop $PKG
      adb install -r -g "$apk" | tail -1
      adb shell cmd package compile -m speed -f $PKG | tail -1
      if [ $first = 1 ]; then
        # The first opening downloads the list.
        adb logcat -G 8M; adb logcat -c
        adb shell am start -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look "$look" --ez tidy true > /dev/null
        ready 900; run calibrate 60
        slow; run calibrate 120; sleep 90; keep "first-$id"; first=0
      fi
      adb logcat -c
      adb shell am start -n $PKG/.BenchSeedActivity --es look "$look" --ez tidy true > /dev/null; sleep 6
      adb shell am force-stop $PKG
      slow; sleep 3
      # Opened from its saved copy, as every day.
      adb logcat -c
      adb shell am start -W -n $PKG/.ui.MainActivity | grep -E "TotalTime|WaitTime" | tr '\n' ' ' | sed "s/^/  $id | open: /" | tee -a "$S"; echo | tee -a "$S"
      ready 300
      sleep 45 # what the app starts by itself after opening: the guide, the copies, the search list
      run library 400 --es look "$look"
      keep "lib-$id"
      if [ "$look" = "${ZAPLOOK:-classic}" ]; then
        adb logcat -c
        adb shell "am start -n $PKG/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l60'" > /dev/null
        sleep 12
        run zap 120
        keep "zap-$id"
      fi
      adb exec-out screencap -p > "$OUT/end-$id.png"
      mkdir -p "$OUT/shots-$id"
      [ "$round" = 1 ] && adb pull /sdcard/Android/data/$PKG/files/perf "$OUT/shots-$id" > /dev/null 2>&1
      adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL:|TOTAL  |Java Heap|Native Heap|Graphics" | sed "s/^ */  $id | mem /" | tee -a "$S"
    done
  done
done
fast
log "done"
