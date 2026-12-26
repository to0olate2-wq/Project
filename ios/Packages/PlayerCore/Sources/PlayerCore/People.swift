import Foundation

// Actors and directors, as Android's People.kt (8.29): tap a name to see who they are and what they played in.
// From Wikidata, the free database behind Wikipedia, and Wikipedia's summary: no key, nothing to set up.
// What is asked and how the answers are read; the app asks.

public enum People {
    public struct Person: Hashable, Sendable {
        public var name: String
        public var id: String
        public var photo: String = ""
    }

    /// A film or series of theirs: [type] "movie" or "series"; [altName] its Arabic name, if any.
    public struct Title: Hashable, Sendable, Identifiable, Codable {
        public var type: String
        public var name: String
        public var year: Int?
        public var imdb: String
        public var poster: String
        public var altName: String = ""
        public var id: String { imdb }
    }

    public struct About: Hashable, Sendable {
        public var name: String
        public var line: String
        public var born: String
        public var died: String
        public var place: String
        public var photo: String
        public var wiki: String
    }

    public static let wikidata = "https://www.wikidata.org/w/api.php"
    public static let sparql = "https://query.wikidata.org/sparql"
    public static let agent = "ThePlayer-iOS (https://github.com/to0olate2-wq/Project; IPTV player)"

    private static func enc(_ s: String) -> String {
        s.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? s
    }

    private static func isQid(_ s: String) -> Bool {
        s.count > 1 && s.first == "Q" && s.dropFirst().allSatisfy(\.isNumber)
    }

    /// Arabic letters in it: asked for in Arabic.
    public static func language(_ name: String) -> String {
        name.unicodeScalars.contains { (0x0600...0x06FF).contains($0.value) } ? "ar" : "en"
    }

    // MARK: Finding someone

    public static func searchUrl(_ name: String) -> String {
        let lang = language(name)
        return "\(wikidata)?action=wbsearchentities&format=json&type=item&limit=15&language=\(lang)&uselang=\(lang)&search="
            + enc(name.trimmingCharacters(in: .whitespaces))
    }

    public static func parseSearch(_ data: Data) -> [Person] {
        guard let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let list = o["search"] as? [[String: Any]] else { return [] }
        var seen = Set<String>()
        return list.compactMap { e in
            guard let id = e["id"] as? String, isQid(id), seen.insert(id).inserted else { return nil }
            var name = (e["label"] as? String) ?? ""
            if name.isEmpty { name = ((e["match"] as? [String: Any])?["text"] as? String) ?? "" }
            return name.isEmpty ? nil : Person(name: name, id: id)
        }
    }

    /// Of [ids], the people who played in or directed something, with a photo where there is one.
    public static func whoQuery(_ ids: [String]) -> String {
        """
        SELECT ?p (SAMPLE(?img) AS ?image) WHERE {
          VALUES ?p { \(ids.filter(isQid).map { "wd:\($0)" }.joined(separator: " ")) }
          ?p wdt:P31 wd:Q5 .
          FILTER EXISTS { ?w wdt:P161|wdt:P57 ?p . }
          OPTIONAL { ?p wdt:P18 ?img . }
        } GROUP BY ?p
        """
    }

    public static func keepPeople(_ found: [Person], _ data: Data) -> [Person] {
        var photos: [String: String] = [:]
        for r in rows(data) {
            guard let id = entity(r["p"]) else { continue }
            photos[id] = photo(value(r["image"]))
        }
        return found.compactMap { p in photos[p.id].map { Person(name: p.name, id: p.id, photo: $0) } }
    }

    /// The one a cast list means by [name]: the same name first, else the first found.
    public static func pick(_ found: [Person], _ name: String) -> Person? {
        let want = TitleMatch.norm(name)
        return found.first { TitleMatch.norm($0.name) == want } ?? found.first
    }

    // MARK: A person

    public static func aboutQuery(_ id: String) -> String {
        """
        SELECT ?pLabel ?pDescription ?born ?died ?placeLabel ?image ?enwiki ?arwiki WHERE {
          BIND(wd:\(id) AS ?p)
          OPTIONAL { ?p wdt:P569 ?born . }
          OPTIONAL { ?p wdt:P570 ?died . }
          OPTIONAL { ?p wdt:P19 ?place . }
          OPTIONAL { ?p wdt:P18 ?image . }
          OPTIONAL { ?enwiki schema:about ?p ; schema:isPartOf <https://en.wikipedia.org/> . }
          OPTIONAL { ?arwiki schema:about ?p ; schema:isPartOf <https://ar.wikipedia.org/> . }
          SERVICE wikibase:label { bd:serviceParam wikibase:language "en,mul,ar". }
        } LIMIT 1
        """
    }

    public static func parseAbout(_ data: Data) -> About? {
        guard let r = rows(data).first else { return nil }
        let name = value(r["pLabel"])
        guard !name.isEmpty else { return nil }
        func day(_ s: String) -> String {
            let d = String(s.prefix(10))
            return d.count == 10 && d.dropFirst(4).first == "-" ? d : ""
        }
        let line = value(r["pDescription"])
        let place = value(r["placeLabel"])
        let en = value(r["enwiki"])
        return About(name: name, line: line.prefix(1).uppercased() + line.dropFirst(),
                     born: day(value(r["born"])), died: day(value(r["died"])),
                     place: isQid(place) ? "" : place, photo: photo(value(r["image"])),
                     wiki: en.isEmpty ? value(r["arwiki"]) : en)
    }

    /// "https://en.wikipedia.org/wiki/Keanu_Reeves" → its summary's address.
    public static func summaryUrl(_ wiki: String) -> String? {
        guard let u = URL(string: wiki), let host = u.host, host.hasSuffix(".wikipedia.org"), u.path.hasPrefix("/wiki/") else { return nil }
        let lang = host.split(separator: ".").first.map(String.init) ?? "en"
        return "https://\(lang).wikipedia.org/api/rest_v1/page/summary/" + String(u.path.dropFirst(6))
            .addingPercentEncoding(withAllowedCharacters: .urlPathAllowed)!
    }

    public static func parseSummary(_ data: Data) -> String {
        ((try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["extract"] as? String ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    // MARK: Their films and series

    private static let seriesKinds: Set<String> = ["Q5398426", "Q1259759", "Q526877", "Q63952888", "Q117467246", "Q581714", "Q15416"]
    private static let notATitle: Set<String> = ["Q21191270", "Q3464665", "Q24856", "Q7725310", "Q482994", "Q134556", "Q7302866"]

    public static func creditsQuery(_ id: String) -> String {
        """
        SELECT ?w (SAMPLE(?imdbId) AS ?imdb) (SAMPLE(?enName) AS ?en) (SAMPLE(?mulName) AS ?mul) (SAMPLE(?arName) AS ?ar) (MIN(?d) AS ?date)
               (GROUP_CONCAT(DISTINCT STRAFTER(STR(?kind), "entity/"); separator=",") AS ?kinds) (SAMPLE(?eps) AS ?episodes) WHERE {
          { ?w wdt:P161 wd:\(id) . } UNION { ?w wdt:P57 wd:\(id) . }
          ?w wdt:P345 ?imdbId . FILTER(STRSTARTS(?imdbId, "tt"))
          OPTIONAL { ?w wdt:P31 ?kind . }
          OPTIONAL { ?w wdt:P577|wdt:P580 ?d . }
          OPTIONAL { ?w wdt:P1113|wdt:P2437 ?eps . }
          OPTIONAL { ?w rdfs:label ?enName . FILTER(LANG(?enName) = "en") }
          OPTIONAL { ?w rdfs:label ?mulName . FILTER(LANG(?mulName) = "mul") }
          OPTIONAL { ?w rdfs:label ?arName . FILTER(LANG(?arName) = "ar") }
        } GROUP BY ?w
        """
    }

    /// Their films and series, each newest first; ones with no date last.
    public static func parseCredits(_ data: Data) -> (films: [Title], series: [Title]) {
        var seen = Set<String>()
        let all = rows(data).compactMap(titleOf).filter { seen.insert($0.imdb).inserted }
            .sorted { ($0.year ?? 0, $1.name) > ($1.year ?? 0, $0.name) }
        return (all.filter { $0.type == "movie" }, all.filter { $0.type == "series" })
    }

    static func titleOf(_ r: [String: Any]) -> Title? {
        let imdb = value(r["imdb"])
        guard imdb.hasPrefix("tt"), imdb.count >= 7, imdb.dropFirst(2).allSatisfy(\.isNumber) else { return nil }
        let kinds = Set(value(r["kinds"]).split(separator: ",").map(String.init))
        if !kinds.isDisjoint(with: notATitle) && kinds.isDisjoint(with: seriesKinds) { return nil }
        let series = !kinds.isDisjoint(with: seriesKinds) || !value(r["episodes"]).isEmpty
        var en = value(r["en"])
        if en.isEmpty { en = value(r["mul"]) }
        let ar = value(r["ar"])
        let name = en.isEmpty ? ar : en
        guard !name.isEmpty else { return nil }
        return Title(type: series ? "series" : "movie", name: name, year: Int(value(r["date"]).prefix(4)),
                     imdb: imdb, poster: poster(imdb), altName: !en.isEmpty && !ar.isEmpty ? ar : "")
    }

    public static func poster(_ imdb: String) -> String { "https://images.metahub.space/poster/small/\(imdb)/img" }

    public static func sparqlUrl(_ query: String) -> String { "\(sparql)?format=json&query=" + enc(query) }

    // MARK: Answers

    static func rows(_ data: Data) -> [[String: Any]] {
        guard let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let res = o["results"] as? [String: Any], let b = res["bindings"] as? [[String: Any]] else { return [] }
        return b
    }

    static func value(_ e: Any?) -> String {
        ((e as? [String: Any])?["value"] as? String ?? "").trimmingCharacters(in: .whitespaces)
    }

    private static func entity(_ e: Any?) -> String? {
        let v = value(e)
        let id = v.split(separator: "/").last.map(String.init) ?? ""
        return isQid(id) ? id : nil
    }

    /// A Commons file at a small size.
    public static func photo(_ file: String) -> String {
        guard !file.isEmpty else { return "" }
        let https = file.replacingOccurrences(of: "http://", with: "https://")
        return https.contains("Special:FilePath/") && !https.contains("width=") ? https + "?width=360" : https
    }

    // MARK: Your playlist

    /// The playlist's films and series by their cleaned names: made once, asked many times.
    public struct Names: Sendable {
        var byName: [String: [(Channel, Int?)]] = [:]

        public init(_ library: [Channel]) {
            let year = TitleMatch.currentYear()
            for ch in library where ch.kind == .movie || (ch.kind == .series && ch.isSeriesFolder) {
                let (name, y) = TitleMatch.clean(ch.name, thisYear: year)
                let key = TitleMatch.norm(name)
                if !key.isEmpty { byName[key, default: []].append((ch, y)) }
            }
        }

        public func has(_ name: String) -> Bool { byName[TitleMatch.norm(name)] != nil }
    }

    /// Which of [titles] the playlist has: matched by cleaned name (or Arabic name), and by year (±1) where both are known.
    public static func inLibrary(_ titles: [Title], _ library: [Channel]) -> [(Title, Channel)] {
        titles.isEmpty || library.isEmpty ? [] : inLibrary(titles, Names(library))
    }

    public static func inLibrary(_ titles: [Title], _ names: Names) -> [(Title, Channel)] {
        let byName = names.byName
        var out: [(Title, Channel)] = []
        var used = Set<String>()
        for t in titles {
            let kind: Kind = t.type == "series" ? .series : .movie
            let cands = [t.name, t.altName].filter { !$0.isEmpty }
                .flatMap { byName[TitleMatch.norm($0)] ?? [] }
                .filter { $0.0.kind == kind && !used.contains($0.0.id) }
            let hit = cands.first { y in y.1 != nil && t.year != nil && abs(y.1! - t.year!) <= 1 } ?? cands.first { $0.1 == nil }
            guard let hit else { continue }
            used.insert(hit.0.id)
            out.append((t, hit.0))
        }
        return out
    }

    /// "Keanu Reeves, Laurence Fishburne ,Carrie-Anne Moss" → the names (a provider's cast line).
    public static func castNames(_ line: String, max: Int = 12) -> [String] {
        var seen = Set<String>()
        return line.split(whereSeparator: { ",;،/|".contains($0) })
            .map { $0.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: ".")) }
            .filter { (2...60).contains($0.count) && seen.insert($0).inserted }
            .prefix(max).map { $0 }
    }
}
