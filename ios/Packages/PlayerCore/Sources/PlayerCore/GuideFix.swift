import Foundation

/// "Wrong TV guide?" (Android's GuideFix): what is on right now on the guide channels whose names are like the one being
/// watched, and what the provider itself says. The person sees which is on the screen and picks it; the choice is kept
/// (`AppSettings.guideOverrides`) and the next guides follow it. Nothing here runs until the button is pressed.
public enum GuideFix {
    /// The choice "what my provider says" (no guide channel has this id).
    public static let provider = "@provider"

    /// A guide channel and its programmes.
    public struct Offer: Identifiable, Sendable {
        public let guideId: String
        public let name: String
        public let programs: [Program]
        public var id: String { guideId }
        public init(guideId: String, name: String, programs: [Program]) { self.guideId = guideId; self.name = name; self.programs = programs }
        public func now(_ at: Int64) -> Program? { Epg.current(programs, at) }
        public func next(_ at: Int64) -> Program? { programs.first { $0.start > at } }
    }

    /// The guide channels ([id], [names]) whose names are most like [ch]'s, best first.
    public static func rank(_ ch: Channel, _ all: [(id: String, names: [String])], most: Int) -> [(id: String, name: String)] {
        let words = nameWords(ch.name)
        guard !words.isEmpty else { return [] }
        // A quick look first: names that can't match aren't cleaned (a guide has tens of thousands).
        let key = words.filter { $0.contains(where: \.isLetter) }.max { $0.count < $1.count } ?? words[0]
        let whole = words.joined()
        let numbers = words.filter { $0.allSatisfy(\.isNumber) }
        let country = countryOf(name: ch.name, group: ch.group)
        var scored: [(Int, Int, String, String)] = []
        for (n, g) in all.enumerated() {
            let stem = g.id.lastIndex(of: ".").map { String(g.id[..<$0]) } ?? g.id
            var best: (Int, String)?
            for name in g.names.isEmpty ? [stem.replacingOccurrences(of: ".", with: " ")] : g.names {
                guard name.range(of: key, options: .caseInsensitive) != nil || stem.range(of: key, options: .caseInsensitive) != nil else { continue }
                let theirs = nameWords(name)
                let common = words.filter { theirs.contains($0) }.count
                var score = common * 10 - max(theirs.count - common, 0) * 3
                if theirs.joined() == whole { score += 12 }
                if !numbers.isEmpty && !numbers.contains(where: { theirs.contains($0) }) { score -= 9 }
                score += countryAgreement(country, guideCountry(g.id)) * 4
                if score > (best?.0 ?? 0) { best = (score, name) }
            }
            if let best { scored.append((best.0, n, g.id, best.1)) }
        }
        scored.sort { $0.0 != $1.0 ? $0.0 > $1.0 : $0.1 < $1.1 }
        return scored.prefix(most).map { ($0.2, $0.3) }
    }

    /// The offers worth showing: something on now, each programme once, and not the one the guide shows already.
    public static func worth(_ found: [Offer], shown: Program?, now: Int64, most: Int = 6) -> [Offer] {
        var seen = Set<String>()
        if let shown { seen.insert(plain(shown.title)) }
        return Array(found.filter { o in o.now(now).map { seen.insert(plain($0.title)).inserted } ?? false }.prefix(most))
    }

    private static func plain(_ s: String) -> String { String(s.lowercased().filter { $0.isLetter || $0.isNumber }) }

    /// Reads a guide file once, for the channels with names like [ch]'s only.
    public static func look(file: URL, for ch: Channel, now: Int64, shiftMs: Int64 = 0, most: Int = 10) throws -> [Offer] {
        try Epg.opened(file) { parser in
            let r = GuideLook(ch, now: now, shiftMs: shiftMs, most: most)
            parser.delegate = r
            _ = parser.parse()
            return r.near.compactMap { n in
                guard let list = r.out[n.id], !list.isEmpty else { return nil }
                return Offer(guideId: n.id, name: n.name, programs: list.sorted { $0.start < $1.start })
            }
        }
    }
}

private final class GuideLook: NSObject, XMLParserDelegate {
    let ch: Channel, now: Int64, shiftMs: Int64, most: Int
    var near: [(id: String, name: String)] = []
    var out: [String: [Program]] = [:]
    private var channels: [(id: String, names: [String])] = []
    private var ranked = false
    private var wanted = Set<String>()
    private var inChannel = false
    private var target: String?
    private var start: Int64 = 0, stop: Int64 = 0
    private var title = "", desc = ""
    private var collecting: String?
    private var text = ""

    init(_ ch: Channel, now: Int64, shiftMs: Int64, most: Int) { self.ch = ch; self.now = now; self.shiftMs = shiftMs; self.most = most }

    func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName: String?, attributes a: [String: String] = [:]) {
        switch name {
        case "channel":
            if let id = a["id"] { channels.append((id, [])); inChannel = true }
        case "display-name":
            if inChannel { collecting = name; text = "" }
        case "programme":
            inChannel = false
            if !ranked {
                ranked = true
                near = GuideFix.rank(ch, channels, most: most)
                wanted = Set(near.map(\.id))
                channels = []
            }
            if wanted.isEmpty { parser.abortParsing(); return }
            target = nil
            guard let id = a["channel"], wanted.contains(id) else { return }
            start = Epg.parseTime(a["start"]) + shiftMs
            stop = Epg.parseTime(a["stop"]) + shiftMs
            if stop <= start { stop = start + 30 * 60_000 }
            guard start > shiftMs, stop > now - 4 * 3_600_000, start < now + 48 * 3_600_000 else { return }
            target = id; title = ""; desc = ""
        case "title", "desc":
            if target != nil, (name == "title" ? title : desc).isEmpty { collecting = name; text = "" }
        default: break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) { if collecting != nil { text += string } }
    func parser(_ parser: XMLParser, foundCDATA CDATABlock: Data) { if collecting != nil { text += String(decoding: CDATABlock, as: UTF8.self) } }

    func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
        if collecting == name {
            collecting = nil
            let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
            switch name {
            case "display-name": if !t.isEmpty, !channels.isEmpty { channels[channels.count - 1].names.append(t) }
            case "title": title = t
            default: desc = String(t.prefix(240))
            }
        }
        if name == "programme", let target {
            if !title.isEmpty { out[target, default: []].append(Program(start: start, stop: stop, title: title, desc: desc)) }
            self.target = nil
        }
    }
}
