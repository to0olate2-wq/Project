#!/usr/bin/env python3
"""Real-looking media for pictures of a proposal (branch only): python3 nice_media.py <art dir> <media dir>"""
import glob, os, subprocess, sys
from PIL import Image
art, out = sys.argv[1:3]
names = sorted(os.path.basename(f)[5:-4] for f in glob.glob(art + "/live-*.jpg"))
for d in ("logo", "poster", "back", "show"):
    os.makedirs(os.path.join(out, "img", d), exist_ok=True)
wides = sorted(glob.glob(art + "/wide-*.jpg"))
def put(src, kind, i, size):
    Image.open(src).convert("RGB").resize(size, Image.LANCZOS).save(os.path.join(out, "img", kind, "%d.png" % i)) if kind != "logo" else Image.open(src).convert("RGBA").save(os.path.join(out, "img", kind, "%d.png" % i))
for i in range(40):
    put("%s/logo-%s.png" % (art, names[i % 20]), "logo", i, None)
    put("%s/poster-%d.jpg" % (art, i % 8), "poster", i, (400, 600))
    put("%s/series-%d.jpg" % (art, i % 4), "show", i, (400, 600))
    put(wides[i % len(wides)], "back", i, (1280, 720))
for i, n in enumerate(names):
    clip = "%s/clip-%d.mp4" % (out, i)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-loop", "1", "-framerate", "25", "-i", "%s/live-%s.jpg" % (art, n), "-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo",
                    "-t", "8", "-vf", "scale=1280:720,format=yuv420p", "-c:v", "libx264", "-preset", "ultrafast", "-g", "25", "-b:v", "1500k", "-maxrate", "2500k", "-bufsize", "1M", "-c:a", "aac", "-b:a", "64k", clip], check=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-stream_loop", "74", "-i", clip, "-t", "600", "-c", "copy", "-bsf:v", "h264_mp4toannexb", "-f", "mpegts", "%s/nice-%d.ts" % (out, i)], check=True)
    os.remove(clip)
print(names)
