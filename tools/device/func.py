#!/usr/bin/env python3
"""Does each function work? (func-check, a throwaway check: it changes nothing in the app.)

  python3 func.py phone|tv <look> <apk> <out dir>

Each scenario starts the app again, goes somewhere, leaves (Settings, a channel, a film, another app...), comes
back, and notes what was on screen before and after: the texts in view, what is lit, what the remote is on.
report.jsonl has one line per scenario; NN-name.png / .xml are the screens.
"""
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

FORM, LOOK, APK, OUT = sys.argv[1:5]
ONLY = [x for x in os.environ.get("NAV_ONLY", "").split(",") if x]
PKG = "app.falak.player"
MAIN = PKG + "/.ui.MainActivity"
TV = FORM == "tv"
S = "http://10.0.2.2:8080"
os.makedirs(OUT, exist_ok=True)
T0 = time.time()
UP, DOWN, LEFT, RIGHT, OK, BACK = 19, 20, 21, 22, 23, 4
MENU = ["Home", "Live TV", "Live", "TV", "Films", "Series", "Favorites", "Playlists", "Search", "TV guide", "Downloads", "Settings", "Recent", "Recently watched"]
CH = re.compile(r"^(Entertainment|beIN Sports|Sky Sports|SSC|Eurosport|News|Kids|Movies|Drama|Cinema|Hindi|Ulusal|Music|Documentary|Radio)\s+\d+")
n = 0


def log(*a):
    line = "[%4d] %s" % (time.time() - T0, " ".join(str(x) for x in a))
    print(line, flush=True)
    open(OUT + "/walk.txt", "a").write(line + "\n")


def adb(*a, t=60):
    try:
        return subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace", timeout=t).stdout
    except subprocess.TimeoutExpired:
        log("!! adb timed out", a[:4])
        return ""


def sh(cmd, t=60):
    return adb("shell", cmd, t=t)


def key(*codes, wait=0.8):
    sh("input keyevent " + " ".join(str(c) for c in codes))
    time.sleep(wait)


def keys(code, count, gap=0.35):
    for _ in range(count):
        key(code, wait=gap)


size = re.findall(r"(\d+)x(\d+)", sh("wm size") or "1080x2400")[-1]
W, H = int(size[0]), int(size[1])


def wh():
    """The screen as it is turned now."""
    r = sh("dumpsys window displays | grep -m1 -o 'cur=[0-9]*x[0-9]*'")
    m = re.search(r"cur=(\d+)x(\d+)", r)
    return (int(m.group(1)), int(m.group(2))) if m else (W, H)


def swipe_up(times=1):
    w, h = wh()
    for _ in range(times):
        sh("input swipe %d %d %d %d 300" % (w // 2, h * 72 // 100, w // 2, h * 30 // 100))
        time.sleep(1.3)


def swipe_down(times=1):
    w, h = wh()
    for _ in range(times):
        sh("input swipe %d %d %d %d 300" % (w // 2, h * 35 // 100, w // 2, h * 75 // 100))
        time.sleep(1.3)


class Node:
    def __init__(self, e):
        self.e = e
        b = [int(x) for x in re.findall(r"-?\d+", e.get("bounds", "[0,0][0,0]"))]
        self.x1, self.y1, self.x2, self.y2 = b if len(b) == 4 else (0, 0, 0, 0)
        self.text, self.desc = e.get("text", ""), e.get("content-desc", "")
        self.focused, self.selected = e.get("focused") == "true", e.get("selected") == "true"
        self.cls = e.get("class", "")
        self.clickable = e.get("clickable") == "true"

    @property
    def label(self):
        out = []
        for c in self.e.iter("node"):
            for t in (c.get("text"), c.get("content-desc")):
                if t and t not in out:
                    out.append(t)
        return " | ".join(out[:4])

    @property
    def own(self):
        return self.text or self.desc

    @property
    def mid(self):
        return (self.x1 + self.x2) // 2, (self.y1 + self.y2) // 2


def dump():
    for _ in range(5):
        r = sh("uiautomator dump /sdcard/ui.xml 2>&1; cat /sdcard/ui.xml; rm -f /sdcard/ui.xml", t=40)
        i = r.find("<?xml")
        if i >= 0:
            try:
                root = ET.fromstring(r[i:].strip())
                return r[i:], [Node(e) for e in root.iter("node")]
            except ET.ParseError:
                pass
        time.sleep(0.8)
    return "", []


def state(nodes):
    f = [x for x in nodes if x.focused and x.cls != "android.webkit.WebView"]
    texts = []
    for x in nodes:
        if x.own and x.y2 > x.y1 and not re.match(r"^\d{1,2}:\d\d( [AP]M)?$", x.own):
            if x.own not in texts:
                texts.append(x.own)
    return {
        "focus": (f[-1].label or "(a card with no words) %d,%d" % f[-1].mid) if f else None,
        "focusAt": f[-1].mid if f else None,
        "lit": [x.label for x in nodes if x.selected][:5],
        "box": [x.text for x in nodes if x.cls.endswith("EditText")][:1],
        "texts": texts[:60],
    }


def shot(name):
    global n
    n += 1
    f = "%s/%02d-%s" % (OUT, n, name)
    with open(f + ".png", "wb") as p:
        p.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True, timeout=60).stdout)
    return f


def snap(name):
    f = shot(name)
    xml, nodes = dump()
    open(f + ".xml", "w").write(xml)
    s = state(nodes)
    s["shot"] = os.path.basename(f)
    log("   %-26s on: %s | %s" % (name, s["focus"], " / ".join(s["texts"][:9])[:170]))
    return s


def find(pattern, nodes=None, low=None, high=None, exact=False):
    if nodes is None:
        nodes = dump()[1]
    h = wh()[1]
    rx = pattern if hasattr(pattern, "search") else re.compile(("^%s$" if exact else "%s") % (re.escape(pattern) if isinstance(pattern, str) else pattern))
    out = []
    for x in nodes:
        if x.own and rx.search(x.own) and x.y2 > x.y1:
            y = x.mid[1] / h
            if (low is None or y >= low) and (high is None or y <= high):
                out.append(x)
    return out


class Lost(Exception):
    pass


def tap(pattern, wait=2.0, pick=0, scroll=0, **k):
    for i in range(scroll + 1):
        got = find(pattern, **k)
        if got:
            x, y = got[pick].mid
            sh("input tap %d %d" % (x, y))
            time.sleep(wait)
            return got[pick].own
        if i < scroll:
            swipe_up()
    raise Lost("nothing on screen like %s" % (pattern if isinstance(pattern, str) else pattern.pattern))


def tab(name, wait=2.5):
    """A phone's bar along the bottom (it slides away while scrolling down: brought back first)."""
    for _ in range(4):
        got = find(name, low=0.86, exact=True)
        if got:
            x, y = got[-1].mid
            sh("input tap %d %d" % (x, y))
            time.sleep(wait)
            return
        sh("input swipe %d %d %d %d 250" % (W // 2, H * 48 // 100, W // 2, H * 62 // 100))
        time.sleep(1.2)
    raise Lost("no tab " + name)


def focus():
    nodes = dump()[1]
    f = [x for x in nodes if x.focused]
    return (f[-1] if f else None), nodes


def to(pattern, code, most=14, gap=0.5):
    """TV: presses [code] until the remote is on something like [pattern]."""
    rx = re.compile(pattern)
    last = None
    for _ in range(most + 1):
        f, _n = focus()
        last = f.label if f else None
        if last and rx.search(last):
            return last
        key(code, wait=gap)
    raise Lost("the remote never got to %s (last on: %s)" % (pattern, last))


def in_menu(f):
    return f is not None and f.mid[1] < 190 and f.label.split(" | ")[0] in MENU


def menu(name, slow=False, steps=False):
    """TV: up to the menu along the top, along it to [name] and OK. Fast: no section is rested on on the way."""
    if LOOK == "grid":
        return grid_menu(name)
    # (Up is held down, as a person does: the cards on the way are passed, not stayed on.)
    for _ in range(5):
        f, nodes = focus()
        if in_menu(f):
            break
        if steps:  # (Pressed again and again, not held.)
            sh("for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do input keyevent %d; done" % UP)
            time.sleep(0.4)
        else:
            key(*([UP] * 16), wait=0.6)
    else:
        raise Lost("the menu wasn't reached")
    row = sorted([(x.mid[0], x.label.split(" | ")[0]) for x in nodes if x.y2 < 200 and x.label.split(" | ")[0] in MENU and x.clickable])
    names = []
    for _x, l in row:
        if l not in names:
            names.append(l)
    here, want = f.label.split(" | ")[0], [l for l in names if l == name or (name == "Live" and l in ("Live TV", "TV", "Live"))]
    if not want:
        raise Lost("the menu has no %s: %s" % (name, names))
    d = names.index(want[0]) - names.index(here)
    if slow:
        keys(RIGHT if d > 0 else LEFT, abs(d), 0.9)
    elif d:
        key(*([RIGHT if d > 0 else LEFT] * abs(d)), wait=0.3)
    key(OK, wait=2.5)


def grid_menu(name):
    for _ in range(8):
        got = [x for x in dump()[1] if x.own == ("TV" if name == "Live" else name) and x.mid[0] < 420]
        if got:
            break
        key(*([LEFT] * 6), wait=1)  # (Held down: the titles on the way are passed, not stayed on.)
    else:
        raise Lost("Grid's menu didn't open")
    to("^" + ("TV" if name == "Live" else name) + "$", UP, 2)if name == "Live" else to("^" + name + "$", DOWN, 9)
    key(OK, wait=2.5)


def fresh(wait=10):
    sh("am force-stop " + PKG)
    if TV:
        # (A touch of this walk leaves Android in touch mode, where nothing takes the remote; Back doesn't end it, an arrow does.)
        sh("input keyevent 3; sleep 1; input keyevent 20 19")
    sh("cmd uimode night no; settings put system user_rotation 0")
    sh("am start -W -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    end = time.time() + 75
    time.sleep(4)
    while time.time() < end:
        if in_player():  # (Settings: start with the last channel watched.)
            log("   (it opened on the last channel)")
            time.sleep(2)
            leave_player()
            time.sleep(3)
            if TV:
                key(BACK, wait=2)  # (the small picture)
            else:
                x = find(re.compile("^(Close|Stop)"), low=0.5)
                if x:
                    sh("input tap %d %d" % x[-1].mid)
                    time.sleep(1)
        nodes = dump()[1]
        if find("Leave The Player?", nodes):
            w = find(re.compile("^(Stay|Cancel|No)$"), nodes)
            if w:
                sh("input tap %d %d" % w[0].mid)
                time.sleep(1.5)
        if find("isn't responding", nodes):  # (The emulator's own launcher.)
            w = find("Wait", nodes, exact=True)
            if w:
                sh("input tap %d %d" % w[0].mid)
                time.sleep(2)
        if find("Who's watching?", nodes, exact=True):  # (Profiles are on: the main one.)
            me = find("Me", nodes, exact=True)
            if me:
                sh("input tap %d %d" % me[0].mid)
                time.sleep(4)
                e = [x for x in dump()[1] if x.cls.endswith("EditText")]
                if e:
                    sh("input tap %d %d" % e[0].mid)
                    time.sleep(1)
                    sh("input text 1234")
                    time.sleep(1)
                    if "mInputShown=true" in sh("dumpsys input_method | grep -m1 mInputShown"):
                        key(BACK, wait=1.2)
                    ok_ = find(re.compile("^(OK|Unlock|Done|Open)$"))
                    if ok_:
                        sh("input tap %d %d" % ok_[0].mid)
                        time.sleep(4)
                continue
        if any(x.own in ("Films", "Settings", "Series", "Groups", "◀ Groups", "Live TV", "More") for x in nodes):
            time.sleep(wait - 7 if wait > 7 else 1)
            return
        time.sleep(1.5)
    raise Lost("the app didn't open")


def in_player():
    return "PlayerActivity" in sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'")


def leave_player():
    """Back until the player is gone; then the picture in the corner is closed too, if it holds the remote."""
    for i in range(4):
        key(BACK, wait=2.2)
        if not in_player():
            return i + 1
    raise Lost("the player didn't close")


SCN = []


def scenario(name, forms=("phone", "tv"), looks=("cinema", "classic", "grid")):
    def deco(fn):
        if FORM in forms and LOOK in looks and (not ONLY or any(name.startswith(o) for o in ONLY)):
            SCN.append((name, fn))
        return fn
    return deco


def verdict(before, after):
    a, b = set(before["texts"]), set(after["texts"])
    same = len(a & b) / max(1, len(a | b))
    return {"sameTexts": round(same, 2), "sameFocus": before["focus"] == after["focus"], "before": before, "after": after}


def compare(name, before, after, note=""):
    v = dict(name=name, form=FORM, look=LOOK, note=note, **verdict(before, after))
    open(OUT + "/report.jsonl", "a").write(json.dumps(v, ensure_ascii=False) + "\n")
    log("=> %-34s same texts %.2f · remote %s -> %s %s" % (name, v["sameTexts"], before["focus"], after["focus"], note))
    return v


# ---------------------------------------------------------------- going to places

def live_list():
    """Live TV's list of all channels, some way down it."""
    if TV:
        if LOOK == "grid":
            menu("Live")
            to("^All channels", UP, 30, 0.3)
            key(OK, wait=3)
        else:
            menu("Live")
            key(DOWN, wait=1)
            if LOOK == "classic":
                to("^All channels", UP, 3) if False else to("All channels", UP, 30, 0.3)
            else:
                to("^All channels", DOWN, 5)
            key(OK, wait=3)
        keys(DOWN, 9, 0.4)
        time.sleep(1)
    else:
        tab("Live")
        tap(re.compile(r"^All channels"), wait=3)
        swipe_up(4)


def films_front():
    if TV:
        menu("Films")
        if LOOK == "grid":
            to("^All films", UP, 5)
            key(OK, wait=2.5)
            keys(RIGHT, 3, 0.6)
            keys(DOWN, 2, 0.6)
            time.sleep(1.5)
            return
        key(DOWN, wait=1)
        keys(DOWN, 3, 0.8)
        keys(RIGHT, 4, 0.5)
        time.sleep(1.5)
    else:
        tab("Films")
        swipe_up(3)
        w, h = wh()
        sh("input swipe %d %d %d %d 250" % (w * 8 // 10, h // 2, w * 2 // 10, h // 2))
        time.sleep(1.5)


def a_poster(nodes=None):
    """Phones: a film's poster in the middle of the screen (its name under it)."""
    got = []
    for i in range(3):
        got = find(re.compile(r"\(\d{4}\)"), nodes, low=0.32, high=0.86)
        got = [x for x in got if x.x1 >= 0 and x.mid[0] < W]
        if got:
            break
        sh("input swipe %d %d %d %d 300" % (W // 2, H * 60 // 100, W // 2, H * 48 // 100))
        time.sleep(1.5)
        nodes = None
    if not got:
        raise Lost("no poster on screen")
    return got[len(got) // 2]


def open_poster():
    p = a_poster()
    sh("input tap %d %d" % (p.mid[0], p.mid[1] - 60))
    time.sleep(3.5)
    return p.own


def films_group():
    """A group of films opened whole ("Action"), some way down it."""
    if TV:
        menu("Films")
        key(DOWN, wait=1)
        if LOOK == "grid":
            to("^Action", DOWN, 12, 0.3)
            key(OK, wait=2.5)
            key(RIGHT, wait=1)
            keys(DOWN, 3, 0.6)
            keys(RIGHT, 2, 0.5)
        else:
            f = None
            for _ in range(6):
                f, nodes = focus()
                if f and re.search(r"^(All films|All|Recently added|Action|Find a group)", f.label):
                    break
                key(DOWN, wait=0.5)
            to("^Action", RIGHT, 8)
            key(OK, wait=3)
            for _ in range(8):
                key(DOWN, wait=0.5)
            keys(RIGHT, 2, 0.4)
        time.sleep(1.5)
    else:
        tab("Films")
        try:
            tap(re.compile(r"^Action( ·.*)?$"), wait=3)
        except Lost:
            tap(re.compile(r"^All( films)?( ·.*)?$"), wait=3)
        swipe_up(4)


def settings_open():
    if TV:
        menu("Settings")
    else:
        tab("More")
        tap("Settings", wait=2.5, exact=True, scroll=1)


# ---------------------------------------------------------------- the functions, one by one (11.3's last review)

def check(what, cond, note=""):
    open(OUT + "/checks.jsonl", "a").write(json.dumps(dict(form=FORM, look=LOOK, what=what, ok=bool(cond), note=str(note)[:300]), ensure_ascii=False) + "\n")
    log("%s %s %s" % ("PASS" if cond else "FAIL", what, ("· " + str(note)[:200]) if note else ""))
    return bool(cond)


def kept(name):
    """A file of the app's own (the test build writes it to the log in pieces: a TV's emulator gives no root)."""
    import base64
    import gzip
    global COPY
    COPY += 1
    tag = "c%d" % COPY
    for _i in range(3):
        sh("am broadcast -n %s/.BenchCopyReceiver --es name %s --es tag %s" % (PKG, name, tag))
        time.sleep(0.8)
        got = {}
        most = 0
        for m in re.finditer(r"FalakCopy *: %s (\d+)/(\d+) (\S+)" % tag, adb("logcat", "-d", "-s", "FalakCopy:I")):
            got[int(m.group(1))] = m.group(3)
            most = int(m.group(2))
        if most and len(got) == most:
            return gzip.decompress(base64.b64decode("".join(got[k] for k in sorted(got)))).decode()
    return ""


COPY = 0


def saved(flush=True):
    """The app's own saved state (the emulator lets us read it)."""
    if flush:
        time.sleep(2)
    try:
        return json.loads(kept("state.json"))
    except Exception as e:
        log("   !! the saved state can't be read:", repr(e)[:100])
        return {}


def book():
    try:
        b = json.loads(kept("recordings.json"))
        for r in b.get("recordings", []):
            r.setdefault("state", "SCHEDULED")
        return b
    except Exception:
        return {}


def playing():
    """(state, position in ms) of the player, as Android knows it."""
    r = sh("dumpsys media_session | grep -A 14 '%s' | grep -m1 'state=PlaybackState {state='; cat /proc/uptime" % PKG)
    m = re.search(r"\{state=(?:[A-Z]+\()?(\d+)\)?, position=(-?\d+).*?speed=([0-9.]+), updated=(\d+)", r)
    up = re.search(r"^([0-9.]+) [0-9.]+\s*$", r, re.M)
    if not m:
        return (None, None)
    at = int(m.group(2))
    if m.group(1) == "3" and up and at >= 0:
        at += int((float(up.group(1)) * 1000 - int(m.group(4))) * float(m.group(3)))
    return (int(m.group(1)), at)


def words(nodes=None):
    return [x.own for x in (nodes if nodes is not None else dump()[1]) if x.own and x.y2 > x.y1]


def seen(pattern, nodes=None):
    rx = re.compile(pattern)
    return next((w for w in words(nodes) if rx.search(w)), None)


def hide_keyboard():
    if "mInputShown=true" in sh("dumpsys input_method | grep -m1 mInputShown"):
        key(BACK, wait=1.2)


def box(pick=0):
    e = [x for x in dump()[1] if x.cls.endswith("EditText")]
    if len(e) <= pick:
        raise Lost("no box to type in")
    sh("input tap %d %d" % e[pick].mid)
    time.sleep(1.2)


def type_in(text, pick=0):
    box(pick)
    sh("input text '%s'" % text.replace(" ", "%s"))
    time.sleep(1.2)


def setting(page, row=None, wait=2.5):
    """Settings, a page of it, and a row pressed (by touch: a TV takes it too)."""
    settings_open()
    time.sleep(1)
    tap(page, wait=2, exact=True, scroll=4)
    if row:
        hit(row, wait)


def hit(row, wait=2.5, scroll=9):
    """A row of the page, brought well inside the screen first."""
    rx = row if hasattr(row, "search") else re.compile("^%s$" % re.escape(row))
    for i in range(scroll + 1):
        got = find(rx, low=0.12, high=0.93)
        if got:
            sh("input tap %d %d" % got[-1].mid)
            time.sleep(wait)
            return got[-1].own
        w, h = wh()
        x = int(w * (0.35 if TV else 0.5))
        sh("input swipe %d %d %d %d 350" % (x, h * 68 // 100, x, h * 38 // 100))
        time.sleep(1.1)
    raise Lost("no row %s" % rx.pattern)


def first_channel(i=0):
    """Live TV's list of all channels, a channel of it: its name and where it is."""
    if TV:
        live_list()
        f, _n = focus()
        return f
    live_list()
    return find(CH, low=0.42, high=0.8)[i]


def hold(x=None):
    if TV:
        sh("input keyevent --longpress 23")
    else:
        sh("input swipe %d %d %d %d 900" % (x.mid + x.mid))
    time.sleep(2.2)


def open_channel(x):
    if TV:
        key(OK, wait=5)
        if not in_player():
            key(OK, wait=4)
    else:
        for _i in range(3):
            sh("input tap %d %d" % x.mid)
            time.sleep(3)
            if in_player():
                break
    time.sleep(4)
    if not in_player():
        raise Lost("the channel didn't open")


def fresh_pin():
    """The main profile may ask for the PIN."""
    if seen("PIN") and [x for x in dump()[1] if x.cls.endswith("EditText")]:
        type_in("1234")
        hide_keyboard()
        tap(re.compile("^(OK|Unlock|Done|Open)$"), wait=5)


def controls():
    if TV:
        # (Classic and Grid: OK on a channel opens the channel list; Right the controls.)
        live = (requests("/(live|movie|series|timeshift)/") or [""])[-1].find("/live/") >= 0
        key(RIGHT if LOOK != "cinema" and live else OK, wait=0.7)
    else:
        w, h = wh()
        sh("input tap %d %d" % (w // 2, h * 36 // 100))
        time.sleep(0.7)


def player_button(pattern, wait=2, keep=False):
    """The player's buttons: shown, found (the row moves on a phone), pressed."""
    rx = re.compile(pattern)
    all_seen = set()
    film = not re.search("/live/|timeshift", (requests("/(live|movie|series|timeshift)/") or ["/live/"])[-1])
    if film and playing()[0] == 3:
        key(127, wait=1)
    for i in range(8):
        nodes = dump()[1]
        if not any(re.search("^(Player|Picture size|Channels|Audio|Sleep|Fit|Zoom)", w) for w in words(nodes)):
            controls()
            nodes = dump()[1]
        all_seen |= set(words(nodes))
        got = [x for x in nodes if x.own and rx.search(x.own) and x.x2 > x.x1 and x.x1 >= 0 and x.x2 <= wh()[0]]
        if got:
            x = got[0]
            sh("input tap %d %d" % x.mid)
            time.sleep(wait)
            if film and keep:
                key(126, wait=1)
            return x.own
        row = [x for x in nodes if re.search("^(Player|Picture size|Channels|Two screens|Record|From the start|Speed|Sleep)", x.own or "")]
        if row and not TV:
            y = row[0].mid[1]
            w = wh()[0]
            d = (w * 8 // 10, w * 2 // 10) if i % 6 < 4 else (w * 2 // 10, w * 8 // 10)
            sh("input swipe %d %d %d %d 200" % (d[0], y, d[1], y))
            time.sleep(0.5)
    raise Lost("the player has no button %s (seen: %s)" % (pattern, sorted(all_seen)[:30]))


def bright(f, x, y):
    """Is there a picture at this place of the screenshot (not the player's black)?"""
    from PIL import Image
    im = Image.open(f + ".png").convert("RGB")
    return max(im.getpixel((int(im.width * x), int(im.height * y)))) > 60


def requests(pattern):
    return [l for l in open("server.log", errors="replace").read().splitlines() if re.search(pattern, l)]


@scenario("favorite")
def _():
    c = first_channel()
    name = (c.label if TV else c.own)
    hold(c)
    snap("sheet")
    check("a channel's long press opens its sheet", seen("^Favorites$"), name)
    tap("Favorites", wait=1.2, exact=True)
    key(BACK, wait=1.5)
    favs = saved().get("favorites") or {}
    check("Favorites from the long press is kept", any(v for v in favs.values()) if isinstance(favs, dict) else favs, favs)
    # The player's own star.
    if TV:
        fresh()
        c = first_channel()
    open_channel(c)
    before = json.dumps(saved(False).get("favorites"))
    got = player_button("^(Add to|Remove from) Favorites")
    after = json.dumps(saved().get("favorites"))
    check("the player's star changes Favorites", before != after, got)
    leave_player()


@scenario("rename-and-list")
def _():
    c = first_channel(1)
    hold(c)
    tap(re.compile("New list"), wait=1.2)
    type_in("Mine")
    tap("Create", wait=1.2, exact=True)
    hide_keyboard()
    snap("new-list")
    st = saved()
    check("a list of your own is made with the channel in it", "Mine" in json.dumps(st.get("favLists"), ensure_ascii=False))
    if not seen("^Rename or change logo"):
        fresh()
        c = first_channel(1)
        hold(c)
    tap(re.compile("^Rename or change logo"), wait=2)
    snap("rename")
    e = [x for x in dump()[1] if x.cls.endswith("EditText")]
    sh("input tap %d %d" % (e[0].x2 - 30, e[0].mid[1]))
    time.sleep(1)
    key(123, *([67] * 40), wait=0.6)
    sh("input text 'My%schannel'")
    time.sleep(1)
    hide_keyboard()
    tap(re.compile("^(Save|Done)$"), wait=2.5)
    snap("renamed")
    check("a channel's new name shows in the list", seen("My channel") or "My channel" in json.dumps(saved(), ensure_ascii=False))


@scenario("group-menu")
def _():
    if TV:
        menu("Live")
        if LOOK == "grid":
            if not seen("^All channels$"):
                key(LEFT, wait=1.5)
        else:
            key(DOWN, wait=1)
        if LOOK == "cinema":
            snap("live-front")
            to("^All channels", DOWN, 5)
            to("Find a group", RIGHT, 3)
            key(OK, wait=2.5)
            hide_keyboard()
            snap("find-a-group")
            key(61, wait=0.8)
        nodes = dump()[1]
        g = find(re.compile("(Documentary|Music|Radio|US)"), nodes)
        for _i in range(28):
            f, _n = focus()
            if f and re.search("Music|Documentary", f.label):
                break
            key(DOWN, wait=0.35)
        f, _n = focus()
        name = f.label if f else "?"
        hold()
    else:
        tab("Live")
        if LOOK == "cinema":
            tap(re.compile("^Find a group"), wait=2.5, low=0.05)
            hide_keyboard()
        x = None
        for _i in range(9):
            got = find(re.compile("^(Music|Documentary)$"), low=0.2, high=0.85)
            if got:
                x = got[0]
                break
            swipe_up(1)
        if not x:
            raise Lost("no Music group")
        name = x.own
        hold(x)
    snap("group-menu")
    check("a group's long press opens its menu", seen("^Hide group$"), name)
    tap("Hide group", wait=2.5, exact=True)
    if seen("^Hide$"):
        tap("Hide", wait=2, exact=True)
    snap("group-hidden")
    h = json.dumps((saved().get("settings") or {}).get("hiddenGroups"))
    check("Hide group hides it", "Music" in h or "Documentary" in h, h)


@scenario("record")
def _():
    c = first_channel(2)
    hold(c)
    tap(re.compile("^Record"), wait=2)
    snap("record-window")
    tap(re.compile("^For 30 min|now$"), wait=2)
    time.sleep(16)
    shot("recording")
    b = book()
    r = [x for x in b.get("recordings", [])]
    check("Record from a channel's long press starts", any(x.get("state") == "RECORDING" for x in r), [(x.get("state"), x.get("size"), x.get("note")) for x in r])
    fresh()
    if TV and LOOK == "grid":
        grid_menu("Recordings")
    elif TV:
        setting("Recordings & reminders", "Recordings")
    else:
        tab("More")
        tap("Recordings", wait=3, exact=True, scroll=1)
    snap("recordings")
    check("Recordings shows what is recording", seen("^Recording"))
    try:
        tap(re.compile("^Stop"), wait=3, pick=0)
        if seen("^(Stop recording|Stop and keep)"):
            tap(re.compile("^(Stop recording|Stop and keep)"), wait=3)
    except Lost as e:
        log("  ", e)
    time.sleep(3)
    r = book().get("recordings", [])
    done = [x for x in r if x.get("state") == "DONE"]
    check("Stop keeps what was recorded", done and done[0].get("size", 0) > 100000, [(x.get("state"), x.get("size"), x.get("note")) for x in r])
    snap("recording-saved")
    if done:
        t = done[0].get("title", "")
        got = find(re.compile(re.escape(t[:12])), low=0.2, high=0.95)
        sh("input tap %d %d" % got[-1].mid)
        time.sleep(7)
        shot("recording-playing")
        a = playing()
        time.sleep(3)
        z = playing()
        check("the recording plays", in_player() and z[0] == 3 and (z[1] or 0) > (a[1] or 0), (a, z))


def guide_open():
    if TV:
        menu("TV guide")
    else:
        tab("More")
        tap("TV guide", wait=4, exact=True)
    time.sleep(5)


@scenario("guide-ahead")
def _():
    """A programme ahead: a reminder and a planned recording; both come when it starts (the test guide's are 15 min)."""
    guide_open()
    snap("guide")
    w, h = wh()
    x = None
    nodes = dump()[1]
    # The first programme that hasn't begun: those after the one on now, one by one, till its window offers a reminder.
    cells = [n_ for n_ in find(re.compile("^(Programme|Film|Match) |^[A-Z][a-z]+"), nodes, low=0.42, high=0.92) if n_.x1 > w * (0.2 if TV else 0.3) and " v " not in n_.own]
    rows = {}
    for g in cells:
        if g.own.startswith("Programme"):
            rows.setdefault(g.mid[1] // 24, []).append(g)
    tried = 0
    for y in sorted(rows):
        for g in sorted(rows[y], key=lambda g: g.x1)[1:4]:
            sh("input tap %d %d" % (min(g.mid[0], g.x1 + 30), g.mid[1]))
            time.sleep(2)
            tried += 1
            if seen("Remind me"):
                x = g
                break
            if seen("^Close$"):
                tap("Close", wait=1, exact=True)
            if in_player():
                leave_player()
        if x or tried > 9:
            break
    snap("programme")
    check("a programme ahead opens its window with Remind me and Record", x and seen("Record"), words()[:14])
    if not x:
        raise Lost("no programme ahead in the guide")
    title = x.own
    tap(re.compile("Remind me"), wait=1.5)
    check("Remind me is kept", len(saved().get("reminders") or []) == 1, saved(False).get("reminders"))
    tap(re.compile("^⏺ Record"), wait=2)
    r = book().get("recordings", [])
    plan = [q for q in r if q.get("state") == "SCHEDULED"]
    check("Record on it plans the recording", plan, [(q.get("title"), q.get("state")) for q in r])
    if not plan:
        return
    start = plan[0].get("start", 0) / 1000.0
    prog = plan[0].get("progStart", 0) / 1000.0
    now = float(sh("date +%s").strip() or time.time())
    log("   it starts in %d s (the recording in %d s)" % (prog - now, start - now))
    if prog - now > 17 * 60:
        return
    key(3, wait=2)  # The app left: the alarm and the notification must come anyway.
    warned = None
    while True:
        now = float(sh("date +%s").strip() or time.time())
        note = sh("dumpsys notification --noredact | grep -A 30 'pkg=%s' | grep -m3 -E 'android.title|android.text'" % PKG)
        if title[:12] in note and not warned:
            warned = prog - now
            log("   notification %d s before: %s" % (warned, " ".join(note.split())[:200]))
        if now > max(prog, start) + 45:
            break
        time.sleep(10)
    check("the reminder comes before it starts, the app closed", warned is not None and warned > -30, warned)
    r = [q for q in book().get("recordings", []) if q.get("title") == plan[0].get("title")]
    check("the planned recording starts by itself, the app closed", any(q.get("state") == "RECORDING" for q in r), [(q.get("state"), q.get("size"), q.get("note")) for q in r])
    fresh()
    snap("after-the-reminder")


@scenario("replay")
def _():
    if TV:
        menu("Live")
        if LOOK == "grid":
            if not seen("^All channels$"):
                key(LEFT, wait=1.5)
        else:
            key(DOWN, wait=1)
        got = None
        for _i in range(10):
            f, _n = focus()
            if f and re.search("Replay", f.label):
                got = f
                break
            key(DOWN if LOOK != "cinema" else RIGHT, wait=0.5)
        if got:
            key(OK, wait=3)
            snap("replay-group")
    guide_open()
    x = None
    w, h = wh()
    # The channels that keep their programmes: every 7th. Back an hour, then a programme that is over.
    y = int(h * (0.6 if TV else 0.55))
    for _i in range(2):
        sh("input swipe %d %d %d %d 500" % (w * 55 // 100, y, w * 97 // 100, y))
        time.sleep(1.2)
    snap("guide-earlier")
    for _i in range(8):
        nodes = dump()[1]
        chans = find(CH, nodes, low=0.3, high=0.92)
        for c in chans:
            m = re.search(r"Entertainment (\d+)$", c.own)
            if m and int(m.group(1)) % 7 == 3 and not x:  # (the first group's divider takes 4 numbers)
                row = sorted([g for g in find(re.compile("^(Programme|Film|Match) "), nodes) if abs(g.mid[1] - c.mid[1]) < 60], key=lambda g: g.x1)
                if row:
                    x = row[0]
                    log("   ", c.own, "->", x.own)
        if x:
            break
        swipe_up(1)
    if not x:
        raise Lost("no channel with replay in view")
    sh("input tap %d %d" % (max(x.x1 + 12, min(x.mid[0], x.x1 + 60)), x.mid[1]))
    time.sleep(2)
    snap("programme-over")
    what = seen("^Watch (replay|from start)")
    if not check("a programme that is over can be watched again", what, words()[:14]):
        return
    tap(re.compile("^Watch (replay|from start)"), wait=8)
    shot("replay-playing")
    check("the replay plays", in_player() and playing()[0] == 3 and requests("timeshift"), (playing(), requests("timeshift")[-1:]))


@scenario("download")
def _():
    films_front()
    if TV:
        key(OK, wait=4)
    else:
        open_poster()
    snap("film")
    tap(re.compile("^Download$"), wait=2, scroll=2)
    for _i in range(40):
        time.sleep(3)
        if seen("^Downloaded"):
            break
    snap("downloaded")
    check("a film downloads", seen("^Downloaded"), words()[:20])
    fresh()
    if TV:
        setting("Recordings & reminders") if False else None
        try:
            (grid_menu if LOOK == "grid" else menu)("Downloads")
        except Lost as e:
            log("  ", e)
            raise
    else:
        tab("More")
        tap("Downloads", wait=3, exact=True, scroll=1)
    snap("downloads")
    check("Downloads lists it", seen("^Downloaded"))
    sh("svc wifi disable; svc data disable")
    time.sleep(3)
    try:
        got = find(re.compile("^(▶ )?Play$"))
        if got:
            sh("input tap %d %d" % got[0].mid)
        else:
            tap(re.compile("^Downloaded"))
        time.sleep(6)
        shot("offline-playing")
        a = playing()
        time.sleep(3)
        z = playing()
        check("it plays with no internet", in_player() and z[0] == 3 and (z[1] or 0) > (a[1] or 0), (a, z))
    finally:
        sh("svc wifi enable; svc data enable")
        time.sleep(6)
    # What a download costs to delete.
    if in_player():
        leave_player()
    tap(re.compile("^Delete download$"), wait=2)
    tap(re.compile("^Delete$"), wait=2.5)
    snap("download-deleted")
    check("Delete takes it away", not seen("^Downloaded ·"))


@scenario("continue")
def _():
    """A film left part-way: Continue watching has it, it goes on from there, and it can be taken out."""
    films_front()
    if TV:
        key(OK, wait=4)
    else:
        open_poster()
    s = snap("film")
    title = next((t for t in s["texts"] if len(t) > 1 and not re.match(r"^(Back|Films|Home|Search|\d)", t)), "")
    if TV:
        key(OK, wait=9)
    else:
        tap(re.compile("^Play"), wait=9)
    for _i in range(9):
        key(RIGHT if TV else 90, wait=0.4)
    time.sleep(5)
    p = playing()
    shot("film-further")
    check("moving ahead in a film", (p[1] or 0) > 40000, p)
    leave_player()
    time.sleep(1)
    snap("film-resume")
    check("the film's page offers to go on", seen("^Resume"), words()[:12])
    prog = saved().get("progress") or {}
    check("how far it got is kept", prog, list(prog.items())[:1])
    fresh()
    if LOOK == "grid":
        menu("Films")
        time.sleep(1)
        s = snap("grid-continue")
        check("Continue watching in this look", seen("(?i)Continue watching"))
    else:
        if TV:
            menu("Home")
        else:
            tab("Home")
        time.sleep(1)
        x = None
        for _i in range(6):
            got = find(re.compile("^(Continue watching|Up next)"), low=0.05, high=0.72)
            if got:
                x = got[0]
                break
            if TV:
                key(DOWN, wait=1)
            else:
                swipe_up(1)
        snap("home-continue")
        check("Continue watching on this look's Home", x is not None)
        if x:
            h = wh()[1]
            if TV and LOOK == "classic":
                try:
                    to("min left", DOWN, 3)
                except Lost:
                    to("min left", RIGHT, 3)
                hold()
            elif TV:
                for _i in range(8):
                    f, _n = focus()
                    if f and f.mid[1] > x.mid[1] and f.mid[1] < x.mid[1] + h * 45 // 100:
                        break
                    key(DOWN, wait=0.8)
                hold()
            else:
                sh("input swipe %d %d %d %d 900" % (int(W * 0.25), x.mid[1] + (150 if LOOK == "classic" else 260), int(W * 0.25), x.mid[1] + (150 if LOOK == "classic" else 260)))
                time.sleep(2)
            snap("continue-held")
            got = seen("^Remove")
            check("a long press there offers to take it out", got, words()[-12:])
            if got:
                tap("Remove", wait=2.5, exact=True) if find("Remove", exact=True) else tap(re.compile("^Remove"), wait=2.5)
                prog2 = saved().get("progress") or {}
                snap("continue-removed")
                check("it is taken out", json.dumps(prog2) != json.dumps(prog))


@scenario("player-live")
def _():
    c = first_channel(3)
    open_channel(c)
    check("a channel plays", playing()[0] == 3, playing())
    key(166, wait=5)
    check("the next channel plays", playing()[0] == 3, playing())
    key(167, wait=4)
    # Picture size, player, sleep, two screens, record, audio.
    player_button("^(Picture size|Fit|Zoom|Fill)")
    shot("picture-size")
    if seen("Cropped"):
        # (On a phone's screen the enlarged picture makes the emulator too slow to read: left as it is.)
        tap(re.compile("^Zoom" if TV else "^Fit"), wait=1.5)
    shot("picture-zoomed")
    player_button("^Sleep")
    shot("sleep")
    ok = seen("^In 15 minutes")
    check("the sleep timer opens", ok)
    if ok:
        tap(re.compile("^In 15 minutes"), wait=1.5)
        controls()
        time.sleep(1)
        n_ = seen(r"1[345] min")
        check("the sleep timer runs", n_, n_)
    player_button("^Player")
    shot("players")
    got = find(re.compile("^VLC"))
    if check("the player's list has VLC", got):
        sh("input tap %d %d" % got[0].mid)
        time.sleep(9)
        f = shot("vlc-playing")
        a = playing()
        if TV:
            check("VLC's picture fills the screen too (Zoom)", bright(f, 0.06, 0.5) and bright(f, 0.94, 0.5), f)
        check("the channel plays with VLC", a[0] == 3, a)
        # A pause and on again with VLC.
        key(127, wait=2)
        b = playing()
        key(126, wait=3)
        check("VLC pauses and plays on", b[0] == 2 and playing()[0] == 3, (b, playing()))
    leave_player()
    snap("after-player")


@scenario("vlc-zoom")
def _():
    """What makes VLC's picture fill the screen: the app of this branch tries one way after another and logs it."""
    c = first_channel(3)
    open_channel(c)
    player_button("^(Picture size|Fit|Zoom|Fill)")
    tap(re.compile("^Zoom"), wait=1.5)
    player_button("^Player")
    sh("input tap %d %d" % find(re.compile("^VLC"))[0].mid)
    t = time.time()
    for i in range(17):
        f = shot("vlc-%02d" % i)
        log("   %.1f s: %s" % (time.time() - t, "fills" if bright(f, 0.06, 0.5) and bright(f, 0.94, 0.5) else "small"))
        time.sleep(1.2)
    log(sh("logcat -d -s FalakVlc:I | tail -40"))
    leave_player()


@scenario("two-screens")
def _():
    c = first_channel(1)
    open_channel(c)
    player_button("^Two screens")
    time.sleep(2)
    shot("pick-second")
    if TV:
        # (The button was pressed by touch: the first key only brings the remote back.)
        key(DOWN, wait=0.8)
        for _i in range(6):
            f, _n = focus()
            if f and re.search(r"Entertainment \d+", f.label):
                break
            key(DOWN if _i else RIGHT, wait=0.8)
        key(OK, wait=9)
    else:
        got = find(CH, low=0.3, high=0.9)
        sh("input tap %d %d" % got[len(got) // 2].mid)
        time.sleep(9)
    f = shot("two-screens")
    n_ = len(set(re.findall(r"/live/u/p/(\d+)", "\n".join(requests("/live/")[-6:]))))
    controls()
    check("two channels at once", seen("^(One screen|Add)") or n_ > 1, (n_, words()[:12]))
    shot("two-screens-controls")
    leave_player()


@scenario("player-film")
def _():
    films_front()
    if TV:
        key(OK, wait=4)
        key(OK, wait=9)
    else:
        open_poster()
        tap(re.compile("^(Play|Resume)"), wait=9)
    a = playing()
    check("a film plays", a[0] == 3, a)
    key(127, wait=2)
    check("Pause", playing()[0] == 2, playing())
    time.sleep(27)
    shot("pause-page")
    key(126, wait=3)
    check("Play again", playing()[0] == 3, playing())
    player_button("^(Speed|1×|Normal)")
    shot("speed")
    got = find(re.compile("^(1.5×|1\\.5)"))
    if check("the speed's list", got):
        sh("input tap %d %d" % got[0].mid)
        time.sleep(2)
        key(126, wait=2)
        p1 = playing()[1] or 0
        t1 = time.time()
        time.sleep(8)
        p2 = playing()[1] or 0
        r = (p2 - p1) / 1000.0 / (time.time() - t1)
        log("   ran at %.2f" % r)
        check("1.5× runs faster", 1.3 < r < 1.7, "%.2f" % r)
    player_button("^Audio")
    shot("audio")
    check("the audio's panel", seen("^(Audio|Only one audio track|Sound timing)"))
    key(BACK, wait=1)
    player_button("^Player")
    got = find(re.compile("^VLC"))
    if got:
        before = playing()[1] or 0
        sh("input tap %d %d" % got[0].mid)
        time.sleep(3)
        key(126, wait=9)
        shot("film-vlc")
        z = playing()
        check("the film goes on with VLC from the same place", z[0] == 3 and (z[1] or 0) > before - 8000, (before, z))
    if in_player():
        leave_player()


def at(what, wait=2):
    """One of the player's buttons by its place: with a film paused the screen can't be read in time (its controls go)."""
    places = dict(speed=(0.924, 0.968), episodes=(0.297, 0.968), next=(0.408, 0.968), more=(0.918, 0.088)) if not TV else \
        dict(speed=(0.753, 0.936), episodes=(0.334, 0.936), next=(0.378, 0.936), more=(0.929, 0.936))
    w, h = wh()
    from PIL import Image
    for _i in range(3):
        sh("input keyevent 20" if TV else "input tap %d %d" % (w * 0.5, h * 0.72))
        time.sleep(1)
        im = Image.open(shot("controls") + ".png").convert("RGB")
        if max(im.getpixel((im.width // 12, im.height // 2 - 40))) < 200:  # (The picture is darker under the controls.)
            break
    sh("input tap %d %d" % (w * places[what][0], h * places[what][1]))
    time.sleep(wait)


@scenario("film-buttons")
def _():
    films_front()
    if TV:
        key(OK, wait=4)
        key(OK, wait=9)
    else:
        open_poster()
        tap(re.compile("^(Play|Resume)"), wait=9)
    check("a film plays", playing()[0] == 3, playing())
    time.sleep(6)
    at("speed")
    shot("speed")
    if TV:
        key(DOWN, DOWN, OK, wait=3)  # (The list opens on Normal: 1.25×, 1.5×.)
    else:
        got = find(re.compile("^(1.5×|1\\.5)"))
        if check("the speed's list", got, words()[:12]):
            sh("input tap %d %d" % got[0].mid)
            time.sleep(3)
    p1 = playing()[1] or 0
    t1 = time.time()
    time.sleep(12)
    p2 = playing()[1] or 0
    r = (p2 - p1) / 1000.0 / (time.time() - t1)
    check("1.5× runs faster", 1.25 < r < 1.75, "%.2f" % r)
    before = playing()[1] or 0
    at("more")
    shot("more")
    if TV:
        key(DOWN, DOWN, OK, wait=12)
    else:
        got = find(re.compile("^VLC"))
        if got:
            sh("input tap %d %d" % got[0].mid)
            time.sleep(12)
    shot("film-vlc")
    z = playing()
    d = sh("logcat -d -s FalakStep:I | grep 'play movie' | tail -1").strip()
    check("the film goes on with VLC from the same place", z[0] == 3 and (z[1] or 0) > before - 5000 and "vlc" in d.lower(), (before, z, d[-60:]))
    leave_player()


@scenario("episode-buttons")
def _():
    if TV:
        menu("Series")
        key(DOWN, wait=1)
        if LOOK == "grid":
            keys(RIGHT, 1, 0.6)
        else:
            keys(DOWN, 3, 0.8)
        key(OK, wait=5)
        key(OK, wait=9)
    else:
        tab("Series")
        swipe_up(2)
        got = find(re.compile("^(" + "|".join(["Breaking Bad", "The Office", "Friends", "Dark", "Narcos", "The Crown", "Chernobyl", "Sherlock", "Bluey", "Succession", "Severance", "The Bear", "Fargo", "Mindhunter", "Ozark", "Lupin"]) + ")"), low=0.35, high=0.85)
        sh("input tap %d %d" % (got[0].mid[0], got[0].mid[1] - 60))
        time.sleep(5)
        tap(re.compile("^(Play|Resume)"), wait=9)
    check("an episode plays", playing()[0] == 3, playing())
    ids = lambda: [x for x in re.findall(r"/series/u/p/(\d+)", "\n".join(requests("/series/")))]
    a = ids()[-1:]
    time.sleep(6)
    at("next", wait=8)
    shot("next-episode")
    b = ids()[-1:]
    check("Next episode plays the next one", a and b and a != b and playing()[0] == 3, (a, b))
    time.sleep(6)
    at("episodes", wait=3)
    shot("episodes-list")
    got = find(re.compile("Episode [3-6]"))
    if check("the player's list of episodes", got, words()[:14]):
        sh("input tap %d %d" % got[-1].mid)
        time.sleep(8)
        c = ids()[-1:]
        check("one picked there plays", c != b and playing()[0] == 3, (b, c))
    leave_player()


@scenario("episodes")
def _():
    if TV:
        menu("Series")
        key(DOWN, wait=1)
        if LOOK == "grid":
            keys(RIGHT, 1, 0.6)
        else:
            keys(DOWN, 3, 0.8)
        key(OK, wait=5)
    else:
        tab("Series")
        swipe_up(2)
        got = find(re.compile("^(" + "|".join(["Breaking Bad", "The Office", "Friends", "Dark", "Narcos", "The Crown", "Chernobyl", "Sherlock", "Bluey", "Succession", "Severance", "The Bear", "Fargo", "Mindhunter", "Ozark", "Lupin"]) + ")"), low=0.35, high=0.85)
        sh("input tap %d %d" % (got[0].mid[0], got[0].mid[1] - 60))
        time.sleep(5)
    snap("series")
    if TV:
        key(OK, wait=9)
    else:
        tap(re.compile("^(Play|Resume)"), wait=9)
    check("an episode plays", playing()[0] == 3, playing())
    n0 = len(requests("/series/"))
    player_button("^Next episode", wait=8)
    shot("next-episode")
    eps = re.findall(r"/series/u/p/(\d+)", "\n".join(requests("/series/")))
    check("Next episode plays the next one", playing()[0] == 3 and len(set(eps)) > 1, eps[-3:])
    player_button("^Episodes", wait=3)
    shot("episodes-list")
    leave_player()


@scenario("mini-and-pip", forms=("phone",))
def _():
    c = first_channel(1)
    open_channel(c)
    key(3, wait=4)
    r = sh("dumpsys activity activities | grep -c -i 'pinned'").strip()
    shot("pip")
    check("Android's Home leaves the channel in a small window", r not in ("", "0"), r)
    sh("am start -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(4)
    shot("app-again")


@scenario("pin-and-locks")
def _():
    setting("Profiles & parental control", re.compile("^(Set a PIN|Change or remove PIN)$"))
    type_in("1234", 0)
    hide_keyboard()
    type_in("1234", 1)
    hide_keyboard()
    tap("Save", wait=2.5, exact=True)
    check("a PIN is set", (saved().get("settings") or {}).get("pin"), "")
    hit("Locked groups")
    if seen("^(Enter PIN|Enter the PIN)$"):
        type_in("1234")
        hide_keyboard()
        tap(re.compile("^(OK|Unlock|Done|Open)$"), wait=2)
    snap("locks")
    type_in("News")
    hide_keyboard()
    got = find(re.compile("^UK \\| News$"))
    if got:
        sh("input tap %d %d" % got[-1].mid)
        time.sleep(1.5)
    snap("locked")
    locked = json.dumps((saved().get("settings") or {}).get("lockedGroups"))
    check("a group is locked", "UK | News" in locked, locked)
    # A new start: the group's channels are out of the list, and it asks for the PIN.
    fresh()
    if TV:
        menu("Search")
        for _i in range(4):
            f, _n = focus()
            if f and f.cls.endswith("EditText"):
                break
            key(DOWN if _i else OK, wait=1)
        sh("input text 'News%s1'")
        time.sleep(4)
        hide_keyboard()
    else:
        tab("Home")
        tap("Search", wait=2, pick=-1)
        type_in("News 1")
        time.sleep(3)
        hide_keyboard()
    snap("search-locked")
    ws = [w for w in words() if re.match(r"^News 1\d*$", w)]
    log("   found:", ws)
    # (There are three groups of news: UK's is the locked one.)
    fresh()
    if TV:
        menu("Live")
    else:
        tab("Live")
    x = None
    for _i in range(6):
        got = find(re.compile("UK [|·] News|^News$"), low=0.1, high=0.86)
        if got:
            x = got[0]
            break
        swipe_up(1)
    if x is None:
        snap("no-news-group")
        log("   the locked group isn't on this page")
        return
    lk = [q for q in find(re.compile("^Locked")) if 0 < q.mid[1] - x.mid[1] < wh()[1] * 0.2]
    sh("input tap %d %d" % (lk[0].mid if lk else x.mid))
    time.sleep(2.5)
    snap("asks-pin")
    if check("a locked group asks for the PIN", seen("PIN"), words()[:15]):
        type_in("9999")
        hide_keyboard()
        tap(re.compile("^(OK|Unlock|Done|Open)$"), wait=2)
        check("a wrong PIN is refused", seen("Wrong PIN"), words()[:12])
        box()
        key(123, 67, 67, 67, 67, 67, wait=0.5)
        sh("input text 1234")
        time.sleep(1)
        hide_keyboard()
        tap(re.compile("^(OK|Unlock|Done|Open)$"), wait=3)
        snap("opened-with-pin")
        check("the right PIN opens it", not seen("Wrong PIN") and seen(r"^News \d"), words()[:15])


@scenario("profiles")
def _():
    setting("Profiles & parental control", "Profiles")
    if seen("^(Enter PIN|Enter the PIN)$"):
        type_in("1234")
        hide_keyboard()
        tap(re.compile("^(OK|Unlock|Done|Open)$"), wait=2)
    if not (saved().get("settings") or {}).get("profilesOn"):
        got = find(re.compile("^Profiles$"), low=0.2)
        sh("input tap %d %d" % got[-1].mid)
        time.sleep(2)
    snap("profiles-on")
    tap("Add a profile", wait=2, exact=True, scroll=2)
    type_in("Sara")
    hide_keyboard()
    tap("Save", wait=2.5, exact=True)
    snap("profile-added")
    check("a profile is added", "Sara" in json.dumps(saved().get("profiles"), ensure_ascii=False))
    sh("am force-stop " + PKG)
    sh("am start -W -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(11)
    snap("whos-watching")
    if check("the app asks who's watching", seen("^Who's watching")):
        tap("Sara", wait=5, exact=True)
        snap("as-sara")
        check("Sara's own page opens", saved().get("activeProfile"), saved(False).get("activeProfile"))
    # Back to the main profile (this look's own way), then profiles off.
    try:
        if TV and LOOK == "grid":
            for _i in range(6):
                if find(re.compile("^(Who's watching|Switch profile|Sara)"), high=0.99):
                    break
                key(LEFT, wait=1)
            snap("grid-menu")
            check("Grid's menu has a way to another profile", seen("Who's watching|Sara|profile"), words()[:25])
        elif TV:
            for _i in range(5):
                f, nodes = focus()
                if in_menu(f):
                    break
                key(*([UP] * 16), wait=0.6)
            check("the menu has a way to another profile", seen("Sara|profile"), words()[:20])
        else:
            check("a way to another profile", seen("Sara|profile"), words()[:12])
    finally:
        st = saved(False)
        log("   profiles:", json.dumps(st.get("profiles"), ensure_ascii=False)[:200])


@scenario("kids")
def _():
    s0 = saved(False).get("settings") or {}
    sh("am force-stop " + PKG)
    sh("am start -W -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(11)
    if seen("^Who's watching"):
        tap("Me", wait=5, exact=True)
        fresh_pin()
    setting("Profiles & parental control", "Kids mode")
    if seen("PIN"):
        many = len([x for x in dump()[1] if x.cls.endswith("EditText")])
        type_in("1234", 0)
        hide_keyboard()
        if many > 1:
            type_in("1234", 1)
            hide_keyboard()
        if seen("^Save$") or seen("^(OK|Unlock|Done|Open)$"):
            tap(re.compile("^(Save|OK|Unlock|Done|Open)$"), wait=2.5)
    snap("kids-on")
    check("Kids mode is on", (saved().get("settings") or {}).get("kidsMode"))
    sh("am force-stop " + PKG)
    sh("am start -W -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(11)
    if not check("the app asks who's watching, Kids there", seen("^Kids$"), words()[:12]):
        return
    tap("Kids", wait=5, exact=True)
    snap("as-kids")
    ws = words()
    check("the Kids profile shows only its groups", not any(re.search("Sport|News|Hindi", w) for w in ws), ws[:25])
    if TV:
        key(DOWN, wait=0.6)
        if LOOK == "grid":
            for _i in range(5):
                if seen("Who's watching|Kids"):
                    break
                key(LEFT, wait=1)
    snap("kids-menu")
    # Out of it: the profile's picture, the other name, the PIN.
    got = find(re.compile("^(Who's watching\\?|Kids|Switch profile|Profile.*)$"))
    if check("the Kids profile has a way out", got, words()[:25]):
        sh("input tap %d %d" % got[0].mid)
        time.sleep(3)
        snap("kids-out")
        if seen("^Who's watching"):
            tap(re.compile("^(Me|Sara)$"), wait=2.5)
            check("leaving Kids asks for the PIN", seen("PIN"), words()[:12])
            if seen("PIN"):
                type_in("1234")
                hide_keyboard()
                tap(re.compile("^(OK|Unlock|Done|Open)$"), wait=4)
                snap("kids-left")


@scenario("sort-and-view")
def _():
    films_group()
    a = snap("films-group")
    got = find(re.compile("^(Provider order|Sort|Newest|A-Z|A–Z|Rating|Added)"))
    if check("films can be sorted", got, words()[:20]):
        sh("input tap %d %d" % got[0].mid)
        time.sleep(2)
        snap("sort-list")
        got = find(re.compile("^(Rating|Top rated|Best rated|A–Z|A-Z|Name|Year)"))
        if got:
            sh("input tap %d %d" % got[-1].mid)
            time.sleep(2.5)
            b = snap("sorted")
            check("the order changes", a["texts"] != b["texts"])


@scenario("search")
def _():
    if TV:
        menu("Search")
        for _i in range(4):
            f, _n = focus()
            if f and f.cls.endswith("EditText"):
                break
            key(DOWN if _i else OK, wait=1)
        sh("input text sport")
    else:
        tab("Home")
        tap("Search", wait=2, pick=-1)
        type_in("sport")
    time.sleep(4)
    hide_keyboard()
    snap("search-channels")
    check("search finds channels", seen("(beIN Sports|Sky Sports|Eurosport)"), words()[:15])
    e = [x for x in dump()[1] if x.cls.endswith("EditText")]
    if e:
        sh("input tap %d %d" % (e[0].x2 - 60, e[0].mid[1]))
        time.sleep(1)
        key(123, *([67] * 12), wait=0.6)
        sh("input text programme")
        time.sleep(4)
        hide_keyboard()
        snap("search-programmes")
        check("search finds what's on", seen("Programme|On TV now"), words()[:15])


@scenario("add-m3u")
def _():
    if TV:
        settings_open()
        tap("Playlists", wait=3, scroll=2, low=0.12, exact=True)
    else:
        settings_open()
        tap("Playlists", wait=3, exact=True, scroll=3)
    snap("playlists")
    for _i in range(2):
        got = find(re.compile("^Add (a )?playlist$"))
        if got:
            sh("input tap %d %d" % got[-1].mid)
            time.sleep(3)
        if seen("^M3U link$"):
            break
    tap("M3U link", wait=1.5, exact=True)
    snap("add-window")
    e = [x for x in dump()[1] if x.cls.endswith("EditText")]
    log("   boxes:", [(x.own, x.label) for x in e])
    urlbox = next((i for i, x in enumerate(e) if "link" in x.label.lower() or "http" in x.label), len(e) - 1)
    type_in(S + "/list.m3u", urlbox)
    hide_keyboard()
    if len(e) > 1:
        type_in("My link", 0 if urlbox else 1)
        hide_keyboard()
    tap(re.compile("^(Save|Add|Add playlist|Done|Connect)$"), wait=9, pick=-1)
    snap("m3u-added")
    pl = saved().get("playlists") or []
    check("a playlist by its link is added and read", len(pl) > 1 and requests("list.m3u"), [p.get("name") for p in pl])
    fresh()
    if TV:
        menu("Live")
    else:
        tab("Live")
    snap("which-playlist")
    # Back to the first one for the rest.
    log(sh("am start -W -n %s/.BenchSeedActivity --es look %s" % (PKG, LOOK)).strip()[:80])
    time.sleep(4)
    settings_open()
    tap("Playlists", wait=3, exact=True, scroll=3, low=0.12)
    tap("Test server", wait=8, exact=True)
    snap("first-playlist-again")


@scenario("settings-tools")
def _():
    setting("Help and about", "Check for updates")
    time.sleep(8)
    snap("update-check")
    check("Check for updates answers", seen("latest|newest|up to date|Update|version|Couldn't"), [w for w in words() if re.search("latest|newest|up to date|Update|Couldn", w)][:3])
    fresh()
    setting("Player", "Connection & troubleshooting")
    hit("Check the connection", wait=3)
    time.sleep(25)
    snap("connection")
    check("Check the connection answers", seen("Mbps|Mb/s|provider|internet"), [w for w in words() if re.search("Mb|provider|internet", w)][:4])
    fresh()
    setting("Recordings & reminders", "Prayer times")
    snap("prayer")
    got = find(re.compile("^Reminder$"), low=0.12)
    if got:
        sh("input tap %d %d" % got[-1].mid)
        time.sleep(3)
    check("prayer reminders can be turned on", (saved().get("settings") or {}).get("prayerMode", "?") not in ("?", "off", "Off", ""), {k: v for k, v in (saved().get("settings") or {}).items() if "rayer" in k})
    snap("prayer-on")
    log("   prayer page:", words()[:30])


@scenario("backup", forms=("phone",))
def _():
    setting("Devices & backup", re.compile("^Save a backup file$"))
    time.sleep(2)
    snap("backup-picker")
    if seen("without a password|Without a password|with a password|password"):
        # (The app's own question first: lock the file with a password?)
        got = find(re.compile("(?i)without a password|^no password|^save without|^not now"))
        if got:
            sh("input tap %d %d" % got[-1].mid)
        else:
            tap(re.compile("(?i)^save"), wait=1)
        time.sleep(4)
        snap("backup-picker-2")
    if check("Android asks where to save the backup", seen("(?i)^save$"), words()[:12]):
        tap(re.compile("(?i)^save$"), wait=4)
        snap("backup-saved")
        r = sh("ls -la /sdcard/Download /sdcard/Documents 2>/dev/null").strip().replace("\n", " ")
        check("the backup file is there", re.search(r"(?i)player.*\.(json|txt|falak|bak|zip)", r), r[-200:])
    fresh()
    setting("Devices & backup", re.compile("^Restore from a backup file$"))
    time.sleep(2)
    snap("restore-picker")
    got = find(re.compile("^ThePlayer-backup.*"), low=0.2)
    if got:
        sh("input tap %d %d" % got[0].mid)
        time.sleep(5)
        snap("restored")
        log("   after restoring:", words()[:25])
        check("the file is read and says what it brings back", not seen("^Files in Downloads") and seen("(?i)restor|playlist"), words()[:12])


@scenario("looks")
def _():
    """Each look from Settings, and back; the light and dark theme."""
    setting("Look & start")
    snap("look-page")
    names = {"cinema": "Cinema", "classic": "Classic", "grid": "Grid"}
    want = [n_ for k, n_ in names.items() if k != LOOK and (TV or k != "grid")]
    for n_ in want:
        got = None
        for _i in range(3):
            got = find(re.compile("^%s$" % n_), low=0.08, high=0.96)
            if got:
                break
            if TV:
                w, h = wh()
                sh("input swipe %d %d %d %d 350" % (w // 2, h * 68 // 100, w // 2, h * 40 // 100))
                time.sleep(1.2)
            else:
                hit("Look", wait=2)
        if not check("Settings has the %s look" % n_, got, words()[:25]):
            continue
        sh("input tap %d %d" % got[-1].mid)
        time.sleep(3.5)
        snap("look-" + n_.lower())
        check("%s is on" % n_, (saved().get("settings") or {}).get("appLook") == n_.lower(), (saved(False).get("settings") or {}).get("appLook"))
    log(sh("am start -W -n %s/.BenchSeedActivity --es look %s" % (PKG, LOOK)).strip()[:80])
    time.sleep(8)
    snap("own-look-again")


@scenario("day-badges")
def _():
    """The small labels on pictures with the light theme (match time, Replay, min left), as they are drawn."""
    sh("cmd uimode night no")
    st = (saved(False).get("settings") or {})
    log("   theme now:", st.get("theme"))
    setting("Look & start")
    if not find(re.compile("^Light$"), low=0.08, high=0.92):
        hit("Theme")
        snap("theme-sheet")
    for word in ("Light", "Day"):
        got = find(re.compile("^%s$" % word), low=0.08, high=0.96)
        if got:
            sh("input tap %d %d" % got[-1].mid)
            time.sleep(2.5)
            break
    snap("light-look")
    log("   theme after:", (saved().get("settings") or {}).get("theme"))
    fresh()
    if LOOK == "grid":
        menu("Live")
        snap("day-grid-live")
        key(LEFT, wait=1)
        snap("day-grid-groups")
        menu("Films")
        snap("day-grid-films")
        return
    if TV:
        menu("Home")
        for i in range(9):
            key(DOWN, wait=0.9)
            shot("day-home-%d" % i)
        menu("Live")
        for i in range(7):
            key(DOWN, wait=0.9)
            shot("day-live-%d" % i)
    else:
        for t in ("Home", "Live"):
            tab(t)
            for i in range(7):
                shot("day-%s-%d" % (t.lower(), i))
                swipe_up(1)


@scenario("group-lines", looks=("classic", "grid"))
def _():
    """11.3's lines in the groups of Classic and Grid: watched lately, Sports today, Films on now, Find a group."""
    c = first_channel()
    open_channel(c)
    leave_player()
    fresh()
    if TV:
        menu("Live")
        if LOOK == "grid":
            if not seen("^All channels$"):
                key(LEFT, wait=1.5)
        else:
            key(DOWN, wait=1)
        for _i in range(12):
            key(UP, wait=0.2)
        s = snap("groups-top")
    else:
        tab("Live")
        s = snap("groups-top")
    ws = words()
    for line in ("Recently watched", "Sports today", "Films on now", "Find a group"):
        check("%s in this look's groups" % line, any(line in w for w in ws), "" if any(line in w for w in ws) else ws[:30])
    for line in ("Sports today", "Films on now", "Recently watched"):
        got = find(re.compile("^" + line))
        if got:
            sh("input tap %d %d" % got[0].mid)
            time.sleep(4)
            snap("open-" + line.lower().replace(" ", "-"))
            check("%s opens" % line, len(words()) > 5, words()[:14])
            key(BACK, wait=2)
            if TV:
                if LOOK == "grid":
                    key(LEFT, wait=1.2)


@scenario("listen", forms=("phone",))
def _():
    films_front()
    open_poster()
    tap(re.compile("^(Play|Resume)"), wait=8)
    key(26, wait=5)
    a = playing()
    time.sleep(4)
    z = playing()
    log("   screen off:", a, z)
    key(224, wait=1)
    sh("wm dismiss-keyguard; input keyevent 82")
    time.sleep(4)
    shot("screen-on-again")
    check("the player is there after the screen was off", in_player(), (a, z, playing()))


@scenario("screen-off", forms=("phone",))
def _():
    """A film and a channel with the screen turned off and on: is the picture its own shape again, and when?"""
    def look(what):
        t = time.time()
        for i in range(6):
            f = shot("%s-%d" % (what, i))
            from PIL import Image
            im = Image.open(f + ".png").convert("RGB")
            top = im.getpixel((im.width // 8, int(im.height * 0.12)))
            log("   %s, %.1f s: %s" % (what, time.time() - t, "whole screen" if max(top) - min(top) > 120 else "its own shape"))
            time.sleep(2)
        check(what + ": its own shape", max(top) - min(top) <= 120, top)
    films_front()
    open_poster()
    tap(re.compile("^(Play|Resume)"), wait=8)
    look("film-first")
    key(26, wait=9)
    key(224, wait=1)
    sh("wm dismiss-keyguard")
    look("film-again")
    leave_player()
    c = first_channel(3)
    open_channel(c)
    look("live-first")
    key(26, wait=9)
    key(224, wait=1)
    sh("wm dismiss-keyguard")
    look("live-again")
    leave_player()


@scenario("classic-home", forms=("tv",), looks=("classic", "cinema"))
def _():
    """Home's rows, key by key: where the remote is after each one, and coming back to a row."""
    c = first_channel()
    open_channel(c)
    leave_player()
    key(BACK, wait=1.5)
    menu("Home")

    def step(name, *codes, wait=2.5):
        for c_ in codes:
            key(c_, wait=wait)
        s_ = snap(name)
        f, _n = focus()
        log("      ", name, "->", (f.label or "?")[:60] if f else None, f and (f.x1, f.y1, f.x2, f.y2))
        return f

    step("home-0")
    for i in range(7):
        step("home-down-%d" % (i + 1), DOWN)
    step("home-right", RIGHT, RIGHT)
    a = snap("home-row")
    key(OK, wait=5)
    shot("home-opened")
    if in_player():
        leave_player()
        key(BACK, wait=2)
    else:
        key(BACK, wait=3)
    b = snap("home-back")
    check("back on the row of Home it was opened from", len(set(a["texts"]) & set(b["texts"])) > 0.6 * len(set(a["texts"])), (a["texts"][:5], b["texts"][:5]))
    a = b
    menu("Settings")
    key(BACK, wait=3)
    b = snap("home-after-settings")
    check("back on Home's row after Settings", len(set(a["texts"]) & set(b["texts"])) > 0.6 * len(set(a["texts"])), (a["texts"][:5], b["texts"][:5]))
    menu("Films")
    menu("Home")
    snap("home-from-films")
    for i in range(3):
        step("home-again-down-%d" % (i + 1), DOWN)
    for i in range(5):
        step("home-up-%d" % (i + 1), UP)


@scenario("small-picture")
def _():
    """The small picture over a list, left alone: does it play, and after how long?"""
    live_list()
    c = None
    if not TV:
        c = find(CH, low=0.45, high=0.8)[1]
        sh("input tap %d %d" % c.mid)
    t = time.time()
    n0 = len(requests("/live/"))
    for i in range(7):
        f = shot("small-%d" % i)
        log("   after %.0f s: %s, %d channels asked for" % (time.time() - t, "a picture" if picture_in(f) else "none", len(requests("/live/")) - n0))
        time.sleep(4)
    check("the small picture over the list plays", picture_in(f), "")
    if not TV:
        open_channel(c)
        leave_player()
        t = time.time()
        for i in range(6):
            f = shot("mini-%d" % i)
            log("   the corner's, after %.0f s: %s" % (time.time() - t, "a picture" if picture_in(f, 0.5) else "none"))
            time.sleep(4)
        check("the picture in the corner plays", picture_in(f, 0.5), "")


def picture_in(f, top=0.0):
    """The test channel's colour bars, anywhere below [top] in the screenshot."""
    from PIL import Image
    im = Image.open(f + ".png").convert("RGB").resize((108, 240))
    y0 = int(240 * top)
    hits = 0
    for y in range(y0, 240):
        row = [im.getpixel((x, y)) for x in range(108)]
        kinds = {(r > 200, g > 200, b > 200) for r, g, b in row if max(r, g, b) > 200 and min(r, g, b) < 70}
        if len(kinds) >= 4:
            hits += 1
    return hits > 8


# ---------------------------------------------------------------- go

log("form %s, look %s, screen %dx%d" % (FORM, LOOK, W, H))
log(adb("install", "-r", "-g", APK, t=300).strip().splitlines()[-1:])
sh("pm grant %s android.permission.POST_NOTIFICATIONS" % PKG)
sh("settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; settings put system accelerometer_rotation 0")
adb("logcat", "-c")
log(adb("root").strip())
time.sleep(4)
log(sh("am start -W -n %s/.BenchSeedActivity --es server %s --es user u --es pass p --es look %s --es addons '%s/addon/lists %s/addon/links'" % (PKG, S, LOOK, S, S)).strip().replace("\n", " "))
time.sleep(40)
snap("start")
PART, PARTS = [int(x) for x in os.environ.get("FUNC_PART", "0/1").split("/")]
if PARTS > 1 and not ONLY:
    # (Each part is an emulator of its own; what a scenario needs from another stays in the same one.)
    ORDER = [["pin-and-locks", "profiles", "kids", "backup"],
             ["record", "replay", "favorite", "rename-and-list", "search", "sort-and-view"],
             ["continue", "player-film", "episodes", "download"],
             ["player-live", "small-picture", "two-screens", "mini-and-pip", "listen"],
             ["group-menu", "group-lines", "looks", "settings-tools", "classic-home", "add-m3u"],
             ["guide-ahead"], ["day-badges"]]
    have = dict(SCN)
    left = [x[0] for x in SCN if not any(x[0] in o for o in ORDER)]
    if left:
        log("!! in no part:", left)
    SCN = [(x, have[x]) for x in ORDER[PART] if x in have]
log("scenarios:", [x[0] for x in SCN])
failed = []
for name, fn in SCN:
    log("")
    log("##", name)
    for attempt in (1, 2):
        try:
            fresh()
            fn()
            break
        except Lost as e:
            log("!! %s: %s" % (name, e))
            try:
                snap("lost-" + name)
            except Exception as x:
                log("  ", x)
        except Exception as e:
            log("!! %s broke: %r" % (name, e))
            try:
                snap("broke-" + name)
            except Exception as x:
                log("  ", x)
        if attempt == 2:
            failed.append(name)
    if time.time() - T0 > 58 * 60:
        log("out of time")
        break
open(OUT + "/places.txt", "w").write(adb("logcat", "-d", "-s", "FalakPlace", t=60))
open(OUT + "/logcat.txt", "w").write(adb("logcat", "-d", t=120))
crash = adb("logcat", "-b", "crash", "-d", t=60)
open(OUT + "/crash.txt", "w").write(crash)
log("not finished:", failed, "crashes:", crash.count("FATAL EXCEPTION"))
