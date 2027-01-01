"""Turns live-subs.ts's English picture subtitles into a teletext page (page 888, English), as many channels send theirs:
"Subtitle for second N" every two seconds. Used by test-provider.py (channel 6) and, run by itself, for the core's fixture:
teletext_ts.py <live-subs.ts> <out.ts> <seconds>: the tables, the clock and the teletext only."""
import functools, struct, sys

P, PID = 188, 0x103


@functools.lru_cache(None)
def crc(b):
    c = 0xFFFFFFFF
    for x in b:
        c ^= x << 24
        for _ in range(8):
            c = ((c << 1) ^ 0x04C11DB7) & 0xFFFFFFFF if c & 0x80000000 else (c << 1) & 0xFFFFFFFF
    return struct.pack(">I", c)


def ham(n):
    d = [n >> i & 1 for i in range(4)]
    a, b, c = 1 ^ d[0] ^ d[2] ^ d[3], 1 ^ d[0] ^ d[1] ^ d[3], 1 ^ d[0] ^ d[1] ^ d[2]
    p = 1 ^ a ^ b ^ c ^ d[0] ^ d[1] ^ d[2] ^ d[3]
    return a | d[0] << 1 | b << 2 | d[1] << 3 | c << 4 | d[2] << 5 | p << 6 | d[3] << 7


def odd(c): return c | (0x80 if bin(c).count("1") % 2 == 0 else 0)


TURN = bytes(int(f"{v:08b}"[::-1], 2) for v in range(256))


def unit(row, data, mag=0):
    b = bytes([ham(mag | (row & 1) << 3), ham(row >> 1)]) + data
    assert len(b) == 42
    return b"\x03\x2c\xe0\xe4" + b.translate(TURN)


def head(page, erase=True):
    last = 1  # one page at a time; English letters
    return bytes([ham(page & 15), ham(page >> 4), ham(0), ham(8 if erase else 0), ham(0), ham(8), ham(0), ham(last)]) + bytes(odd(0x20) for _ in range(32))


def text(s, colour=7):
    b = bytes([colour, 0x0D, 0x0B, 0x0B]) + s.encode("latin-1") + b"\x0a\x0a"
    return bytes(odd(c) for c in b.center(40, b" "))


def pes(pts, n):
    t = bytes([0x21 | (pts >> 29) & 0x0E, (pts >> 22) & 0xFF, 1 | (pts >> 14) & 0xFE, (pts >> 7) & 0xFF, 1 | (pts << 1) & 0xFE])
    units = unit(0, head(0x88)) + unit(20, text("Subtitle for", 6)) + unit(22, text(f"second {n}")) + unit(0, head(0xFF, False))
    body = b"\x10" + units
    pad = 2 * 184 - 45 - len(body)
    while pad >= 2:
        k = min(pad - 2, 44)
        body += b"\xff" + bytes([k]) + b"\xff" * k
        pad -= k + 2
    body += b"\xff" * pad
    return b"\x00\x00\x01\xbd" + struct.pack(">H", 2 * 184 - 6) + b"\x84\x80\x24" + t + b"\xff" * 31 + body


def teletext(src):
    ts = bytearray(src)
    n, left, count, data = -1, 0, 0, b""
    for i in range(0, len(ts), P):
        pid = (ts[i + 1] & 0x1F) << 8 | ts[i + 2]
        starts = ts[i + 1] & 0x40
        if pid == 0x1000 and starts:
            s = i + 5 + ts[i + 4]
            size = (ts[s + 1] & 0x0F) << 8 | ts[s + 2]
            body, out = bytes(ts[s + 3:s + 3 + size - 4]), b""
            k = 9 + ((body[7] & 0x0F) << 8 | body[8])
            out = body[:k]
            while k + 5 <= len(body):
                e = (body[k + 1] & 0x1F) << 8 | body[k + 2]
                m = (body[k + 3] & 0x0F) << 8 | body[k + 4]
                if e == PID:
                    # An index page too, as real channels list; VLC names them both.
                    d = b"\x56\x0aeng" + bytes([1 << 3 | 1, 0x00]) + b"eng" + bytes([2 << 3 | 0, 0x88])
                    out += struct.pack(">BHH", 6, 0xE000 | e, 0xF000 | len(d)) + d
                else:
                    out += body[k:k + 5 + m]
                k += 5 + m
            sec = b"\x02" + struct.pack(">H", 0xB000 | (len(out) + 4)) + out
            sec += crc(sec)
            ts[i + 5:i + P] = sec + b"\xff" * (P - 5 - len(sec))
        elif pid == PID:
            if starts:
                a = i + 4 + (1 + ts[i + 4] if ts[i + 3] & 0x20 else 0)
                t = ts[a + 9:a + 14]
                n += 1
                data = pes((t[0] & 0x0E) << 29 | t[1] << 22 | (t[2] & 0xFE) << 14 | t[3] << 7 | t[4] >> 1, n * 2)
            if data:
                ts[i:i + P] = bytes([0x47, (0x40 if len(data) == 368 else 0) | PID >> 8, PID & 0xFF, 0x10 | count & 15]) + data[:184]
                data = data[184:]
                count += 1
            else:
                ts[i:i + P] = b"\x47\x1f\xff\x10" + b"\xff" * 184
    return bytes(ts)


if __name__ == "__main__":
    b = open(sys.argv[1], "rb").read()
    b = teletext(b)[:int(len(b) / 120 * float(sys.argv[3])) // P * P]
    out = b""
    for i in range(0, len(b), P):
        p = (b[i + 1] & 0x1F) << 8 | b[i + 2]
        if p in (0, 0x1000, PID): out += b[i:i + P]
        elif b[i + 3] & 0x20 and b[i + 4] >= 7 and b[i + 5] & 0x10:
            # The clock without the picture it came with.
            out += bytes([0x47, b[i + 1] & 0x1F, b[i + 2], 0x20, 183, 0x10]) + b[i + 6:i + 12] + b"\xff" * 176
    open(sys.argv[2], "wb").write(out)
    print(len(out))
