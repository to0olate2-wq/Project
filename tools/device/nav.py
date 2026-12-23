#!/usr/bin/env python3
"""Where does the app come back to? (nav-audit, a throwaway check: it changes nothing in the app.)

  python3 nav.py phone|tv <look> <apk> <out dir>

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
        if find("isn't responding", nodes):  # (The emulator's own launcher.)
            w = find("Wait", nodes, exact=True)
            if w:
                sh("input tap %d %d" % w[0].mid)
                time.sleep(2)
        if any(x.own in ("Films", "Settings", "Series", "Groups", "◀ Groups") for x in nodes):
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


# ---------------------------------------------------------------- the scenarios

@scenario("live-settings-back")
def _():
    live_list()
    a = snap("live-list")
    settings_open()
    snap("in-settings")
    key(BACK, wait=2)
    if not TV:
        key(BACK, wait=2)  # (More, then the lists)
    b = snap("back-from-settings")
    compare("live list, Settings, Back", a, b)


@scenario("live-settings-slow", forms=("tv",), looks=("cinema", "classic"))
def _():
    live_list()
    a = snap("live-list")
    for _i in range(14):
        f, _n = focus()
        if in_menu(f):
            break
        key(*([UP] * 16), wait=0.6)
    menu("Settings", slow=True)
    snap("in-settings-slow")
    key(BACK, wait=2)
    b = snap("back-from-settings-slow")
    compare("live list, along the menu slowly to Settings, Back", a, b)


@scenario("live-channel-back")
def _():
    live_list()
    if not TV:
        c = find(CH, low=0.45, high=0.8)
        if not c:
            raise Lost("no channel row")
        c = c[len(c) // 2]
        for _i in range(2):
            sh("input tap %d %d" % c.mid)
            time.sleep(2.5)
            if in_player():
                break
        time.sleep(4)
        a = None
        log("   opened", c.own)
        shot("playing")
        back = leave_player()
        b = snap("after-channel")
        compare("live list, a channel (%s), Back" % c.own, dict(focus=c.own, texts=[c.own], lit=[], box=[]), b, "backs: %d" % back)
        # And zapping on 12 channels before coming back.
        c2 = find(CH, low=0.45, high=0.8)[0]
        for _i in range(2):
            sh("input tap %d %d" % c2.mid)
            time.sleep(2.5)
            if in_player():
                break
        for _i in range(12):
            key(166, wait=1.0)
        time.sleep(4)
        shot("zapped-12")
        leave_player()
        b = snap("after-zapping-12")
        compare("live list, %s, 12 channels on, Back" % c2.own, dict(focus=c2.own, texts=[c2.own], lit=[], box=[]), b)
    else:
        a = snap("live-list")
        key(OK, wait=8)
        shot("playing")
        back = leave_player()
        b = snap("after-channel")
        compare("live list, a channel, Back", a, b, "backs: %d" % back)
        key(BACK, wait=2)
        compare("  and Back once more (the small picture)", a, snap("after-mini"))
        fresh()
        live_list()
        a = snap("live-list")
        key(OK, wait=7)
        for _i in range(12):
            key(166, wait=1.0)
        time.sleep(4)
        shot("zapped-12")
        leave_player()
        b = snap("after-zapping-12")
        compare("live list, 12 channels on in the player, Back", a, b)


@scenario("live-front-channel", looks=("cinema",))
def _():
    if TV:
        menu("Live")
        key(DOWN, wait=1)
        keys(DOWN, 5, 0.8)
        keys(RIGHT, 5, 0.5)
        time.sleep(1)
        a = snap("live-rows")
        key(OK, wait=8)
    else:
        tab("Live")
        swipe_up(3)
        a = snap("live-rows")
        c = find(CH, low=0.35, high=0.8)[0]
        sh("input tap %d %d" % (c.mid[0], c.mid[1] - 40))
        time.sleep(8)
        log("   opened", c.own)
    shot("playing")
    leave_player()
    b = snap("rows-after-channel")
    compare("live rows, a channel, Back", a, b)
    if TV:
        key(BACK, wait=2)
        b = snap("rows-after-mini")
        compare("  and Back once more (the small picture)", a, b)
    settings_open()
    key(BACK, wait=2)
    if not TV:
        key(BACK, wait=2)
    compare("live rows, Settings, Back", b, snap("rows-after-settings"))


@scenario("live-favorites")
def _():
    # Two favorites, then Live TV's own Favorites list, a channel of it, Back: still Favorites?
    live_list()
    if TV:
        for _i in range(2):
            sh("input keyevent --longpress 23")
            time.sleep(2)
            shot("sheet")
            try:
                to("Favorites", DOWN, 6)
                key(OK, wait=1)
            except Lost as e:
                log("   ", e)
            key(BACK, wait=1.5)
            keys(DOWN, 3, 0.5)
        fresh()
        menu("Live")
        if LOOK == "cinema":
            key(DOWN, wait=1)
            keys(DOWN, 2, 0.8)
            time.sleep(1)
            snap("fav-row")
            # The row's "See all".
            key(UP, wait=0.6)
            to("See all|Favorites", RIGHT, 6)
            key(OK, wait=3)
        elif LOOK == "classic":
            key(DOWN, wait=1)
            try:
                to("Favorites", DOWN, 5, 0.4)
            except Lost:
                to("Favorites", UP, 30, 0.3)
            key(OK, wait=3)
        else:
            for _i in range(5):
                f, _n = focus()
                if f and re.search("^(TV|All channels|.*Favorites|Replay)", f.label):
                    break
                key(LEFT, wait=1.2)
            if f and f.label.startswith("TV"):
                key(RIGHT, wait=1)
            try:
                to("Favorites", DOWN, 3, 0.4)
            except Lost:
                to("Favorites", UP, 30, 0.3)
            key(OK, wait=3)
        time.sleep(1)
        for _i in range(6):
            f, _n = focus()
            if f and "Entertainment" in f.label:
                break
            key(DOWN, wait=0.8)
        a = snap("favorites-list")
        key(OK, wait=8)
        if not in_player():
            raise Lost("no channel opened from Favorites")
        leave_player()
        key(BACK, wait=2)
    else:
        for i in (0, 1):
            c = find(CH, low=0.5, high=0.8)[i]
            sh("input swipe %d %d %d %d 900" % (c.mid + c.mid))
            time.sleep(2)
            shot("sheet")
            tap(re.compile("Favorites"), wait=1)
            key(BACK, wait=1.5)
        fresh()
        tab("Live")
        if LOOK == "cinema":
            got = find("See all", low=0.2)
            got = got or (swipe_up() or find("See all"))
            snap("fav-row")
            tap(re.compile("^See all"), wait=3)
        else:
            tap(re.compile("Favorites"), wait=3, low=0.2)
        a = snap("favorites-list")
        c = find(CH, low=0.4, high=0.86)[-1]
        for _i in range(2):
            sh("input tap %d %d" % c.mid)
            time.sleep(3)
            if in_player():
                break
        time.sleep(3)
        leave_player()
    b = snap("favorites-after-channel")
    compare("Live TV's Favorites, a channel, Back", a, b)


@scenario("tabs-switch")
def _():
    live_list()
    a = snap("live-list")
    if TV:
        menu("Films")
        menu("Live")
    else:
        tab("Films")
        tab("Live")
    b = snap("live-after-films")
    compare("live list, Films, Live again", a, b)
    films_front()
    a = snap("films-front")
    if TV:
        menu("Series")
        menu("Films")
        if LOOK != "grid":
            key(DOWN, wait=1)
    else:
        tab("Series")
        tab("Films")
    compare("films page scrolled, Series, Films again", a, snap("films-after-series"))


@scenario("films-front-film")
def _():
    films_front()
    a = snap("films-front")
    if TV:
        key(OK, wait=4)
    else:
        open_poster()
    snap("film-page")
    key(BACK, wait=3)
    b = snap("films-after-film")
    compare("films page, a film, Back", a, b)


@scenario("films-collection", forms=("tv",), looks=("cinema", "classic"))
def _():
    # What opens a list from the Films page: a collection, "See all", a group's button. Back: the remote on it.
    menu("Films")
    key(DOWN, wait=1)
    keys(DOWN, 4, 0.8)
    keys(RIGHT, 3, 0.5)
    time.sleep(1.5)
    a = snap("collections")
    key(OK, wait=3)
    snap("a-collection")
    key(BACK, wait=2.5)
    compare("films page, a collection, Back", a, snap("collections-again"))
    # The menu with Back (the page stays where it is), then Settings.
    key(BACK, wait=1.5)
    menu("Settings")
    snap("in-settings")
    key(BACK, wait=2.5)
    compare("films page, Back to the menu, Settings, Back", a, snap("collections-after-settings"))
    keys(DOWN, 1, 0.8)
    key(UP, wait=0.8)
    f, _n = focus()
    if f and f.label.startswith("See all"):
        time.sleep(1)
        a = snap("row-see-all")
        key(OK, wait=3)
        snap("see-all")
        key(BACK, wait=2.5)
        compare("films page, a row's See all, Back", a, snap("row-again"))


@scenario("films-group-film")
def _():
    films_group()
    a = snap("films-group")
    if TV:
        key(OK, wait=4)
    else:
        open_poster()
    snap("film-page")
    key(BACK, wait=3)
    b = snap("group-after-film")
    compare("a group of films, a film, Back", a, b)
    settings_open()
    key(BACK, wait=2)
    if not TV:
        key(BACK, wait=2)
    compare("a group of films, Settings, Back", b, snap("group-after-settings"))


@scenario("film-more-like-this")
def _():
    films_front()
    if TV:
        key(OK, wait=4)
        a = snap("film-one")
        keys(DOWN, 5, 0.7)
        keys(RIGHT, 2, 0.5)
        time.sleep(1)
        snap("film-one-down")
        key(OK, wait=4)
    else:
        open_poster()
        a = snap("film-one")
        swipe_up(2)
        snap("film-one-down")
        got = find(re.compile(r"\(\d{4}\)"), low=0.3, high=0.9)
        x = got[-1]
        sh("input tap %d %d" % (x.mid[0], x.mid[1] - 60))
        time.sleep(4)
    snap("film-two")
    key(BACK, wait=3)
    b = snap("after-film-two")
    compare("a film, another from More like this, Back (to the first film?)", a, b)


@scenario("film-play")
def _():
    films_group()
    if TV:
        key(OK, wait=4)
    else:
        open_poster()
    a = snap("film-page")
    if TV:
        key(OK, wait=10)
    else:
        tap(re.compile("^(Play|Resume)"), wait=10)
    shot("film-playing")
    leave_player()
    b = snap("film-page-after-playing")
    compare("a film's page, playing it, Back", a, b)


@scenario("series-episode")
def _():
    if TV:
        menu("Series")
        key(DOWN, wait=1)
        if LOOK == "grid":
            keys(RIGHT, 1, 0.6)
        else:
            keys(DOWN, 3, 0.8)
        key(OK, wait=5)
        snap("series-page")
        to("^Season 1", DOWN, 6)
        key(RIGHT, wait=0.5)
        key(OK, wait=1.5)
        keys(DOWN, 4, 0.6)
        time.sleep(1)
        a = snap("season-two-episode")
        key(OK, wait=9)
    else:
        tab("Series")
        swipe_up(2)
        got = find(re.compile("^(Breaking Bad|The Office|Friends|Dark|Narcos|The Crown|Chernobyl|Sherlock|Bluey|Succession|Severance|The Bear|Fargo|Mindhunter|Ozark|Lupin)"), low=0.35, high=0.8)
        sh("input tap %d %d" % (got[0].mid[0], got[0].mid[1] - 60))
        time.sleep(5)
        tap("Season 2", wait=1.5, scroll=3)
        swipe_up(1)
        a = snap("season-two-episode")
        tap(re.compile("^Episode [3-7]"), wait=9)
    shot("episode-playing")
    leave_player()
    b = snap("after-episode")
    compare("season 2, an episode, Back", a, b)
    key(BACK, wait=3)
    snap("series-list-after")


@scenario("settings-inner")
def _():
    settings_open()
    a = snap("settings-list")
    if TV:
        to("^Sound & subtitles", DOWN, 6, 0.4) if False else None
        # The tiles: found by moving over them.
        for code in (RIGHT, RIGHT, RIGHT, DOWN, LEFT, LEFT, LEFT, DOWN, RIGHT):
            f, _n = focus()
            if f and f.label.startswith("Recordings & reminders"):
                break
            key(code, wait=0.5)
        a = snap("settings-tile")
        key(OK, wait=2)
        to("^Recordings", DOWN, 8)
        a2 = snap("settings-page-row")
        key(OK, wait=2.5)
        snap("recordings-from-settings")
        key(BACK, wait=2)
        compare("Settings > Recordings & reminders > Recordings, Back", a2, snap("back-from-recordings"))
        fresh()
        settings_open()
        for code in (RIGHT, RIGHT, RIGHT, DOWN, LEFT, LEFT, LEFT, DOWN, RIGHT):
            f, _n = focus()
            if f and f.label.startswith("Sound & subtitles"):
                break
            key(code, wait=0.5)
        a = snap("settings-tile")
        key(OK, wait=2)
        to("^Subtitle style|^Style", DOWN, 20)
        a2 = snap("sound-row")
        key(OK, wait=2.5)
        snap("subtitle-style")
        key(BACK, wait=2)
        compare("Settings > Sound, a page from its middle, Back", a2, snap("back-in-sound"))
        key(BACK, wait=2)
        compare("  and Back to Settings' first page", a, snap("back-in-settings"))
    else:
        tap("Recordings & reminders", wait=2, exact=True, scroll=2)
        swipe_up(1)
        a2 = snap("settings-page-row")
        tap("Recordings", wait=2.5, exact=True, low=0.15)
        snap("recordings-from-settings")
        key(BACK, wait=2)
        compare("Settings > Recordings & reminders > Recordings, Back", a2, snap("back-from-recordings"))
        fresh()
        settings_open()
        swipe_up(1)
        a = snap("settings-list-down")
        tap("Sound & subtitles", wait=2, exact=True, low=0.12) if find("Sound & subtitles", exact=True) else (swipe_down(1), tap("Sound & subtitles", wait=2, exact=True))
        for _i in range(6):
            if find(re.compile("^Subtitle style"), low=0.3, high=0.85):
                break
            swipe_up(1)
        a2 = snap("sound-row")
        tap(re.compile("^Subtitle style"), wait=2.5)
        snap("subtitle-style")
        key(BACK, wait=2)
        compare("Settings > Sound, a page from its middle, Back", a2, snap("back-in-sound"))
        key(BACK, wait=2)
        compare("  and Back to Settings' list", a, snap("back-in-settings"))
        # Another kind of page: a screen of its own (Prayer times), from the middle of a page.
        tap("Recordings & reminders", wait=2, exact=True, scroll=2)
        for _i in range(6):
            if find("Prayer times", low=0.2, high=0.88, exact=True):
                break
            swipe_up(1)
        a3 = snap("prayer-row")
        tap("Prayer times", wait=2.5, exact=True)
        snap("prayer-page")
        key(BACK, wait=2)
        compare("Settings > a page > Prayer times, Back", a3, snap("back-from-prayer"))


@scenario("search-film")
def _():
    if TV:
        menu("Search")
        snap("search-open")
        for _i in range(4):
            f, _n = focus()
            if f and f.cls.endswith("EditText"):
                break
            key(DOWN if _i else OK, wait=1)
        sh("input text matrix")
        time.sleep(4)
        if "mInputShown=true" in sh("dumpsys input_method | grep -m1 mInputShown"):
            key(BACK, wait=1.5)
        # (A text box lets a real remote's arrows go; adb's keys have no device, so Tab leaves it.)
        key(61, wait=0.9)
        for _i in range(6):
            f, _n = focus()
            if f and not f.cls.endswith("EditText") and "(" in f.label:
                break
            key(DOWN, wait=0.9)
        keys(RIGHT, 1, 0.5)
        a = snap("search-results")
        key(OK, wait=4)
        snap("found-page")
    else:
        tab("Home")
        tap("Search", wait=2, pick=-1)
        e = [x for x in dump()[1] if x.cls.endswith("EditText")]
        if e:
            sh("input tap %d %d" % e[0].mid)
        time.sleep(1.5)
        sh("input text kids")
        time.sleep(4)
        key(BACK, wait=1.5)
        swipe_up(1)
        a = snap("search-results")
        got = find(re.compile(r"\(\d{4}\)|^Kids \d|^(Bluey|Dark|Friends)"), low=0.3, high=0.9)
        x = got[-1]
        log("   opens", x.own)
        sh("input tap %d %d" % (x.mid[0], x.mid[1] - 60))
        time.sleep(6)
        snap("found-page")
        if in_player():
            leave_player()
            compare("search results, a channel, Back", a, snap("results-after"))
            return
    key(BACK, wait=3)
    compare("search results, a film, Back", a, snap("results-after"))


@scenario("phone-more", forms=("phone",))
def _():
    settings_open()
    tap("Look & start", wait=2, exact=True, scroll=1)
    got = None
    for _i in range(7):
        swipe_up(1)
        got = find(re.compile("^(Arrange|Order)"), low=0.12, high=0.85)
        if got:
            break
    a = snap("long-page-scrolled")
    if got:
        log("   opens", got[0].own)
        sh("input tap %d %d" % got[0].mid)
        time.sleep(3)
        snap("from-long-page")
        key(BACK, wait=2)
        compare("Settings > a long page scrolled down, a page, Back", a, snap("long-page-again"))
    key(BACK, wait=2)
    for row in ("Playlists",):
        swipe_up(1)
        a = snap("settings-list")
        tap(row, wait=3, exact=True, low=0.1)
        snap("from-settings")
        key(BACK, wait=2)
        compare("Settings > %s, Back" % row, a, snap("settings-again"))
    tab("More")
    a = snap("more")
    tap("Favorites & lists", wait=3, exact=True)
    snap("favorites-from-more")
    key(BACK, wait=2.5)
    compare("More, Favorites, Back", a, snap("more-again"))
    # A film from the search's results, scrolled down.
    tap("Search", wait=3, exact=True)
    sh("input text the")
    time.sleep(4)
    if "mInputShown=true" in sh("dumpsys input_method | grep -m1 mInputShown"):
        key(BACK, wait=1.5)
    swipe_up(2)
    a = snap("results-scrolled")
    got = find(re.compile(r"\(\d{4}\)"), low=0.3, high=0.8)
    log("   opens", got[0].own)
    sh("input tap %d %d" % (got[0].mid[0], got[0].mid[1] - 120))
    time.sleep(4)
    snap("found-film")
    key(BACK, wait=3)
    compare("search results scrolled, a film, Back", a, snap("results-scrolled-again"))


@scenario("guide")
def _():
    def open_guide():
        if TV:
            menu("TV guide")
        else:
            tab("More")
            tap("TV guide", wait=4, exact=True)
        time.sleep(4)
    open_guide()
    if TV:
        key(DOWN, wait=1)
        keys(DOWN, 8, 0.5)
    else:
        swipe_up(3)
    a = snap("guide")
    if TV:
        # OK shows it small above the guide, OK again full screen (a programme that isn't on now: its window first).
        for _i in range(3):
            key(OK, wait=4)
            if in_player():
                break
            if find("Watch live"):
                to("^Watch live", RIGHT, 5)
    else:
        c = find(re.compile("^(Entertainment|News|Kids|Movies|Drama|beIN|Sky|SSC|Eurosport)"), low=0.4, high=0.85)[0]
        for _i in range(3):
            sh("input tap %d %d" % c.mid)
            time.sleep(3.5)
            if in_player():
                break
    shot("guide-playing")
    if in_player():
        leave_player()
        compare("guide, a channel, Back", a, snap("guide-after-channel"))
        if TV:
            key(BACK, wait=2)
            compare("  and Back once more (the small picture)", a, snap("guide-after-mini"))
    else:
        log("!! the guide's channel didn't open full screen")
    fresh()
    open_guide()
    if TV:
        key(DOWN, wait=1)
        keys(DOWN, 8, 0.5)
    else:
        swipe_up(3)
    a = snap("guide")
    key(BACK, wait=2)
    snap("left-the-guide")
    if not TV:
        key(BACK, wait=1.5)
    open_guide()
    compare("guide, left and opened again", a, snap("guide-again"))


@scenario("guide-from-films")
def _():
    films_group()
    snap("films-group")
    if TV:
        menu("TV guide")
    else:
        tab("More")
        tap("TV guide", wait=4, exact=True)
    time.sleep(5)
    a = snap("guide-from-a-film-group")
    compare("a group of films, then the TV guide (does it show channels?)", a, a)


@scenario("home")
def _():
    if LOOK == "grid":
        return
    # Something to come back to on Home: a channel watched.
    live_list()
    if TV:
        key(OK, wait=8)
        leave_player()
        key(BACK, wait=1.5)
        menu("Home")
        key(DOWN, wait=1)
        keys(DOWN, 3 if LOOK == "cinema" else 2, 0.8)
        if LOOK == "cinema":
            keys(RIGHT, 3, 0.5)
        time.sleep(1)
        a = snap("home")
        key(OK, wait=7)
        shot("opened-from-home")
        if in_player():
            leave_player()
            b = snap("home-after")
            compare("home, a channel, Back", a, b)
            key(BACK, wait=2)
            b = snap("home-after-mini")
        else:
            key(BACK, wait=3)
            b = snap("home-after")
            compare("home, a title, Back", a, b)
        for again in (1, 1, 0):
            menu("Settings", steps=again > 0)
            shot("home-settings-open")
            key(BACK, wait=2)
            compare("home, Settings, Back", b, snap("home-after-settings"))
    else:
        tab("Home")
        swipe_up(3)
        a = snap("home")
        tab("More")
        key(BACK, wait=2)
        compare("home scrolled, More, Back", a, snap("home-after-more"))
        tab("Films")
        tab("Home")
        compare("home scrolled, Films, Home again", a, snap("home-after-films"))


@scenario("other-app")
def _():
    live_list()
    a = snap("live-list")
    key(3, wait=4)
    sh("am start -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(4)
    compare("live list, Android's Home, the app again", a, snap("after-other-app"))
    # Android closing the app in the background (memory), then coming back to it.
    key(3, wait=4)
    pid = sh("pidof " + PKG).strip()
    sh("am kill " + PKG)
    time.sleep(3)
    log("   process %s -> %s" % (pid, sh("pidof " + PKG).strip() or "gone"))
    sh("am start -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(16)
    compare("live list, closed by Android in the background, the app again", a, snap("after-killed"))


@scenario("player-killed")
def _():
    live_list()
    a = snap("live-list")
    if TV:
        key(OK, wait=8)
    else:
        c = find(CH, low=0.45, high=0.8)[0]
        for _i in range(2):
            sh("input tap %d %d" % c.mid)
            time.sleep(3)
            if in_player():
                break
        time.sleep(4)
    key(3, wait=5)
    sh("am kill " + PKG)
    time.sleep(3)
    log("   process:", sh("pidof " + PKG).strip() or "gone")
    sh("am start -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(16)
    shot("player-back")
    log("   in the player:", in_player())
    if in_player():
        leave_player()
        time.sleep(12)
    compare("a channel, closed by Android in the background, back to it, Back", a, snap("lists-after-killed-player"))


@scenario("theme-and-turn", forms=("phone",))
def _():
    live_list()
    a = snap("live-list")
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
    time.sleep(4)
    snap("on-its-side")
    sh("settings put system user_rotation 0")
    time.sleep(4)
    compare("live list, the phone turned and back", a, snap("upright-again"))
    sh("cmd uimode night yes")
    time.sleep(5)
    compare("live list, Android's dark theme switched", a, snap("after-dark-theme"))
    sh("cmd uimode night no")
    time.sleep(3)
    settings_open()
    tap("Sound & subtitles", wait=2, exact=True, scroll=2)
    swipe_up(2)
    a = snap("settings-page-down")
    sh("cmd uimode night yes")
    time.sleep(5)
    compare("a page of Settings scrolled, dark theme switched", a, snap("settings-after-dark"))
    sh("cmd uimode night no")


@scenario("update-from-more", forms=("phone",))
def _():
    live_list()
    a = snap("live-list")
    tab("More")
    m = snap("more")
    tap("Update playlist", wait=1.5, exact=True, scroll=1)
    compare("More, Update playlist (does More stay?)", m, snap("after-update-tapped"))
    time.sleep(14)
    compare("live list, the playlist updated", a, snap("after-update"))


@scenario("exit-and-open")
def _():
    live_list()
    a = snap("live-list")
    # Back until the app asks, then Exit.
    for i in range(6):
        if find(re.compile("Leave The Player|Exit"), dump()[1]):
            break
        key(BACK, wait=1.6)
    snap("asks-to-leave")
    log("   Backs before it asks:", i)
    try:
        if TV:
            to("^(Exit|Leave)", RIGHT, 3)
            key(OK, wait=3)
        else:
            tap(re.compile("^(Exit|Leave)$"), wait=3)
    except Lost as e:
        log("  ", e)
    sh("am start -W -n " + MAIN + " -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000")
    time.sleep(8)
    log("   in the player:", in_player())
    compare("closed with Exit and opened", a, snap("opened-again"))


@scenario("stremio")
def _():
    def open_it():
        if TV and LOOK != "grid":
            for _again in range(4):  # (Opened slowly, the remote can stay on the shade behind the list: open it again.)
                menu("Playlists")
                time.sleep(1)
                f, _n = focus()
                if f and f.x2 - f.x1 < W - 50:
                    break
                log("   the remote is on the shade behind the playlists")
                key(BACK, wait=1.5)
            to("^Stremio|\\| Stremio", DOWN, 6)
            shot("switcher")
            key(OK, wait=8)
        elif TV:
            menu("Settings")
            for code in (DOWN, DOWN, LEFT, LEFT, LEFT):
                f, _n = focus()
                if f and f.label.startswith("Add-ons"):
                    break
                key(code, wait=0.6)
            key(OK, wait=3)
            snap("add-ons-page")
            to("^(Open )?Stremio", DOWN, 6)
            key(OK, wait=8)
        else:
            tab("Home")
            tap("Test server", wait=2.5)
            tap("Stremio", wait=6)
    open_it()
    if TV:
        key(DOWN, wait=1)
        keys(DOWN, 2, 0.9)
        keys(RIGHT, 4, 0.5)
        time.sleep(1.5)
        a = snap("stremio-home")
        key(OK, wait=5)
    else:
        swipe_up(2)
        a = snap("stremio-home")
        got = find(re.compile("^(The Matrix|Heat|Inception|Interstellar|Gladiator|Alien|Breaking Bad|The Office|Friends|Dark|Narcos|Dune|Arrival|Up|Coco|Joker)$"), low=0.3, high=0.85)
        sh("input tap %d %d" % (got[0].mid[0], got[0].mid[1] - 60))
        time.sleep(5)
    t = snap("stremio-title")
    if TV:
        key(OK, wait=16)
        shot("stremio-playing")
        if in_player():
            leave_player()
            compare("a Stremio title, playing it, Back", t, snap("title-after-playing"))
    key(BACK, wait=3)
    compare("Stremio's Home, a title, Back", a, snap("stremio-home-after"))
    # A list opened whole.
    if TV:
        key(UP, wait=0.6)
        try:
            to("See all", RIGHT, 6)
        except Lost:
            to("See all", UP, 4)
        key(OK, wait=4)
        keys(DOWN, 4, 0.6)
        keys(RIGHT, 2, 0.5)
        a = snap("stremio-see-all")
        key(OK, wait=5)
    else:
        tap(re.compile("^See all"), wait=4)
        swipe_up(2)
        a = snap("stremio-see-all")
        got = [x for x in find(re.compile("^[A-Z]"), low=0.35, high=0.85) if x.x2 - x.x1 < W // 2]
        sh("input tap %d %d" % (got[0].mid[0], got[0].mid[1] - 60))
        time.sleep(5)
    snap("stremio-title-2")
    key(BACK, wait=3)
    compare("Stremio's See all, a title, Back", a, snap("see-all-after"))
    key(BACK, wait=3)
    compare("Stremio's See all, Back (to its row?)", a, snap("stremio-home-after-see-all"))


@scenario("more-pages", forms=("phone",))
def _():
    # A channel watched, so Recently watched is there; then the lists and pages opened from More.
    live_list()
    c = find(CH, low=0.45, high=0.8)[0]
    for _i in range(2):
        sh("input tap %d %d" % c.mid)
        time.sleep(3)
        if in_player():
            break
    time.sleep(3)
    leave_player()
    tab("More")
    a = snap("more")
    tap("Recently watched", wait=3, exact=True, scroll=1)
    snap("recent-from-more")
    key(BACK, wait=2.5)
    compare("More, Recently watched, Back", a, snap("back-in-more"))
    tap("Recordings", wait=3, exact=True, scroll=1)
    a = snap("recordings")
    tap("Recording settings", wait=3)
    snap("recording-settings")
    key(BACK, wait=2.5)
    compare("Recordings, Recording settings, Back", a, snap("back-in-recordings"))


@scenario("settings-pages")
def _():
    settings_open()
    if TV:
        for code in (RIGHT, RIGHT, RIGHT, DOWN, LEFT, LEFT, LEFT, DOWN, RIGHT, RIGHT):
            f, _n = focus()
            if f and f.label.startswith("Help and about"):
                break
            key(code, wait=0.5)
        key(OK, wait=2)
        to("^What's new", DOWN, 6)
        a = snap("about-row")
        key(OK, wait=2.5)
        snap("whats-new")
        key(BACK, wait=2.5)
        compare("Settings > Help and about > What's new, Back", a, snap("back-in-about"))
    else:
        tap("Help and about", wait=2, exact=True, scroll=2)
        a = snap("about")
        tap("What's new", wait=2.5, exact=True)
        snap("whats-new")
        key(BACK, wait=2.5)
        compare("Settings > Help and about > What's new, Back", a, snap("back-in-about"))
        key(BACK, wait=2)
        swipe_down(3)
        e = [x for x in dump()[1] if x.cls.endswith("EditText")]
        if not e:
            raise Lost("no search box in Settings")
        sh("input tap %d %d" % e[0].mid)
        time.sleep(1.5)
        sh("input text sub")
        time.sleep(1.5)
        if "mInputShown=true" in sh("dumpsys input_method | grep -m1 mInputShown"):
            key(BACK, wait=1.5)
        a = snap("settings-found")
        tap(re.compile("^in "), wait=4)
        snap("the-setting-found")
        key(BACK, wait=2.5)
        compare("Settings' search, a result, Back", a, snap("settings-found-again"))


@scenario("classic-groups", forms=("phone",), looks=("classic",))
def _():
    tab("Live")
    swipe_up(2)
    a = snap("groups")
    settings_open()
    key(BACK, wait=2)
    key(BACK, wait=2)
    compare("Classic's groups scrolled, Settings, Back", a, snap("groups-after-settings"))
    g = [x for x in find(re.compile(r"^[A-Z]"), low=0.45, high=0.8) if x.x1 < W // 2]
    log("   opens", g[1].own)
    sh("input tap %d %d" % g[1].mid)
    time.sleep(3)
    snap("a-group")
    key(BACK, wait=2.5)
    compare("Classic's groups scrolled, a group, Back", a, snap("groups-after-group"))


@scenario("home-see-all", looks=("cinema",))
def _():
    if TV:
        menu("Home")
        key(DOWN, wait=1)
        for _i in range(6):
            key(DOWN, wait=0.8)
            keys(RIGHT, 3, 0.5)
            key(UP, wait=1)
            f, _n = focus()
            if f and f.label.startswith("See all"):
                break
            key(DOWN, wait=0.8)
        else:
            raise Lost("no See all on Home")
        time.sleep(1)
        a = snap("home-row")
        key(OK, wait=3)
        keys(DOWN, 3, 0.8)
        keys(RIGHT, 2, 0.6)
        time.sleep(1)
        c = snap("home-see-all-list")
        key(OK, wait=5)
        shot("home-see-all-title")
        key(BACK, wait=2.5)
        compare("a row of Home, See all, a title, Back", c, snap("home-see-all-list-again"))
    else:
        tab("Home")
        for _i in range(6):
            if find(re.compile("^See all"), low=0.25, high=0.8):
                break
            swipe_up(1)
        a = snap("home-row")
        tap(re.compile("^See all"), wait=3, low=0.25, high=0.8)
    snap("see-all")
    key(BACK, wait=2.5)
    compare("a row of Home, See all, Back", a, snap("home-again"))


# ---------------------------------------------------------------- go

log("form %s, look %s, screen %dx%d" % (FORM, LOOK, W, H))
log(adb("install", "-r", "-g", APK, t=300).strip().splitlines()[-1:])
sh("pm grant %s android.permission.POST_NOTIFICATIONS" % PKG)
sh("settings put secure immersive_mode_confirmations confirmed; settings put global hide_error_dialogs 1; settings put system accelerometer_rotation 0")
adb("logcat", "-c")
log(sh("am start -W -n %s/.BenchSeedActivity --es server %s --es user u --es pass p --es look %s --es addons '%s/addon/lists %s/addon/links'" % (PKG, S, LOOK, S, S)).strip().replace("\n", " "))
time.sleep(40)
snap("start")
PART = int(os.environ.get("NAV_PART", "0"))
if PART:
    SCN = [x for x in SCN if x[0] in ("live-favorites", "phone-more")]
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
