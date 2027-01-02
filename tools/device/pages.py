#!/usr/bin/env python3
"""Tries what each page of the app is for, on an emulator, and says what didn't answer (12.0; the owner: "see if the rest of
the app works, on the phone and the TV").

  python3 pages.py phone|tablet|tv <apk> <out dir> [screens]     (screens: only several channels at once, 12.4)

walk.sh looks at how pages draw; this one does things and reads the screen after each (uiautomator): a page opened shows
what it should, Back returns, a group can be changed, a star stays. Each line of checks.txt is OK or FAILED, with the
picture's number. The provider is server.py's, made up.
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

FORM, APK, OUT = sys.argv[1:4]
PKG = "app.falak.player"
TV = FORM == "tv"
os.makedirs(OUT, exist_ok=True)
n = 0
failed = []


def adb(*a):
    return subprocess.run(["adb", *a], capture_output=True, text=True, errors="replace").stdout


def sh(cmd):
    return adb("shell", cmd)


def say(s):
    print(s, flush=True)
    with open(os.path.join(OUT, "checks.txt"), "a") as f:
        f.write(s + "\n")


def shot(name):
    global n
    n += 1
    with open(os.path.join(OUT, "%03d-%s.png" % (n, name)), "wb") as f:
        f.write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)


def nodes():
    """(words, x, y, focused, class) of everything on the screen."""
    for _ in range(4):
        r = adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        if "dumped" in r:
            try:
                out = []
                for e in ET.fromstring(adb("shell", "cat", "/sdcard/ui.xml")).iter("node"):
                    b = list(map(int, re.findall(r"-?\d+", e.get("bounds", ""))))
                    if len(b) == 4 and b[2] > b[0] and b[3] > b[1]:
                        words = " ".join(w for w in (e.get("text", ""), e.get("content-desc", "")) if w)
                        out.append((words, (b[0] + b[2]) // 2, (b[1] + b[3]) // 2, e.get("focused") == "true", e.get("class", ""), b))
                # (The emulator's own home screen or services slow to answer: their window over the app is sent away.)
                slow = [x for x in out if "isn't responding" in x[0] and "The Player" not in x[0]]
                close = [x for x in out if x[0] in ("Close app", "Wait")]
                if slow and close:
                    say("        (%s)" % slow[0][0])
                    sh("input tap %d %d" % (close[0][1], close[0][2]))
                    time.sleep(2)
                    continue
                return out
            except ET.ParseError:
                pass
        time.sleep(1)
    return []


def words():
    return " | ".join(w[0] for w in nodes() if w[0])


def key(*ks, wait=0.5):
    for k in ks:
        sh("input keyevent KEYCODE_" + k)
        time.sleep(wait)


def find(label, ns=None):
    ns = nodes() if ns is None else ns
    exact = [x for x in ns if x[0] == label]
    return (exact or [x for x in ns if label.lower() in x[0].lower()] or [None])[0]


def tap(label, wait=2.0, hold=False):
    x = find(label)
    if x is None:
        say("        (nothing called %r to press)" % label)
        return False
    sh("input swipe %d %d %d %d 900" % (x[1], x[2], x[1], x[2]) if hold else "input tap %d %d" % (x[1], x[2]))
    time.sleep(wait)
    return True


def focused():
    """The words of what the remote is on (its own, else those inside it)."""
    ns = nodes()
    on = [x for x in ns if x[3]]
    if not on:
        return ""
    b = on[-1][5]
    inside = [x[0] for x in ns if x[0] and x[5][0] >= b[0] and x[5][1] >= b[1] and x[5][2] <= b[2] and x[5][3] <= b[3]]
    return " ".join(inside)


def remote_to(label, way, most=12):
    """TV: the remote moved one way until it is on something with these words."""
    for _ in range(most + 1):
        if label.lower() in focused().lower():
            return True
        key(way, wait=0.35)
    return False


def press(label, way="DPAD_DOWN", most=12, wait=2.0):
    """The same for a hand and a remote."""
    if not TV:
        return tap(label, wait)
    if not remote_to(label, way, most):
        say("        (the remote didn't reach %r)" % label)
        return False
    key("DPAD_CENTER", wait=wait)
    return True


def check(what, *wanted, no=(), name=None, tries=3):
    """Everything in [wanted] is on the screen (each may be 'a / b': either), nothing of [no]."""
    for t in range(tries):
        w = words()
        lost = [x for x in wanted if not any(p.lower() in w.lower() for p in x.split(" / "))]
        extra = [x for x in no if x.lower() in w.lower()]
        if not lost and not extra:
            break
        time.sleep(1.5)
    shot(name or re.sub(r"[^a-z0-9]+", "-", what.lower()).strip("-")[:50])
    ok = not lost and not extra and alive()
    say("%-7s %03d %s%s" % ("OK" if ok else "FAILED", n, what, "" if ok else "  [missing: %s; unwanted: %s; on screen: %s]" % (lost, extra, w[:400])))
    if not ok:
        failed.append(what)
    return ok


def alive():
    if sh("pidof " + PKG).strip():
        return True
    say("!! the app is not running")
    return False


def front():
    m = re.search(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[:=].*?(app\.falak\.player/[\w.]+)", sh("dumpsys activity activities"))
    return m.group(1) if m else "another app"


def playing(what, name=None, wait=8):
    time.sleep(wait)
    shot(name or re.sub(r"[^a-z0-9]+", "-", what.lower())[:50])
    ok = "PlayerActivity" in front()
    say("%-7s %03d %s%s" % ("OK" if ok else "FAILED", n, what, "" if ok else "  [in front: %s]" % front()))
    if not ok:
        failed.append(what)
    return ok


def go(where, wait=4.0):
    """A page of the app, as a notification opens it."""
    sh("am start -n %s/.ui.MainActivity -f 0x14000000 --es open %s" % (PKG, where))
    time.sleep(wait)


def channel(i):
    sh("am start -n %s/.ui.MainActivity --es app.falak.player.PLAY_CHANNEL 'bench|l%d'" % (PKG, i))


def seed(look):
    adb("uninstall", PKG)
    say(adb("install", "-r", "-g", APK).strip().splitlines()[-1])
    sh("settings put secure immersive_mode_confirmations confirmed")
    sh("am start -W -n %s/.BenchSeedActivity --es server http://10.0.2.2:8080 --es user u --es pass p --es look %s" % (PKG, look))
    time.sleep(45)


def look(name):
    """Another look, the app opened afresh (a running one only comes to the front)."""
    time.sleep(2)
    sh("am force-stop " + PKG)
    sh("am start -W -n %s/.BenchSeedActivity --es look %s" % (PKG, name))
    time.sleep(25)
    shot("look-" + name)


def back(times=1, wait=1.5):
    key(*["BACK"] * times, wait=wait)


def guide(look):
    """The TV guide: a channel opened small, another group picked with it open, and again after full screen."""
    go("GUIDE", 6)
    check("%s: the guide opens on every channel" % look, "TV Guide", "All channels", "Today")
    if TV:
        key("DPAD_DOWN", "DPAD_DOWN"); time.sleep(1)
        shot("guide-remote-in-rows"); say("        remote on: " + focused()[:80])
        key("DPAD_CENTER", wait=4)
        check("%s: a channel plays small, the groups still there" % look, "All channels", "Press OK again / Tap again")
        if not remote_to("zzz", "DPAD_LEFT", 0):
            for _ in range(6):
                if "Choose a group" in words():
                    break
                key("DPAD_LEFT")
        check("%s: Left past the channel's name opens the groups" % look, "Choose a group")
        shot("guide-groups"); say("        remote on: " + focused()[:80])
        remote_to("| Sport", "DPAD_DOWN"); say("        picked: " + focused()[:80])
        key("DPAD_CENTER", wait=4)
        check("%s: the group picked shows, the channel still plays small" % look, "TV Guide", "Press OK again / Tap again", no=("Choose a group", "All channels"))
        say("        remote on: " + focused()[:80])
        key("DPAD_CENTER", wait=4); key("DPAD_CENTER", wait=1)
        playing("%s: full screen from the guide" % look)
        back(2, 2); time.sleep(2)
        check("%s: back in the guide, the groups there" % look, "TV Guide", "▾", "Today")
        say("        remote on: " + focused()[:80])
        for _ in range(6):
            if "Choose a group" in words():
                break
            key("DPAD_LEFT")
        check("%s: another group can be chosen again" % look, "Choose a group", "Every group / All channels")
        back()
    else:
        tap("Entertainment 1", 4)
        check("%s: a channel plays small, the groups still there" % look, "All channels", "Tap again / Watch")
        tap("▾", 2)
        check("%s: the groups open over it" % look, "Choose a group")
        x = [w for w in nodes() if re.search(r"Sport|News|Kids|Music|Movies", w[0]) and w[2] > 500]
        if x:
            say("        picking " + x[0][0]); sh("input tap %d %d" % (x[0][1], x[0][2])); time.sleep(3)
        check("%s: the group picked shows" % look, "TV Guide", "▾", no=("Choose a group", "All channels"))
        tap("▾", 2)
        check("%s: another group can be chosen again" % look, "Choose a group")
        back()
    back(2)


def remote():
    """What a remote does: Live TV's groups and a group's channels, the group finder, a film and a series, the pages of groups."""
    go("LIVE", 5); shot("tv-live"); key("DPAD_DOWN"); say("        remote on: " + focused()[:80])
    key("DPAD_CENTER", wait=4); shot("tv-live-2"); say("        remote on: " + focused()[:80])
    go("MOVIES", 5); key("DPAD_DOWN", wait=1); say("        remote on: " + focused()[:80]); key("DPAD_CENTER", wait=5); shot("tv-film")
    back(2, 2)
    go("SERIES", 5); key("DPAD_DOWN", wait=1); key("DPAD_CENTER", wait=5); shot("tv-series")
    back(2, 2)
    go("SETTINGS:FAMILY:", 3); remote_to("group", "DPAD_DOWN"); say("        remote on: " + focused()[:80]); shot("tv-family")
    go("RECORDINGS", 3); shot("tv-recordings"); go("FAVORITES", 3); shot("tv-favorites"); go("RECENT", 3); shot("tv-recent")
    look("cinema")
    go("LIVE", 5); shot("tv-cinema-live")
    if remote_to("Find a group", "DPAD_DOWN", 4) or remote_to("Find a group", "DPAD_RIGHT", 4):
        key("DPAD_CENTER", wait=3); check("cinema: Find a group, no keyboard over it", "Choose a group", "Edit groups"); say("        remote on: " + focused()[:80])
        remote_to("Edit groups", "DPAD_DOWN", 30); key("DPAD_CENTER", wait=3); check("Edit groups", "hidden / Hide")
        for _ in range(6):
            key("DPAD_DOWN")
        shot("tv-edit-groups-down"); say("        remote on: " + focused()[:80])


def everything():
    first = "classic" if TV else "cinema"
    seed(first)
    check("the lists open", "Watch / Play / Up next / Continue / Favorite / Top 10")
    for where, want in (
        ("LIVE", "Entertainment / All channels / groups"), ("MOVIES", "All films / Top 10 / film"), ("SERIES", "All series / series"),
        ("SPORTS", "Live now / Later today / Football / match"), ("RECORDINGS", "Recordings"), ("DOWNLOADS", "Downloads"),
        ("NOTICES", "What's new"), ("SETTINGS", "Look & start"),
    ):
        go(where)
        check("%s opens" % where, want)
        if where not in ("LIVE", "MOVIES", "SERIES"):
            back()
            time.sleep(1.5)
            shot("back-from-" + where.lower())
            ok = "MainActivity" in front()
            say("%-7s %03d Back from %s stays in the app" % ("OK" if ok else "FAILED", n, where))
            if not ok:
                failed.append("Back from " + where)
    for page, want in (
        ("APPEARANCE", "Theme"), ("PLAYBACK", "Picture size"), ("SOUND", "Subtitle"), ("PLAYLISTS", "guide"), ("RECORDINGS", "Record"),
        ("FAMILY", "Profile"), ("DEVICES", "backup"), ("ABOUT", "What's wrong"), ("MY_PLAYLISTS", "Test server"), ("ADDONS", "Add-on / add-on"),
        ("SUBTITLE_STYLE", "Size / size"), ("REMINDERS", "Reminder / reminder"), ("CONNECTION", "Check the connection"), ("PLAYER_BUTTONS", "When there are some to choose"),
    ):
        go("SETTINGS:%s:" % page, 3)
        check("Settings page %s" % page, want)
    guide(first)
    if TV:
        for other in ("cinema", "grid"):
            look(other)
            guide(other)
        look("classic")
    player()
    # (screens() has a run of its own: after player() the last channels' row stands where it presses.)
    remote() if TV else hand()
    tidy()


def player():
    """A channel: each panel of the player opens and closes, a star, a recording."""
    channel(5)
    playing("a channel plays", wait=12)
    if not TV:
        # (By their places: the controls are gone before uiautomator has read them.)
        w = list(map(int, re.findall(r"\d+", sh("wm size"))[-2:]))
        wide = max(w) if "landscape" in FORM or FORM == "tablet" else min(w)
        tall = min(w) if wide == max(w) else max(w)

        spots = ({"channels": (.157, .957), "subtitles": (.196, .957), "record": (.235, .957), "star": (.714, .957)} if FORM == "tablet"
                 else {"channels": (.075, .965), "subtitles": (.185, .965), "record": (.295, .965), "star": (.4525, .0877)})

        def button(name):
            time.sleep(7)  # (the controls from the last one gone: the first tap brings them)
            sh("input tap %d %d; sleep 0.8; input tap %d %d" % (wide // 2, tall // 3, spots[name][0] * wide, spots[name][1] * tall))
            time.sleep(2)
        button("subtitles"); check("player: Subtitles opens its panel", "Subtitle"); back()
        button("channels"); check("player: Channels opens the list", "Entertainment 2"); back()
        button("star"); shot("player-star")
        button("record"); check("player: Record asks for how long", "For 1 hour")
        if tap("For 1 hour", 6):
            shot("player-recording"); time.sleep(15); button("record"); shot("player-record-again"); tap("Stop recording", 4); shot("player-record-stopped")
        for _ in range(3):
            if "PlayerActivity" not in front():
                break
            back(1, 2)
    else:
        key("DPAD_CENTER", wait=1.5); shot("player-controls"); time.sleep(6)  # (they hide by themselves: a Back sent just after would leave the player)
        key("DPAD_LEFT", wait=2); check("player: Left opens the channel list", "Entertainment"); key("BACK", wait=1.5)
        key("CHANNEL_UP", wait=14); key("DPAD_RIGHT", wait=2); shot("player-last-channels")
        key("DPAD_LEFT", wait=0.3); key("BACK", wait=1.5)  # (the controls hide by themselves while the picture is taken)
        playing("the player is still open", wait=1)
        # Record: the third button after Pause (channels, subtitles, record).
        key("DPAD_CENTER", wait=1); key("DPAD_RIGHT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_CENTER", wait=0.4); time.sleep(1.5)
        shot("player-record"); key("DPAD_CENTER", wait=12); shot("player-recording")
        back(3, 2)
    time.sleep(2)
    say("        in front after Back: " + front())
    if TV:
        back()


def screens():
    """(12.4) Two channels, one in the corner of the other: both pictures seen, swapped, moved, saved, opened again; then four."""
    w = list(map(int, re.findall(r"\d+", sh("wm size"))[-2:]))
    wide, tall = (max(w), min(w)) if FORM == "tablet" else (min(w), max(w))

    def two_button():
        if TV:
            time.sleep(5)
            key("DPAD_CENTER", wait=1); key("DPAD_RIGHT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_RIGHT", "DPAD_CENTER", wait=0.4)
        else:
            time.sleep(7)
            x, y = (.274, .957) if FORM == "tablet" else (.405, .965)
            sh("input tap %d %d; sleep 0.8; input tap %d %d" % (wide // 2, tall // 3, x * wide, y * tall))
        time.sleep(3)

    def one_more(down, name):
        if TV:
            key(*["DPAD_DOWN"] * down, wait=0.5); key("DPAD_CENTER", wait=9)
        else:
            tap(name, 9)

    channel(6)
    playing("screens: the first channel", wait=14)
    words()  # (the emulator's own "isn't responding" window goes)
    two_button(); shot("screens-pick")
    one_more(1, "Entertainment 3")
    playing("screens: two channels", wait=1)
    if FORM == "phone":
        sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(5)
        playing("screens: the phone on its side", wait=1)
    if TV:
        key("DPAD_CENTER", wait=2); check("screens: OK opens what can be done", "Swap the two pictures", "Save these screens")
        key("DPAD_CENTER", wait=4); playing("screens: swapped", wait=1)
        time.sleep(8); shot("screens-swapped-names-gone")
        key("DPAD_RIGHT", wait=2); shot("screens-small-heard")
        key("DPAD_UP", wait=8); shot("screens-small-zapped")
        key("DPAD_CENTER", wait=2); press("Layout"); check("screens: the layouts", "Side by side", "Top left")
        press("Top left"); shot("screens-top-left")
        press("Side by side", "DPAD_UP"); shot("screens-side"); press("Corner"); back()
        press("Save these screens"); check("screens: names to save under", "Matches"); press("Matches")
        shot("screens-saved"); time.sleep(6)
    else:
        sh("input tap %d %d" % (max(wide, tall) // 4, min(wide, tall) // 2)); time.sleep(1)
        tap("Layout", 2); check("screens: the layouts", "Side by side", "Corner"); tap("Corner", 2); shot("screens-corner-panel")
        back(); time.sleep(2); playing("screens: the corner", wait=1)
        sw, sh_ = max(wide, tall), min(wide, tall)
        adb("shell", "input swipe %d %d %d %d 700" % (sw * .88, sh_ * .24, sw * .12, sh_ * .8)); time.sleep(1.5); shot("screens-dragged")
        adb("shell", "input tap %d %d; input tap %d %d" % ((sw * .14, sh_ * .78) * 2)); time.sleep(4); shot("screens-double-tapped")
    key("BACK", wait=5)
    playing("screens: Back is one screen", wait=1)
    if TV:
        back(1, 2); channel(6); time.sleep(12)
        two_button(); check("screens: the set saved is there", "Matches", "Remove saved screens")
        key("DPAD_CENTER", wait=11); playing("screens: the set opened", wait=1)
        for i in (3, 2):
            key("DPAD_CENTER", wait=2); press("Add a screen", wait=3); one_more(i, "")
        playing("screens: four", wait=2)
        key("DPAD_CENTER", wait=2); press("Layout"); press("One big"); back(2, 1); playing("screens: one big", wait=3)
        key("DPAD_RIGHT", "DPAD_DOWN", wait=1); key("DPAD_CENTER", wait=2); press("Make this one"); playing("screens: another one big", wait=4)
        key("BACK", wait=6); playing("screens: and one again", wait=1)
    else:
        sh("settings put system user_rotation 0")
    for _ in range(3):
        if "PlayerActivity" not in front():
            break
        back(1, 2)


def tidy():
    """(12.5) The matches written in channels' names, and the recordings picked and deleted together."""
    go("SPORTS", 8)
    check("Sports has the match only a channel's name says", "Stonebridge")
    if not TV:
        # (The first tap picks it, the second opens it; the one picked already opens at once.)
        tap("Stonebridge", 3)
        if "PlayerActivity" in front() or (check("sports: picked, it can be watched", "Watch") and tap("Watch", 0)):
            playing("sports: the channel named after it plays", wait=12); back(1, 2)
    go("RECORDINGS", 4); shot("recordings-before")
    if find("Stop"):
        # (A remote: down to "Watch from the start", Stop is beside it.)
        if TV:
            remote_to("Watch from the start", "DPAD_DOWN", 6); press("Stop", "DPAD_RIGHT", 2, 5)
        else:
            tap("Stop", 5)
    check("the recording made is listed", "Entertainment / Programme", "Select")
    if TV:
        key("DPAD_UP")
        if remote_to("Select", "DPAD_RIGHT", 6):
            key("DPAD_CENTER", wait=2)
        say("        remote on: " + focused()[:80]); key("DPAD_CENTER", wait=1)
        check("recordings: one picked by OK", "Delete 1", "Done"); key("DPAD_UP"); remote_to("Delete 1", "DPAD_RIGHT", 4)
        key("DPAD_CENTER", wait=2); check("recordings: asked before deleting", "Delete 1 recording"); shot("recordings-delete")
        press("Delete", "DPAD_RIGHT", 3, 4)
    else:
        tap("Select", 2); tap("Select all", 2); check("recordings: all picked", "Delete", "Done"); tap("Delete", 2)
        check("recordings: asked before deleting", "recording", "Keep"); x = [q for q in nodes() if q[0] == "Delete"]
        if x:
            sh("input tap %d %d" % (x[-1][1], x[-1][2])); time.sleep(4)
    check("recordings: deleted, the page out of picking", "Recordings", no=("Delete 1",))


def hand():
    """What a finger does: a film saved and played, a series' episode, a group of each kind, a long press, the search."""
    go("MOVIES")
    x = [q for q in nodes() if q[4].endswith("EditText")]
    if not x:
        tap("Search", 2); x = [q for q in nodes() if q[4].endswith("EditText")]
    if x:
        sh("input tap %d %d" % (x[0][1], x[0][2])); time.sleep(1)
    sh("input text matrix"); time.sleep(4); check("search finds a film", "Matrix")
    back(); tap("The Matrix", 5); check("a film's page", "Play / Resume")
    if find("My list"):
        tap("My list"); shot("film-my-list")
    tap("Download", 4); shot("film-download")
    if not (tap("Play", 0) or tap("Resume", 0)):
        failed.append("a film's Play")
    playing("a film plays", wait=14); back(2, 2); shot("after-film"); back()
    go("DOWNLOADS"); shot("downloads-now")
    go("SERIES"); shot("series"); tap("Episodes", 6)
    check("a series' page", "Season 1 / Episode 1")
    if tap("Play", 0) or tap("Episode 1", 0):
        playing("an episode plays", wait=14); back(2, 2)
    back()
    go("LIVE"); shot("live"); tap("All channels", 4); check("every channel listed", "Entertainment 1")
    tap("Entertainment 2", 3, hold=True); check("a long press on a channel opens its window", "Favorites / list / Hide / Edit"); back()
    tap("▾", 2) or tap("Find a group", 2); check("Live TV's groups open", "Choose a group / Every group / Favorites"); back()
    go("LIVE"); go("FAVORITES"); check("the channel starred is in Favorites", "Entertainment 1")
    go("HOME"); shot("home-at-the-end")


if "screens" in sys.argv[4:]:
    seed("cinema")
    screens()
else:
    everything()
crash = adb("logcat", "-b", "crash", "-d")
open(os.path.join(OUT, "crash.txt"), "w").write(crash)
log = adb("logcat", "-d")
open(os.path.join(OUT, "logcat.txt"), "w").write(log)
say("")
say("form %s: %d checks failed%s" % (FORM, len(failed), "" if not failed else ": " + "; ".join(failed)))
say("crashes: %d, not responding: %d" % (crash.count("FATAL EXCEPTION"), log.count("ANR in " + PKG)))
