import Foundation

/// The subtitles a satellite channel sends as pictures (DVB, ETSI EN 300 743), read here so the app draws them itself.
/// VLC sends the whole subtitle picture to the graphics chip again with every frame of the channel, changed or not, and
/// the channel's picture stuttered for as long as subtitles were on (Ahmed, Dec 28).
public struct DvbPage: Equatable, Sendable {
    /// One picture, in RGBA (already multiplied by its transparency), and where it goes.
    public struct Region: Equatable, Sendable {
        public var x: Int, y: Int, width: Int, height: Int
        public var rgba: [UInt8]
    }

    /// Or a line of words (teletext): its colour there (7 white) and its row, 1 at the top to 24.
    public struct Line: Equatable, Sendable {
        public var text: String, colour: Int, row: Int
        public init(text: String, colour: Int, row: Int) { self.text = text; self.colour = colour; self.row = row }
    }

    /// When it shows, in 90,000ths of a second on the channel's clock.
    public var pts: Int64
    /// It goes by itself after this long, in seconds, if nothing takes its place.
    public var timeout: Int
    /// The size the places are measured in.
    public var width: Int, height: Int
    /// None (and no lines): the last ones go.
    public var regions: [Region]
    public var lines: [Line] = []
    public var isEmpty: Bool { regions.isEmpty && lines.isEmpty }
    /// The same to look at, whenever it came (many channels send what is up again every second).
    public func looks(like o: DvbPage) -> Bool { width == o.width && height == o.height && regions == o.regions && lines == o.lines }
}

/// Puts the pictures together from the pieces that come in ("segments").
public struct DvbDecoder: Sendable {
    private struct Region: Sendable {
        var width: Int, height: Int
        var clut = 0
        var depth = 4
        var pixels: [UInt8]
        /// Object id → where it goes in the region (one can be there more than once).
        var objects: [(id: Int, x: Int, y: Int)] = []
        var version = -1
    }

    private struct Clut: Sendable {
        var two = DvbDecoder.two, four = DvbDecoder.four, eight = DvbDecoder.eight
        func colours(_ depth: Int) -> [UInt32] { depth == 2 ? two : depth == 4 ? four : eight }
    }

    private var regions: [Int: Region] = [:]
    private var cluts: [Int: Clut] = [:]
    private var width = 720, height = 576
    private var shown: [(id: Int, x: Int, y: Int)] = []
    private var timeout = 0
    private let page: Int, more: Int

    /// [page] and [more]: the two page numbers the channel's tables give for this language.
    public init(page: Int, more: Int) { self.page = page; self.more = more }

    /// One message ([data]: what a PES packet carries); the page as it is now, when it changed.
    public mutating func take(_ data: [UInt8], pts: Int64) -> DvbPage? {
        guard data.count > 3, data[0] == 0x20, data[1] == 0 else { return nil }
        var i = 2, paged = false, drawn = false
        while i + 6 <= data.count, data[i] == 0x0F {
            let kind = data[i + 1], id = Int(data[i + 2]) << 8 | Int(data[i + 3]), n = Int(data[i + 4]) << 8 | Int(data[i + 5])
            let a = i + 6, b = a + n
            guard b <= data.count else { break }
            if id == page || id == more {
                switch kind {
                case 0x10 where id == page: composition(data[a ..< b]); paged = true
                case 0x11: region(data[a ..< b])
                case 0x12: colours(data[a ..< b])
                case 0x13: object(data[a ..< b]); drawn = true
                case 0x14: display(data[a ..< b])
                default: break
                }
            }
            i = b
        }
        return paged || (drawn && !shown.isEmpty) ? picture(pts) : nil
    }

    private mutating func composition(_ d: ArraySlice<UInt8>) {
        let s = d.startIndex
        guard d.count >= 2 else { return }
        timeout = Int(d[s])
        let state = (d[s + 1] >> 2) & 3
        // A new set of everything (after a change, or for someone who just tuned in).
        if state == 2 || state == 1 { regions = [:]; cluts = [:] }
        shown = []
        var k = s + 2
        while k + 6 <= d.endIndex {
            shown.append((Int(d[k]), Int(d[k + 2]) << 8 | Int(d[k + 3]), Int(d[k + 4]) << 8 | Int(d[k + 5])))
            k += 6
        }
    }

    private mutating func region(_ d: ArraySlice<UInt8>) {
        let s = d.startIndex
        guard d.count >= 10 else { return }
        let id = Int(d[s]), fill = d[s + 1] & 0x08 != 0
        let w = Int(d[s + 2]) << 8 | Int(d[s + 3]), h = Int(d[s + 4]) << 8 | Int(d[s + 5])
        guard w > 0, h > 0, w <= 4096, h <= 2304 else { return }
        let depth = 1 << Int((d[s + 6] >> 2) & 7) // 2, 4 or 8 bits
        guard [2, 4, 8].contains(depth) else { return }
        let colour = depth == 8 ? d[s + 8] : depth == 4 ? d[s + 9] >> 4 : (d[s + 9] >> 2) & 3
        var r = regions[id] ?? Region(width: w, height: h, pixels: [])
        if r.pixels.count != w * h || r.width != w || fill || r.depth != depth {
            r.pixels = [UInt8](repeating: fill ? colour : 0, count: w * h)
        }
        r.width = w; r.height = h; r.depth = depth; r.clut = Int(d[s + 7])
        r.objects = []
        var k = s + 10
        while k + 6 <= d.endIndex {
            let kind = d[k + 2] >> 6
            r.objects.append((Int(d[k]) << 8 | Int(d[k + 1]), Int(d[k + 2] & 0x0F) << 8 | Int(d[k + 3]), Int(d[k + 4] & 0x0F) << 8 | Int(d[k + 5])))
            k += kind == 1 || kind == 2 ? 8 : 6
        }
        regions[id] = r
    }

    private mutating func colours(_ d: ArraySlice<UInt8>) {
        let s = d.startIndex
        guard d.count >= 2 else { return }
        var c = cluts[Int(d[s])] ?? Clut()
        var k = s + 2
        while k + 4 <= d.endIndex {
            let n = Int(d[k]), what = d[k + 1]
            var y = 0, cr = 0, cb = 0, t = 0
            if what & 1 != 0 {
                guard k + 6 <= d.endIndex else { break }
                (y, cr, cb, t) = (Int(d[k + 2]), Int(d[k + 3]), Int(d[k + 4]), Int(d[k + 5]))
                k += 6
            } else {
                y = Int(d[k + 2] & 0xFC)
                cr = (Int(d[k + 2] & 3) << 2 | Int(d[k + 3] >> 6)) << 4
                cb = Int((d[k + 3] >> 2) & 0x0F) << 4
                t = Int(d[k + 3] & 3) << 6
                k += 4
            }
            let v = Self.colour(y, cr, cb, t)
            if what & 0x80 != 0, n < 4 { c.two[n] = v }
            if what & 0x40 != 0, n < 16 { c.four[n] = v }
            if what & 0x20 != 0, n < 256 { c.eight[n] = v }
        }
        cluts[Int(d[s])] = c
    }

    private mutating func display(_ d: ArraySlice<UInt8>) {
        let s = d.startIndex
        guard d.count >= 5 else { return }
        width = (Int(d[s + 1]) << 8 | Int(d[s + 2])) + 1
        height = (Int(d[s + 3]) << 8 | Int(d[s + 4])) + 1
    }

    private mutating func object(_ d: ArraySlice<UInt8>) {
        let s = d.startIndex
        guard d.count >= 7 else { return }
        let id = Int(d[s]) << 8 | Int(d[s + 1])
        // (Letters sent as character codes need a font the channel never names: not drawn.)
        guard (d[s + 2] >> 2) & 3 == 0 else { return }
        let keep = d[s + 2] & 2 != 0
        let top = Int(d[s + 3]) << 8 | Int(d[s + 4]), foot = Int(d[s + 5]) << 8 | Int(d[s + 6])
        let a = s + 7
        guard a + top + foot <= d.endIndex else { return }
        for (key, r) in regions {
            for o in r.objects where o.id == id {
                var into = r
                Self.lines(d[a ..< a + top], &into, o.x, o.y, keep)
                // Nothing for the second field: it is like the first.
                Self.lines(foot == 0 ? d[a ..< a + top] : d[(a + top) ..< (a + top + foot)], &into, o.x, o.y + 1, keep)
                regions[key]?.pixels = into.pixels
            }
        }
    }

    /// Every second line of an object, from (x0, y).
    private static func lines(_ d: ArraySlice<UInt8>, _ r: inout Region, _ x0: Int, _ y0: Int, _ keep: Bool) {
        var k = d.startIndex, x = x0, y = y0
        var from2to4: [UInt8] = [0, 7, 8, 15], from2to8: [UInt8] = [0, 0x77, 0x88, 0xFF], from4to8: [UInt8] = (0 ..< 16).map { $0 * 0x11 }
        let depth = r.depth
        func put(_ v: UInt8, _ n: Int, _ bits: Int, _ r: inout Region) {
            if y >= 0 && y < r.height && !(keep && v == 1) {
                let c = bits == depth ? v : bits == 2 ? (depth == 4 ? from2to4[Int(v)] : from2to8[Int(v)]) : (bits == 4 && depth == 8 ? from4to8[Int(v)] : v)
                let a = max(x, 0), b = min(x + n, r.width)
                if a < b { for q in (y * r.width + a) ..< (y * r.width + b) { r.pixels[q] = c } }
            }
            x += n
        }
        while k < d.endIndex {
            let kind = d[k]
            k += 1
            switch kind {
            case 0x10, 0x11:
                var bits = Bits(d, k)
                if kind == 0x10 { two(&bits) { put($0, $1, 2, &r) } } else { four(&bits) { put($0, $1, 4, &r) } }
                k = bits.next
            case 0x12:
                while k < d.endIndex {
                    let v = d[k]
                    k += 1
                    if v != 0 { put(v, 1, 8, &r); continue }
                    guard k < d.endIndex else { return }
                    let n = Int(d[k] & 0x7F), coloured = d[k] & 0x80 != 0
                    k += 1
                    if coloured {
                        guard k < d.endIndex else { return }
                        put(d[k], n, 8, &r)
                        k += 1
                    } else if n > 0 { put(0, n, 8, &r) } else { break }
                }
            case 0x20: if k + 2 <= d.endIndex { from2to4 = [d[k] >> 4, d[k] & 15, d[k + 1] >> 4, d[k + 1] & 15] }; k += 2
            case 0x21: if k + 4 <= d.endIndex { from2to8 = Array(d[k ..< k + 4]) }; k += 4
            case 0x22: if k + 16 <= d.endIndex { from4to8 = Array(d[k ..< k + 16]) }; k += 16
            case 0xF0: x = x0; y += 2
            default: break
            }
        }
    }

    private struct Bits {
        let d: ArraySlice<UInt8>
        var at: Int
        init(_ d: ArraySlice<UInt8>, _ byte: Int) { self.d = d; at = byte * 8 }
        mutating func take(_ n: Int) -> Int? {
            guard at + n <= d.endIndex * 8 else { at = d.endIndex * 8; return nil }
            var v = 0
            for _ in 0 ..< n { v = v << 1 | Int(d[at >> 3] >> UInt8(7 - at & 7)) & 1; at += 1 }
            return v
        }
        var next: Int { (at + 7) >> 3 }
    }

    private static func two(_ b: inout Bits, _ put: (UInt8, Int) -> Void) {
        while let v = b.take(2) {
            if v != 0 { put(UInt8(v), 1); continue }
            guard let long = b.take(1) else { return }
            if long == 1 {
                guard let n = b.take(3), let c = b.take(2) else { return }
                put(UInt8(c), n + 3)
                continue
            }
            guard let one = b.take(1) else { return }
            if one == 1 { put(0, 1); continue }
            guard let k = b.take(2) else { return }
            switch k {
            case 1: put(0, 2)
            case 2: guard let n = b.take(4), let c = b.take(2) else { return }; put(UInt8(c), n + 12)
            case 3: guard let n = b.take(8), let c = b.take(2) else { return }; put(UInt8(c), n + 29)
            default: return
            }
        }
    }

    private static func four(_ b: inout Bits, _ put: (UInt8, Int) -> Void) {
        while let v = b.take(4) {
            if v != 0 { put(UInt8(v), 1); continue }
            guard let first = b.take(1) else { return }
            if first == 0 {
                guard let n = b.take(3) else { return }
                if n == 0 { return }
                put(0, n + 2)
                continue
            }
            guard let second = b.take(1) else { return }
            if second == 0 {
                guard let n = b.take(2), let c = b.take(4) else { return }
                put(UInt8(c), n + 4)
                continue
            }
            guard let k = b.take(2) else { return }
            switch k {
            case 0: put(0, 1)
            case 1: put(0, 2)
            case 2: guard let n = b.take(4), let c = b.take(4) else { return }; put(UInt8(c), n + 9)
            default: guard let n = b.take(8), let c = b.take(4) else { return }; put(UInt8(c), n + 25)
            }
        }
    }

    private func picture(_ pts: Int64) -> DvbPage {
        var out: [DvbPage.Region] = []
        for s in shown {
            guard let r = regions[s.id] else { continue }
            let c = (cluts[r.clut] ?? Clut()).colours(r.depth)
            // Only the lines and columns with something on them.
            var top = r.height, foot = -1, left = r.width, right = -1
            for y in 0 ..< r.height {
                for x in 0 ..< r.width where c[Int(r.pixels[y * r.width + x]) & (c.count - 1)] & 0xFF != 0 {
                    if y < top { top = y }
                    foot = y
                    if x < left { left = x }
                    if x > right { right = x }
                }
            }
            guard foot >= top, right >= left else { continue }
            let w = right - left + 1, h = foot - top + 1
            var rgba = [UInt8](repeating: 0, count: w * h * 4)
            var q = 0
            for y in top ... foot {
                for x in left ... right {
                    let v = c[Int(r.pixels[y * r.width + x]) & (c.count - 1)]
                    rgba[q] = UInt8(v >> 24); rgba[q + 1] = UInt8(v >> 16 & 255); rgba[q + 2] = UInt8(v >> 8 & 255); rgba[q + 3] = UInt8(v & 255)
                    q += 4
                }
            }
            out.append(.init(x: s.x + left, y: s.y + top, width: w, height: h, rgba: rgba))
        }
        return DvbPage(pts: pts, timeout: timeout, width: width, height: height, regions: out)
    }

    // MARK: Colours, as red, green, blue and how solid, already multiplied

    private static func pack(_ r: Int, _ g: Int, _ b: Int, _ a: Int) -> UInt32 {
        func m(_ v: Int) -> UInt32 { UInt32(min(max(v, 0), 255) * a / 255) }
        return m(r) << 24 | m(g) << 16 | m(b) << 8 | UInt32(a)
    }

    static func colour(_ y: Int, _ cr: Int, _ cb: Int, _ t: Int) -> UInt32 {
        guard y != 0 else { return 0 }
        let l = 298 * (y - 16), u = cb - 128, v = cr - 128
        return pack((l + 409 * v + 128) >> 8, (l - 100 * u - 208 * v + 128) >> 8, (l + 516 * u + 128) >> 8, 255 - t)
    }

    /// What the numbers mean until the channel says otherwise.
    static let two: [UInt32] = [0, pack(255, 255, 255, 255), pack(0, 0, 0, 255), pack(127, 127, 127, 255)]
    static let four: [UInt32] = (0 ..< 16).map { i in
        if i == 0 { return 0 }
        let v = i < 8 ? 255 : 127
        return pack(i & 1 != 0 ? v : 0, i & 2 != 0 ? v : 0, i & 4 != 0 ? v : 0, 255)
    }
    static let eight: [UInt32] = (0 ..< 256).map { i in
        if i == 0 { return 0 }
        func bit(_ b: Int, _ v: Int) -> Int { i & b != 0 ? v : 0 }
        if i < 8 { return pack(bit(1, 255), bit(2, 255), bit(4, 255), 63) }
        switch i & 0x88 {
        case 0x00: return pack(bit(1, 85) + bit(0x10, 170), bit(2, 85) + bit(0x20, 170), bit(4, 85) + bit(0x40, 170), 255)
        case 0x08: return pack(bit(1, 85) + bit(0x10, 170), bit(2, 85) + bit(0x20, 170), bit(4, 85) + bit(0x40, 170), 127)
        case 0x80: return pack(127 + bit(1, 43) + bit(0x10, 85), 127 + bit(2, 43) + bit(0x20, 85), 127 + bit(4, 43) + bit(0x40, 85), 255)
        default: return pack(bit(1, 43) + bit(0x10, 85), bit(2, 43) + bit(0x20, 85), bit(4, 43) + bit(0x40, 85), 255)
        }
    }
}

/// Finds the picture subtitles in a channel's stream as it comes in, and reads the ones asked for.
public struct DvbReader: Sendable {
    public struct Track: Equatable, Sendable {
        public var pid: Int
        /// Three letters ("ara").
        public var language: String
        public var hardOfHearing: Bool
        public var page: Int, more: Int
        /// A teletext page ([more]: its magazine), not pictures.
        public var teletext = false
        /// Closed captions, hidden in the picture: which ([page]: 1 to 4), and how the picture is coded.
        public var captions: CaptionDecoder.Kind?
    }

    public private(set) var tracks: [Track] = []
    /// The channel's tables were read.
    public private(set) var known = false
    /// The channel's clock where this began (90,000ths of a second): what VLC counts its time from.
    public private(set) var first: Int64?
    /// Which of [tracks] is read.
    public var wanted: Track? { didSet { if wanted != oldValue { begin() } } }

    private var pending: [UInt8] = []
    private var pmtPid = -1, clockPid = -1
    private var tables: [UInt8] = []
    private var tablesNeed = 0
    private var message: [UInt8] = []
    private var messageNeed = 0
    private var decoder = DvbDecoder(page: 1, more: 1)
    private var words: TeletextDecoder?
    private var captions: CaptionDecoder?
    /// The channel's picture: where captions are.
    private var picture: (pid: Int, kind: CaptionDecoder.Kind)?
    /// Captions come in the order pictures are sent, and show in the order they are seen.
    private var early: [(pts: Int64, pairs: [CaptionDecoder.Pair])] = []
    /// Bytes since the tables with no clock where they say it is, and where there is one after all.
    private var clockless = 0
    private var otherClock: Int?
    /// The channel's clock as it came last, and how far that is from where this began (90,000ths of a second). A channel
    /// whose clock begins anew (the provider opened it again, or its film started over) goes on from where it was.
    private var last: Int64?
    private var gone: Int64 = 0
    private var expected: Int64?

    public init() {}

    /// The subtitles are in letters the app doesn't know (teletext in another alphabet).
    public var foreign: Bool { words?.foreign ?? false }

    private mutating func begin() {
        decoder = DvbDecoder(page: wanted?.page ?? 1, more: wanted?.more ?? 1)
        words = wanted.flatMap { $0.teletext ? TeletextDecoder(magazine: $0.more, page: $0.page) : nil }
        captions = wanted.flatMap { $0.captions == nil ? nil : CaptionDecoder(number: $0.page) }
        message = []
        early = []
    }

    /// The next bytes are from another place, about [ms] after where this began.
    public mutating func moved(to ms: Int64) {
        pending = []
        message = []
        early = []
        last = nil
        expected = ms
    }

    private static func apart(_ a: Int64, _ b: Int64) -> Int64 {
        let d = (a - b) & ((1 << 33) - 1)
        return d > 1 << 32 ? d - 1 << 33 : d
    }

    private mutating func clock(_ now: Int64) {
        defer { last = now }
        guard let first else { self.first = now; gone = 0; return }
        if let last {
            let d = Self.apart(now, last)
            gone += d > -90_000 && d < Self.leap ? d : 3_600
        } else {
            // Somewhere else in the buffer: by the clock, or when that began anew in between, by when it came.
            let d = Self.apart(now, first), about = (expected ?? 0) * 90
            gone = expected == nil || abs(d - about) < 45 * 90_000 ? d : about
        }
        expected = nil
    }
    /// Further than this is a clock that began anew, here and in the player's.
    private static let leap: Int64 = 225_000

    /// The bytes that came next; the pages in them.
    public mutating func feed(_ data: Data) -> [DvbPage] {
        pending.append(contentsOf: data)
        var out: [DvbPage] = [], i = 0
        let n = pending.count, P = TsProbe.packet
        while i + P <= n {
            if pending[i] != 0x47 || (i + P < n && pending[i + P] != 0x47) { i += 1; continue }
            packet(i, &out)
            i += P
        }
        pending.removeFirst(i)
        return out
    }

    private mutating func packet(_ i: Int, _ out: inout [DvbPage]) {
        let pid = Int(pending[i + 1] & 0x1F) << 8 | Int(pending[i + 2]), starts = pending[i + 1] & 0x40 != 0
        let control = (pending[i + 3] >> 4) & 3
        var p = i + 4
        if control & 2 != 0 {
            let n = Int(pending[i + 4])
            let timed = n >= 7 && pending[i + 5] & 0x10 != 0
            // (Some providers' tables name a stream that has no clock: then the first one that has.)
            if timed, known, first == nil, otherClock == nil, pid != clockPid, clockless > 512 << 10 { otherClock = pid }
            if timed, pid == otherClock ?? clockPid {
                clock(Int64(pending[i + 6]) << 25 | Int64(pending[i + 7]) << 17 | Int64(pending[i + 8]) << 9 | Int64(pending[i + 9]) << 1 | Int64(pending[i + 10] >> 7))
            }
            p += 1 + n
        }
        if known, first == nil { clockless += TsProbe.packet }
        let end = i + TsProbe.packet
        guard control & 1 != 0, p < end else { return }
        if pid == 0 {
            guard starts else { return }
            let s = p + 1 + Int(pending[p])
            guard s + 12 <= end, pending[s] == 0 else { return }
            var k = s + 8
            let last = min(s + 3 + (Int(pending[s + 1] & 0x0F) << 8 | Int(pending[s + 2])) - 4, end)
            var new = -1
            while k + 4 <= last {
                if pending[k] != 0 || pending[k + 1] != 0 {
                    let at = Int(pending[k + 2] & 0x1F) << 8 | Int(pending[k + 3])
                    if at == pmtPid { return }
                    if new < 0 { new = at }
                }
                k += 4
            }
            // (The provider can go on with the channel from another place, whose tables are elsewhere.)
            if new >= 0 { pmtPid = new; tablesNeed = 0; otherClock = nil }
        } else if pid == pmtPid {
            if starts {
                let s = p + 1 + Int(pending[p])
                guard s + 3 <= end else { return }
                tables = Array(pending[s ..< end])
                tablesNeed = 3 + (Int(tables[1] & 0x0F) << 8 | Int(tables[2]))
            } else if tablesNeed > 0 {
                tables += pending[p ..< end]
            }
            if tablesNeed > 0 && tables.count >= tablesNeed { listed(Array(tables.prefix(tablesNeed))); tablesNeed = 0 }
        } else if let w = wanted, pid == w.pid {
            if starts {
                // (One whose length wasn't given ends where the next begins.)
                if !message.isEmpty { whole(&out) }
                message = Array(pending[p ..< end])
                messageNeed = message.count >= 6 ? Int(message[4]) << 8 | Int(message[5]) : 0
                if messageNeed > 0 { messageNeed += 6 }
            } else if !message.isEmpty {
                message += pending[p ..< end]
            }
            if messageNeed > 0 && message.count >= messageNeed { message = Array(message.prefix(messageNeed)); whole(&out) }
        }
    }

    private mutating func whole(_ out: inout [DvbPage]) {
        let m = message
        message = []
        if let kind = wanted?.captions { hidden(m, kind, &out); return }
        guard m.count > 14, m[0] == 0, m[1] == 0, m[2] == 1, m[3] == 0xBD else { return }
        let timed = m[7] & 0x80 != 0
        // (Teletext may come without its time: it's for now, as far as what the player reads ahead.)
        guard timed || (words != nil && last != nil) else { return }
        var pts = ((last ?? 0) + 45_000) & ((1 << 33) - 1)
        if timed {
            pts = Int64(m[9] & 0x0E) << 29 | Int64(m[10]) << 22 | Int64(m[11] & 0xFE) << 14
            pts |= Int64(m[12]) << 7 | Int64(m[13] >> 1)
        }
        let at = 9 + Int(m[8])
        guard at < m.count, let page = words != nil ? words?.take(Array(m[at...]), pts: pts) : decoder.take(Array(m[at...]), pts: pts) else { return }
        out.append(page)
    }

    private static func time(_ m: [UInt8], _ i: Int) -> Int64 {
        var t = Int64(m[i] & 0x0E) << 29 | Int64(m[i + 1]) << 22 | Int64(m[i + 2] & 0xFE) << 14
        t |= Int64(m[i + 3]) << 7 | Int64(m[i + 4] >> 1)
        return t
    }

    /// One picture, with the captions in it.
    private mutating func hidden(_ m: [UInt8], _ kind: CaptionDecoder.Kind, _ out: inout [DvbPage]) {
        guard m.count > 19, m[0] == 0, m[1] == 0, m[2] == 1, m[3] & 0xF0 == 0xE0 else { return }
        let pairs = CaptionDecoder.pairs(in: m, from: 9 + Int(m[8]), kind)
        guard m[7] & 0x80 != 0 else {
            // (A picture's second half can come without a time: it is the first's.)
            if let n = early.indices.last { early[n].pairs += pairs }
            return
        }
        let shows = Self.time(m, 9), sent = m[7] & 0x40 != 0 ? Self.time(m, 14) : shows
        if !pairs.isEmpty { early.append((shows, pairs)) }
        // What is seen before this one was sent is all here.
        let ready = early.filter { Self.apart($0.pts, sent) <= 0 }.enumerated()
            .sorted { (Self.apart($0.element.pts, sent), $0.offset) < (Self.apart($1.element.pts, sent), $1.offset) }
        early.removeAll { Self.apart($0.pts, sent) <= 0 || Self.apart($0.pts, sent) > 900_000 }
        for e in ready { if let page = captions?.take(e.element.pairs, pts: e.element.pts) { out.append(page) } }
    }

    private mutating func listed(_ t: [UInt8]) {
        guard t.count > 16, t[0] == 2 else { return }
        clockPid = Int(t[8] & 0x1F) << 8 | Int(t[9])
        var k = 12 + (Int(t[10] & 0x0F) << 8 | Int(t[11])), found: [Track] = []
        var seen: (Int, CaptionDecoder.Kind)?
        let end = t.count - 4
        while k + 5 <= end {
            let pid = Int(t[k + 1] & 0x1F) << 8 | Int(t[k + 2]), n = Int(t[k + 3] & 0x0F) << 8 | Int(t[k + 4])
            var q = k + 5
            let stop = min(q + n, end)
            if let kind = Self.pictures[t[k]], seen == nil { seen = (pid, kind) }
            while q + 2 <= stop {
                let len = Int(t[q + 1])
                if t[k] == 0x06, t[q] == 0x59 {
                    var e = q + 2
                    while e + 8 <= min(q + 2 + len, stop) {
                        found.append(Track(pid: pid, language: String(decoding: t[e ..< e + 3], as: UTF8.self).lowercased(),
                                           hardOfHearing: (0x20 ... 0x24).contains(t[e + 3]),
                                           page: Int(t[e + 4]) << 8 | Int(t[e + 5]), more: Int(t[e + 6]) << 8 | Int(t[e + 7])))
                        e += 8
                    }
                }
                if t[k] == 0x06, t[q] == 0x56 || t[q] == 0x46 {
                    var e = q + 2
                    while e + 5 <= min(q + 2 + len, stop) {
                        let kind = t[e + 3] >> 3, magazine = Int(t[e + 3] & 7)
                        if kind == 2 || kind == 5 {
                            found.append(Track(pid: pid, language: String(decoding: t[e ..< e + 3], as: UTF8.self).lowercased(), hardOfHearing: kind == 5,
                                               page: Int(t[e + 4]), more: magazine == 0 ? 8 : magazine, teletext: true))
                        }
                        e += 5
                    }
                }
                q += 2 + len
            }
            k += 5 + n
        }
        known = true
        if let seen { picture = seen }
        if found != tracks { tracks = found }
    }
    private static let pictures: [UInt8: CaptionDecoder.Kind] = [0x01: .mpeg2, 0x02: .mpeg2, 0x1B: .h264, 0x24: .h265]

    /// The one VLC lists as [name], with VLC's number for it; nil when the channel's tables don't have it (yet).
    public func track(_ name: String, nth: Int, id: Int?) -> Track? {
        if name.hasPrefix("Closed captions") {
            guard let picture, let n = name.dropFirst(15).split(separator: " ").first.flatMap({ Int($0) }), (1 ... 4).contains(n) else { return nil }
            return Track(pid: picture.pid, language: "", hardOfHearing: false, page: n, more: 0, captions: picture.kind)
        }
        return Self.track(name, nth: nth, id: id, in: tracks)
    }

    /// The one VLC lists as [name] ("DVB subtitles - [Arabic]"), the [nth] of those that are called the same.
    /// [id]: VLC's number for it, which has the stream it is in.
    public static func track(_ name: String, nth: Int, id: Int? = nil, in all: [Track]) -> Track? {
        let text = name.hasPrefix("Teletext")
        var tracks = all.filter { $0.teletext == text }
        var stream = false
        if let id {
            // Found by its number, which is its stream's, whatever VLC calls it: a kind it has no word for is only
            // "Track 3 - [Arabic]". The second language in one stream gets a small number of its own: found by its name.
            let here = tracks.filter { $0.pid == id & 0x1FFF }
            if here.count == 1 { return here[0] }
            stream = !here.isEmpty
            if stream { tracks = here } else if id >= 0x100 { return nil }
        }
        let deaf = name.lowercased().contains("hearing")
        // (A language the app doesn't know by name, or none: among the others like that.)
        let lang = trackLanguage(name)
        let same = tracks.filter { trackLanguage("[\($0.language)]") == lang }
        let kind = same.filter { $0.hardOfHearing == deaf }
        let list = kind.isEmpty ? same : kind
        return list.indices.contains(nth) ? list[nth] : list.first ?? (stream || (id != nil && tracks.count == 1) ? tracks.first : nil)
    }

    /// How far [pts] is from where this began, in ms (the clock starts again every 26 hours).
    public func since(_ pts: Int64) -> Int64? {
        guard let last else { return nil }
        return (gone + Self.apart(pts, last)) / 90
    }
}
