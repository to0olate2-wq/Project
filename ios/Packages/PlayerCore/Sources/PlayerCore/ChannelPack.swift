import Foundation

/// A playlist's saved copy, in a compact form of our own: reading 300,000 titles from JSON took the app seconds at
/// every start. It keeps what tidying decided too ([Tidy.Plan]), so a start does no name matching at all.
/// Anything unexpected in the file reads as nil, and the playlist is downloaded again.
public struct ChannelPack: Sendable {
    public var channels: [Channel]
    public var epgUrl: String
    public var serverTz: String
    public var savedAt: Int64
    /// Anything else to keep, as the app encodes it (a MAC portal's extras).
    public var extra: Data
    /// What tidying decided, and the settings it was made with; nil when not made yet.
    public var plan: Tidy.Plan?
    public var clean: Bool
    public var merge: Bool

    public init(channels: [Channel], epgUrl: String, serverTz: String, savedAt: Int64, extra: Data = Data(),
                plan: Tidy.Plan? = nil, clean: Bool = false, merge: Bool = false) {
        self.channels = channels; self.epgUrl = epgUrl; self.serverTz = serverTz; self.savedAt = savedAt
        self.extra = extra; self.plan = plan; self.clean = clean; self.merge = merge
    }

    private static let mark: [UInt8] = Array("TPLIST01".utf8)

    // MARK: Writing

    private struct Writer {
        var out: [UInt8] = []

        mutating func number(_ v: UInt64) {
            var v = v
            while v >= 0x80 { out.append(UInt8(truncatingIfNeeded: v) | 0x80); v >>= 7 }
            out.append(UInt8(v))
        }
        mutating func number(_ v: Int) { number(UInt64(max(v, 0))) }
        /// A number that may be below zero.
        mutating func signed(_ v: Int64) { number(UInt64(bitPattern: (v << 1) ^ (v >> 63))) }
        mutating func text(_ s: String) {
            var s = s
            s.withUTF8 { b in number(b.count); out.append(contentsOf: b) }
        }
    }

    public func encoded() -> Data {
        var w = Writer()
        w.out.reserveCapacity(channels.count * 120 + 1_024)
        w.out.append(contentsOf: Self.mark)
        w.text(epgUrl); w.text(serverTz); w.signed(savedAt)
        w.number(extra.count); w.out.append(contentsOf: extra)
        // Words that repeat (groups, user agents) are written once and pointed at.
        var table: [String: Int] = [:]
        var words: [String] = []
        func place(_ s: String) -> Int {
            if let i = table[s] { return i }
            table[s] = words.count
            words.append(s)
            return words.count - 1
        }
        var body = Writer()
        body.out.reserveCapacity(channels.count * 120)
        for ch in channels {
            var has: UInt64 = 0
            if !ch.logo.isEmpty { has |= 1 }
            if !ch.tvgId.isEmpty { has |= 2 }
            if !ch.userAgent.isEmpty { has |= 4 }
            if !ch.referrer.isEmpty { has |= 8 }
            if !ch.seriesId.isEmpty { has |= 16 }
            if !ch.info.isEmpty { has |= 32 }
            if ch.added != 0 { has |= 64 }
            if !ch.rating.isEmpty { has |= 128 }
            if ch.catchupDays != 0 { has |= 256 }
            if !ch.catchupType.isEmpty { has |= 512 }
            if !ch.catchupSource.isEmpty { has |= 1024 }
            let key = ch.guideKey
            let plainKey = key != nil && !ch.tvgId.isEmpty && key == ch.tvgId.lowercased()
            if plainKey { has |= 2048 } else if key != nil { has |= 4096 }
            let kind: UInt64 = ch.kind == .live ? 0 : (ch.kind == .movie ? 1 : 2)
            body.number(has << 2 | kind)
            body.text(ch.id); body.text(ch.name); body.number(place(ch.group)); body.text(ch.url)
            if has & 1 != 0 { body.text(ch.logo) }
            if has & 2 != 0 { body.text(ch.tvgId) }
            if has & 4 != 0 { body.number(place(ch.userAgent)) }
            if has & 8 != 0 { body.number(place(ch.referrer)) }
            if has & 16 != 0 { body.text(ch.seriesId) }
            if has & 32 != 0 { body.text(ch.info) }
            if has & 64 != 0 { body.signed(ch.added) }
            if has & 128 != 0 { body.text(ch.rating) }
            if has & 256 != 0 { body.signed(Int64(ch.catchupDays)) }
            if has & 512 != 0 { body.number(place(ch.catchupType)) }
            if has & 1024 != 0 { body.text(ch.catchupSource) }
            if has & 4096 != 0 { body.text(key ?? "") }
        }
        w.number(words.count)
        for s in words { w.text(s) }
        w.number(channels.count)
        w.out.append(contentsOf: body.out)
        if let plan {
            w.out.append(1 | (clean ? 2 : 0) | (merge ? 4 : 0))
            w.number(plan.names.count)
            for (i, c) in plan.names {
                w.number(Int(i)); w.text(c.display); w.text(c.quality ?? "")
            }
            if let shown = plan.shown {
                w.out.append(1)
                w.number(shown.count)
                var last: Int64 = -1
                for i in shown { w.signed(Int64(i) - last); last = Int64(i) } // mostly 1 after the other
            } else {
                w.out.append(0)
            }
            w.number(plan.versions.count)
            for v in plan.versions {
                w.number(v.count)
                for i in v { w.number(Int(i)) }
            }
        } else {
            w.out.append(0)
        }
        return Data(w.out)
    }

    // MARK: Reading

    private struct Damaged: Error {}

    private struct Reader {
        let b: UnsafeBufferPointer<UInt8>
        var at = 0

        mutating func byte() throws -> UInt8 {
            guard at < b.count else { throw Damaged() }
            defer { at += 1 }
            return b[at]
        }
        mutating func number() throws -> UInt64 {
            var v: UInt64 = 0, shift: UInt64 = 0
            while true {
                let x = try byte()
                v |= UInt64(x & 0x7F) << shift
                if x & 0x80 == 0 { return v }
                shift += 7
                if shift > 63 { throw Damaged() }
            }
        }
        /// How many of something follow: never more than the bytes left.
        mutating func count() throws -> Int {
            let v = try number()
            guard v <= UInt64(b.count - at) else { throw Damaged() }
            return Int(v)
        }
        mutating func signed() throws -> Int64 {
            let v = try number()
            return Int64(bitPattern: v >> 1) ^ -Int64(bitPattern: v & 1)
        }
        mutating func text() throws -> String {
            let n = try count()
            if n == 0 { return "" }
            defer { at += n }
            return String(decoding: UnsafeBufferPointer(rebasing: b[at..<(at + n)]), as: UTF8.self)
        }
    }

    public static func decode(_ data: Data) -> ChannelPack? {
        data.withUnsafeBytes { raw -> ChannelPack? in
            var r = Reader(b: raw.bindMemory(to: UInt8.self))
            return try? read(&r)
        }
    }

    private static func read(_ r: inout Reader) throws -> ChannelPack {
        for m in mark { guard try r.byte() == m else { throw Damaged() } }
        let epg = try r.text(), tz = try r.text(), saved = try r.signed()
        let extraCount = try r.count()
        let extra = Data(r.b[r.at..<(r.at + extraCount)])
        r.at += extraCount
        let wordCount = try r.count()
        var words: [String] = []
        words.reserveCapacity(wordCount)
        for _ in 0..<wordCount { words.append(try r.text()) }
        func word(_ i: UInt64) throws -> String {
            guard i < UInt64(words.count) else { throw Damaged() }
            return words[Int(i)]
        }
        let n = try r.count()
        var channels: [Channel] = []
        channels.reserveCapacity(n)
        for _ in 0..<n {
            let head = try r.number()
            let has = head >> 2
            let kind: Kind = head & 3 == 0 ? .live : (head & 3 == 1 ? .movie : .series)
            let id = try r.text(), name = try r.text(), group = try word(r.number()), url = try r.text()
            let logo = has & 1 != 0 ? try r.text() : ""
            let tvg = has & 2 != 0 ? try r.text() : ""
            let agent = has & 4 != 0 ? try word(r.number()) : ""
            let referrer = has & 8 != 0 ? try word(r.number()) : ""
            let series = has & 16 != 0 ? try r.text() : ""
            let info = has & 32 != 0 ? try r.text() : ""
            let added = has & 64 != 0 ? try r.signed() : 0
            let rating = has & 128 != 0 ? try r.text() : ""
            let days = has & 256 != 0 ? Int(truncatingIfNeeded: try r.signed()) : 0
            let type = has & 512 != 0 ? try word(r.number()) : ""
            let source = has & 1024 != 0 ? try r.text() : ""
            var ch = Channel(id: id, name: name, group: group, url: url, logo: logo, tvgId: tvg, kind: kind, userAgent: agent,
                             referrer: referrer, seriesId: series, info: info, added: added, rating: rating,
                             catchupDays: days, catchupType: type, catchupSource: source)
            if has & 2048 != 0 { ch.guideKey = tvg.lowercased() } else if has & 4096 != 0 { ch.guideKey = try r.text() }
            channels.append(ch)
        }
        var pack = ChannelPack(channels: channels, epgUrl: epg, serverTz: tz, savedAt: saved, extra: extra)
        let flags = try r.byte()
        guard flags & 1 != 0 else { return pack }
        func at(_ v: Int64) throws -> Int32 {
            guard v >= 0, v < Int64(n) else { throw Damaged() }
            return Int32(v)
        }
        var plan = Tidy.Plan()
        for _ in 0..<(try r.count()) {
            let i = try at(Int64(clamping: r.number()))
            let display = try r.text(), quality = try r.text()
            plan.names[i] = Tidy.Clean(display: display, quality: quality.isEmpty ? nil : quality)
        }
        if try r.byte() == 1 {
            let count = try r.count()
            var shown: [Int32] = []
            shown.reserveCapacity(count)
            var last: Int64 = -1
            for _ in 0..<count {
                last &+= try r.signed()
                shown.append(try at(last))
            }
            plan.shown = shown
        }
        for _ in 0..<(try r.count()) {
            var v: [Int32] = []
            for _ in 0..<(try r.count()) { v.append(try at(Int64(clamping: r.number()))) }
            plan.versions.append(v)
        }
        pack.plan = plan
        pack.clean = flags & 2 != 0
        pack.merge = flags & 4 != 0
        return pack
    }
}

/// Everything the app looks up in an open playlist, made once and away from the screen.
public struct PreparedList: Sendable {
    /// As the provider lists it, with each live channel's guide key worked out.
    public var raw: [Channel]
    /// Tidied, with names and pictures changed by hand, in the provider's order.
    public var natural: [Channel]
    /// The same in your own order: what the lists show.
    public var shown: [Channel]
    public var versions: [String: [Channel]]
    public var byId: [String: Channel]
    /// "<kind>|<group>" → its channels, as shown.
    public var byGroup: [String: [Channel]]
    /// Each kind's channels, and its groups' names, in the order shown.
    public var byKind: [Kind: [Channel]]
    public var groups: [Kind: [String]]
    /// Films and series the provider dated, newest first (the first [newestKept]).
    public var newest: [Kind: [Channel]]
    public static let newestKept = 2_000
    public var plan: Tidy.Plan
    public var clean: Bool
    public var merge: Bool

    /// [plan]: what tidying decided for this very list before, when it was made with the same settings.
    public static func make(_ list: [Channel], plan kept: Tidy.Plan? = nil, clean: Bool, merge: Bool,
                            edits: [String: ChannelEdit] = [:], order: Arrangement = Arrangement()) -> PreparedList {
        let raw = withGuideKeys(list)
        let plan = kept ?? Tidy.plan(raw, clean: clean, merge: merge)
        let t = Tidy.result(raw, plan)
        let natural = edits.isEmpty ? t.shown : t.shown.map { Arrange.edited($0, edits[$0.id]) }
        let shown = Arrange.apply(natural, order)
        var byId = Dictionary<String, Channel>(minimumCapacity: t.all.count)
        for ch in t.all where byId[ch.id] == nil { byId[ch.id] = edits.isEmpty ? ch : Arrange.edited(ch, edits[ch.id]) }
        var byKind: [Kind: [Channel]] = [:], groups: [Kind: [String]] = [:], newest: [Kind: [Channel]] = [:]
        for kind in Kind.allCases {
            let mine = shown.filter { $0.kind == kind }
            byKind[kind] = mine
            var seen = Set<String>(), names: [String] = [], last: String?
            for ch in mine where ch.group != last {
                last = ch.group
                if seen.insert(ch.group).inserted { names.append(ch.group) }
            }
            groups[kind] = names
            if kind != .live {
                let dated = mine.filter { $0.added > 0 && (kind != .series || $0.isSeriesFolder) }
                newest[kind] = Array(dated.map { ($0.added, $0) }.sorted { $0.0 > $1.0 }.prefix(newestKept).map(\.1))
            }
        }
        return PreparedList(raw: raw, natural: natural, shown: shown, versions: t.versions, byId: byId,
                            byGroup: grouped(shown), byKind: byKind, groups: groups, newest: newest,
                            plan: plan, clean: clean, merge: merge)
    }

    public static func grouped(_ list: [Channel]) -> [String: [Channel]] {
        // Lists come group after group: one look-up a run, not one a channel.
        var by: [String: [Channel]] = [:]
        var i = 0
        while i < list.count {
            let kind = list[i].kind, group = list[i].group
            var j = i + 1
            while j < list.count, list[j].kind == kind, list[j].group == group { j += 1 }
            by["\(kind.rawValue)|\(group)", default: []].append(contentsOf: list[i..<j])
            i = j
        }
        return by
    }

    /// Live channels with their guide key kept, so no name is read again each time a row is drawn.
    static func withGuideKeys(_ list: [Channel]) -> [Channel] {
        let need = list.indices.filter { list[$0].kind == .live && list[$0].guideKey == nil }
        if need.isEmpty { return list }
        let keys = Tidy.inParallel(need) { list[$0].epgKey }
        var out = list
        for (n, i) in need.enumerated() { out[i].guideKey = keys[n] }
        return out
    }
}
