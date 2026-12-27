#!/usr/bin/env python3
"""Makes testmedia/live-subs.ts: a made-up channel of 50 pictures a second with the seconds written on it, and Arabic and
English picture subtitles (DVB) that say the second they are for and change every two. Needs ffmpeg and Pillow.
Usage: make-subs-ts.py <out.ts>"""
import os, struct, subprocess, sys, tempfile
from PIL import Image, ImageDraw, ImageFont

SECONDS, FONT = 120, "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
work = os.path.join(tempfile.mkdtemp(), "v.ts")
subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", f"testsrc2=s=480x270:r=50:d={SECONDS}", "-f", "lavfi", "-i",
                f"sine=f=330:d={SECONDS}", "-vf", f"drawbox=0:0:170:44:black:fill,drawtext=fontfile={FONT}:text='%{{pts\\:hms}}':x=8:y=8:fontsize=26:fontcolor=white,format=yuv420p",
                "-c:v", "libx264", "-preset", "slow", "-b:v", "120k", "-maxrate", "140k", "-bufsize", "140k", "-g", "50", "-bf", "0", "-c:a", "aac", "-b:a", "32k", "-ac", "1",
                "-f", "mpegts", "-muxrate", "450k", "-muxdelay", "0.6", work], check=True)
ts = bytearray(open(work, "rb").read())
P = 188


def crc(b):
    c = 0xFFFFFFFF
    for x in b:
        c ^= x << 24
        for _ in range(8):
            c = ((c << 1) ^ 0x04C11DB7) & 0xFFFFFFFF if c & 0x80000000 else (c << 1) & 0xFFFFFFFF
    return struct.pack(">I", c)


def pid(i): return (ts[i + 1] & 0x1F) << 8 | ts[i + 2]


# The tables: two more streams.
LANGS = [(0x102, b"ara", 720, 576), (0x103, b"eng", 1920, 1080)]
first = None
for i in range(0, len(ts), P):
    if pid(i) == 0x100 and ts[i + 1] & 0x40 and first is None:
        a = i + 4 + (1 + ts[i + 4] if ts[i + 3] & 0x20 else 0)
        t = ts[a + 9:a + 14]
        first = (t[0] & 0x0E) << 29 | t[1] << 22 | (t[2] & 0xFE) << 14 | t[3] << 7 | t[4] >> 1
    if pid(i) == 0x1000 and ts[i + 1] & 0x40:
        s = i + 5 + ts[i + 4]
        n = (ts[s + 1] & 0x0F) << 8 | ts[s + 2]
        body = bytes(ts[s + 3:s + 3 + n - 4])
        for p, lang, _, _ in LANGS:
            d = b"\x59\x08" + lang + b"\x10" + b"\x00\x01\x00\x01"
            body += struct.pack(">BHH", 0x06, 0xE000 | p, 0xF000 | len(d)) + d
        sec = b"\x02" + struct.pack(">H", 0xB000 | (len(body) + 4)) + body
        sec += crc(sec)
        ts[i + 5:i + P] = sec + b"\xff" * (P - 5 - len(sec))


def seg(kind, data): return b"\x0f" + bytes([kind]) + b"\x00\x01" + struct.pack(">H", len(data)) + data


def lines(px, w, rows):
    """4-bit runs of the given rows."""
    out = bytearray()
    for y in rows:
        bits, x = "", 0
        row = px[y * w:(y + 1) * w]
        while x < w:
            v, n = row[x], 1
            while x + n < w and row[x + n] == v and n < 280: n += 1
            x += n
            while n:
                if n >= 25: bits += "0000" + "1111" + f"{n - 25:08b}{v:04b}"; n = 0
                elif n >= 9: bits += "0000" + "1110" + f"{n - 9:04b}{v:04b}"; n = 0
                elif n >= 4: k = min(n, 7); bits += "0000" + "10" + f"{k - 4:02b}{v:04b}"; n -= k
                elif v: bits += f"{v:04b}"; n -= 1
                elif n >= 3: bits += "0000" + "0" + f"{n - 2:03b}"; n = 0
                elif n == 2: bits += "0000" + "1101"; n = 0
                else: bits += "0000" + "1100"; n = 0
        bits += "00000000"
        bits += "0" * (-len(bits) % 8)
        out += b"\x11" + int(bits, 2).to_bytes(len(bits) // 8, "big") + b"\xf0"
    return bytes(out)


def message(sec, lang, w, h):
    size = h // 14
    font = ImageFont.truetype(FONT, size)
    text = f"الترجمة {sec}" if lang == b"ara" else f"Subtitle for second {sec}"
    rw, rh = w * 3 // 4 // 8 * 8, size * 3 // 2 // 2 * 2
    im = Image.new("L", (rw, rh), 0)
    d = ImageDraw.Draw(im)
    x = (rw - d.textlength(text, font=font)) / 2
    d.text((x, 2), text, font=font, fill=255, stroke_width=max(size // 14, 1), stroke_fill=90)
    px = bytes(0 if v < 40 else 1 if v < 170 else 2 for v in im.tobytes())
    top, foot = lines(px, rw, range(0, rh, 2)), lines(px, rw, range(1, rh, 2))
    clut = b"\x00\x0f" + bytes([0, 0x5F, 0, 0x80, 0x80, 0xFF]) + bytes([1, 0x5F, 16, 0x80, 0x80, 0]) + bytes([2, 0x5F, 235, 0x80, 0x80, 0])
    return (b"\x20\x00" + seg(0x14, struct.pack(">BHH", 0, w - 1, h - 1))
            + seg(0x10, b"\x05\x08" + struct.pack(">BBHH", 0, 0, (w - rw) // 2, h - rh - h // 12))
            + seg(0x11, struct.pack(">BBHHBBBB", 0, 0x00, rw, rh, 2 << 5 | 2 << 2, 0, 0, 0) + struct.pack(">HHH", 0, 0, 0))
            + seg(0x12, clut) + seg(0x13, struct.pack(">HBHH", 0, 0, len(top), len(foot)) + top + foot) + seg(0x80, b"") + b"\xff")


# Into the places the stream left empty, a little before their time.
nulls = [i for i in range(0, len(ts), P) if pid(i) == 0x1FFF]
at = 0
count = {p: 0 for p, *_ in LANGS}
for sec in range(0, SECONDS, 2):
    for p, lang, w, h in LANGS:
        pts = first + sec * 90000
        pes = message(sec, lang, w, h)
        t = bytes([0x21 | (pts >> 29) & 0x0E, (pts >> 22) & 0xFF, 1 | (pts >> 14) & 0xFE, (pts >> 7) & 0xFF, 1 | (pts << 1) & 0xFE])
        data = b"\x00\x00\x01\xbd" + struct.pack(">H", len(pes) + 8) + b"\x84\x80\x05" + t + pes
        when = len(ts) * max(sec - 0.4, 0) / SECONDS
        while nulls[at] < when: at += 1
        begin = True
        while data:
            i = nulls[at]
            at += 1
            c = count[p] = (count[p] + 1) & 15
            head = bytes([0x47, (0x40 if begin else 0) | p >> 8, p & 0xFF])
            if len(data) >= 184:
                ts[i:i + P] = head + bytes([0x10 | c]) + data[:184]
                data = data[184:]
            else:
                pad = 183 - len(data)
                ts[i:i + P] = head + bytes([0x30 | c, pad]) + (b"\x00" + b"\xff" * (pad - 1) if pad else b"") + data
                data = b""
            begin = False
        print(sec, lang.decode(), "late" if i > len(ts) * sec / SECONDS + len(ts) * 0.5 / SECONDS else "", end="; ")
open(sys.argv[1], "wb").write(ts)
print("\n", len(ts))
