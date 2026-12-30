#!/bin/bash
# The remote in Films and Series (12.0; the owner: "it goes to odd places, stays at the top and doesn't come down"):
# BenchRemote (the bench build) presses the arrows in each look and says where the remote was stuck, lost, or moved by
# itself; a picture of each. TV only.
#
#   remote.sh <form> <apk> <out dir>
set -u
FORM=$1; APK=$2; OUT=$3; PKG=app.falak.player
mkdir -p "$OUT"
[ "$FORM" = tv ] || { echo "a TV's remote only" > "$OUT/summary.txt"; exit 0; }
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -G 16M
for turn in grid1 grid2 cinema1 grid3 classic1 grid4 grid5 cinema2 classic2 grid6; do
  look=${turn%[0-9]}
  adb uninstall $PKG > /dev/null 2>&1; adb install -r -g "$APK" | tail -1
  adb logcat -c
  adb shell am start -W -n $PKG/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look $look --es remote $look --ez news true > /dev/null
  end=$((SECONDS + 1020)); seen=0
  while [ $SECONDS -lt $end ]; do
    adb logcat -d -v time -s FalakRemote AndroidRuntime:E > "$OUT/remote-$look.txt"
    n=$(grep -c "SHOT " "$OUT/remote-$look.txt")
    if [ "$n" -gt "$seen" ]; then
      adb exec-out screencap -p > "$OUT/$look-$(grep "SHOT " "$OUT/remote-$look.txt" | tail -1 | sed 's/.*SHOT //; s/[^A-Za-z0-9-]//g').png"; seen=$n
    fi
    grep -q "DONE $look\|FATAL EXCEPTION" "$OUT/remote-$look.txt" && break
    sleep 0.4
  done
  { echo "== $turn"; grep "what.s new\|closed\|RESULT\|FATAL\|the walk stopped" "$OUT/remote-$look.txt"; grep -o "\(STUCK\|LOST\|MOVED BY ITSELF\|SIDE JUMP\|FAR\|OFF SCREEN\|NOT ON IT\|NOT THE SAME CARD\|NOT OPENED\) in .*" "$OUT/remote-$look.txt"; } >> "$OUT/summary.txt"
done
cat "$OUT/summary.txt"
