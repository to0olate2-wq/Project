#!/usr/bin/env python3
"""A made-up linked device for the checks on GitHub: found on the network as The Player on Android is, answers /sync
closed with the group's key, and gives back what it was sent with one favourite more. Needs `cryptography`.
Usage: test-peer.py <port> <favourite id to add> <file to write what came in to>"""
import base64, gzip, hashlib, http.server, json, os, subprocess, sys, time
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

PORT, EXTRA, OUT = int(sys.argv[1]), sys.argv[2], sys.argv[3]
KEY = bytes(range(32))
TAG = hashlib.sha256(KEY).hexdigest()[:8]
times = 0


class Peer(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        global times
        body = self.rfile.read(int(self.headers["Content-Length"]))
        if self.path != "/sync" or self.headers.get("X-Group") != TAG:
            self.send_response(403); self.end_headers(); return
        got = json.loads(gzip.decompress(AESGCM(KEY).decrypt(body[:12], body[12:], None)))
        times += 1
        with open(OUT, "a") as f:
            f.write(json.dumps({"n": times, "device": got["device"], "parts": sorted(got["parts"]), "playlists": len(got["playlists"]),
                                "fav": {k: v.get("ids") for k, v in got["parts"].items() if k.startswith("fav")}}) + "\n")
        now = int(time.time() * 1000)
        for k, v in got["parts"].items():
            if k.startswith("fav|") and EXTRA not in (v.get("ids") or []):
                v["ids"], v["at"] = (v.get("ids") or []) + [EXTRA], now
        got["deviceId"], got["device"] = "peer-1", "Test TV"
        nonce = os.urandom(12)
        out = nonce + AESGCM(KEY).encrypt(nonce, gzip.compress(json.dumps(got).encode()), None)
        self.send_response(200); self.send_header("Content-Length", str(len(out))); self.end_headers(); self.wfile.write(out)

    def log_message(self, *a): pass


named = subprocess.Popen(["dns-sd", "-R", f"tp-{TAG}-test", "_theplayersync._tcp", "local", str(PORT)], stdout=subprocess.DEVNULL)
try:
    http.server.ThreadingHTTPServer(("0.0.0.0", PORT), Peer).serve_forever()
finally:
    named.kill()
