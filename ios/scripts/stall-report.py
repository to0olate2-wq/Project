"""Reads what macOS' `sample` saw of the app's main thread and says what it was busy with.
stall-report.py films.txt: the heaviest calls (inclusive), the app's own first."""
import re, sys
from collections import defaultdict

lines = open(sys.argv[1], errors="replace").read().split("\n")
row = re.compile(r"^([ +!:|]*)(\d+) (.+?)(?:  \(in ([^)]+)\))?(?: \+ .*)?(?:  \[.*)?$")
main, on, seen = [], False, 0
for l in lines:
    if re.match(r"^\s*\d+ Thread_", l):
        # The first thread listed is the main one.
        seen += 1
        on = seen == 1
        if on:
            print(l.strip()[:120])
        continue
    if l.startswith("Total number in stack"):
        break
    if on:
        m = row.match(l)
        if m:
            main.append((len(m.group(1)), int(m.group(2)), m.group(3)[:150], m.group(4) or ""))
total = max((c for d, c, n, w in main), default=0)
stack, inc, idle = [], defaultdict(int), 0
for i, (d, c, n, w) in enumerate(main):
    while stack and stack[-1][0] >= d:
        stack.pop()
    key = (n, w)
    if key not in [s[1] for s in stack]:
        inc[key] += c
    stack.append((d, key))
    if n.startswith(("mach_msg", "mach_msg2_trap")):
        idle = max(idle, 0) + (c if not any(s[1][0].startswith("mach_msg") for s in stack[:-1]) else 0)
print(f"main thread: {total} ms looked at, about {total - idle} ms busy")
own = [(c, n) for (n, w), c in inc.items() if w == "ThePlayer" or "ThePlayer" in w or "PlayerCore" in w]
print("-- the app's own")
for c, n in sorted(own, reverse=True)[:45]:
    print(f"{c:6} {n}")
print("-- the system's")
for c, n, w in sorted(((c, n, w) for (n, w), c in inc.items() if "ThePlayer" not in w), reverse=True)[:70]:
    print(f"{c:6} {n[:130]} ({w})")
if not main:
    print("\n".join(l[:160] for l in lines[:60]))
