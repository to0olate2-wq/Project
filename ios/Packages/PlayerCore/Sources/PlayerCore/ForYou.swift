import Foundation

/// "Popular now": the films and series people read about most this week on Wikipedia (Wikimedia publishes each day's
/// most opened pages, no key), and "Because you watched": what shares its film series, director, writers and actors on
/// Wikidata (Android's three short questions). What is asked and how the answers are read; the app asks.
public enum ForYou {
    // MARK: Popular now

    /// The most opened pages of the day [back] days ago (a day is complete some hours after it ends).
    public static func topUrl(daysAgo back: Int, now: Date = Date()) -> String {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "UTC")!
        let d = c.dateComponents([.year, .month, .day], from: now.addingTimeInterval(-86_400 * Double(back)))
        return "https://wikimedia.org/api/rest_v1/metrics/pageviews/top/en.wikipedia/all-access/"
            + String(format: "%04d/%02d/%02d", d.year!, d.month!, d.day!)
    }

    public struct Page: Hashable, Sendable {
        public var article: String
        public var views: Int
    }

    public static func parseTop(_ data: Data) -> [Page] {
        struct A: Decodable { let article: String; let views: Int }
        struct I: Decodable { let articles: [A] }
        struct R: Decodable { let items: [I] }
        let r = try? JSONDecoder().decode(R.self, from: data)
        return (r?.items.first?.articles ?? []).map { Page(article: $0.article, views: $0.views) }
    }

    /// Several days put together, the most opened first.
    public static func together(_ days: [[Page]]) -> [Page] {
        var sum: [String: Int] = [:]
        for d in days { for p in d { sum[p.article, default: 0] += p.views } }
        return sum.map { Page(article: $0.key, views: $0.value) }.sorted { ($0.views, $1.article) > ($1.views, $0.article) }
    }

    /// The name a page is about: "Heat_(1995_film)" → "Heat". Nil for one that says it is something else ("(actor)").
    public static func name(_ article: String) -> String? {
        let t = article.replacingOccurrences(of: "_", with: " ")
        for no in ["Special:", "Wikipedia:", "Portal:", "File:", "Help:", "Template:", "Category:", "List of ", "Deaths in ", "Main Page"]
        where t.hasPrefix(no) { return nil }
        guard t.hasSuffix(")"), let open = t.range(of: " (", options: .backwards) else { return t }
        let what = t[open.upperBound...].dropLast().lowercased()
        guard ["film", "series", "tv", "show", "anime", "season"].contains(where: { what.contains($0) }) else { return nil }
        return String(t[..<open.lowerBound])
    }

    /// The pages whose name the playlist has, still to be checked for being a film or a series.
    public static func worthAsking(_ pages: [Page], _ names: People.Names, max: Int = 120) -> [Page] {
        Array(pages.lazy.filter { p in name(p.article).map { names.has($0) } ?? false }.prefix(max))
    }

    /// A page's address as Wikidata writes it.
    static func address(_ article: String) -> String {
        var ok = CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789")
        ok.insert(charactersIn: "-_.;@$!*(),/~:")
        return "https://en.wikipedia.org/wiki/" + (article.addingPercentEncoding(withAllowedCharacters: ok) ?? "")
    }

    private static func question(_ head: String, _ from: String, _ group: String) -> String {
        """
        SELECT \(head) (SAMPLE(?imdbId) AS ?imdb) (SAMPLE(?enName) AS ?en) (SAMPLE(?mulName) AS ?mul) (SAMPLE(?arName) AS ?ar) (MIN(?d) AS ?date)
               (GROUP_CONCAT(DISTINCT STRAFTER(STR(?kind), "entity/"); separator=",") AS ?kinds) (SAMPLE(?eps) AS ?episodes) WHERE {
          \(from)
          ?w wdt:P345 ?imdbId . FILTER(STRSTARTS(?imdbId, "tt"))
          OPTIONAL { ?w wdt:P31 ?kind . }
          OPTIONAL { ?w wdt:P577|wdt:P580 ?d . }
          OPTIONAL { ?w wdt:P1113|wdt:P2437 ?eps . }
          OPTIONAL { ?w rdfs:label ?enName . FILTER(LANG(?enName) = "en") }
          OPTIONAL { ?w rdfs:label ?mulName . FILTER(LANG(?mulName) = "mul") }
          OPTIONAL { ?w rdfs:label ?arName . FILTER(LANG(?arName) = "ar") }
        } GROUP BY \(group)
        """
    }

    /// Which of [pages] are films and series, with their years.
    public static func pagesQuery(_ pages: [Page]) -> String {
        question("?w ?a", "VALUES ?a { \(pages.map { "<\(address($0.article))>" }.joined(separator: " ")) } ?a schema:about ?w .", "?w ?a")
    }

    /// The answer, in the order of [pages].
    public static func popular(_ pages: [Page], _ answer: Data) -> [People.Title] {
        var of: [String: People.Title] = [:]
        for r in People.rows(answer) { if let t = People.titleOf(r) { of[People.value(r["a"])] = t } }
        var seen = Set<String>()
        return pages.compactMap { of[address($0.article)] }.filter { seen.insert($0.imdb).inserted }
    }

    // MARK: Because you watched

    /// Films and series on Wikidata with [name] in their name.
    public static func findUrl(_ name: String) -> String {
        let q = "inlabel:\"\(name.replacingOccurrences(of: "\"", with: " "))\" haswbstatement:P345"
        return "\(People.wikidata)?action=query&list=search&format=json&srlimit=40&srprop=&srsearch="
            + (q.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "")
    }

    public static func parseFound(_ data: Data) -> [String] {
        struct S: Decodable { let title: String }
        struct Q: Decodable { let search: [S] }
        struct R: Decodable { let query: Q }
        return ((try? JSONDecoder().decode(R.self, from: data))?.query.search ?? []).map(\.title).filter(isItem)
    }

    static func isItem(_ s: String) -> Bool { s.count > 1 && s.first == "Q" && s.dropFirst().allSatisfy { $0.isASCII && $0.isNumber } }

    public static func titlesQuery(_ ids: [String]) -> String {
        question("?w", "VALUES ?w { \(ids.filter(isItem).map { "wd:" + $0 }.joined(separator: " ")) }", "?w")
    }

    /// The one watched: the same name and kind, and the same year (±1) where both are known. With no year to go by, only
    /// when a single title has that name, or the search's first one does.
    public static func pick(_ answer: Data, order ids: [String], name: String, year: Int?, series: Bool) -> People.Title? {
        let want = TitleMatch.norm(name)
        let all = titles(answer, order: ids).filter {
            ($0.type == "series") == series && (TitleMatch.norm($0.name) == want || TitleMatch.norm($0.altName) == want)
        }
        guard let year else { return all.first }
        return all.first { $0.year.map { abs($0 - year) <= 1 } ?? false }
    }

    public static func peopleQuery(_ imdb: String) -> String {
        """
        SELECT ?s ?p ?wt ?links WHERE {
          ?s wdt:P345 "\(imdb.filter { $0.isASCII && ($0.isLetter || $0.isNumber) })" .
          { ?s wdt:P179 ?p . BIND(8 AS ?wt) }
          UNION { ?s wdt:P57 ?p . BIND(3 AS ?wt) }
          UNION { ?s wdt:P58 ?p . BIND(2 AS ?wt) }
          UNION { ?s wdt:P161 ?p . BIND(1 AS ?wt) OPTIONAL { ?p wikibase:sitelinks ?links . } }
        }
        """
    }

    public struct Share: Equatable, Sendable {
        public var id: String
        public var weight: Int
    }

    private static func item(_ r: [String: Any], _ key: String) -> String? {
        let id = String(People.value(r[key]).split(separator: "/").last ?? "")
        return isItem(id) ? id : nil
    }

    /// The film's item, and its people with their weight: all but the actors, and its 8 best-known actors.
    public static func parsePeople(_ data: Data) -> (source: String, people: [Share])? {
        let rows = People.rows(data)
        guard let src = rows.lazy.compactMap({ item($0, "s") }).first else { return nil }
        var crew: [Share] = [], actors: [(Share, Int)] = []
        for r in rows {
            guard let p = item(r, "p") else { continue }
            let s = Share(id: p, weight: Int(People.value(r["wt"])) ?? 1)
            if s.weight > 1 {
                if !crew.contains(s) { crew.append(s) }
            } else if !actors.contains(where: { $0.0 == s }) {
                actors.append((s, Int(People.value(r["links"])) ?? 0))
            }
        }
        return (src, crew + actors.sorted { $0.1 > $1.1 }.prefix(8).map(\.0))
    }

    public static func worksQuery(_ src: String, _ people: [Share]) -> String {
        """
        SELECT ?w (SUM(?wt) AS ?score) WHERE {
          VALUES (?p ?wt) { \(people.map { "(wd:\($0.id) \($0.weight))" }.joined(separator: " ")) }
          { ?w wdt:P179 ?p . } UNION { ?w wdt:P57 ?p . } UNION { ?w wdt:P58 ?p . } UNION { ?w wdt:P161 ?p . }
          FILTER(?w != wd:\(src))
        } GROUP BY ?w HAVING (SUM(?wt) >= 2) ORDER BY DESC(?score) LIMIT 150
        """
    }

    /// The works, the most alike first.
    public static func parseWorks(_ data: Data) -> [String] { People.rows(data).compactMap { item($0, "w") } }

    /// The titles of [ids] in their order.
    public static func titles(_ answer: Data, order ids: [String]) -> [People.Title] {
        var of: [String: People.Title] = [:]
        for r in People.rows(answer) { if let w = item(r, "w"), let t = People.titleOf(r) { of[w] = t } }
        return ids.compactMap { of[$0] }
    }

    // MARK: Asking

    public typealias Get = @Sendable (_ url: String, _ accept: String) async -> Data?

    private static func ask(_ q: String, _ get: Get) async -> Data? {
        await get(People.sparqlUrl(q), "application/sparql-results+json")
    }

    /// This week's films and series that the playlist has, the most read about first. Nil: no answer.
    public static func popularNow(_ names: People.Names, _ get: Get) async -> [People.Title]? {
        var days: [[Page]] = []
        for back in 1 ... 5 where days.count < 3 {
            if let d = await get(topUrl(daysAgo: back), "application/json") {
                let p = parseTop(d)
                if !p.isEmpty { days.append(p) }
            }
        }
        guard !days.isEmpty else { return nil }
        let pages = worthAsking(together(days), names)
        guard !pages.isEmpty else { return [] }
        // In pieces: an address much longer than this is turned away.
        var out: [People.Title] = [], answered = false
        for i in stride(from: 0, to: pages.count, by: 30) {
            let some = Array(pages[i ..< min(i + 30, pages.count)])
            guard let answer = await ask(pagesQuery(some), get) else { continue }
            answered = true
            out += popular(some, answer).filter { t in !out.contains { $0.imdb == t.imdb } }
            if out.count >= 40 { break }
        }
        return answered ? out : nil
    }

    /// Films and series most like the one named. Nil: no answer; empty: it isn't known.
    public static func like(_ name: String, year: Int?, series: Bool, _ get: Get) async -> [People.Title]? {
        guard let found = await get(findUrl(name), "application/json") else { return nil }
        let ids = parseFound(found)
        if ids.isEmpty { return [] }
        guard let list = await ask(titlesQuery(ids), get) else { return nil }
        guard let it = pick(list, order: ids, name: name, year: year, series: series) else { return [] }
        guard let who = await ask(peopleQuery(it.imdb), get) else { return nil }
        guard let (src, people) = parsePeople(who), !people.isEmpty else { return [] }
        guard let made = await ask(worksQuery(src, people), get) else { return nil }
        let works = parseWorks(made)
        if works.isEmpty { return [] }
        guard let named = await ask(titlesQuery(Array(works.prefix(120))), get) else { return nil }
        return titles(named, order: works)
    }
}
