#!/bin/bash
# The old version and the new one, twice each, in turns on the same emulator (test only).
FORM=$1; OUT=$2
mkdir -p "$OUT"
for i in 1 2; do for v in old new; do
  adb uninstall app.falak.player > /dev/null 2>&1
  bash "$(dirname "$0")/smooth.sh" "$FORM" "ab/$v.apk" "$OUT/$v-$i"
  rm -f "$OUT/$v-$i"/log-*.txt
done; done
