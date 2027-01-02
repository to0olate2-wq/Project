#!/usr/bin/env python3
"""How often a live channel stands still on a line that hiccups (12.6), with different amounts loaded before it starts and
before it goes on after it ran out. The made-up provider sends each channel at its own speed and now and then nothing for 0.8
to 3 s (server.py, PACE=1 JITTER=1; the same hiccups for the same channel each time). Read from the app's own steps.

    stalls.py tv|phone <apk> <out dir>
"""
import os, re, subprocess, sys, time

FORM, APK, OUT = sys.argv[1:4]
PKG = "app.falak.player"
WATCH = int(os.environ.get("WATCH", "120"))
SETS = [(1000, 2000), (1500, 3500), (2500, 5000)]
CHANNELS = (61, 62, 63)
os.makedirs(OUT, exist_ok=True)


def sh(c, t=60):
    return subprocess.run(["adb", "shell", c], capture_output=True, text=True, errors="replace", timeout=t).stdout


def say(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True)
    open(OUT + "/stalls.txt", "a").write(line + "\n")


def steps():
    t = subprocess.run(["adb", "logcat", "-d", "-v", "epoch", "-s", "FalakStep:I"], capture_output=True, text=True, errors="replace").stdout
    return [(float(m.group(1)), m.group(2)) for m in (re.match(r"\s*([\d.]+).*FalakStep: (.*)", l) for l in t.splitlines()) if m]


subprocess.run(["adb", "install", "-r", "-g", APK], capture_output=True)
sh("settings put secure immersive_mode_confirmations confirmed")
total = {s: [0, 0.0, 0.0, 0, 0] for s in SETS}
for round_ in (1, 2):
    for s in SETS:
        sh("am force-stop " + PKG)
        subprocess.run(["adb", "logcat", "-c"])
        sh("am start -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --ei startms %d --ei againms %d" % (PKG, *s))
        for _ in range(90):
            if any("playlist ready" in w for _, w in steps()):
                break
            time.sleep(1)
        time.sleep(15)
        for ch in CHANNELS:
            subprocess.run(["adb", "logcat", "-c"])
            sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, ch))
            time.sleep(WATCH)
            st = steps()
            asked = next((t for t, w in st if w.startswith("play ")), None)
            began = next((t for t, w in st if w == "started"), None)
            out = len([1 for _, w in st if w.startswith("nothing left")])
            still = sum(float(re.search(r"([\d.]+) s", w).group(1)) for _, w in st if w.startswith("goes on after"))
            again = len([1 for _, w in st if w.startswith("stuck")])
            took = began - asked if asked and began else -1
            say("start %4d ms, again %4d ms, channel %d: opened in %4.1f s, stood still %2d times, %5.1f s in all%s" % (*s, ch, took, out, still, ", started again %d times" % again if again else ""))
            x = total[s]; x[0] += out; x[1] += still; x[4] += again
            if took >= 0:
                x[2] += took; x[3] += 1
            sh("input keyevent BACK"); time.sleep(4)
with open(OUT + "/stalls.png", "wb") as f:
    f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
n = 2 * len(CHANNELS)
say("\nIn all, %d channels of %d s each:" % (n, WATCH))
for s in SETS:
    x = total[s]
    say("  start %4d, again %4d: opens in %.1f s; stood still %d times, %.0f s; started again %d; opened %d of %d" % (*s, x[2] / max(1, x[3]), x[0], x[1], x[4], x[3], n))
say("crashes: %d" % sh("logcat -b crash -d").count("FATAL EXCEPTION"))
