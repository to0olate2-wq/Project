#!/usr/bin/env python3
"""Pictures of a proposal beside what is released (branch only): proto.py tv|phone|tablet <apk> <out dir>"""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
FORM, APK, OUT = sys.argv[1:4]
PKG = "app.falak.player"
os.makedirs(OUT, exist_ok=True)
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace").stdout
def sh(c): return adb("shell", c)
def clear():
    for _ in range(3):
        if "Application Not Responding" not in sh("dumpsys window windows"): return
        tap("Wait"); time.sleep(1.5)
def shot(n):
    clear()
    with open(os.path.join(OUT, n + ".png"), "wb") as f: f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
    print("shot", n, flush=True)
def key(k, n=1, w=0.5):
    for _ in range(n): sh("input keyevent KEYCODE_" + k); time.sleep(w)
def tap(label):
    sh("uiautomator dump /sdcard/u.xml >/dev/null 2>&1"); x = adb("exec-out", "cat", "/sdcard/u.xml")
    try: root = ET.fromstring(x[x.index("<?xml"):])
    except Exception as e: print("no tree", e); return False
    for e in root.iter("node"):
        if label in (e.get("text") or "") or label == (e.get("content-desc") or ""):
            a = list(map(int, re.findall(r"\d+", e.get("bounds"))))
            sh("input tap %d %d" % ((a[0] + a[2]) // 2, (a[1] + a[3]) // 2)); return True
    print("not there:", label); return False
def go(where, w=5): sh("am start -n %s/.ui.MainActivity -f 0x14000000 --es open %s" % (PKG, where)); time.sleep(w)
def channel(i, w=9): sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, i)); time.sleep(w)
def seed(look, extra="", first=False):
    sh("am force-stop " + PKG); time.sleep(1)
    sh("am start -W -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look %s --es theme dark %s" % (PKG, look, extra)); time.sleep(45 if first else 22)
sh("cmd uimode night yes"); adb("install", "-r", "-g", APK); sh("settings put secure immersive_mode_confirmations confirmed"); sh("settings put global hide_error_dialogs 1")
if FORM != "phone" and FORM != "tv": sh("settings put system accelerometer_rotation 0")
looks = {"tv": ("glass released", "glass", "classic", "grid", "cinema"), "tablet": ("cinema", "glass"), "phone": ("glass", "cinema", "classic")}[FORM]
for n, l in enumerate(looks):
    look = l.split()[0]; tag = l.replace(" ", "-")
    seed(look, "--ez released true" if "released" in l else "", first=n == 0)
    if n == 0:
        for c in (68, 75, 82, 74): channel(c); key("BACK", 2, 1.5)
    if FORM == "tv":
        go("LIVE", 16); shot(tag + "-1-live"); key("DPAD_DOWN", 3, 0.7); time.sleep(7); shot(tag + "-2-live-down")
        key("DPAD_LEFT"); time.sleep(2); shot(tag + "-3-groups"); key("BACK"); time.sleep(1)
        go("HOME", 6); shot(tag + "-4-home"); go("MOVIES", 6); shot(tag + "-5-films"); key("DPAD_DOWN", 2, 0.8); time.sleep(2); shot(tag + "-6-films-down")
        go("GUIDE", 6); shot(tag + "-7-guide")
    else:
        clear(); go("LIVE", 14); shot(tag + "-1-live"); tap("Wild Earth"); time.sleep(8); shot(tag + "-2-live-picked")
        if look == "glass": tap("All groups"); time.sleep(3); shot(tag + "-3-groups"); tap("All groups") if FORM == "tablet" else key("BACK"); time.sleep(1)
        go("HOME", 6); shot(tag + "-4-home"); go("MOVIES", 6); shot(tag + "-5-films"); go("GUIDE", 6); shot(tag + "-7-guide"); go("SPORTS", 5); shot(tag + "-8-sports")
        if FORM == "tablet":
            sh("settings put system user_rotation 1"); time.sleep(4); go("LIVE", 9); shot(tag + "-9-upright-live"); go("HOME", 6); shot(tag + "-9-upright-home"); sh("settings put system user_rotation 0"); time.sleep(3)
log = adb("logcat", "-d"); open(os.path.join(OUT, "logcat.txt"), "w").write(log[-3_000_000:])
print("crashes:", adb("logcat", "-b", "crash", "-d").count("FATAL EXCEPTION"))
