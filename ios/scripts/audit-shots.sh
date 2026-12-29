#!/usr/bin/env bash
# Every screen of AuditUI/audit-screens.txt on a simulator, joined five to a picture, in the log.
# audit-shots.sh <app> <device name start> <name> [launch arguments for all]
set -uo pipefail
APP=$1 KIND=$2 LOOK=$3; shift 3
cd "$(dirname "$0")/.."
limit() { perl -e 'alarm shift; exec @ARGV' "$@"; }
DEV=$(xcrun simctl list devices available -j | KIND="$KIND" python3 -c '
import json, os, sys
d = [d for rt, ds in json.load(sys.stdin)["devices"].items() if "iOS" in rt for d in ds if d["name"].startswith(os.environ["KIND"])]
pro = [x for x in d if "Pro" in x["name"] and "Max" not in x["name"]]  # the usual iPhone, not the last in the list (the SE)
print((pro or d)[-1]["udid"] if d else "")')
[ -n "$DEV" ] || { echo "no $KIND here"; xcrun simctl list devices available; exit 0; }
xcrun simctl list devices available | grep "$DEV"
xcrun simctl boot "$DEV" 2>/dev/null; xcrun simctl bootstatus "$DEV" -b >/dev/null
limit 120 xcrun simctl ui "$DEV" appearance dark
limit 120 xcrun simctl status_bar "$DEV" override --time 9:41 --batteryState charged --batteryLevel 100 --wifiBars 3
limit 600 xcrun simctl install "$DEV" "$APP"
limit 120 xcrun simctl launch "$DEV" app.falak.player -demo YES >/dev/null; sleep 30
rm -rf shots; mkdir -p shots
EXTRA="$*" DEV=$DEV python3 - <<'PY'
import os, re, shlex, subprocess, time
dev, extra = os.environ["DEV"], shlex.split(os.environ["EXTRA"])
def sim(*a, t=60):
    try: return subprocess.run(["xcrun", "simctl", *a], timeout=t, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode == 0
    except subprocess.TimeoutExpired: return False
for line in open("AuditUI/audit-screens.txt"):
    if line.startswith("#") or "|" not in line or not re.match(os.environ.get("ONLY") or "", line): continue
    name, args = line.split("|", 1)
    name, file = name.strip(), f"shots/{name.strip()}.png"
    if not sim("launch", "--terminate-running-process", dev, "app.falak.player", *shlex.split(args), *extra): print(name, "didn't open")
    time.sleep(9)
    sim("io", dev, "screenshot", file)
    if not os.path.exists(file) or os.path.getsize(file) < 80000:
        time.sleep(8); sim("io", dev, "screenshot", file)
PY
limit 120 xcrun simctl shutdown "$DEV"
for f in $(grep -v '^#' AuditUI/audit-screens.txt | cut -d'|' -f1); do
  p=shots/$f.png; [ -e "$p" ] || continue
  sips -Z 860 -s format jpeg -s formatOptions 45 "$p" --out "shots/$f.jpg" >/dev/null
  echo "=====BEGIN $LOOK-$f"
  base64 -i "shots/$f.jpg" | fold -w 76 | while IFS= read -r l; do echo "$l"; sleep 0.008; done
  echo; echo "=====END $LOOK-$f"
done
