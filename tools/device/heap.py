#!/usr/bin/env python3
"""
(8.81) Where the app's memory goes: reads an Android heap dump (`am dumpheap`, ART's HPROF with its own record
kinds) and prints
  * the classes that take the most room (count, bytes of the objects themselves),
  * who holds the text and arrays: each String / array is charged to the class and field that first points at it
    (a String's own bytes and its characters together), e.g. "Channel.url 21.3 MB",
  * the same for the playlist items' fields (Channel.*) and the guide's programmes (Program.*).
Names only, never values: the summary holds no titles or links.

    python3 heap.py app.hprof > heap.txt
"""
import struct
import sys
from collections import defaultdict

TYPE_SIZE = {2: None, 4: 1, 5: 2, 6: 4, 7: 8, 8: 1, 9: 2, 10: 4, 11: 8}
PRIM_NAME = {4: "boolean[]", 5: "char[]", 6: "float[]", 7: "double[]", 8: "byte[]", 9: "short[]", 10: "int[]", 11: "long[]"}
HEADER = 8  # object header on a 32-bit ART


def main(path):
    data = open(path, "rb").read()
    if not data.startswith(b"JAVA PROFILE"):
        print("not a heap dump (%d bytes, starts %r)" % (len(data), data[:16]))
        return
    end = data.index(b"\0")
    pos = end + 1
    idsize, = struct.unpack(">I", data[pos:pos + 4])
    pos += 12
    idfmt = ">I" if idsize == 4 else ">Q"
    TYPE_SIZE[2] = idsize

    def rid(p):
        return struct.unpack_from(idfmt, data, p)[0]

    strings = {}
    roots = []
    statics = {}             # class id -> [(name string id, object id)]
    class_name = {}          # class object id -> name
    class_fields = {}        # class id -> (super id, [(name, type)])
    instances = []           # (obj id, class id, offset of field bytes, length)
    obj_arrays = []          # (obj id, element class id, offset, count)
    size = {}                # obj id -> bytes (object itself)
    kind = {}                # obj id -> class name for histogram

    def heap(p, stop):
        while p < stop:
            sub = data[p]
            p += 1
            if sub == 0xFF or sub in (0x05, 0x07, 0x89, 0x8A, 0x8B, 0x8C, 0x8D, 0x90):
                roots.append(rid(p))
                p += idsize
            elif sub == 0x01:
                roots.append(rid(p))
                p += 2 * idsize
            elif sub in (0x02, 0x03, 0x08, 0x8E):
                roots.append(rid(p))
                p += idsize + 8
            elif sub in (0x04, 0x06):
                roots.append(rid(p))
                p += idsize + 4
            elif sub == 0xFE:
                p += 4 + idsize
            elif sub == 0x20:
                cid = rid(p)
                p += idsize + 4
                sup = rid(p)
                p += 6 * idsize
                p += 4  # instance size
                n, = struct.unpack_from(">H", data, p)
                p += 2
                for _ in range(n):
                    p += 2
                    t = data[p]
                    p += 1 + TYPE_SIZE[t]
                n, = struct.unpack_from(">H", data, p)
                p += 2
                st = []
                for _ in range(n):
                    sname = rid(p)
                    p += idsize
                    t = data[p]
                    if t == 2:
                        v = rid(p + 1)
                        if v:
                            st.append((sname, v))
                    p += 1 + TYPE_SIZE[t]
                if st:
                    statics[cid] = st
                n, = struct.unpack_from(">H", data, p)
                p += 2
                fields = []
                for _ in range(n):
                    name = strings.get(rid(p), "?")
                    t = data[p + idsize]
                    fields.append((name, t))
                    p += idsize + 1
                class_fields[cid] = (sup, fields)
            elif sub == 0x21:
                oid = rid(p)
                p += idsize + 4
                cid = rid(p)
                p += idsize
                n, = struct.unpack_from(">I", data, p)
                p += 4
                instances.append((oid, cid, p, n))
                size[oid] = n + HEADER
                p += n
            elif sub == 0x22:
                oid = rid(p)
                p += idsize + 4
                n, = struct.unpack_from(">I", data, p)
                p += 4
                ecid = rid(p)
                p += idsize
                obj_arrays.append((oid, ecid, p, n))
                size[oid] = n * idsize + 12
                kind[oid] = "obj[]"
                p += n * idsize
            elif sub == 0x23:
                oid = rid(p)
                p += idsize + 4
                n, = struct.unpack_from(">I", data, p)
                p += 4
                t = data[p]
                p += 1
                size[oid] = n * TYPE_SIZE[t] + 12
                kind[oid] = PRIM_NAME[t]
                p += n * TYPE_SIZE[t]
            elif sub == 0xC3:
                oid = rid(p)
                p += idsize + 4
                n, = struct.unpack_from(">I", data, p)
                p += 4
                t = data[p]
                p += 1
                size[oid] = n * TYPE_SIZE[t] + 12
                kind[oid] = PRIM_NAME[t]
            else:
                raise SystemExit("unknown heap record 0x%02x at %d" % (sub, p - 1))
        return p

    while pos < len(data):
        tag = data[pos]
        length, = struct.unpack_from(">I", data, pos + 5)
        body = pos + 9
        if tag == 0x01:
            strings[rid(body)] = data[body + idsize:body + length].decode("utf-8", "replace")
        elif tag == 0x02:
            cid = rid(body + 4)
            class_name[cid] = strings.get(rid(body + 8 + idsize), "?")
        elif tag in (0x0C, 0x1C):
            heap(body, body + length)
        pos = body + length

    def short(name):
        return name.rsplit(".", 1)[-1]

    def all_fields(cid):
        out = []
        while cid in class_fields:
            sup, fields = class_fields[cid]
            out.extend(fields)
            cid = sup
        return out

    layout = {}
    for _, cid, _, _ in instances:
        if cid not in layout:
            layout[cid] = all_fields(cid)
    for oid, cid, _, _ in instances:
        kind[oid] = class_name.get(cid, "?")

    # Who points at what: the first class.field seen holding each object.
    owner = {}
    string_value = {}
    for oid, cid, off, n in instances:
        cname = short(class_name.get(cid, "?"))
        p = off
        for fname, t in layout[cid]:
            if t == 2:
                ref = rid(p)
                if ref:
                    if cname == "String" and fname == "value":
                        string_value[oid] = ref
                    elif ref not in owner:
                        owner[ref] = cname + "." + fname
            p += TYPE_SIZE[t]
    for oid, ecid, off, n in obj_arrays:
        label = "[] in " + owner.get(oid, "?")
        for i in range(n):
            ref = rid(off + i * idsize)
            if ref and ref not in owner:
                owner[ref] = label

    total = sum(size.values())
    print("Heap dump: %.1f MB in %d objects" % (total / 1e6, len(size)))

    hist_n = defaultdict(int)
    hist_b = defaultdict(int)
    for oid, b in size.items():
        k = short(kind.get(oid, "?"))
        hist_n[k] += 1
        hist_b[k] += b
    print("\nBiggest kinds of object (the objects themselves):")
    for k, b in sorted(hist_b.items(), key=lambda x: -x[1])[:30]:
        print("  %8.1f MB  %9d  %s" % (b / 1e6, hist_n[k], k))

    # Text and arrays charged to whoever holds them (a String = its object + its characters).
    held = defaultdict(int)
    held_n = defaultdict(int)
    for oid, b in size.items():
        k = short(kind.get(oid, "?"))
        if k == "String":
            b += size.get(string_value.get(oid), 0)
        elif not k.endswith("[]"):
            continue
        o = owner.get(oid)
        if o is None:
            continue
        held[o] += b
        held_n[o] += 1
    print("\nText and arrays by who holds them (String = object + characters):")
    for k, b in sorted(held.items(), key=lambda x: -x[1])[:45]:
        print("  %8.1f MB  %9d  %s" % (b / 1e6, held_n[k], k))

    # (8.87) Who keeps what: a walk from the roots; each object is counted once, under the first path found, named
    # by the app's own fields on the way (up to three: "LibraryViewModel.index > LibraryIndex.search > …"). Objects
    # of other libraries carry the name of the app field above them. Approximate (shared objects go to one path).
    inst = {oid: (cid, off) for oid, cid, off, n in instances}
    arrs = {oid: (off, n) for oid, ecid, off, n in obj_arrays}

    def is_app(name):
        return name.startswith("app.falak.player")

    label = {}
    order = []
    for r in roots:
        if r in label:
            continue
        if r in class_name:
            label[r] = ("static " + short(class_name[r]), 0)
        else:
            label[r] = ("root " + short(kind.get(r, "?")), 0)
        order.append(r)
    i = 0
    while i < len(order):
        oid = order[i]
        i += 1
        lab, hops = label[oid]
        if oid in class_name:
            app = is_app(class_name[oid])
            for sname, ref in statics.get(oid, ()):
                if ref in label:
                    continue
                if app and hops < 3:
                    nl = (short(class_name[oid]) + "." + strings.get(sname, "?"), 1)
                else:
                    nl = (lab, hops)
                label[ref] = nl
                order.append(ref)
            continue
        if oid in inst:
            cid, off = inst[oid]
            cname = class_name.get(cid, "?")
            app = is_app(cname)
            p = off
            for fname, t in layout.get(cid, ()):
                if t == 2:
                    ref = rid(p)
                    if ref and ref not in label and (ref in size or ref in class_name):
                        if app and hops < 3:
                            step = short(cname) + "." + fname
                            nl = ((lab + " > " + step) if hops > 0 else step, hops + 1)
                        else:
                            nl = (lab, hops)
                        label[ref] = nl
                        order.append(ref)
                p += TYPE_SIZE[t]
        elif oid in arrs:
            off, n = arrs[oid]
            for k in range(n):
                ref = rid(off + k * idsize)
                if ref and ref not in label and (ref in size or ref in class_name):
                    label[ref] = (lab, hops)
                    order.append(ref)
    kept = defaultdict(int)
    kept_n = defaultdict(int)
    for oid, b in size.items():
        l = label.get(oid)
        name = l[0] if l else "(not reached)"
        kept[name] += b
        kept_n[name] += 1
    print("\nMemory by who keeps it (each object once, under the first path from the roots):")
    for k, b in sorted(kept.items(), key=lambda x: -x[1])[:60]:
        print("  %8.1f MB  %9d  %s" % (b / 1e6, kept_n[k], k))


if __name__ == "__main__":
    main(sys.argv[1])
