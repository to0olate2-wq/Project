"""Reads one channel's list of qualities. Prints counts, sizes and formats only: never a link, a host or a login."""
import os, re, subprocess, sys, tempfile, time, urllib.parse, urllib.request
UA = "VLC/3.0.20 LibVLC/3.0.20"
PL = os.environ["PL"].strip()

def get(url, cap=None, timeout=60):
    r = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=timeout)
    return r, (r.read(cap) if cap else None)

def why(e):
    return type(e).__name__ + (" %s" % getattr(e, "code", "") if getattr(e, "code", None) else "")

import json
found = []
try:
    u = urllib.parse.urlsplit(PL); q = dict(urllib.parse.parse_qsl(u.query))
    base0 = "%s://%s" % (u.scheme, u.netloc); us, pw = q["username"], q["password"]
    api = base0 + "/player_api.php?" + urllib.parse.urlencode({"username": us, "password": pw})
    r, _ = get(api, timeout=60); info = json.loads(r.read())
    ui = info.get("user_info", {})
    print("login ok:", ui.get("auth"), "| connections", ui.get("active_cons"), "of", ui.get("max_connections"), "| formats", ui.get("allowed_output_formats"))
    if str(ui.get("active_cons") or "0") not in ("0", "None") and str(ui.get("max_connections")) == "1":
        print("someone is watching and one connection is allowed: stopping"); sys.exit(0)
    r, _ = get(api + "&action=get_live_streams", timeout=180); live = json.loads(r.read())
    print("live channels", len(live))
    for c in live:
        if "RELAX" in str(c.get("name", "")).upper():
            ds = c.get("direct_source") or ""
            for ext in ("m3u8", "ts"):
                found.append((c["name"] + " [" + ext + "]", "%s/live/%s/%s/%s.%s" % (base0, urllib.parse.quote(us), urllib.parse.quote(pw), c["stream_id"], ext)))
            if "MOROCCO" in c["name"].upper(): print("has its own direct link:", bool(ds), "| kind", "m3u8" if ".m3u8" in ds else ("ts" if ".ts" in ds else "-"), "| ext", c.get("container_extension"))
    print("relax channels", len(found) // 2)
except SystemExit: raise
except Exception as e:
    print("list failed:", why(e)); sys.exit(0)

pick = [f for f in found if "MOROCCO" in f[0].upper()] + [f for f in found if "MOROCCO" not in f[0].upper()][:3]
for i, (nm, url) in enumerate(pick[:6]):
    print("\n#", nm[:60], end="")
    kind = "m3u8" if ".m3u8" in url else ("ts" if ".ts" in url else "other")
    print("\n== channel", i, "| name says 3840P:", "3840" in nm, "| MOROCCO:", "MOROCCO" in nm.upper(), "| link", kind)
    try:
        r, body = get(url, cap=400_000, timeout=30)
        text = body.decode("utf-8", "replace")
        print("answers", r.status, r.headers.get("Content-Type"), "| redirected:", r.geturl() != url)
        if "#EXTM3U" not in text[:200]:
            print("not a list; bytes", len(body), "TS sync:", body[:1] == b"G"); continue
        base = r.geturl()
        variants = []
        media = [l for l in text.splitlines() if l.startswith("#EXT-X-MEDIA:")]
        for m in media:
            a = dict(re.findall(r'([A-Z0-9-]+)=("[^"]*"|[^,]*)', m)); print("  media", a.get("TYPE"), "own link:", "URI" in a)
        L = text.splitlines()
        for k, l in enumerate(L):
            if l.startswith("#EXT-X-STREAM-INF"):
                a = dict(re.findall(r'([A-Z0-9-]+)=("[^"]*"|[^,]*)', l))
                variants.append((int(a.get("BANDWIDTH", 0)), a, urllib.parse.urljoin(base, L[k + 1].strip())))
                print("  quality", a.get("RESOLUTION"), a.get("CODECS"), "fps", a.get("FRAME-RATE"), "bw", a.get("BANDWIDTH"))
        lists = [(v[1].get("RESOLUTION", "?"), v[2]) for v in variants] or [("single", None)]
        for res, u in lists:
            t2 = text if u is None else get(u, cap=400_000, timeout=30)[1].decode("utf-8", "replace")
            b2 = base if u is None else u
            tags = sorted({re.split(r"[:]", l)[0] for l in t2.splitlines() if l.startswith("#EXT")})
            segs = [l.strip() for l in t2.splitlines() if l.strip() and not l.startswith("#")]
            print("  list", res, "parts", len(segs), "tags", " ".join(x.replace("#EXT-X-", "") for x in tags))
            if not segs: continue
            files = []
            for s in segs[-3:]:
                _, d = get(urllib.parse.urljoin(b2, s), cap=60_000_000, timeout=60)
                p = tempfile.mktemp(suffix=".ts"); open(p, "wb").write(d); files.append((p, d))
            p, d = files[0]
            pr = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=codec_name,profile,level,pix_fmt,width,height,r_frame_rate,avg_frame_rate,field_order,has_b_frames", "-of", "compact=nk=0", p], capture_output=True, text=True).stdout
            for l in pr.splitlines():
                if "program" not in l: print("    ", l[:260])
            if d[:1] == b"G":
                # continuity counters, inside each part and across the joins
                last = {}; dup = {}; gap = {}; joins = []
                for q, (pp, dd) in enumerate(files):
                    first = set()
                    for o in range(0, len(dd) - 187, 188):
                        if dd[o] != 0x47: continue
                        pid = ((dd[o + 1] & 0x1F) << 8) | dd[o + 2]; cc = dd[o + 3] & 0xF
                        if not dd[o + 3] & 0x10 or pid == 0x1FFF: continue
                        if pid in last:
                            state = "same" if cc == last[pid] else ("ok" if cc == (last[pid] + 1) & 0xF else "gap")
                            if q > 0 and pid not in first: joins.append((pid, state))
                            elif state == "same": dup[pid] = dup.get(pid, 0) + 1
                            elif state == "gap": gap[pid] = gap.get(pid, 0) + 1
                        first.add(pid); last[pid] = cc
                print("     TS packets", sum(len(x[1]) // 188 for x in files), "repeats inside", sum(dup.values()), "gaps inside", sum(gap.values()), "joins", [s for _, s in joins])
            else:
                print("     not TS, first bytes kind:", d[4:8])
    except Exception as e:
        print("failed:", why(e))
    time.sleep(2)
