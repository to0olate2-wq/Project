#!/bin/bash
# (Only on this branch.) 11.8 against 11.9: how many channels are open at once.
D=$(cd "$(dirname "$0")" && pwd)
for v in 11.8 11.9; do bash "$D/onepicture.sh" "$2/$v.apk" "$3" $v; done
cat "$3"/open-*.txt > "$3/summary.txt"
