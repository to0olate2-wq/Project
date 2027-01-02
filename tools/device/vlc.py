#!/usr/bin/env python3
"""(Stage 1) Channels only VLC reads, ones refused, and a line that is refused for a moment: how long the screen stands still, who plays, how long.

    vlc.py tv|phone <out dir> <name>=<apk> [...]     (server with VLCONLY=1: 59 and 61 are ASF, 63 is ASF that stops after 6 s with its
    connection open, 57 and 58 are refused, 65 is refused for its first 20 s)
"""
import os, re, subprocess, sys, time
FORM, OUT = sys.argv[1:3]
APKS = [a.split("=", 1) for a in sys.argv[3:]]
PKG, TV = "app.falak.player", FORM == "tv"
os.makedirs(OUT, exist_ok=True)


def adb(*a, t=300):
    return subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace", timeout=t).stdout


def sh(c): return adb("shell", c)


def say(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True); open(OUT + "/vlc.txt", "a").write(line + "\n")


def play(n): sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, n))


def shot(n):
    with open("%s/%s.png" % (OUT, n), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def zap(up): sh("input keyevent KEYCODE_CHANNEL_" + ("UP" if up else "DOWN"))


def step(v, name, n, rest, keep=None):
    """Channel n asked for: what the app did, from the first step to 'started', and where the main thread stood still."""
    adb("logcat", "-c"); n() if callable(n) else play(n); time.sleep(rest)
    log = adb("logcat", "-d", "-v", "epoch", "-s", "FalakStep:I", "FalakSpell:I")
    asked = began = None; words = []; waits = []
    for l in log.splitlines():
        m = re.match(r"\s*([\d.]+).*?(FalakStep|FalakSpell)[^:]*: (.*)", l)
        if not m: continue
        at, tag, what = float(m.group(1)), m.group(2), m.group(3)
        if tag == "FalakSpell":
            w = re.match(r"(\d+) ms: (.*)", what)
            if w and not re.search(r"nSyncAndDrawFrame|HardwareRenderer|nativePollOnce", w.group(2)): waits.append((int(w.group(1)), w.group(2)[:150]))
            continue
        if what.startswith("play ") and asked is None: asked = at
        if what == "started": began = at
        if what.startswith("can't play") and asked and not began: words.append("SAID AFTER %.1f s" % (at - asked))
        words.append(what[:60])
    say("%-5s %-44s started %-8s stood still %d times, longest %4d ms, %5d in all  [%s]" % (
        v, name, "%.1f s" % (began - asked) if began and asked else "never", len(waits), max([w for w, _ in waits] or [0]), sum(w for w, _ in waits), " | ".join(words)))
    for ms, w in sorted(waits, reverse=True)[:2]: say("            %4d ms  %s" % (ms, w))
    if keep: shot(v + "-" + keep)


for v, apk in APKS:
    adb("uninstall", PKG); adb("install", "-r", "-g", apk)
    sh("settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1")
    sh("am start -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --ez tidy true --ez merge false --ez slowdecoder true --es look glass" % PKG)
    time.sleep(60)
    for r in (1, 2):
        say("== %s round %d" % (v, r))
        for i, n in enumerate((60, 62, 64, 66, 67, 68)): step(v, "ordinary channel", n, 7)
        step(v, "only VLC reads it", 59, 18, "vlc" if r == 1 else None)
        step(v, "VLC to an ordinary one", 60, 9)
        step(v, "only VLC reads it, again", 59, 12)
        step(v, "VLC to VLC", 61, 18 if r == 1 else 12)
        step(v, "stops in VLC", 63, 30)
        step(v, "from the stopped one to an ordinary one", 62, 12)
        step(v, "stops in VLC, again", 63, 16)
        step(v, "from the stopped one to VLC", 59, 14)
        step(v, "ordinary", 64, 8)
        up, down = (lambda: zap(True)), (lambda: zap(False))
        step(v, "zap: 64 to 63, VLC that stops", down, 20)
        step(v, "zap: from the stopped one, 62", down, 12)
        step(v, "zap: 61, VLC", down, 12)
        step(v, "zap: 60, from VLC", down, 9)
        step(v, "zap: 59, VLC", down, 12)
        step(v, "zap: 60, from VLC", up, 9)
        step(v, "refused for good", 57, 28, "refused" if r == 1 else None)
        step(v, "ordinary after it", 66, 9)
        if r == 1:
            step(v, "refused for its first 20 s", 65, 16)
            step(v, "ordinary", 67, 12)
            step(v, "that one again, now fine", 65, 10)
    open("%s/logcat-%s.txt" % (OUT, v), "w").write(adb("logcat", "-d"))
    say("%s crashes: %d" % (v, sh("logcat -b crash -d").count("FATAL EXCEPTION")))
