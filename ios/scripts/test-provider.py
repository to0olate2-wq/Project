#!/usr/bin/env python3
"""A small made-up provider for the checks on GitHub: one live channel sent at the speed it plays, with no head
start, for ONE connection at a time (the next is refused until a second after the last one closed, as a subscription
of one connection does), and a film with subtitles inside it. Every request is written to provider.log."""
import http.server, os, re, sys, threading, time

HERE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "testmedia")
LIVE = open(os.path.join(HERE, "live.ts"), "rb").read()
FILMS = {".mkv": (open(os.path.join(HERE, "film.mkv"), "rb").read(), "video/x-matroska"),
         ".mp4": (open(os.path.join(HERE, "film.mp4"), "rb").read(), "video/mp4")}
SECONDS = 120.0
T0 = time.time()
lock = threading.Lock()
busy = False
free_at = 0.0


def log(*a):
    print(f"{time.time() - T0:8.2f}", *a, flush=True)


class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.0"

    def log_message(self, *a):
        pass

    def do_GET(self):
        global busy, free_at
        agent = self.headers.get("User-Agent", "")[:40]
        if self.path.startswith("/live/") and self.path.endswith(".ts"):
            with lock:
                ok = not busy and time.time() >= free_at
                if ok:
                    busy = True
            log("LIVE", "200" if ok else "403 (one connection only)", self.path, agent)
            if not ok:
                self.send_response(403)
                self.end_headers()
                return
            try:
                time.sleep(0.25)  # a provider far away
                self.send_response(200)
                self.send_header("Content-Type", "video/mp2t")
                self.end_headers()
                began, at, rate = time.time(), 0, len(LIVE) / SECONDS
                while at < len(LIVE):
                    upto = min(int((time.time() - began + 0.1) * rate), len(LIVE))
                    if upto > at:
                        self.wfile.write(LIVE[at:upto])
                        at = upto
                    time.sleep(0.04)
            except OSError:
                pass
            finally:
                with lock:
                    busy, free_at = False, time.time() + 1.0
                log("LIVE closed", self.path)
        elif self.path.startswith("/movie/"):
            FILM, kind = FILMS.get(os.path.splitext(self.path)[1], FILMS[".mkv"])
            m = re.match(r"bytes=(\d+)-(\d*)", self.headers.get("Range", ""))
            a = int(m.group(1)) if m else 0
            b = min(int(m.group(2)) + 1, len(FILM)) if m and m.group(2) else len(FILM)
            log("FILM", self.headers.get("Range", ""), agent)
            self.send_response(206 if m else 200)
            self.send_header("Content-Type", kind)
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Length", str(max(b - a, 0)))
            if m:
                self.send_header("Content-Range", f"bytes {a}-{b - 1}/{len(FILM)}")
            self.end_headers()
            try:
                self.wfile.write(FILM[a:b])
            except OSError:
                pass
        else:
            log("404", self.path)
            self.send_response(404)
            self.end_headers()


http.server.ThreadingHTTPServer(("127.0.0.1", int(sys.argv[1]) if len(sys.argv) > 1 else 8090), H).serve_forever()
