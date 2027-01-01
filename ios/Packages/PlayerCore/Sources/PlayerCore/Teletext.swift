import Foundation

/// The subtitles a channel sends as a teletext page (ETSI EN 300 706 in EN 300 472), read here so the app writes them over
/// the picture itself: VLC draws them again with every frame of the channel, as it does picture subtitles (DvbSubtitles.swift).
/// The letters of western Europe and Polish; a page in any other alphabet says so ([foreign]) and stays VLC's.
public struct TeletextDecoder: Sendable {
    private let magazine: Int, page: Int
    private var receiving = false
    private var rows: [Int: [UInt8]] = [:]
    /// Letters put over others (é, ñ …): row × 64 + column.
    private var over: [Int: Character] = [:]
    private var national = 0
    private var region = 0
    private var changed = false
    /// An emptied page waits a moment: its new words mostly come right behind.
    private var emptyFor = 0
    private var pts: Int64 = 0
    public private(set) var foreign = false

    /// [magazine] 1…8 and [page] as the channel's tables give them (888: 8 and 0x88).
    public init(magazine: Int, page: Int) { self.magazine = magazine; self.page = page }

    /// What one PES packet carries; the page as it is now, when it changed.
    public mutating func take(_ d: [UInt8], pts now: Int64) -> DvbPage? {
        guard let kind = d.first, (0x10 ... 0x1F).contains(kind) else { return nil }
        var i = 1
        while i + 2 <= d.count {
            let id = d[i], n = Int(d[i + 1]), a = i + 2
            guard a + n <= d.count else { break }
            if id == 0x02 || id == 0x03, n >= 44 { line(d[(a + 2) ..< (a + 44)].map { Self.turned[Int($0)] }, now) }
            i = a + n
        }
        guard changed, !foreign else { return nil }
        if rows.isEmpty && receiving && emptyFor < 2 { emptyFor += 1; return nil }
        changed = false
        emptyFor = 0
        return DvbPage(pts: pts, timeout: 0, width: 720, height: 576, regions: [], lines: lines())
    }

    /// One line of 42 bytes: two that say which, and forty.
    private mutating func line(_ b: [UInt8], _ now: Int64) {
        guard let x = Self.four(b[0]), let y = Self.four(b[1]) else { return }
        let mag = x & 7 == 0 ? 8 : x & 7, number = x >> 3 | y << 1
        if number == 0 {
            guard let units = Self.four(b[2]), let tens = Self.four(b[3]), let s2 = Self.four(b[5]), let last = Self.four(b[9]) else { return }
            guard mag == magazine else {
                if last & 1 != 0 { receiving = false } // one page at a time: another one's start ends this
                return
            }
            receiving = tens << 4 | units == page
            guard receiving else { return }
            pts = now
            national = ((last >> 1) & 1) * 4 + ((last >> 2) & 1) * 2 + ((last >> 3) & 1)
            if s2 & 8 != 0 {
                changed = changed || !rows.isEmpty
                rows = [:]
                over = [:]
                emptyFor = 0
            }
        } else if number == 29 || (number == 28 && receiving), mag == magazine {
            // Which letters the page is in.
            guard let design = Self.four(b[2]), design == 0 || design == 4 else { return }
            let t = Self.eighteen(b, 3)
            guard number == 29 || t & 0x0F == 0 else { return }
            region = (t >> 7 & 0x7F) >> 3
            foreign = region > 1
        } else if mag == magazine, receiving {
            if (1 ... 24).contains(number) {
                let new = Array(b[2...])
                if rows[number] != new { rows[number] = new; changed = true }
            } else if number == 26 { enhanced(b) }
        }
    }

    private mutating func enhanced(_ b: [UInt8]) {
        var row = 0
        for k in 0 ..< 13 {
            let t = Self.eighteen(b, 3 + k * 3)
            let at = t & 0x3F, mode = t >> 6 & 0x1F, data = t >> 11 & 0x7F
            if at >= 40 {
                if mode == 0x1F { return }
                if mode == 0x04 || mode == 0x01 { row = at == 40 ? 24 : at - 40 }
            } else if row > 0, data >= 0x20 {
                if mode == 0x0F { set(row, at, Self.more[data - 0x20]) }
                // (The last one isn't a letter: nothing can stand over it.)
                if mode >= 0x10, data < 0x7F {
                    let plain = mode == 0x10 && data == 0x2A ? "@" : Character(UnicodeScalar(UInt8(data)))
                    let mark = Self.marks[mode & 15]
                    set(row, at, mark.isEmpty ? plain : Character((String(plain) + mark).precomposedStringWithCanonicalMapping))
                }
            }
        }
    }

    private mutating func set(_ row: Int, _ column: Int, _ c: Character) {
        if over[row << 6 | column] != c { over[row << 6 | column] = c; changed = true }
    }

    private func lines() -> [DvbPage.Line] {
        rows.keys.sorted().compactMap { r in
            guard let d = rows[r] else { return nil }
            // (Only what is between the marks of a box is a subtitle; a page without them is words all over.)
            let boxes = d.contains { $0 & 0x7F == 0x0B }
            var out = "", colour = 7, first: Int?, inside = !boxes, drawing = false
            for (x, v) in d.enumerated() {
                let c = Int(v & 0x7F)
                if v.nonzeroBitCount & 1 == 0 { out += inside ? " " : ""; continue } // came broken
                if c < 0x20 {
                    switch c {
                    case 0 ... 7: colour = c; drawing = false
                    case 0x10 ... 0x17: drawing = true
                    case 0x0A: inside = !boxes
                    case 0x0B: inside = true
                    default: break
                    }
                    out += " "
                    continue
                }
                guard inside else { continue }
                let l = over[r << 6 | x] ?? (drawing ? " " : letter(c))
                if l != " ", first == nil { first = colour }
                out.append(l)
            }
            let words = out.split(separator: " ").joined(separator: " ")
            return words.isEmpty ? nil : .init(text: words, colour: first ?? 7, row: r)
        }
    }

    private func letter(_ c: Int) -> Character {
        if c == 0x7F { return "■" }
        guard let i = Self.nationalPlaces.firstIndex(of: c) else { return Character(UnicodeScalar(UInt8(c))) }
        if region == 1 && national == 0 { return Self.polish[i] }
        return Self.nationals[national][i]
    }

    // MARK: Tables

    /// Each byte with its bits the other way round (teletext sends the smallest first).
    private static let turned: [UInt8] = (0 ..< 256).map { v in
        var r = 0
        for b in 0 ..< 8 where v & (1 << b) != 0 { r |= 1 << (7 - b) }
        return UInt8(r)
    }

    /// Four bits kept in eight, one of which may have come wrong.
    private static let fours: [Int8] = {
        var t = [Int8](repeating: -1, count: 256)
        for n in 0 ..< 16 {
            let c = Int(coded(n))
            t[c] = Int8(n)
            for b in 0 ..< 8 { t[c ^ 1 << b] = Int8(n) }
        }
        return t
    }()

    static func coded(_ n: Int) -> UInt8 {
        let d = (0 ..< 4).map { n >> $0 & 1 }
        let a = 1 ^ d[0] ^ d[2] ^ d[3], b = 1 ^ d[0] ^ d[1] ^ d[3], c = 1 ^ d[0] ^ d[1] ^ d[2]
        let p: Int = 1 ^ a ^ b ^ c ^ (d[0] ^ d[1] ^ d[2] ^ d[3])
        let bits: [Int] = [a, d[0], b, d[1], c, d[2], p, d[3]]
        var r = 0
        for (k, v) in bits.enumerated() { r |= v << k }
        return UInt8(r)
    }

    private static func four(_ b: UInt8) -> Int? { let v = fours[Int(b)]; return v < 0 ? nil : Int(v) }

    private static func eighteen(_ b: [UInt8], _ i: Int) -> Int {
        guard i + 2 < b.count else { return 0x3F | 0x1F << 6 }
        let x = Int(b[i]), y = Int(b[i + 1]), z = Int(b[i + 2])
        var v: Int = (x >> 2) & 1
        v |= ((x >> 4) & 7) << 1
        v |= (y & 0x7F) << 4
        v |= (z & 0x7F) << 11
        return v
    }

    private static let nationalPlaces = [0x23, 0x24, 0x40, 0x5B, 0x5C, 0x5D, 0x5E, 0x5F, 0x60, 0x7B, 0x7C, 0x7D, 0x7E]
    private static let nationals: [[Character]] = ([
        "£$@←½→↑#―¼‖¾÷", "#$§ÄÖÜ^_°äöüß", "#¤ÉÄÖÅÜ_éäöåü", "£$é°ç→↑#ùàòèì",
                                                   "éïàëêùî#èâôûç", "ç$¡áéíóú¿üñèà", "#ůčťžýířéáěúš", "£$@←½→↑#―¼‖¾÷",
    ] as [String]).map { Array($0) }
    private static let polish = Array("#ńąŻŚŁćóężśłź")
    private static let marks = ["", "\u{300}", "\u{301}", "\u{302}", "\u{303}", "\u{304}", "\u{306}", "\u{307}", "\u{308}", "\u{323}", "\u{30A}", "\u{327}",
                                "\u{332}", "\u{30B}", "\u{328}", "\u{30C}"]
    private static let more = Array(" ¡¢£$¥#§¤‘“«←↑→↓°±²³×µ¶·÷’”»¼½¾¿" + "                " + "―¹®©™♪₠‰α   ⅛⅜⅝⅞" + "ΩÆÐªĦ ĲĿŁØŒºÞŦŊŉ" + "ĸæđðħıĳŀłøœßþŧŋ■")
}
