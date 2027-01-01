"""Hides closed captions in a channel's H.264 picture, as American channels do: "Closed captions 1", two lines with a new
second every two. Used by test-provider.py (channel 5) and, run by itself, for the core's fixture:
captions_ts.py <in.ts> <out.ts>. (The fixture: 64 × 48, 25 pictures a second with B-frames, 12 s, no sound.)"""
import sys

P = 188


def odd(c): return c | (0x80 if bin(c).count("1") % 2 == 0 else 0)


def words(n):
    """The orders and letters that make the caption of second [n], two bytes for each picture."""
    out = []
    for p in ((0x14, 0x20), (0x14, 0x2E)): out += [p, p]               # made unseen, begun empty
    for place, s in (((0x14, 0x56), "SUBTITLE FOR"), ((0x14, 0x70), f"SECOND {n}")):
        out += [place, place]
        b = s.encode("ascii") + (b"\0" if len(s) % 2 else b"")
        out += [(b[i], b[i + 1]) for i in range(0, len(b), 2)]
    return out


def note(pair):
    """The note beside one picture that carries them (SEI), with a second field that says nothing."""
    cc = bytes([0xFC, odd(pair[0]), odd(pair[1]), 0xFD, 0x80, 0x80])
    body = b"\xB5\x00\x31GA94\x03" + bytes([0x40 | 2, 0xFF]) + cc + b"\xFF"
    raw, out, zeros = bytes([4, len(body)]) + body + b"\x80", bytearray(), 0
    for v in raw:
        if zeros >= 2 and v <= 3:
            out.append(3)
            zeros = 0
        out.append(v)
        zeros = zeros + 1 if v == 0 else 0
    return b"\0\0\0\1\x06" + bytes(out)


def stamp(b): return (b[0] & 0x0E) << 29 | b[1] << 22 | (b[2] & 0xFE) << 14 | b[3] << 7 | b[4] >> 1


def video(src):
    """The stream the picture is in, from the channel's tables."""
    pmt = -1
    for i in range(0, len(src), P):
        pid, s = (src[i + 1] & 0x1F) << 8 | src[i + 2], i + 5 + src[i + 4]
        if pid == 0 and pmt < 0: pmt = (src[s + 10] & 0x1F) << 8 | src[s + 11]
        elif pid == pmt and src[i + 1] & 0x40:
            k = s + 12 + ((src[s + 10] & 15) << 8 | src[s + 11])
            while src[k] != 0x1B: k += 5 + ((src[k + 3] & 15) << 8 | src[k + 4])
            return (src[k + 1] & 0x1F) << 8 | src[k + 2]


def captions(src):
    pid = video(src)
    out, pictures = [], []  # out: whole packets, or the number of a picture
    for i in range(0, len(src) - P + 1, P):
        q = src[i:i + P]
        if (q[1] & 0x1F) << 8 | q[2] != pid or not q[3] & 0x10:
            out.append(q)
            continue
        at = 5 + q[4] if q[3] & 0x20 else 4
        if q[1] & 0x40:
            pictures.append([q[4:at], bytearray()])
            out.append(len(pictures) - 1)
        if pictures: pictures[-1][1] += q[at:]
    times = [stamp(p[1][9:14]) for p in pictures]
    seen = sorted(range(len(times)), key=times.__getitem__)
    first, says, line = times[seen[0]], {}, []
    for k, n in enumerate(seen):
        t = (times[n] - first) / 90000
        if k == 0: line = words(2)
        # Shown at the even second; the next one is sent from then on.
        elif int(t) != int((times[seen[k - 1]] - first) / 90000) and int(t) % 2 == 0: line = [(0x14, 0x2F)] * 2 + words(int(t) + 2)
        says[n] = line.pop(0) if line else (0, 0)
    made, count = bytearray(), 0
    for o in out:
        if not isinstance(o, int):
            made += o
            continue
        extra, body = pictures[o]
        k = 9 + body[8]
        while True:  # just before the picture itself
            k = body.index(b"\0\0\1", k)
            if body[k + 3] & 31 in (1, 5): break
            k += 3
        if body[k - 1] == 0: k -= 1
        body = bytes(body[:k]) + note(says[o]) + bytes(body[k:])
        body = body[:4] + b"\0\0" + body[6:]
        start = True
        while body:
            head = extra if start else b""
            if head and head[0] + 1 < len(head): head = head[:head[0] + 1]
            room = P - 4 - len(head)
            if len(body) < room:
                pad = room - len(body)
                if head: head = bytes([head[0] + pad]) + head[1:] + b"\xFF" * pad
                else: head = b"\0" if pad == 1 else bytes([pad - 1, 0]) + b"\xFF" * (pad - 2)
                room = len(body)
            made += bytes([0x47, (0x40 if start else 0) | pid >> 8, pid & 255, (0x30 if head else 0x10) | count]) + head + body[:room]
            body, start, count = body[room:], False, (count + 1) & 15
    return bytes(made)


if __name__ == "__main__":
    data = open(sys.argv[1], "rb").read()
    open(sys.argv[2], "wb").write(captions(data))
