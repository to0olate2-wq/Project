"""What this push tries: one emulator for each line of jobs.txt ("form look part/parts [scenario,scenario]")."""
import json
P = dict(phone=dict(api=34, target="google_apis", arch="x86_64", profile="pixel_6"), tv=dict(api=30, target="android-tv", arch="x86", profile="tv_1080p"))
out = []
for l in open("tools/device/jobs.txt"):
    w = l.split()
    if len(w) < 3 or l.startswith("#"):
        continue
    out.append(dict(form=w[0], look=w[1], what="func", part=w[2], only=w[3] if len(w) > 3 else "", name="func-%s-%s-%s" % (w[0], w[1], w[4] if len(w) > 4 else w[2].split("/")[0]), **P[w[0]]))
print(json.dumps(out))
