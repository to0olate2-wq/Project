import Foundation

/// Links guide channels to playlist channels, by the same scores as Android's GuideMatcher.
///
/// A hand-picked guide beats a tvg-id match, which beats a name match; name matches from the same
/// country beat those from another ("FR: beIN Sports 1" must not get the Arabic beIN 1 schedule).
/// Each playlist channel then takes programmes from its single best guide channel only.
public final class GuideMatcher {
    public static let scorePicked = 100
    /// Only ever a "+1" channel taking its main channel's guide (every other match scores 1 or more).
    public static let scoreDelayed = 0
    public static let scoreId = 50

    public private(set) var keys = Set<String>()
    private var byId: [String: Set<String>] = [:]
    private var byName: [String: Set<String>] = [:]
    private var byLoose: [String: Set<String>] = [:]
    private var countryOfKey: [String: String?] = [:]
    /// guide id (lowercase) → keys the user pointed at it
    private var forced: [String: Set<String>] = [:]
    /// Keys with a hand-picked guide (or "no guide"): automatic matching leaves them alone.
    private var pinned = Set<String>()
    private let banned: [String: Set<String>]
    /// How far back to keep programmes per key: longer for channels with replay.
    public private(set) var pastMs: [String: Int64] = [:]
    /// "BBC One +1" → the main channel's name ("bbcone") → its keys and their delay in hours.
    private var delayedByName: [String: [String: Int]] = [:]
    /// Key → its delay in ms, for keys of "+1" / "+2" channels.
    public private(set) var delayOf: [String: Int64] = [:]

    public init(channels: [Channel], overrides: [String: String] = [:], banned: [String: Set<String>] = [:]) {
        self.banned = banned
        for ch in channels where ch.kind == .live {
            let key = ch.epgKey
            keys.insert(key)
            if !ch.tvgId.trimmingCharacters(in: .whitespaces).isEmpty { byId[ch.tvgId.lowercased(), default: []].insert(key) }
            let n = normName(ch.name)
            if n.count >= 2 { byName[n, default: []].insert(key) }
            let l = looseName(ch.name)
            if l.count >= 3 { byLoose[l, default: []].insert(key) }
            if countryOfKey[key] == nil { countryOfKey[key] = .some(countryOf(name: ch.name, group: ch.group)) }
            // A "+1" channel shows its main channel an hour later: its guide is the main one's, moved.
            if let d = Self.delayed(ch.name), d.base.count >= 2 {
                delayedByName[d.base, default: [:]][key] = d.hours
                delayOf[key] = Int64(d.hours) * 3_600_000
            }
            // The guide shows up to 3 days back; keeping more only costs memory.
            let past: Int64 = ch.catchupDays > 0 ? Int64(min(ch.catchupDays, 3)) * 86_400_000 : 4 * 3_600_000
            if past > (pastMs[key] ?? 0) { pastMs[key] = past }
        }
        for (key, guideId) in overrides where keys.contains(key) {
            pinned.insert(key)
            if !guideId.isEmpty { forced[guideId.lowercased(), default: []].insert(key) }
        }
    }

    private func country(of key: String) -> String? { countryOfKey[key] ?? nil }

    /// Scores of the playlist keys a guide channel could feed (higher is better).
    public func candidates(_ guideId: String, _ displayNames: [String]) -> [String: Int] {
        var out: [String: Int] = [:]
        let gid = guideId.lowercased()
        func offer(_ key: String, _ score: Int) {
            if pinned.contains(key) { return }
            if banned[key]?.contains(gid) == true { return }
            if score > (out[key] ?? -1) { out[key] = score }
        }
        forced[gid]?.forEach { out[$0] = Self.scorePicked }
        byId[gid]?.forEach { offer($0, Self.scoreId) }
        let c = guideCountry(guideId)
        var strict = Set<String>()
        var loose = Set<String>()
        for name in displayNames {
            strict.insert(normName(name))
            loose.insert(looseName(name))
        }
        // ids like "MBC1.ae" or "bbc.one.uk" double as names
        let stem = guideId.lastIndex(of: ".").map { String(guideId[..<$0]) } ?? guideId
        strict.insert(normName(stem))
        loose.insert(looseName(stem.replacingOccurrences(of: ".", with: " ")))
        for n in strict { byName[n]?.forEach { k in offer(k, 1 + 2 * countryAgreement(country(of: k), c)) } }
        for n in strict {
            delayedByName[n]?.forEach { k, _ in
                if countryAgreement(country(of: k), c) > 0 { offer(k, Self.scoreDelayed) }
            }
        }
        for n in loose where n.count >= 3 {
            byLoose[n]?.forEach { k in
                let agree = countryAgreement(country(of: k), c)
                if agree > 0 { offer(k, 2 * agree) }
            }
        }
        return out
    }

    private static let plus = Pattern(#"^\+([1-3])h?$"#)

    /// "BBC One +1" → ("bbcone", 1); "MBC 2" or "Fox+" → nil.
    public static func delayed(_ name: String) -> (base: String, hours: Int)? {
        let words = nameWords(name)
        guard words.count >= 2, let last = words.last, let m = plus.first(in: last), let hours = Int(m.group(1)) else { return nil }
        return (words.dropLast().joined(), hours)
    }
}

/// Picks, for each playlist key, the one guide channel that feeds it. Guide channels are offered in
/// file order; a later one only takes a key over when it scores strictly higher.
struct Assignment {
    let matcher: GuideMatcher
    private var best: [String: (String, Int)] = [:] // key → (guide id, score)

    init(matcher: GuideMatcher) { self.matcher = matcher }

    /// Keys fed by their main channel's guide ("+1"), and by how much later.
    func delays() -> [String: Int64] {
        var out: [String: Int64] = [:]
        for (k, v) in best where v.1 == GuideMatcher.scoreDelayed { out[k] = matcher.delayOf[k] ?? 0 }
        return out
    }

    mutating func offer(_ guideId: String, _ names: [String]) {
        for (key, score) in matcher.candidates(guideId, names) {
            if let cur = best[key], score <= cur.1 { continue }
            best[key] = (guideId, score)
        }
    }

    /// guide id → keys it feeds
    func result() -> [String: Set<String>] {
        var out: [String: Set<String>] = [:]
        for (key, v) in best { out[v.0, default: []].insert(key) }
        return out
    }
}

/// What reading one guide source gave.
public struct ParsedGuide: Sendable {
    /// Playlist key → its programmes, sorted by start.
    public var programs: [String: [Program]]
    /// Every channel the file lists.
    public var channels: [GuideChannel]
    /// Playlist key → the logo the guide gives the channel that feeds it.
    public var logos: [String: String]
    /// Playlist key → the id of the guide channel that feeds it.
    public var fedBy: [String: String]
}

public enum Epg {
    /// Reads an XMLTV file (plain or .gz) and returns programmes for matched channels plus the list of
    /// every channel the file offers. [shiftMs] corrects guides with a wrong time zone.
    public static func parse(file: URL, matcher: GuideMatcher, now: Int64, source: String = "", shiftMs: Int64 = 0) throws -> ParsedGuide {
        var url = file
        var temp: URL?
        if try GZip.isGzip(file) {
            let out = FileManager.default.temporaryDirectory.appendingPathComponent("guide-\(UUID().uuidString).xml")
            try GZip.decompress(file, to: out)
            url = out
            temp = out
        }
        defer { if let temp { try? FileManager.default.removeItem(at: temp) } }
        guard let parser = XMLParser(contentsOf: url) else { throw LoadError.empty("The guide file can't be read") }
        return run(parser, matcher: matcher, now: now, source: source, shiftMs: shiftMs)
    }

    /// The same, from a guide held in memory (plain XML or gzip).
    public static func parse(data: Data, matcher: GuideMatcher, now: Int64, source: String = "", shiftMs: Int64 = 0) throws -> ParsedGuide {
        let xml = GZip.isGzip(data) ? try GZip.decompress(data) : data
        return run(XMLParser(data: xml), matcher: matcher, now: now, source: source, shiftMs: shiftMs)
    }

    static func run(_ parser: XMLParser, matcher: GuideMatcher, now: Int64, source: String, shiftMs: Int64) -> ParsedGuide {
        let reader = XMLTVReader(matcher: matcher, now: now, source: source, shiftMs: shiftMs)
        parser.delegate = reader
        parser.shouldProcessNamespaces = false
        parser.shouldResolveExternalEntities = false
        _ = parser.parse() // broken guide files are common: keep whatever was read
        return reader.finish()
    }

    private static let sxxexx = Pattern(#"s\s*(\d{1,3})\s*[ .:-]?\s*e\s*(\d{1,4})"#, caseInsensitive: true)
    private static let nxn = Pattern(#"^(\d{1,2})x(\d{1,3})$"#)
    private static let epOnly = Pattern(#"^(?:ep\.?|episode)\s*(\d{1,4})$"#, caseInsensitive: true)

    /// "S2 E5" from an <episode-num>: "xmltv_ns" counts from 0 ("1.4.0/1" = season 2, episode 5),
    /// "onscreen" is written as shown ("S02E05", "2x05", "Ep. 5"). Anything else: "".
    public static func episodeLabel(system: String?, _ raw: String) -> String {
        let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if t.isEmpty || t.count > 40 { return "" }
        if system == "xmltv_ns" {
            let parts = t.split(separator: ".", omittingEmptySubsequences: false).map(String.init)
            func num(_ i: Int) -> Int? {
                guard i < parts.count else { return nil }
                let p = parts[i].split(separator: "/", omittingEmptySubsequences: false).first.map(String.init) ?? ""
                return Int(p.trimmingCharacters(in: .whitespaces))
            }
            let season = num(0).map { $0 + 1 }
            let ep = num(1).map { $0 + 1 }
            if let season, let ep { return "S\(season) E\(ep)" }
            if let ep { return "E\(ep)" }
            return ""
        }
        if let system, system != "onscreen", system != "SxxExx" { return "" }
        if let m = sxxexx.first(in: t), let s = Int(m.group(1)), let e = Int(m.group(2)) { return "S\(s) E\(e)" }
        if let m = nxn.first(in: t), let s = Int(m.group(1)), let e = Int(m.group(2)) { return "S\(s) E\(e)" }
        if let m = epOnly.first(in: t), let e = Int(m.group(1)) { return "E\(e)" }
        return ""
    }

    /// Index of the last programme starting at or before [now] (lists are sorted by start), or -1.
    static func lastStarted(_ list: [Program], _ now: Int64) -> Int {
        var lo = 0
        var hi = list.count - 1
        var found = -1
        while lo <= hi {
            let mid = (lo + hi) >> 1
            if list[mid].start <= now { found = mid; lo = mid + 1 } else { hi = mid - 1 }
        }
        return found
    }

    /// What's on now.
    public static func current(_ list: [Program]?, _ now: Int64) -> Program? {
        guard let list, !list.isEmpty else { return nil }
        let i = lastStarted(list, now)
        if i < 0 { return nil }
        for j in stride(from: i, through: max(0, i - 3), by: -1) { // a few guides overlap entries
            if list[j].contains(now) { return list[j] }
        }
        return nil
    }

    public static func next(_ list: [Program]?, _ now: Int64) -> Program? {
        guard let list, !list.isEmpty else { return nil }
        let i = lastStarted(list, now) + 1
        return i < list.count ? list[i] : nil
    }

    /// XMLTV time like "20261020143000 +0400" → epoch ms (0 if invalid).
    public static func parseTime(_ s: String?) -> Int64 {
        guard let s else { return 0 }
        let b = Array(s.utf8)
        if b.count < 14 { return 0 }
        func d(_ i: Int) -> Int? {
            guard i < b.count else { return nil }
            let c = Int(b[i]) - 48
            return (0...9).contains(c) ? c : nil
        }
        func two(_ i: Int) -> Int? {
            guard let a = d(i), let c = d(i + 1) else { return nil }
            return a * 10 + c
        }
        guard let y1 = two(0), let y2 = two(2), let mo = two(4), let day = two(6),
              let h = two(8), let mi = two(10), let se = two(12) else { return 0 }
        let y = y1 * 100 + y2
        var t = ((daysFromCivil(y, mo, day) * 24 + Int64(h)) * 60 + Int64(mi)) * 60 + Int64(se)
        var i = 14
        while i < b.count && b[i] == 32 { i += 1 }
        // "+0400", and "+04:00" or "+04" as some guides write it.
        if i + 2 < b.count && (b[i] == 43 || b[i] == 45) {
            var j = i + 1
            guard let hours = two(j) else { return 0 }
            j += 2
            if j < b.count && b[j] == 58 { j += 1 }
            var minutes = 0
            if j + 1 < b.count {
                guard let m = two(j) else { return 0 }
                minutes = m
            }
            let off = Int64(hours * 3600 + minutes * 60)
            t -= b[i] == 43 ? off : -off
        }
        return t * 1000
    }

    private static func daysFromCivil(_ year: Int, _ m: Int, _ d: Int) -> Int64 {
        let y = m <= 2 ? year - 1 : year
        let era = (y >= 0 ? y : y - 399) / 400
        let yoe = y - era * 400
        let doy = (153 * (m > 2 ? m - 3 : m + 9) + 2) / 5 + d - 1
        let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return Int64(era) * 146_097 + Int64(doe) - 719_468
    }
}

/// Films on now: the guide's category says so ("Movie", "Film", "Spielfilm", "أفلام"…).
public enum FilmsOnNow {
    static let category = Pattern(
        #"\b(movies?|films?|feature film|spielfilm|pel[ií]culas?|filmes?|cin[eé]ma)\b|فيلم|أفلام|افلام|سينما"#,
        caseInsensitive: true)
    static let channel = Pattern(
        #"(movies?|\bfilms?|film\d|\bcin[eé]ma|cinemax|\bkino|pel[ií]culas|filmes|فيلم|أفلام|افلام|سينما)"#,
        caseInsensitive: true)

    public static func isFilmCategory(_ text: String) -> Bool { category.contains(text) }
    public static func isFilmChannel(_ ch: Channel) -> Bool { channel.contains(ch.group) || channel.contains(ch.name) }
}

/// Streams through an XMLTV file once, keeping only programmes of channels the playlist has.
final class XMLTVReader: NSObject, XMLParserDelegate {
    let matcher: GuideMatcher
    let now: Int64
    let source: String
    let shiftMs: Int64
    let future: Int64
    let descFrom: Int64
    let descTo: Int64

    var out: [String: [Program]] = [:]
    var names: [String: [String]] = [:]
    var nameOrder: [String] = []
    var icons: [String: String] = [:]
    var routes: [String: Set<String>]?
    var delays: [String: Int64] = [:]
    var late: [String: Set<String>] = [:]
    var taken: Set<String>?
    var pool: [String: String] = [:]

    var channelId: String?
    var targets = Set<String>()
    var start: Int64 = 0
    var stop: Int64 = 0
    var title = ""
    var desc = ""
    var film = false
    var isNew = false
    var episode = ""
    var keepDesc = false
    /// The element whose text is being collected, and the text so far.
    var collecting: String?
    var text = ""
    var episodeSystem: String?

    init(matcher: GuideMatcher, now: Int64, source: String, shiftMs: Int64) {
        self.matcher = matcher
        self.now = now
        self.source = source
        self.shiftMs = shiftMs
        future = now + 48 * 3_600_000
        descFrom = now - 6 * 3_600_000
        descTo = now + 24 * 3_600_000
    }

    func shared(_ s: String) -> String {
        if let v = pool[s] { return v }
        pool[s] = s
        return s
    }

    func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName: String?, attributes a: [String: String] = [:]) {
        switch name {
        case "channel":
            if let id = a["id"] {
                channelId = id
                if names[id] == nil { names[id] = []; nameOrder.append(id) }
            } else {
                channelId = nil
            }
        case "display-name":
            if channelId != nil { collect(name) }
        case "icon":
            // A channel's logo: used where the playlist gives none.
            if let id = channelId, let src = a["src"]?.trimmingCharacters(in: .whitespaces), src.hasPrefix("http"), icons[id] == nil {
                icons[id] = src
            }
        case "new":
            if keepDesc && !targets.isEmpty { isNew = true }
        case "episode-num":
            if keepDesc && !targets.isEmpty && episode.isEmpty { episodeSystem = a["system"]; collect(name) }
        case "programme":
            startProgramme(a)
        case "title":
            if !targets.isEmpty && title.isEmpty { collect(name) }
        case "desc":
            if keepDesc && !targets.isEmpty && desc.isEmpty { collect(name) }
        case "category":
            if !targets.isEmpty && !film { collect(name) }
        default:
            break
        }
    }

    func collect(_ element: String) {
        collecting = element
        text = ""
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        if collecting != nil { text += string }
    }

    func parser(_ parser: XMLParser, foundCDATA CDATABlock: Data) {
        if collecting != nil { text += String(decoding: CDATABlock, as: UTF8.self) }
    }

    func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
        if let c = collecting, c == name {
            collecting = nil
            let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
            switch name {
            case "display-name": if let id = channelId { names[id, default: []].append(t) }
            case "episode-num": episode = Epg.episodeLabel(system: episodeSystem, t)
            case "title": title = shared(t)
            case "desc": desc = shared(String(t.prefix(240)))
            case "category": film = FilmsOnNow.isFilmCategory(t)
            default: break
            }
            text = ""
        }
        if name == "programme" { endProgramme() }
    }

    func startProgramme(_ a: [String: String]) {
        channelId = nil
        // All <channel> entries come first: decide who feeds whom once, up front.
        let r: [String: Set<String>]
        if let routes {
            r = routes
        } else {
            var assign = Assignment(matcher: matcher)
            for id in nameOrder { assign.offer(id, names[id] ?? []) }
            delays = assign.delays()
            r = assign.result()
            routes = r
        }
        let id = a["channel"] ?? ""
        // Some files have programmes for channels they never declared.
        var keys: Set<String>
        if let k = r[id] {
            keys = k
        } else if names[id] != nil {
            keys = []
        } else if let k = late[id] {
            keys = k
        } else {
            if taken == nil { taken = Set(r.values.flatMap { $0 }) }
            let found = Set(matcher.candidates(id, []).filter { $0.value > GuideMatcher.scoreDelayed }.keys
                .filter { !taken!.contains($0) })
            taken!.formUnion(found)
            late[id] = found
            keys = found
        }
        if keys.isEmpty {
            targets = [] // most programmes: skip without reading anything
        } else {
            start = Epg.parseTime(a["start"])
            stop = Epg.parseTime(a["stop"])
            if stop <= start { stop = start + 30 * 60_000 }
            start += shiftMs
            stop += shiftMs
            keepDesc = start >= descFrom && start <= descTo
            if start > shiftMs && start < future {
                let s = stop
                targets = keys.filter { k in s > now - (matcher.pastMs[k] ?? 0) }
            } else {
                targets = []
            }
        }
        title = ""
        desc = ""
        film = false
        isNew = false
        episode = ""
    }

    func endProgramme() {
        if !targets.isEmpty {
            let tag: String
            if isNew && !episode.isEmpty { tag = shared("New · \(episode)") } else if isNew { tag = "New" } else { tag = episode }
            let prog = Program(start: start, stop: stop, title: title, desc: desc, film: film, tag: tag)
            for k in targets {
                // A "+1" channel fed by its main channel's guide: the same programmes, later.
                let d = delays[k] ?? 0
                var p = prog
                if d != 0 { p.start += d; p.stop += d }
                out[k, default: []].append(p)
            }
        }
        targets = []
    }

    func finish() -> ParsedGuide {
        for k in Array(out.keys) {
            var list = out[k]!
            list.sort { $0.start < $1.start }
            // Drop overlaps some guides contain (repeated or stacked entries).
            var i = 1
            while i < list.count {
                if list[i].start < list[i - 1].stop && list[i].start == list[i - 1].start { list.remove(at: i) } else { i += 1 }
            }
            out[k] = list
        }
        let listed = nameOrder.map { id in
            GuideChannel(id: id, name: names[id]?.first { !$0.trimmingCharacters(in: .whitespaces).isEmpty } ?? id,
                         source: source, logo: icons[id] ?? "")
        }
        var logos: [String: String] = [:]
        var fedBy: [String: String] = [:]
        for (id, keys) in routes ?? [:] {
            for k in keys {
                if let url = icons[id], logos[k] == nil { logos[k] = url }
                fedBy[k] = id
            }
        }
        for (id, keys) in late { for k in keys where fedBy[k] == nil { fedBy[k] = id } }
        return ParsedGuide(programs: out, channels: listed, logos: logos, fedBy: fedBy)
    }
}
