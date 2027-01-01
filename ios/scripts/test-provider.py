#!/usr/bin/env python3
"""A small made-up provider for the checks on GitHub: one live channel sent at the speed it plays, with no head
start, for ONE connection at a time (the next is refused until a second after the last one closed, as a subscription
of one connection does), and a film with subtitles inside it. Every request is written to provider.log."""
import datetime, http.server, json, os, re, sys, threading, time

from captions_ts import captions
from teletext_ts import crc, teletext

HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "testmedia")
LIVE = open(os.path.join(HERE, "live.ts"), "rb").read()
# The second and fourth channels carry Arabic and English subtitles, as satellite channels do.
SUBS = open(os.path.join(HERE, "live-subs.ts"), "rb").read()
# The sixth has them as a teletext page.
TEXT = teletext(SUBS)
# The fifth has closed captions, hidden in its picture.
HIDDEN = captions(SUBS)


def later(src, seconds, kind):
    """Lists its Arabic subtitles only after a while, as when a programme with some begins, and as this kind."""
    d, P = bytearray(src), 188
    for i in range(0, len(d), P):
        if (d[i + 1] & 0x1F) << 8 | d[i + 2] != 0x1000 or not d[i + 1] & 0x40:
            continue
        s = i + 5 + d[i + 4]
        n = (d[s + 1] & 15) << 8 | d[s + 2]
        k, end, streams = s + 12 + ((d[s + 10] & 15) << 8 | d[s + 11]), s + 3 + n - 4, b""
        head = bytes(d[s:k])
        while k < end:
            m = 5 + ((d[k + 3] & 15) << 8 | d[k + 4])
            one = bytearray(d[k:k + m])
            q = one.find(b"\x59", 5) if one[0] == 6 and b"ara" in one else -1
            if q >= 0: one[q + 5] = kind
            if q < 0 or i >= len(d) * seconds / 120: streams += bytes(one)
            k += m
        new = bytearray(head + streams)
        new[1], new[2] = new[1] & 0xF0 | (len(new) + 1) >> 8, (len(new) + 1) & 255
        new[5] = new[5] & 0xC1 | (4 if i < len(d) * seconds / 120 else 6)
        new += crc(bytes(new))
        d[s:i + P] = new + b"\xFF" * (i + P - s - len(new))
    return bytes(d)


# The seventh's Arabic is of a kind VLC has no name for, and the eighth's begins later.
NAMELESS, LATER = later(SUBS, 0, 0x15), later(SUBS, 20, 0x10)
FILMS = {".mkv": (open(os.path.join(HERE, "film.mkv"), "rb").read(), "video/x-matroska"),
         ".mp4": (open(os.path.join(HERE, "film.mp4"), "rb").read(), "video/mp4")}
SECONDS = 120.0
# As real providers do, or not: seconds of the channel sent at once at the start, how long an answer takes, and how long
# a closed connection still counts.
BURST, DELAY, HOLD = (float(os.environ.get(k, d)) for k, d in (("BURST", 0.1), ("DELAY", 0.25), ("HOLD", 1.0)))
T0 = time.time()
lock = threading.Lock()
busy = False
free_at = 0.0


count = {"guide": 0, "refused": 0}
cut_until = 0.0
full = False
no_films = False
cut_film = False
# Links given by the MAC portal: each opens one time.
links = {}


def day(t):
    return datetime.datetime.fromtimestamp(t, datetime.timezone.utc).strftime("%Y%m%d%H%M%S +0000")


def guide():
    """Hour-long programmes from six hours ago to a day ahead."""
    now = int(time.time()) // 3600 * 3600
    out = ['<?xml version="1.0" encoding="UTF-8"?><tv>']
    for c in range(1, 9):
        out.append(f'<channel id="t{c}.test"><display-name>Test {c}</display-name></channel>')
    for c in range(1, 9):
        for h in range(-6, 24):
            a = now + h * 3600
            # A match on now on two channels, and one later on one of them.
            match = "LIVE: Harbour v Riverside" if c > 6 and h == 0 else "Westbrook v Lakeside" if c == 7 and h == 3 else f"Programme {c}-{h}"
            out.append(f'<programme start="{day(a)}" stop="{day(a + 3600)}" channel="t{c}.test"><title>{match}</title><desc>About it.</desc></programme>')
    out.append("</tv>")
    return "".join(out).encode()


NAMES = ["One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight"]


def api(q):
    """What an Xtream provider's player_api.php answers."""
    a = re.search(r"action=(\w+)", q)
    a = a.group(1) if a else ""
    if a == "get_live_categories":
        return [{"category_id": "1", "category_name": "UK | Tests"}, {"category_id": "2", "category_name": "UK | Sports"}]
    if a == "get_live_streams":
        return [{"num": i, "name": f"Test {n}", "stream_id": i, "stream_icon": "", "epg_channel_id": f"t{i}.test",
                 "category_id": "1" if i < 5 else "2", "tv_archive": 0} for i, n in enumerate(NAMES, 1)]
    if a == "get_vod_categories":
        return [{"category_id": "11", "category_name": "Films"}]
    if a == "get_vod_streams":
        return [{"num": i, "name": f"Film {i} (2024)", "stream_id": 100 + i, "stream_icon": "", "rating": f"{5 + i % 5}.{i % 10}",
                 "added": str(1_760_000_000 + i * 86400), "category_id": "11", "container_extension": "mkv"} for i in range(1, 31)]
    if a == "get_series_categories":
        return [{"category_id": "21", "category_name": "Films"}]
    if a == "get_series":
        return [{"num": i, "name": f"Show {i}", "series_id": 200 + i, "cover": "", "category_id": "21", "last_modified": "1760000000"} for i in range(1, 4)]
    if a == "get_series_info":
        return {"info": {"name": "Show", "plot": "A story."}, "seasons": [],
                "episodes": {str(n): [{"id": str(1000 + n * 10 + e), "episode_num": e, "title": f"Show S0{n}E0{e}", "container_extension": "mkv", "season": n, "info": {}}
                                      for e in range(1, 4)] for n in (1, 2)}}
    if a == "get_vod_info":
        return {"info": {"plot": "Two strangers.", "cast": "Someone", "releasedate": "2024-01-01"}, "movie_data": {}}
    if a == "get_short_epg":
        return {"epg_listings": []}
    if a:
        return []
    return {"user_info": {"auth": 1, "status": "Active", "exp_date": str(int(time.time()) + 90 * 86400), "active_cons": "1" if full else "0",
                          "max_connections": "1"}, "server_info": {"timezone": "UTC", "url": "127.0.0.1", "port": "8090"}}


def portal(q):
    """A MAC portal (Stalker): its answers under "js"."""
    a = re.search(r"action=(\w+)", q)
    a = a.group(1) if a else ""
    kind = "vod" if "type=vod" in q else "series" if "type=series" in q else "itv"
    if a == "handshake":
        return {"token": "TOKEN"}
    if a == "get_profile":
        return {"id": "1"}
    if a == "get_main_info":
        return {"mac": "00:1A:79:12:34:56", "phone": time.strftime("%B %d, %Y, 11:59 pm", time.gmtime(time.time() + 40 * 86400))}
    if a == "get_genres":
        return [{"id": "*", "title": "All"}, {"id": "1", "title": "Box"}]
    if a == "get_all_channels":
        return {"data": [{"id": str(i), "name": f"Box {n}", "tv_genre_id": "1", "cmd": f"ffmpeg http://localhost/ch/{i}_", "logo": ""}
                         for i, n in enumerate(NAMES[:3], 1)]}
    if a == "get_categories":
        return [{"id": "5", "title": "Box films"}] if kind == "vod" else []
    if a == "get_ordered_list":
        return {"total_items": 1, "max_page_items": 14, "data": [{"id": "30", "name": "A Box Film", "cmd": "ffmpeg http://localhost/media/30.mkv", "year": "2021"}] if kind == "vod" else []}
    if a == "create_link":
        if kind == "vod":
            return {"cmd": "ffmpeg http://127.0.0.1:8090/movie/box/box/30.mkv"}
        n = os.urandom(6).hex()
        links[n] = True
        return {"cmd": f"ffmpeg http://127.0.0.1:8090/live/box/{n}/1.ts"}
    return {}


def log(*a):
    print(f"{time.time() - T0:8.2f}", *a, flush=True)


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.0"

    def log_message(self, *a):
        pass

    def answer(self, data, kind="application/json"):
        self.send_response(200)
        self.send_header("Content-Type", kind)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        global busy, free_at, cut_until, full, no_films, cut_film
        if self.path.startswith("/admin/"):
            what, _, arg = self.path[7:].partition("?")
            log("ADMIN", what, arg)
            if what == "cut":
                cut_until = time.time() + float(arg.split("=")[-1])
            elif what == "full":
                full = arg == "on"
            elif what == "nofilms":
                no_films = arg == "on"
            elif what == "cutfilm":
                cut_film = arg == "on"
            self.answer(str(count.get(arg, "")).encode(), "text/plain")
            return
        if self.path.startswith("/player_api.php"):
            log("API", self.path.partition("password=")[2][:60])
            if no_films and "action=get_vod_streams" in self.path:
                self.send_response(504)
                self.end_headers()
                return
            self.answer(json.dumps(api(self.path)).encode())
            return
        if self.path.startswith("/portal.php"):
            log("PORTAL", re.sub(r"&(ver|metrics|sn|device_id2?|signature|hw_version_2)=[^&]*", "", self.path)[12:120])
            # As a real one: the MAC in the cookie, and after the handshake its token.
            known = "mac=00%3A1A%3A79%3A12%3A34%3A56" in self.headers.get("Cookie", "")
            if not known or ("action=handshake" not in self.path and self.headers.get("Authorization") != "Bearer TOKEN"):
                log("PORTAL refused", self.headers.get("Cookie", "")[:60])
                self.answer(b"Authorization failed.", "text/plain")
                return
            self.answer(json.dumps({"js": portal(self.path)}).encode())
            return
        if self.path.startswith("/xmltv.php"):
            count["guide"] += 1
            log("GUIDE")
            self.answer(guide(), "application/xml")
            return
        agent = self.headers.get("User-Agent", "")[:40]
        if (self.path.startswith("/live/") and self.path.endswith(".ts")) or re.fullmatch(r"/u/p/\d+", self.path):
            with lock:
                ok = not busy and time.time() >= free_at and time.time() >= cut_until and not full
                box = re.match(r"/live/box/(\w+)/", self.path)
                if box:
                    ok = ok and links.pop(box.group(1), False)
                if ok:
                    busy = True
            log("LIVE", "200" if ok else "403 (one connection only)", self.path, agent)
            if not ok:
                count["refused"] += 1
                self.send_response(403)
                self.end_headers()
                return
            try:
                time.sleep(DELAY)  # a provider far away
                self.send_response(200)
                self.send_header("Content-Type", "video/mp2t")
                self.end_headers()
                data = SUBS if re.search(r"/[24](\.ts)?$", self.path) else TEXT if re.search(r"/6(\.ts)?$", self.path) else LIVE
                data = HIDDEN if re.search(r"/5(\.ts)?$", self.path) else NAMELESS if re.search(r"/7(\.ts)?$", self.path) else LATER if re.search(r"/8(\.ts)?$", self.path) else data
                began, at, rate = time.time(), 0, len(data) / SECONDS
                while at < len(data) and time.time() >= cut_until:
                    upto = min(int((time.time() - began + BURST) * rate), len(data))
                    if upto > at:
                        self.wfile.write(data[at:upto])
                        at = upto
                    time.sleep(0.04)
            except OSError:
                pass
            finally:
                with lock:
                    busy, free_at = False, time.time() + HOLD
                log("LIVE closed", self.path)
        elif self.path.startswith(("/movie/", "/series/")):
            FILM, kind = FILMS.get(os.path.splitext(self.path)[1], FILMS[".mkv"])
            m = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range", ""))
            a = int(m.group(1)) if m else 0
            b = min(int(m.group(2)) + 1, len(FILM)) if m and m.group(2) else len(FILM)
            log("FILM", self.headers.get("Range", ""), agent)
            # The server goes away a third of the way in.
            if cut_film and a >= len(FILM) // 3:
                self.send_response(503)
                self.end_headers()
                return
            self.send_response(206 if m else 200)
            self.send_header("Content-Type", kind)
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Length", str(max(b - a, 0)))
            if m:
                self.send_header("Content-Range", f"bytes {a}-{b - 1}/{len(FILM)}")
            self.end_headers()
            try:
                self.wfile.write(FILM[a:min(b, len(FILM) // 3) if cut_film else b])
            except OSError:
                pass
        else:
            log("404", self.path)
            self.send_response(404)
            self.end_headers()


http.server.ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1]) if len(sys.argv) > 1 else 8090), H).serve_forever()
