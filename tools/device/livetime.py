"""livetime.sh's logs: from the key, and from the player opening the channel, to its first picture."""
import glob, os, re, statistics as st, sys
out = {}
for f in sorted(glob.glob(sys.argv[1] + "/log-*.txt")):
    v = os.path.basename(f)[4:-4].rsplit("-", 1)[0]
    press = opened = None
    r = out.setdefault(v, {"key": [], "open": [], "ready": [], "again": 0, "zaps": 0, "none": 0})
    for line in open(f, errors="replace"):
        m = re.match(r"\s*(\d+\.\d+).*FalakLive\s*: (\w+)", line)
        if not m:
            continue
        t, what = float(m.group(1)), m.group(2)
        if what == "press":
            if press is not None: r["none"] += 1
            press, opened = t, None
            r["zaps"] += 1
        elif what == "open" and press is not None:
            if opened is None: opened = t
            else: r["again"] += 1
        elif what == "ready" and opened is not None and press is not None:
            r["ready"].append(t - opened)
        elif what == "frame" and opened is not None and press is not None:
            r["key"].append(t - press); r["open"].append(t - opened)
            press = None
for v, r in out.items():
    o = sorted(r["open"])
    if not o:
        print(v, "nothing", r); continue
    print("%-6s zaps %2d | open to picture: middle %.2f s, slowest tenth %.2f, average %.2f | key to picture: middle %.2f | opened again %d, no picture %d"
          % (v, r["zaps"], st.median(o), o[int(len(o) * .9)], st.mean(o), st.median(r["key"]), r["again"], r["none"]))
