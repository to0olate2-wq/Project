#!/usr/bin/env python3
"""How easy is it? (look-check, a throwaway check: it changes nothing in the app.) The main jobs as a new user does them, each press and tap counted.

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



# ---------------------------------------------------------------- the main jobs, every press counted
COUNT = 0
JOB = ""
JOBS = []


def press(code, times=1, wait=0.7):
    global COUNT
    for _ in range(times):
        COUNT += 1
        key(code, wait=wait)


def touch(pattern, wait=2.5, **k):
    global COUNT
    r = tap(pattern, wait=wait, **k)
    COUNT += 1
    return r


def step(name, note=""):
    s = snap("%s-%s" % (JOB, name))
    kb = "mInputShown=true" in sh("dumpsys input_method | grep -m1 mInputShown")
    open(OUT + "/steps.jsonl", "a").write(json.dumps(dict(job=JOB, step=name, presses=COUNT, focus=s["focus"], keyboard=kb, player=in_player(), note=note, shot=s["shot"], texts=s["texts"][:25]), ensure_ascii=False) + "\n")
    log("   # %s %s: %d presses so far, keyboard %s %s" % (JOB, name, COUNT, kb, note))
    return s


def go(pattern, code, most=12, wait=0.6):
    """TV: arrows until the remote is on [pattern]; every one counted."""
    rx = re.compile(pattern)
    path = []
    for _ in range(most + 1):
        f, _n = focus()
        l = f.label if f else "nothing"
        path.append(l[:40])
        if f and rx.search(l):
            log("      way to %s: %s" % (pattern, " > ".join(path)))
            return l
        press(code, wait=wait)
    raise Lost("the remote never got to %s: %s" % (pattern, " > ".join(path)))


def go_menu(name):
    """TV: to a page of the menu, press by press."""
    if LOOK == "grid":
        for _ in range(4):
            if [x for x in dump()[1] if x.own == name and x.mid[0] < 420]:
                break
            press(LEFT, wait=1.2)
        f, nodes = focus()
        got = [x for x in nodes if x.own == name and x.mid[0] < 420]
        if not got:
            raise Lost("Grid's menu has no " + name)
        go("^" + name + "$", DOWN if f is None or got[0].mid[1] > f.mid[1] else UP, 12)
        press(OK, wait=2.5)
        return
    for _ in range(14):
        f, nodes = focus()
        if in_menu(f):
            break
        press(UP, wait=0.6)
    else:
        raise Lost("the menu wasn't reached")
    row = {}
    for x in nodes:
        l = x.label.split(" | ")[0]
        if x.y2 < 200 and l in MENU and x.clickable:
            row.setdefault(l, x.mid[0])
    if name not in row:
        raise Lost("no %s in %s" % (name, list(row)))
    d = sorted(row.values()).index(row[name]) - sorted(row.values()).index(row[f.label.split(" | ")[0]])
    press(RIGHT if d > 0 else LEFT, abs(d), wait=0.7)
    press(OK, wait=2.5)


def job(name, forms=("phone", "tv"), looks=("cinema", "classic", "grid")):
    def deco(fn):
        if FORM in forms and LOOK in looks and (not ONLY or name in ONLY):
            JOBS.append((name, fn))
        return fn
    return deco


def typed(text):
    sh("input text '%s'" % text.replace(" ", "%s"))
    time.sleep(1)


@job("1-first-run")
def _():
    """Nothing set up: the welcome, the window to add a playlist, the short guide."""
    sh("pm clear " + PKG)
    sh("pm grant %s android.permission.POST_NOTIFICATIONS" % PKG)
    if TV:
        sh("input keyevent 3; sleep 1; input keyevent 20 19")
    sh("am start -W -n " + MAIN)
    time.sleep(12)
    for _i in range(6):
        if not find("Wait", exact=True):
            break
        tap("Wait", exact=True, wait=6)
    step("welcome")
    if TV:
        press(OK, wait=3)
    else:
        touch("Get started")
    step("next")
    if TV:
        # (By touch: a remote's arrows sent this way don't leave a box.)
        box(1)
        typed(S + "/get.php?username=u&password=p&type=m3u_plus&output=ts")
        step("filled")
        touch(re.compile("^Add$"), wait=12)
    else:
        step("window")
        touch("Xtream", wait=1.5, exact=True)
        step("xtream")
        for i, text in ((1, S if JOB.endswith("2") else "http://10.0.2.2:9"), (2, "u"), (3, "p")):
            box(i)
            globals()["COUNT"] += 1
            if i == 1:
                step("typing")
            typed(text)
            hide_keyboard()
        step("filled")
        touch(re.compile("^Add$"), wait=12)
        step("wrong-server")
        if not JOB.endswith("2"):
            box(1)
            sh("input keyevent 123")
            sh("input keyevent " + " ".join(["67"] * 24))
            typed(S)
            hide_keyboard()
            tap(re.compile("^Add$"), wait=12)
    time.sleep(8)
    step("opened")
    if True:
        sh("am start -W -n " + MAIN)
        time.sleep(15)
        step("opened-again")
    for i in range(12):
        n = find(re.compile("^(Next|Done|Got it|Finish|Start watching|Close|OK)$"))
        if not n:
            break
        if TV:
            press(OK, wait=1.6)
        else:
            sh("input tap %d %d" % n[-1].mid)
            globals()["COUNT"] += 1
            time.sleep(1.6)
        step("guide-%d" % (i + 1))
    time.sleep(3)
    step("ready")




@job("1b-devices")
def _():
    """No playlist yet: what the TV offers beside typing."""
    sh("pm clear " + PKG)
    sh("am start -W -n " + MAIN)
    time.sleep(7)
    if TV:
        press(OK, wait=3)
    else:
        touch("Get started")
    key(BACK, wait=1.5)
    if find("Cancel", exact=True):
        key(BACK, wait=1.5)
    step("empty-page")
    touch("Devices", exact=True, wait=5)
    step("devices")
    swipe_up(1)
    step("devices-more")


@job("2-channel")
def _():
    """From the app's first page to a channel of a group."""
    step("open")
    if TV:
        go_menu("Live TV" if LOOK != "grid" else "TV")
        step("live")
        if LOOK == "grid":
            press(LEFT, wait=1.5)
            step("groups")
            go("Sports", DOWN, 14)
            press(OK, wait=2.5)
        elif LOOK == "classic":
            press(DOWN, wait=1)
            go("Sports", DOWN, 14)
            press(OK, wait=2.5)
        else:
            press(DOWN, wait=1.2)
            step("live-down")
            go("beIN|Sports", DOWN, 12, 1)
        step("group")
        press(DOWN, wait=1)
        step("group-down")
        press(OK, wait=6)
        if not in_player():
            press(OK, wait=5)
    else:
        tab("Live")
        globals()["COUNT"] += 1
        step("live")
        if LOOK == "classic":
            touch(re.compile("Sports"), low=0.2, scroll=3, wait=3)
        else:
            try:
                touch(re.compile("^UK"), wait=2, low=0.05)
            except Lost as e:
                log("  ", e)
            step("folder")
            touch(re.compile("^Sports"), wait=3, scroll=3, low=0.12)
        step("group")
        x = find(re.compile("^(beIN|Sky|SSC|Eurosport)"), low=0.3, high=0.85)
        sh("input tap %d %d" % x[1].mid)
        globals()["COUNT"] += 1
        time.sleep(5)
        step("tapped")
        if not in_player():
            sh("input tap %d %d" % x[1].mid)
            globals()["COUNT"] += 1
            time.sleep(5)
    step("playing")
    shot("playing-picture")


@job("3-keys", forms=("tv",))
def _():
    """In a channel: what each key of the remote does, nobody having said so."""
    first_channel(3)
    open_channel(None)
    time.sleep(5)
    shot("live-alone")
    for name, code in (("ok", OK), ("left", LEFT), ("right", RIGHT), ("up", UP), ("down", DOWN)):
        if not in_player():
            break
        press(code, wait=0.8)
        shot("live-key-" + name)
        step("key-" + name)
        for _i in range(3):
            key(BACK, wait=1.2)
            if not in_player():
                sh("am start -W -n " + MAIN)
                time.sleep(3)
                live_list()
                open_channel(None)
                break
            if not re.search("Audio|Channels|Picture size|Groups|All channels", " ".join(words())):
                break


@job("4-film")
def _():
    """A film of a kind, to its picture."""
    if TV:
        go_menu("Films")
        step("films")
        if LOOK == "grid":
            press(DOWN, wait=1)
            go("^Action", DOWN, 14)
            press(OK, wait=2.5)
            step("category")
            press(RIGHT, wait=1)
        else:
            press(DOWN, wait=1)
            step("films-down")
            for _i in range(5):
                f, _n = focus()
                if f and re.search("^(All films|All|Recently added|Action|Find a group)", f.label):
                    break
                press(DOWN, wait=0.6)
            go("^Action", RIGHT, 9)
            press(OK, wait=3)
            step("category")
            press(DOWN, wait=1)
            f, _n = focus()
            if f and re.search("^(Action|Comedy|Sort|Newest)", f.label):
                press(DOWN, wait=1)
        step("on-a-film")
        press(OK, wait=4)
        step("page")
        press(OK, wait=8)
    else:
        tab("Films")
        globals()["COUNT"] += 1
        step("films")
        for _i in range(3):
            if find(re.compile("^Action")):
                break
            swipe_up(1)
        touch(re.compile(r"^Action( ·.*)?$"), wait=3, scroll=3)
        step("category")
        open_poster()
        globals()["COUNT"] += 1
        step("page")
        touch(re.compile("^Play"), wait=8)
    step("playing")
    if TV:
        press(OK, wait=0.8)
    else:
        controls()
    shot("film-controls")
    step("controls")
    for what in ("Subtitles", "Audio"):
        try:
            player_button("^" + what, wait=2)
            step(what.lower())
            key(BACK, wait=1.5)
        except Lost as e:
            log("  ", e)


@job("5-episode")
def _():
    if TV:
        go_menu("Series")
        step("series")
        if LOOK == "grid":
            press(DOWN, 2, wait=0.8)
            press(OK, wait=2)
            press(RIGHT, wait=1)
        else:
            press(DOWN, 2, wait=1)
        step("on-a-series")
        press(OK, wait=5)
        step("page")
        f = None
        for _i in range(8):
            press(DOWN, wait=0.8)
            f, _n = focus()
            if f and re.search("(Episode|E) ?[0-9]", f.label):
                break
        step("on-an-episode")
        press(OK, wait=8)
    else:
        tab("Series")
        globals()["COUNT"] += 1
        step("series")
        swipe_up(1)
        open_poster()
        globals()["COUNT"] += 1
        step("page")
        swipe_up(1)
        step("page-down")
        touch(re.compile("(Episode|^E) ?[0-9]"), wait=8, scroll=2, low=0.2)
    step("playing")


@job("6-search")
def _():
    if TV:
        go_menu("Search")
        step("search")
        f, _n = focus()
        log("      the remote is on", f.label if f else None)
        if not (f and f.cls.endswith("EditText")):
            press(DOWN, wait=1)
        press(OK, wait=2)
        step("keyboard")
        typed("heat")
        time.sleep(3)
        step("typed")
        hide_keyboard()
        step("keyboard-away")
        for _i in range(5):
            f, _n = focus()
            if f and re.search("(?i)heat", f.label) and not f.cls.endswith("EditText"):
                break
            press(DOWN, wait=0.9)
        step("on-result")
        press(OK, wait=4)
    else:
        try:
            touch("Search", wait=2.5, exact=True, high=0.2)
        except Lost:
            touch("Search", wait=2.5, exact=True)
        step("search")
        if "mInputShown=true" not in sh("dumpsys input_method | grep -m1 mInputShown"):
            box()
            globals()["COUNT"] += 1
        typed("heat")
        time.sleep(3)
        step("typed")
        touch(re.compile("(?i)^heat"), wait=4, low=0.12)
    step("found")


@job("7-favorite")
def _():
    if TV:
        c = first_channel()
        globals()["COUNT"] = 0
        step("list")
        hold()
        globals()["COUNT"] += 1
        step("held")
        try:
            go("^Favorites", DOWN, 6)
            press(OK, wait=1.5)
        except Lost as e:
            log("  ", e)
        step("saved")
        key(BACK, wait=1.5)
        go_menu("Favorites")
    else:
        c = first_channel(1)
        globals()["COUNT"] = 0
        step("list")
        hold(c)
        globals()["COUNT"] += 1
        step("held")
        touch("Favorites", wait=1.2, exact=True)
        step("saved")
        key(BACK, wait=1.5)
        fresh()
        try:
            touch("Favorites", exact=True, wait=3, low=0.85)
        except Lost:
            tab("More")
            globals()["COUNT"] += 1
            touch("Favorites", exact=True, wait=3, scroll=1)
    step("favorites")


@job("8-guide")
def _():
    if TV:
        go_menu("TV guide")
    else:
        touch("TV guide", wait=5, exact=True)
    time.sleep(4)
    step("guide")
    if TV:
        press(DOWN, 3, wait=0.7)
        press(RIGHT, 2, wait=0.7)
        step("ahead")
        press(OK, wait=2.5)
        step("programme")
    else:
        x = [y for y in find(re.compile("^Programme"), low=0.3, high=0.85) if y.mid[0] > W * 0.7]
        if x:
            sh("input tap %d %d" % x[0].mid)
            globals()["COUNT"] += 1
            time.sleep(2.5)
        step("programme")


@job("9-look")
def _():
    if TV:
        go_menu("Settings")
        step("settings")
        press(DOWN, wait=1)
        step("settings-down")
        for c in (DOWN, RIGHT, LEFT, UP):
            f, _n = focus()
            if f and re.search("^Look", f.label):
                break
            for _i in range(3):
                press(c, wait=0.6)
                f, _n = focus()
                if f and re.search("^Look", f.label):
                    break
        press(OK, wait=2)
        step("look-page")
        go("^(App look|Look)\\b", DOWN, 9)
        press(OK, wait=1.5)
    else:
        tab("More")
        globals()["COUNT"] += 1
        step("more")
        touch("Settings", wait=2.5, exact=True, scroll=1)
        step("settings")
        touch(re.compile("^Look"), wait=2)
        step("look-page")
        touch(re.compile("^(App look|Look)$"), wait=1.5, scroll=2, low=0.12)
    step("looks")


@job("10-back")
def _():
    """From a channel back to where the app asks whether to leave."""
    first_channel(2)
    if TV:
        open_channel(None)
    else:
        open_channel(find(CH, low=0.42, high=0.8)[2])
    globals()["COUNT"] = 0
    for i in range(9):
        press(BACK, wait=2)
        s = step("back-%d" % (i + 1))
        if any("Leave The Player" in t for t in s["texts"]) or PKG not in sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'"):
            break


@job("11-empty")
def _():
    """What a page says when it has nothing, or no internet."""
    if TV:
        (grid_menu if LOOK == "grid" else menu)("Favorites")
    else:
        try:
            tap("Favorites", exact=True, wait=3, low=0.85)
        except Lost:
            tab("More")
            tap("Favorites", exact=True, wait=3, scroll=1)
    step("favorites-empty")
    sh("svc wifi disable; svc data disable")
    time.sleep(4)
    try:
        if TV:
            first_channel()
            open_channel(None)
        else:
            c = first_channel(1)
            sh("input tap %d %d" % c.mid)
            time.sleep(3)
            sh("input tap %d %d" % c.mid)
        time.sleep(12)
        step("no-internet")
    finally:
        sh("svc wifi enable; svc data enable")
        time.sleep(6)


def new_install():
    sh("pm clear " + PKG)
    if TV:
        sh("input keyevent 3; sleep 1; input keyevent 20 19")
    sh("am start -W -n " + MAIN)
    time.sleep(12)
    for _i in range(6):
        if not find("Wait", exact=True):
            break
        tap("Wait", exact=True, wait=6)


def finish_start():
    """What do you want to see, then the short guide."""
    for i in range(10):
        nodes = dump()[1]
        n_ = find(re.compile("^(Done|Next|Skip for now)$"), nodes)
        if not n_:
            break
        s = step("start-%d" % (i + 1))
        x = [y for y in n_ if y.own in ("Done", "Next")] or n_
        sh("input tap %d %d" % x[-1].mid)
        time.sleep(3)
    s = step("ready")
    crash = adb("logcat", "-b", "crash", "-d", t=60)
    check("no crash after the first playlist", crash.count("FATAL EXCEPTION") == 0)
    check("the lists are open", find(re.compile("^(Films|Live TV|Live)$")), s["texts"][:8])


@job("n1-phone-adds", forms=("tv",))
def _():
    """A TV's first run: the phone adds the playlist through the page the TV serves."""
    import urllib.request
    new_install()
    s = step("welcome")
    check("the remote is on Get started", "Get started" in (s["focus"] or ""), s["focus"])
    press(OK, wait=5)
    s = step("add")
    check("the page to add from the phone", any("Point your phone" in t for t in s["texts"]), s["texts"][:8])
    check("the remote is on Type it", "Type it" in (s["focus"] or ""), s["focus"])
    code = next((t.replace(" ", "") for t in s["texts"] if re.match(r"^\d{3} \d{3}$", t)), "")
    at = next((t for t in s["texts"] if t.startswith("or open ")), "")
    port = at.rsplit(":", 1)[-1]
    log("   code of", len(code), "digits,", at)
    adb("forward", "tcp:18765", "tcp:" + port)
    page = urllib.request.urlopen("http://127.0.0.1:18765/?code=" + code, timeout=20).read().decode()
    open(OUT + "/page.html", "w").write(page)
    check("the phone's page", "What did your provider give you?" in page)
    body = json.dumps(dict(type="xtream", name="", url=S, username="u", password="p")).encode()
    r = urllib.request.Request("http://127.0.0.1:18765/api/playlists", body, {"X-Code": code, "X-Page": "1", "Content-Type": "application/json"})
    a = urllib.request.urlopen(r, timeout=60)
    check("the phone's answer", a.status == 200, a.read()[:120])
    time.sleep(12)
    s = step("opened")
    check("it opened by itself", not any("Point your phone" in t for t in s["texts"]), s["texts"][:8])
    finish_start()


@job("n2-type", forms=("tv",))
def _():
    """A TV's first run, typed with the remote."""
    new_install()
    press(OK, wait=5)
    press(OK, wait=3)
    s = step("window")
    check("a username and password first", any("Server address" in t for t in s["texts"]), s["texts"][:10])
    # As a person does: OK on the first line, then the keyboard's own Next key (the last on its lowest row).
    for _i in range(4):
        f, _n = focus()
        if f and "Server" in (f.label or "") or f and f.cls.endswith("EditText"):
            break
        key(DOWN, wait=0.6)
    s = step("first-line")
    for i, text in ((0, S), (1, "u"), (2, "p")):
        s = step("line-%d" % i)
        check("the keyboard is up for line %d" % i, s.get("keyboard", True), s["focus"])
        typed(text)
        if i == 0:  # (The keyboard stays on that key for the next lines.)
            keys(DOWN, 3, 0.9)
            keys(RIGHT, 6, 0.9)
        step("next-key-%d" % i)
        key(OK, wait=2.5)
        if i == 1:
            step("after-ok-1")
            key(OK, wait=2.5); step("after-ok-2")
            key(LEFT, wait=1); step("after-left")
            key(RIGHT, wait=1); key(OK, wait=2.5); step("after-right-ok")
            log = sh("dumpsys input_method") or ""
            print("\n".join(x for x in str(log).splitlines() if re.search("ime|action|mServed|EditorInfo", x, re.I))[:3000])
    time.sleep(12)
    s = step("opened")
    check("Done on the password adds the playlist", not any("Server address" in t for t in s["texts"]), s["texts"][:8])
    finish_start()


@job("n3-phone", forms=("phone",))
def _():
    new_install()
    s = step("welcome")
    check("no question over the welcome page", not any("notifications" in t for t in s["texts"]), s["texts"][:6])
    touch("Get started")
    s = step("window")
    for i, text in ((0, S), (1, "u"), (2, "p")):
        box(i)
        if i == 0:
            step("typing")
        typed(text)
        hide_keyboard()
    step("filled")
    tap(re.compile("^Add$"), wait=15)
    step("opened")
    finish_start()


@job("n4-category", forms=("tv",), looks=("cinema", "classic"))
def _():
    """A category picked: the remote stands on its first film."""
    menu("Films")
    key(DOWN, wait=1)
    f = None
    for _i in range(6):
        f, nodes = focus()
        if f and re.search(r"^(All films|All|Recently added|Action|Find a group)", f.label):
            break
        key(DOWN, wait=0.5)
    to("^Action", RIGHT, 10)
    key(OK, wait=3)
    s = step("category")
    check("the remote is on a film", s["focus"] and not re.match("^(Films|Sort|Home|Live)", s["focus"]) and s["focusAt"][1] > 250, "%s %s" % (s["focus"], s["focusAt"]))
    key(BACK, wait=3)
    s = step("back")
    check("Back: on the category", "Action" in (s["focus"] or ""), s["focus"])


@job("n5-live-front", forms=("tv",), looks=("cinema",))
def _():
    """Live TV's front page: the picture beside the words plays, and opens full screen."""
    menu("Live")
    time.sleep(2)
    for _i in range(5):
        key(DOWN, wait=1)
        f, _n = focus()
        if f and f.mid[1] > H * 0.62:
            break
    step("on-a-card")
    time.sleep(6)
    step("rested")
    key(RIGHT, wait=1)
    step("moved")
    time.sleep(5)
    step("moved-rested")
    key(OK, wait=7)
    check("opened full screen", in_player())
    step("full")
    key(BACK, wait=4)
    step("small")
    key(RIGHT, wait=6)
    step("small-and-moved")
    keys(BACK, 1, 3)
    step("closed")


@job("n6-looks", forms=("tv",))
def _():
    """The pages changed, as they are on the device."""
    if LOOK == "classic":
        live_list()
        time.sleep(3)
        step("live-list")
        menu("Films")
        step("films")
    if LOOK == "grid":
        grid_menu("Films")
        time.sleep(3)
        step("films")
        key(RIGHT, wait=1)
        keys(DOWN, 1, 1)
        time.sleep(2)
        step("films-moved")
    menu("Settings")
    step("settings")
    if LOOK == "grid":
        key(BACK, wait=2)
    menu("TV guide")
    time.sleep(3)
    step("guide")



log("form %s, look %s, screen %dx%d" % (FORM, LOOK, W, H))
log(adb("install", "-r", "-g", APK, t=300).strip().splitlines()[-1:])
sh("pm grant %s android.permission.POST_NOTIFICATIONS" % PKG)
sh("settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; settings put system accelerometer_rotation 0; settings put secure show_ime_with_hard_keyboard %d" % (0 if TV else 1) + "")
adb("logcat", "-c")
time.sleep(4)
SEEDED = False
for name, fn in JOBS:
    JOB, COUNT = name, 0
    log("")
    log("##", name)
    try:
        if not name.startswith(("1-", "1b-", "n1-", "n2-", "n3-")):
            if not SEEDED:
                sh("pm clear " + PKG)
                sh("pm grant %s android.permission.POST_NOTIFICATIONS" % PKG)
                sh("am start -W -n %s/.BenchSeedActivity --es server %s --es user u --es pass p --es look %s" % (PKG, S, LOOK))
                time.sleep(35)
                SEEDED = True
            fresh()
        fn()
    except Lost as e:
        log("!! %s: %s" % (name, e))
        try:
            step("lost")
        except Exception as x:
            log("  ", x)
    except Exception as e:
        log("!! %s broke: %r" % (name, e))
        try:
            step("broke")
        except Exception as x:
            log("  ", x)
    open(OUT + "/crash-%s.txt" % name, "w").write(adb("logcat", "-b", "crash", "-d", t=60))
    if time.time() - T0 > 25 * 60:
        log("out of time")
        break
crash = adb("logcat", "-b", "crash", "-d", t=60)
log("crashes:", crash.count("FATAL EXCEPTION"))
open(OUT + "/crash.txt", "w").write(crash)
open(OUT + "/logcat.txt", "w").write(adb("logcat", "-d", "-v", "time", t=60)[-400000:])
