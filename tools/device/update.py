#!/usr/bin/env python3
"""Installs this version over the last released one, on an emulator, and says what was lost (12.3).

  python3 update.py phone|tablet|tv <last version's apk> <this version's apk> <out dir>

The last version is used for a while (a playlist, channels watched) and its saved state filled with what a person sets, stars
and hides; it then saves that itself. After the update every one of those values must still be in the new version's state.json,
the playlist must open from its saved copy, and the settings files must all be there. Lines of checks.txt are OK or FAILED.
"""
import json
import os
import re
import subprocess
import sys
import time

FORM, OLD, NEW, OUT = sys.argv[1:5]
PKG = "app.falak.player"
DATA = "/data/data/" + PKG
STATE = DATA + "/files/state.json"
os.makedirs(OUT, exist_ok=True)
failed = []
n = 0


def adb(*a):
    r = subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace")
    return r.stdout + r.stderr


def sh(cmd):
    return adb("shell", cmd)


def say(s):
    print(s, flush=True)
    with open(os.path.join(OUT, "checks.txt"), "a") as f:
        f.write(s + "\n")


def check(name, ok, more=""):
    say(("OK      " if ok else "FAILED  ") + name + ("  [%s]" % more if more and not ok else ""))
    if not ok:
        failed.append(name)


def shot(name):
    global n
    n += 1
    with open(os.path.join(OUT, "%02d-%s.png" % (n, name)), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def state(name):
    """The app closed (it saves as it leaves the screen), its state read."""
    sh("input keyevent KEYCODE_HOME")
    time.sleep(4)
    sh("am force-stop " + PKG)
    time.sleep(1)
    text = sh("cat " + STATE)
    if not text.startswith("{"):
        return None
    with open(os.path.join(OUT, "state-%s.json" % name), "w") as f:
        f.write(text)
    return json.loads(text)


def files():
    return set(sh("cd %s && find files shared_prefs databases -type f 2>/dev/null" % DATA).split())


def start():
    sh("am start -W -n %s/.ui.MainActivity" % PKG)


def leaves(x, at=""):
    if isinstance(x, dict):
        for k, v in x.items():
            yield from leaves(v, at + "/" + k)
    else:
        yield at, x


adb("root")
time.sleep(4)
adb("wait-for-device")
sh("settings put secure immersive_mode_confirmations confirmed")
adb("uninstall", PKG)
r = adb("install", "-r", "-g", OLD)
check("the last version installs", "Success" in r, r.strip()[-200:])
sh("am start -W -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look classic" % PKG)
time.sleep(60)
shot("last-version-first-open")
for ch in ("l60", "l61"):
    sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|%s'" % (PKG, ch))
    time.sleep(16)
    sh("input keyevent KEYCODE_BACK")
    time.sleep(3)
s = state("as-used")
# (The Android TV image gives no root: there, only what the screen and the log say.)
before, had = None, set()
if s is None:
    say("        (the saved files can't be read on this image: looked at from outside)")
    start()
    time.sleep(20)
    shot("last-version-again")
    sh("am force-stop " + PKG)
else:
    # What a person sets, stars and hides, in the last version's own file.
    s["favorites"] = {"bench": ["l3", "l60", "l120", "m5"]}
    now_ms = int(time.time() * 1000)
    s["reminders"] = [{"playlistId": "bench", "channelId": "l120", "channelName": "A channel", "title": "A match tomorrow", "start": now_ms + 86400000, "stop": now_ms + 90000000}]
    s["favLists"] = {"bench": [{"id": "mine1", "name": "My list", "ids": ["l5", "l6"]}]}
    s["alertWords"] = ["Arsenal", "\u0627\u0644\u0623\u0647\u0644\u064a"]
    s.setdefault("progress", {})["bench|m5"] = {"pos": 1200000, "dur": 5400000, "title": "A film half watched", "url": "http://10.0.2.2:8080/movie/u/p/5.mp4"}
    s["settings"].update({
        "accent": "teal", "themeMode": "light", "subSize": 2, "subColor": "yellow", "ambient": False, "stillWatchingHours": 4, "glassLevel": "light",
        "audioDelayMs": 150, "recordEarly": 7, "hideDead": False, "homeHidden": ["sports"], "playerButtonsOff": ["sleep"], "bigBuffer": True,
        "hiddenGroups": {"bench": ["AR | Kids"]}, "mainProfileName": "Ahmed", "liveBufferMinutes": 60,
    })
    with open("/tmp/state.json", "w") as f:
        json.dump(s, f, ensure_ascii=False)
    adb("push", "/tmp/state.json", "/data/local/tmp/state.json")
    sh("cat /data/local/tmp/state.json > " + STATE)
    start()
    time.sleep(25)
    shot("last-version-set-up")
    before = state("before")
    check("the last version took what was set", before["settings"].get("accent") == "teal" and "l120" in before.get("favorites", {}).get("bench", []))
    had = files()

r = adb("install", "-r", "-g", NEW)
check("this version installs over it", "Success" in r, r.strip()[-200:])
say("        now " + " ".join(re.findall(r"version(?:Name|Code)=\S+", sh("dumpsys package " + PKG))[:2]))
if before:
    check("the update itself leaves the files alone", json.loads(sh("cat " + STATE)) == before and had <= files())
adb("logcat", "-c")
start()
time.sleep(30)
shot("after-the-update")
log = adb("logcat", "-d")
ready = re.findall(r"playlist ready: [^\n]*", log)
check("the playlist opens from its saved copy", any("saved copy" in x for x in ready), " / ".join(ready)[:200])
say("        " + (ready[0] if ready else "nothing said about the opening"))
sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l60'" % PKG)
time.sleep(14)
shot("a-channel-after-the-update")
sh("input keyevent KEYCODE_BACK")
time.sleep(3)
after = state("after")
if before:
    # Things that move by themselves: times of sync, the version seen, the channel just played.
    MOVES = re.compile(r"^/(sync|recents|lastLive|notices|dead)(/|$)|^/settings/(seenVersion|tourDue)$")
    now = dict(leaves(after))
    kept, lost = 0, []
    for at, v in leaves(before):
        if MOVES.match(at):
            continue
        if now.get(at, None) == v:
            kept += 1
        else:
            lost.append("%s: %r -> %r" % (at, v, now.get(at)))
    check("everything saved is still there (%d values)" % kept, not lost, "; ".join(lost)[:600])
    check("no saved file is gone", not {f for f in had - files() if "/cache/" not in f and "tmp" not in f and not f.endswith("freeze.txt")}, " ".join(sorted(had - files()))[:400])
    new = {at for at, _ in leaves(after["settings"])} - {at for at, _ in leaves(before["settings"])}
    say("        new in the settings: " + (" ".join(sorted(new)) or "nothing"))
crash = [x for x in adb("logcat", "-b", "crash", "-d").splitlines() if PKG in x]
check("no crash", not crash, " ".join(crash)[:300])
say("form %s: %d checks failed%s" % (FORM, len(failed), ": " + ", ".join(failed) if failed else ""))
