#!/usr/bin/env python3
"""Where the app stands still for a slow video decoder (12.6): the emulator with a TV box's waits added (BenchSlowDecoder), and
after each thing done every time the main thread didn't answer for 200 ms or more, with the place (BenchHot, FalakSpell).

    slowbox.py tv|phone <apk> <out dir>
"""
import os, re, subprocess, sys, time

FORM, APK, OUT = sys.argv[1:4]
PKG, TV = "app.falak.player", FORM == "tv"
os.makedirs(OUT, exist_ok=True)
sums = []


def adb(*a, t=60):
    return subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace", timeout=t).stdout


def sh(c):
    return adb("shell", c)


def say(*a):
    line = " ".join(str(x) for x in a)
    print(line, flush=True)
    open(OUT + "/slowbox.txt", "a").write(line + "\n")


def key(k, n=1, wait=0.3):
    for _ in range(n):
        sh("input keyevent " + k); time.sleep(wait)


def step(look, name, do, rest=2):
    adb("logcat", "-c")
    do(); time.sleep(rest)
    sp = re.findall(r"FalakSpell: (\d+) ms: (.*)", adb("logcat", "-d", "-s", "FalakSpell:I"))
    waits = [(int(ms), where) for ms, where in sp]
    # (Waiting, not drawing: the emulator's own slowness.)
    real = [(ms, w) for ms, w in waits if not re.search(r"nSyncAndDrawFrame|HardwareRenderer|nativePollOnce", w)]
    sums.append((look, name, len(real), max([m for m, _ in real] or [0]), sum(m for m, _ in real)))
    say("%-8s %-34s waits %2d, longest %4d ms, %5d ms in all (drawing: %d)" % (*sums[-1], len(waits) - len(real)))
    if sums[-1][3] > 1000:
        for l in re.findall(r"FalakStep: (.*)", adb("logcat", "-d", "-s", "FalakStep:I"))[-25:]:
            say("              step: " + l[:150])
    for ms, w in sorted(real, reverse=True)[:4]:
        say("            %4d ms  %s" % (ms, w[:170]))


def shot(n):
    with open("%s/%s.png" % (OUT, n), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def play(n):
    sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, n))


adb("install", "-r", "-g", APK, t=300)
sh("settings put secure immersive_mode_confirmations confirmed")
for look in (("classic", "glass", "cinema", "grid") if TV else ("glass", "cinema", "classic")):
    sh("am force-stop " + PKG)
    sh("am start -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --ez tidy true --ez merge false --ez slowdecoder true --es look %s" % (PKG, look))
    time.sleep(70)  # (238,000 items)
    step(look, "home, at rest", lambda: time.sleep(10))
    step(look, "a channel opened", lambda: play(61), 8)
    step(look, "zapping 5 times", lambda: key("KEYCODE_CHANNEL_UP", 5, 5))
    shot(look + "-player")
    step(look, "Back to the lists", lambda: key("KEYCODE_BACK", 1, 5))
    shot(look + "-back")
    step(look, "the channel again, Back, 3 times", lambda: [(play(62 + i), time.sleep(7), key("KEYCODE_BACK", 1, 4)) for i in range(3)])
    step(look, "a channel that is refused", lambda: play(57), 30)
    for l in re.findall(r"FalakStep: (.*)", adb("logcat", "-d", "-s", "FalakStep:I"))[-14:]:
        say("              step: " + l[:150])
    shot(look + "-refused")
    key("KEYCODE_BACK", 1, 4)
    step(look, "Live TV opens", lambda: sh("am start -n %s/.ui.MainActivity --es app.falak.player.SHORTCUT LIVE" % PKG), 6)
    shot(look + "-live")
    if TV:
        step(look, "down, resting on 8 channels", lambda: key("KEYCODE_DPAD_DOWN", 8, 4))
        step(look, "20 down without a rest", lambda: key("KEYCODE_DPAD_DOWN", 20, 0.15))
        time.sleep(4)
        step(look, "OK, then Back, 3 times", lambda: [(key("KEYCODE_DPAD_CENTER", 1, 7), key("KEYCODE_BACK", 1, 5)) for _ in range(3)])
        shot(look + "-live-end")
        step(look, "up to the menu, along it", lambda: (key("KEYCODE_BACK", 1, 1), key("KEYCODE_DPAD_RIGHT", 4, 1.5)))
    else:
        w, h = [int(x) for x in re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1]]
        step(look, "6 channels tapped", lambda: [(sh("input tap %d %d" % (w // 2, int(h * (0.5 + 0.06 * i)))), time.sleep(4)) for i in range(6)])
        for _ in range(2):
            if "PlayerActivity" in sh("dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity'"):
                key("KEYCODE_BACK", 1, 3)
        step(look, "scrolling", lambda: [sh("input swipe %d %d %d %d 250" % (w // 2, h * 3 // 4, w // 2, h // 2)) for _ in range(8)])
    step(look, "home button, then back again", lambda: (key("KEYCODE_HOME", 1, 3), sh("am start -n %s/.ui.MainActivity" % PKG)), 5)
open(OUT + "/logcat.txt", "w").write(adb("logcat", "-d"))
say("crashes: %d" % sh("logcat -b crash -d").count("FATAL EXCEPTION"))
