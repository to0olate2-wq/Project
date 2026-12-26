import Foundation

/// A playlist's TV guide as last read, kept on the phone in the same compact form as its channels: the guide is there
/// the moment the app opens, and a provider's file (often 50 to 200 MB) isn't downloaded again at every start.
public struct GuidePack: Sendable, Equatable {
    public var programs: [String: [Program]]
    public var logos: [String: String]
    public var savedAt: Int64
    /// What it was read from (links and time shifts): another answer means it has to be read again.
    public var from: String

    public init(programs: [String: [Program]], logos: [String: String], savedAt: Int64, from: String) {
        self.programs = programs; self.logos = logos; self.savedAt = savedAt; self.from = from
    }

    private static let mark: [UInt8] = Array("TPGUID01".utf8)

    public func encoded() -> Data {
        var w = ChannelPack.Writer()
        w.out.reserveCapacity(programs.count * 4_000 + 1_024)
        w.out.append(contentsOf: Self.mark)
        w.signed(savedAt)
        w.text(from)
        w.number(logos.count)
        for (k, v) in logos { w.text(k); w.text(v) }
        // A programme's name comes back again and again (the news, a series): written once and pointed at.
        var table: [String: Int] = [:]
        w.number(programs.count)
        for (key, list) in programs {
            w.text(key)
            w.number(list.count)
            var last: Int64 = 0
            for p in list {
                w.signed(p.start - last)
                w.signed(p.stop - p.start)
                last = p.start
                w.number((p.film ? 1 : 0) | (p.tag.isEmpty ? 0 : 2) | (p.desc.isEmpty ? 0 : 4))
                if let i = table[p.title] {
                    w.number(i + 1)
                } else {
                    table[p.title] = table.count
                    w.number(0)
                    w.text(p.title)
                }
                if !p.tag.isEmpty { w.text(p.tag) }
                if !p.desc.isEmpty { w.text(p.desc) }
            }
        }
        return Data(w.out)
    }

    /// nil for anything unexpected: the guide is downloaded again.
    public static func decode(_ data: Data) -> GuidePack? {
        data.withUnsafeBytes { raw -> GuidePack? in
            var r = ChannelPack.Reader(b: raw.bindMemory(to: UInt8.self))
            return try? read(&r)
        }
    }

    private static func read(_ r: inout ChannelPack.Reader) throws -> GuidePack {
        for m in mark { guard try r.byte() == m else { throw ChannelPack.Damaged() } }
        let saved = try r.signed(), from = try r.text()
        var logos: [String: String] = [:]
        for _ in 0..<(try r.count()) { let k = try r.text(); logos[k] = try r.text() }
        var titles: [String] = []
        let channels = try r.count()
        var out: [String: [Program]] = [:]
        out.reserveCapacity(channels)
        for _ in 0..<channels {
            let key = try r.text(), n = try r.count()
            var list: [Program] = []
            list.reserveCapacity(n)
            var last: Int64 = 0
            for _ in 0..<n {
                let start = last &+ (try r.signed())
                let stop = start &+ (try r.signed())
                last = start
                let has = try r.number(), at = try r.number()
                let title: String
                if at == 0 {
                    title = try r.text()
                    titles.append(title)
                } else {
                    guard at <= UInt64(titles.count) else { throw ChannelPack.Damaged() }
                    title = titles[Int(at) - 1]
                }
                let tag = has & 2 != 0 ? try r.text() : ""
                let desc = has & 4 != 0 ? try r.text() : ""
                list.append(Program(start: start, stop: stop, title: title, desc: desc, film: has & 1 != 0, tag: tag))
            }
            out[key] = list
        }
        return GuidePack(programs: out, logos: logos, savedAt: saved, from: from)
    }
}
