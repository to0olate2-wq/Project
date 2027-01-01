import Foundation

/// Closed captions (CEA-608, "Closed captions 1" to "4"): the subtitles American channels hide inside their picture. Read here
/// so the app writes them over the picture itself, as it does a channel's other subtitles (DvbSubtitles.swift): drawn by VLC,
/// the channel stuttered for as long as they were on (Ahmed, Jan 1 2027).
public struct CaptionDecoder: Sendable {
    /// Two letters, or one order, from the picture's first or second field.
    public struct Pair: Equatable, Sendable {
        public var field: Int, a: UInt8, b: UInt8
        public init(field: Int, a: UInt8, b: UInt8) { self.field = field; self.a = a; self.b = b }
    }

    private struct Cell: Equatable, Sendable { var letter: Character; var colour: Int }
    private typealias Screen = [[Cell?]]
    private enum Mode: Equatable { case none, popOn, paintOn, rollUp(Int), text }

    private static let rows = 15, columns = 32
    private static let blank = Screen(repeating: [Cell?](repeating: nil, count: columns), count: rows)

    private let field: Int, channel: Int
    private var mode = Mode.none
    private var shown = Self.blank, coming = Self.blank
    private var row = 14, column = 0, colour = 7
    /// Whose letters come now: this field's first channel or its second (0: programme notes, not captions).
    private var speaking = 0
    private var order: [UInt8] = []
    private var lines: [DvbPage.Line] = []

    /// [number]: 1 to 4, as they are listed.
    public init(number: Int) {
        field = number > 2 ? 2 : 1
        channel = number == 2 || number == 4 ? 2 : 1
    }

    /// What one picture carries; the captions as they are now, when they changed.
    public mutating func take(_ pairs: [Pair], pts: Int64) -> DvbPage? {
        for p in pairs where p.field == field { pair(p.a & 0x7F, p.b & 0x7F) }
        let now = words()
        guard now != lines else { return nil }
        lines = now
        // (They end by themselves when the channel stops sending any, as televisions do.)
        return DvbPage(pts: pts, timeout: 16, width: 720, height: 576, regions: [], lines: now)
    }

    private mutating func pair(_ a: UInt8, _ b: UInt8) {
        if a == 0 && b == 0 { return }
        if a < 0x10 { if a > 0 && field == 2 { speaking = 0 }; return }
        guard a < 0x20 else {
            order = []
            if speaking == channel { put(a); if b >= 0x20 { put(b) } }
            return
        }
        speaking = a & 8 != 0 ? 2 : 1
        // Orders are sent twice, in case one is lost.
        if order == [a, b] { order = []; return }
        order = [a, b]
        guard speaking == channel else { return }
        let a = a & 0x17
        if b >= 0x40 { place(a, b); return }
        switch (a, b) {
        case (0x11, 0x20 ... 0x2F):
            colour = Self.colours[Int(b >> 1 & 7)]
            put(0x20)
        case (0x11, 0x30 ... 0x3F): put(Self.special[Int(b - 0x30)])
        case (0x12, 0x20 ... 0x3F): back(); put(Self.more[Int(b - 0x20)])
        case (0x13, 0x20 ... 0x3F): back(); put(Self.more[Int(b)])
        case (0x14 ... 0x15, 0x20 ... 0x2F): does(b)
        case (0x17, 0x21 ... 0x23): column = min(column + Int(b - 0x20), Self.columns - 1)
        default: break
        }
    }

    private mutating func does(_ b: UInt8) {
        switch b {
        case 0x20: mode = .popOn
        case 0x21: back()
        case 0x24: change { r, c in for x in c ..< Self.columns { r[x] = nil } }
        case 0x25, 0x26, 0x27:
            if case .rollUp = mode {} else { shown = Self.blank; coming = Self.blank; row = 14; column = 0 }
            mode = .rollUp(Int(b) - 0x23)
        case 0x29: mode = .paintOn
        case 0x2A, 0x2B: mode = .text
        case 0x2C: shown = Self.blank
        case 0x2D:
            guard case .rollUp(let n) = mode else { return }
            let top = max(row - n + 1, 0)
            for y in 0 ..< Self.rows where y < top || y > row { shown[y] = Self.blank[0] }
            for y in top ..< row { shown[y] = shown[y + 1] }
            shown[row] = Self.blank[0]
            column = 0
        case 0x2E: coming = Self.blank
        case 0x2F:
            swap(&shown, &coming)
            mode = .popOn
        default: break
        }
    }

    /// Where the next letters go, and their colour.
    private mutating func place(_ a: UInt8, _ b: UInt8) {
        guard mode != .text, let first = Self.places[a] else { return }
        let new = first + (b & 0x20 != 0 && a != 0x10 ? 1 : 0), how = Int(b & 0x1F) >> 1
        if case .rollUp(let n) = mode, new != row {
            // The lines already there move with it.
            let kept = (0 ..< n).map { k in row - k >= 0 ? shown[row - k] : Self.blank[0] }
            shown = Self.blank
            for k in 0 ..< n where new - k >= 0 { shown[new - k] = kept[k] }
        }
        row = new
        column = how < 8 ? 0 : (how - 8) * 4
        colour = how < 8 ? Self.colours[how] : 7
    }

    private mutating func change(_ f: (inout [Cell?], Int) -> Void) {
        switch mode {
        case .popOn: f(&coming[row], column)
        case .paintOn, .rollUp: f(&shown[row], column)
        default: break
        }
    }

    private mutating func put(_ c: UInt8) { put(Self.changed[c] ?? Character(UnicodeScalar(c))) }

    private mutating func put(_ l: Character) {
        guard mode != .none, mode != .text else { return }
        let cell = Cell(letter: l, colour: colour)
        change { r, c in r[c] = cell }
        column = min(column + 1, Self.columns - 1)
    }

    private mutating func back() {
        guard mode != .none, mode != .text else { return }
        column = max(column - 1, 0)
        change { r, c in r[c] = nil }
    }

    private func words() -> [DvbPage.Line] {
        shown.enumerated().compactMap { y, r in
            let text = String(r.map { $0?.letter ?? " " }).split(separator: " ").joined(separator: " ")
            guard !text.isEmpty else { return nil }
            // (Places are counted as teletext's: 24 rows.)
            return .init(text: text, colour: r.first { $0.map { $0.letter != " " } ?? false }??.colour ?? 7, row: max((y + 1) * 24 / 15, 1))
        }
    }

    // MARK: Out of the picture

    /// The captions in one coded picture ([d]: what its PES packet carries), H.264's, H.265's or MPEG-2's.
    public enum Kind: Sendable { case mpeg2, h264, h265 }

    public static func pairs(in d: [UInt8], from start: Int, _ kind: Kind) -> [Pair] {
        var out: [Pair] = []
        d.withUnsafeBufferPointer { p in
            let n = p.count
            var i = start, open = -1
            func close(_ end: Int) { if open >= 0 { out += kind == .mpeg2 ? marked(p, open, end) : notes(p, open, end) }; open = -1 }
            while i + 3 < n {
                // Each part begins with 0, 0, 1.
                if p[i + 2] > 1 { i += 3; continue }
                guard p[i] == 0, p[i + 1] == 0, p[i + 2] == 1 else { i += 1; continue }
                close(i)
                let v = p[i + 3]
                switch kind {
                case .mpeg2: if v == 0xB2 { open = i + 4 }
                case .h264: if v & 0x1F == 6 { open = i + 4 }
                case .h265: if v >> 1 & 0x3F == 39 { open = i + 5 }
                }
                i += 4
            }
            close(n)
        }
        return out
    }

    /// The notes ("SEI") beside a picture: captions are one kind of them.
    private static func notes(_ p: UnsafeBufferPointer<UInt8>, _ from: Int, _ to: Int) -> [Pair] {
        guard from < to, to - from < 65_536 else { return [] }
        var b: [UInt8] = [], zeros = 0
        b.reserveCapacity(to - from)
        for k in from ..< to {
            if zeros >= 2 && p[k] == 3 { zeros = 0; continue }
            zeros = p[k] == 0 ? zeros + 1 : 0
            b.append(p[k])
        }
        var out: [Pair] = [], i = 0
        while i + 2 < b.count {
            var type = 0, size = 0
            while i < b.count, b[i] == 0xFF { type += 255; i += 1 }
            guard i < b.count else { break }
            type += Int(b[i]); i += 1
            while i < b.count, b[i] == 0xFF { size += 255; i += 1 }
            guard i < b.count else { break }
            size += Int(b[i]); i += 1
            guard i + size <= b.count else { break }
            if type == 4, size > 7, b[i] == 0xB5, b[i + 1] == 0, b[i + 2] == 0x31 {
                b.withUnsafeBufferPointer { out += marked($0, i + 3, i + size) }
            }
            i += size
        }
        return out
    }

    /// "GA94", 3, how many, and three bytes each.
    private static func marked(_ p: UnsafeBufferPointer<UInt8>, _ from: Int, _ to: Int) -> [Pair] {
        guard from + 7 <= to, p[from] == 0x47, p[from + 1] == 0x41, p[from + 2] == 0x39, p[from + 3] == 0x34, p[from + 4] == 3,
              p[from + 5] & 0x40 != 0 else { return [] }
        var out: [Pair] = [], i = from + 7
        for _ in 0 ..< Int(p[from + 5] & 0x1F) where i + 3 <= to {
            let v = p[i]
            if v & 4 != 0, v & 3 < 2, p[i + 1] & 0x7F != 0 || p[i + 2] & 0x7F != 0 { out.append(Pair(field: Int(v & 3) + 1, a: p[i + 1], b: p[i + 2])) }
            i += 3
        }
        return out
    }

    // MARK: Tables

    /// White, green, blue, cyan, red, yellow, magenta, leaning: in teletext's numbers.
    private static let colours = [7, 2, 4, 6, 1, 3, 5, 7]
    private static let places: [UInt8: Int] = [0x10: 10, 0x11: 0, 0x12: 2, 0x13: 11, 0x14: 13, 0x15: 4, 0x16: 6, 0x17: 8]
    private static let changed: [UInt8: Character] = [0x27: "’", 0x2A: "á", 0x5C: "é", 0x5E: "í", 0x5F: "ó", 0x60: "ú", 0x7B: "ç", 0x7C: "÷",
                                                      0x7D: "Ñ", 0x7E: "ñ", 0x7F: "█"]
    private static let special = Array("®°½¿™¢£♪à èâêîôû")
    private static let more = Array("ÁÉÓÚÜü‘¡*'—©℠•“”ÀÂÇÈÊËëÎÏïÔÙùÛ«»" + "ÃãÍÌìÒòÕõ{}\\^_|~ÄäÖöß¥¤¦ÅåØø┌┐└┘")
}
