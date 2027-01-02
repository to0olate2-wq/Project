#!/usr/bin/env python3
"""(Audit) A provider that allows one connection: what happens when a channel is opened just after another one's small picture, and on quick
zapping. one.py tv|phone|tablet <apk> <out>: for each look, the steps the app wrote (FalakStep): which engine played, how long till it started."""
import os, re, subprocess, sys, time
FORM, APK, OUT = sys.argv[1:4]
PKG = "app.falak.player"; os.makedirs(OUT, exist_ok=True)
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace").stdout
def sh(c): return adb("shell", c)
out = open(os.path.join(OUT, "one.txt"), "w")
def say(*a):
    s = " ".join(str(x) for x in a); print(s, flush=True); out.write(s + "\n"); out.flush()
def key(k, n=1, w=0.4):
    for _ in range(n): sh("input keyevent KEYCODE_" + k); time.sleep(w)
def shot(n):
    with open(os.path.join(OUT, n + ".png"), "wb") as f: f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def steps(): return re.findall(r"^\S+ (\S+) .*FalakStep[^:]*: (.*)$", adb("logcat", "-d", "-v", "time", "-s", "FalakStep:I"), re.M)
adb("install", "-r", "-g", APK); sh("settings put secure immersive_mode_confirmations confirmed"); sh("settings put global hide_error_dialogs 1")
looks = ("glass", "classic") if FORM == "tv" else ("glass",)
for li, look in enumerate(looks):
    sh("am force-stop " + PKG); adb("logcat", "-c")
    sh("am start -W -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look %s" % (PKG, look)); time.sleep(45 if li == 0 else 25)
    sh("am start -n %s/.ui.MainActivity -f 0x14000000 --es open LIVE" % PKG); time.sleep(8)
    if look == "classic": key("DPAD_DOWN", 3); key("DPAD_CENTER"); time.sleep(4)
    vlc = played = 0
    if FORM == "tv":
        for i in range(8):
            key("DPAD_DOWN", 2, 0.5); time.sleep(5)  # its picture plays
            adb("logcat", "-c"); key("DPAD_DOWN", 1, 0.3); key("DPAD_CENTER"); time.sleep(13)
            st = steps(); words = [b for _, b in st]
            played += any("started" in w for w in words); v = any("with vlc" in w for w in words); vlc += v
            say(look, "opened just after another picture, %d:" % (i + 1), " | ".join("%s %s" % (a[3:], b[:60]) for a, b in st))
            if i == 2: shot(look + "-after-open")
            key("BACK"); time.sleep(4)
        say("== %s: opened %d of 8, with VLC %d" % (look, played, vlc))
    n = v2 = ok = 0
    for i in range(3):
        sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, 100 + i * 10)); time.sleep(10)
        for z in range(4):
            adb("logcat", "-c"); key("CHANNEL_UP", 1, 0.2) if FORM == "tv" else sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, 101 + i * 10 + z)); time.sleep(8); words = [b for _, b in steps()]; n += 1
            ok += any("started" in w for w in words); v2 += any("with vlc" in w for w in words); say(look, "zap:", " | ".join(w[:60] for w in words))
        key("BACK", 2, 1.5)
    say("== %s: zapped %d, started %d, with VLC %d" % (look, n, ok, v2))
