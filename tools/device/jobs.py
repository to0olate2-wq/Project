"""One emulator for each line of jobs.txt ("form look [job,job]")."""
import json
P = dict(phone=dict(api=34, target="google_apis", arch="x86_64", profile="pixel_6"), tv=dict(api=30, target="android-tv", arch="x86", profile="tv_1080p"))
out = []
for l in open("tools/device/jobs.txt"):
    w = l.split()
    if len(w) < 2 or l.startswith("#"):
        continue
    out.append(dict(form=w[0], look=w[1], what="ease", part="0/1", only=w[2] if len(w) > 2 else "", name="ease-%s-%s" % (w[0], w[1]) + ("-" + w[3] if len(w) > 3 else ""), **P[w[0]]))
print(json.dumps(out))
