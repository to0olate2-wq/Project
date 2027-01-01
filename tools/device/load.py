#!/usr/bin/env python3
"""How much work the app makes the device do (12.6): the same things done in several versions, one after the other on the
same machine, and for each the processor time the app used (its main thread, the drawing, everything else), not frame
times: an emulator draws with the processor, so its frames say little, but the work the app asks for is the same on a box.

    load.py tv|phone <out dir> <name>=<apk> [<name>=<apk> ...]
"""
import os, re, subprocess, sys, time

FORM, OUT = sys.argv[1], sys.argv[2]
APKS = [a.split("=", 1) for a in sys.argv[3:]]
PKG = "app.falak.player"
TV = FORM == "tv"
os.makedirs(OUT, exist_ok=True)
rows = []


def sh(c, t=60):
    try:
        return subprocess.run(["adb", "shell", c], capture_output=True, text=True, errors="replace", timeout=t).stdout
    except subprocess.TimeoutExpired:
        return ""


def say(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True)
    open(OUT + "/load.txt", "a").write(line + "\n")


def key(k, n=1, wait=0.3):
    for _ in range(n):
        sh("input keyevent " + k); time.sleep(wait)


def cpu():
    """Seconds of processor the app has used: (main thread, drawing, everything else)."""
    pid = sh("pidof " + PKG).strip().split(" ")[0]
    if not pid:
        return None
    main = draw = rest = 0.0
    for l in sh("cat /proc/%s/task/*/stat" % pid).splitlines():
        m = re.match(r"(\d+) \((.*)\) \S (.*)", l)
        if not m:
            continue
        f = m.group(3).split()
        s = (int(f[10]) + int(f[11])) / 100.0
        if m.group(1) == pid:
            main += s
        elif m.group(2).startswith(("RenderThread", "GPU", "hwui", "mali", "GLThread")):
            draw += s
        else:
            rest += s
    return main, draw, rest


def mem():
    t = sh("dumpsys meminfo " + PKG)
    g = lambda k: int((re.search(k + r":?\s+(\d+)", t) or [0, 0])[1]) // 1024
    return "%d MB (Java %d, native %d)" % (g("TOTAL PSS") or g("TOTAL"), g("Java Heap"), g("Native Heap"))


def step(ver, name, do, rest=1.0):
    a = cpu()
    t = time.time()
    do()
    time.sleep(rest)
    b = cpu()
    if not a or not b:
        say("%-8s %-26s !! not running" % (ver, name)); rows.append((ver, name, None)); return
    d = [y - x for x, y in zip(a, b)]
    if min(d[0], sum(d)) < 0:
        say("%-8s %-26s !! it was started again" % (ver, name)); rows.append((ver, name, None)); return
    rows.append((ver, name, d))
    say("%-8s %-26s main %6.2f  drawing %6.2f  rest %6.2f   in %3d s" % (ver, name, d[0], d[1], d[2], time.time() - t))


def shot(name):
    with open("%s/%s.png" % (OUT, name), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def ready(limit):
    for _ in range(limit):
        t = subprocess.run(["adb", "logcat", "-d", "-s", "FalakTiming:I"], capture_output=True, text=True, errors="replace").stdout
        m = re.findall(r"playlist ready: (.*)", t)
        if m:
            return m[-1]
        time.sleep(1)
    return None


def start(look, seed):
    sh("am force-stop " + PKG); time.sleep(1)
    subprocess.run(["adb", "logcat", "-c"])
    if seed:
        sh("am start -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look %s --ez tidy true" % (PKG, look))
    else:
        sh("am start -n %s/.ui.MainActivity" % PKG)
    return ready(600)


def play(n):
    sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, n))


def pictures():
    """From a channel asked for to its picture's size being known, from the app's own steps."""
    t = subprocess.run(["adb", "logcat", "-d", "-v", "epoch", "-s", "FalakStep:I"], capture_output=True, text=True, errors="replace").stdout
    out, asked = [], None
    for l in t.splitlines():
        m = re.match(r"\s*([\d.]+).*FalakStep: (.*)", l)
        if not m:
            continue
        at, what = float(m.group(1)), m.group(2)
        if what.startswith("play "):
            asked = at
        elif asked and re.match(r"(picture|video|first)", what):
            out.append(at - asked); asked = None
    return out


def swipes(n):
    w, h = [int(x) for x in re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]]
    for _ in range(n):
        sh("input swipe %d %d %d %d 300" % (w // 2, h * 3 // 4, w // 2, h // 4)); time.sleep(0.5)


def one(ver, apk, round_):
    tag = "%s-%d" % (ver, round_)
    subprocess.run(["adb", "uninstall", PKG], capture_output=True)
    subprocess.run(["adb", "install", "-r", "-g", apk], capture_output=True)
    sh("settings put secure immersive_mode_confirmations confirmed")
    say("==", tag, "first:", start("classic", True))
    time.sleep(50)
    for look in os.environ.get("LOOKS", "classic,cinema").split(","):
        t = time.time()
        line = start(look, True)
        say("==", tag, look, "opened in %.1f s:" % (time.time() - t), line)
        if line is None:
            continue
        c = cpu()
        if c:
            rows.append((ver, look + " opening", list(c)))
            say("%-8s %-26s main %6.2f  drawing %6.2f  rest %6.2f" % (ver, look + " opening", *c))
        step(ver, look + " minute after opening", lambda: time.sleep(60))
        shot(tag + "-" + look)
        step(ver, look + " at rest 20 s", lambda: time.sleep(20))
        if TV:
            def moves():
                key("KEYCODE_DPAD_DOWN", 8, 0.5); key("KEYCODE_DPAD_RIGHT", 8, 0.3); key("KEYCODE_DPAD_UP", 8, 0.5)
            step(ver, look + " moving at home", moves, 2)
            sh("am start -n %s/.ui.MainActivity --es app.falak.player.SHORTCUT LIVE" % PKG); time.sleep(6)
            shot(tag + "-" + look + "-live")
            step(ver, look + " live: 40 down", lambda: key("KEYCODE_DPAD_DOWN", 40, 0.25), 3)
            step(ver, look + " live: resting 20 s", lambda: time.sleep(20))
        else:
            step(ver, look + " scrolling at home", lambda: swipes(8), 2)
            sh("am start -n %s/.ui.MainActivity --es app.falak.player.SHORTCUT LIVE" % PKG); time.sleep(6)
            shot(tag + "-" + look + "-live")
            step(ver, look + " live: scrolling", lambda: swipes(12), 3)
    say("==", tag, "memory on the lists:", mem())
    subprocess.run(["adb", "logcat", "-c"])
    step(ver, "opening a channel", lambda: play(60), 10)
    shot(tag + "-player")
    step(ver, "a channel playing 40 s", lambda: time.sleep(40))
    step(ver, "buttons shown 5 times", lambda: [(key("KEYCODE_DPAD_CENTER" if TV else "KEYCODE_DPAD_UP"), time.sleep(1.5), key("KEYCODE_BACK"), time.sleep(1)) for _ in range(5)], 1)
    if "PlayerActivity" not in sh("dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity'"):
        play(60); time.sleep(8)
    step(ver, "12 channels changed", lambda: key("KEYCODE_CHANNEL_UP", 12, 4), 4)
    p = pictures()
    say("==", tag, "channel to picture:", " ".join("%.1f" % x for x in p))
    say("==", tag, "memory after 12 channels:", mem())
    shot(tag + "-player-end")
    key("KEYCODE_BACK", 2, 1.5); time.sleep(3)
    step(ver, "back on the lists 30 s", lambda: time.sleep(30))
    say("==", tag, "memory back on the lists:", mem())
    log = subprocess.run(["adb", "logcat", "-d"], capture_output=True, text=True, errors="replace").stdout
    open("%s/logcat-%s.txt" % (OUT, tag), "w").write(log)
    sk = [int(x) for x in re.findall(r"Skipped (\d+) frames", log)]
    say("==", tag, "stalls: %d, biggest %d ms; 1.5 s or more: %d; crashes %d" % (
        len(sk), max(sk or [0]) * 16.7, log.count("W FalakStall: STALL") or len(re.findall(r"FalakStall", log)),
        sh("logcat -b crash -d").count("FATAL EXCEPTION")))


for r in range(1, int(os.environ.get("ROUNDS", "1")) + 1):
    for v, a in APKS:
        try:
            one(v, a, r)
        except Exception as e:  # one version failing must not lose the others
            say("!!", v, repr(e)[:200])

say("\n%-28s" % "processor seconds" + "".join("%20s" % v for v, _ in APKS) + "   (main + rest; drawing apart)")
names = []
for _, n, _ in rows:
    if n not in names:
        names.append(n)
for n in names:
    line = "%-28s" % n
    for v, _ in APKS:
        ds = [d for (v2, n2, d) in rows if v2 == v and n2 == n and d]
        line += "%20s" % ("-" if not ds else "%.1f + %.1f; %.1f" % tuple(sum(d[i] for d in ds) / len(ds) for i in range(3)))
    say(line)
