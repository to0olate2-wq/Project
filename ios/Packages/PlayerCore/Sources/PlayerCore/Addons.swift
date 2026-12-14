import Foundation

/*
 * Stremio-style add-ons, as on Android (8.12): the person adds an add-on's link (its manifest.json); the app
 * asks it for lists of films and series ("catalogs"), their details ("meta") and links to play ("streams").
 * The format is open: https://github.com/Stremio/stremio-addon-sdk/tree/master/docs/api
 *
 * Owner's choices, kept here: no add-on comes with the app (people add their own links); only links the
 * player can open (web links). This iPhone has no torrent engine, so torrent links are counted and left out.
 */

public struct AddonCatalog: Hashable, Sendable {
    public var type: String
    public var id: String
    public var name: String
    /// It can be searched ("search" extra).
    public var searchable: Bool
    /// Only with a search (or another required extra that isn't a pick from [genres]): not shown as a row.
    public var needsExtra: Bool
    /// What the list can be narrowed to (its "genre" extra's options); Cinemeta's "New" lists are picked by year.
    public var genres: [String] = []
    /// One of [genres] has to be picked: the first is shown as the row.
    public var genreRequired = false
    /// It has more pages (the "skip" extra).
    public var paged = false

    public init(type: String, id: String, name: String, searchable: Bool, needsExtra: Bool,
                genres: [String] = [], genreRequired: Bool = false, paged: Bool = false) {
        self.type = type; self.id = id; self.name = name; self.searchable = searchable; self.needsExtra = needsExtra
        self.genres = genres; self.genreRequired = genreRequired; self.paged = paged
    }
}

public struct AddonResource: Hashable, Sendable {
    public var name: String
    public var types: [String]?
    public var idPrefixes: [String]?

    public init(name: String, types: [String]? = nil, idPrefixes: [String]? = nil) {
        self.name = name; self.types = types; self.idPrefixes = idPrefixes
    }
}

public struct Addon: Hashable, Identifiable, Sendable {
    /// The add-on's base link (no trailing "/manifest.json").
    public var url: String
    public var id: String
    public var name: String
    public var description: String
    public var logo: String
    public var types: [String]
    public var catalogs: [AddonCatalog]
    public var resources: [AddonResource]
    public var idPrefixes: [String]?
    /// It has to be set up on its own web page first (its link then carries the settings).
    public var configurationRequired: Bool

    public init(url: String, id: String, name: String, description: String, logo: String, types: [String],
                catalogs: [AddonCatalog], resources: [AddonResource], idPrefixes: [String]?, configurationRequired: Bool) {
        self.url = url; self.id = id; self.name = name; self.description = description; self.logo = logo
        self.types = types; self.catalogs = catalogs; self.resources = resources; self.idPrefixes = idPrefixes
        self.configurationRequired = configurationRequired
    }

    /// It answers [resource] for this type and id (by its declared types and id prefixes).
    public func supports(_ resource: String, type: String, id: String) -> Bool {
        guard let r = resources.first(where: { $0.name == resource }) else { return false }
        let types = r.types ?? self.types
        if !types.isEmpty && !types.contains(type) { return false }
        let prefixes = r.idPrefixes ?? idPrefixes
        guard let prefixes, !prefixes.isEmpty else { return true }
        return prefixes.contains { id.hasPrefix($0) }
    }
}

/// A film or series in an add-on's list (kept as it is in My list). Field names as Android saves them.
public struct AddonItem: Codable, Hashable, Identifiable, Sendable {
    public var addonUrl: String
    public var id: String
    public var type: String
    public var name: String
    public var poster: String
    public var year: String
    public var rating: String

    public init(addonUrl: String, id: String, type: String, name: String, poster: String = "", year: String = "", rating: String = "") {
        self.addonUrl = addonUrl; self.id = id; self.type = type; self.name = name
        self.poster = poster; self.year = year; self.rating = rating
    }

    private enum CodingKeys: String, CodingKey { case addonUrl, id, type, name, poster, year, rating }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        addonUrl = (try? c.decodeIfPresent(String.self, forKey: .addonUrl)) ?? ""
        id = try c.decode(String.self, forKey: .id)
        type = (try? c.decodeIfPresent(String.self, forKey: .type)) ?? "movie"
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        poster = (try? c.decodeIfPresent(String.self, forKey: .poster)) ?? ""
        year = (try? c.decodeIfPresent(String.self, forKey: .year)) ?? ""
        rating = (try? c.decodeIfPresent(String.self, forKey: .rating)) ?? ""
    }
}

/// A film or series of an add-on that was started: the portal's "Continue watching". One per title, the film or
/// episode watched last. Its link isn't kept (add-ons' links change): carrying on means picking a link again,
/// and the player then starts where it was left.
public struct AddonWatch: Codable, Hashable, Identifiable, Sendable {
    public var type: String
    /// The title (a series, not its episode).
    public var id: String
    public var name: String
    public var poster: String
    /// What was played: the film's id, or the episode's ("tt…:1:2").
    public var videoId: String
    /// The episode ("S1 E2 · Its name"); empty for a film.
    public var label: String
    /// Milliseconds.
    public var pos: Int64
    public var dur: Int64
    public var at: Int64
    /// The episode was watched to its end (the series stays in the row, to pick the next one).
    public var done: Bool

    public init(type: String, id: String, name: String, poster: String = "", videoId: String, label: String = "",
                pos: Int64 = 0, dur: Int64 = 0, at: Int64 = 0, done: Bool = false) {
        self.type = type; self.id = id; self.name = name; self.poster = poster; self.videoId = videoId
        self.label = label; self.pos = pos; self.dur = dur; self.at = at; self.done = done
    }

    private enum CodingKeys: String, CodingKey { case type, id, name, poster, videoId, label, pos, dur, at, done }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        type = (try? c.decodeIfPresent(String.self, forKey: .type)) ?? "movie"
        id = try c.decode(String.self, forKey: .id)
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        poster = (try? c.decodeIfPresent(String.self, forKey: .poster)) ?? ""
        videoId = (try? c.decodeIfPresent(String.self, forKey: .videoId)) ?? id
        label = (try? c.decodeIfPresent(String.self, forKey: .label)) ?? ""
        pos = (try? c.decodeIfPresent(Int64.self, forKey: .pos)) ?? 0
        dur = (try? c.decodeIfPresent(Int64.self, forKey: .dur)) ?? 0
        at = (try? c.decodeIfPresent(Int64.self, forKey: .at)) ?? 0
        done = (try? c.decodeIfPresent(Bool.self, forKey: .done)) ?? false
    }

    /// The season of the episode ("tt…:1:2" → 1), to open the series on it.
    public var season: Int? {
        guard type == "series" else { return nil }
        let bits = videoId.split(separator: ":", omittingEmptySubsequences: false)
        return bits.count >= 2 ? Int(bits[bits.count - 2]) : nil
    }
}

public struct AddonVideo: Hashable, Identifiable, Sendable {
    /// What to ask streams for (usually "tt…:season:episode").
    public var id: String
    public var title: String
    public var season: Int
    public var episode: Int
    public var released: String
    public var overview: String

    public init(id: String, title: String, season: Int, episode: Int, released: String, overview: String) {
        self.id = id; self.title = title; self.season = season; self.episode = episode
        self.released = released; self.overview = overview
    }
}

public struct AddonMeta: Hashable, Sendable {
    public var id: String
    public var type: String
    public var name: String
    public var poster: String
    public var background: String
    public var description: String
    public var year: String
    public var runtime: String
    public var genres: [String]
    public var rating: String
    public var videos: [AddonVideo]
    public var cast: [String]
    public var director: [String]

    public init(id: String, type: String, name: String, poster: String, background: String, description: String,
                year: String, runtime: String, genres: [String], rating: String, videos: [AddonVideo],
                cast: [String], director: [String]) {
        self.id = id; self.type = type; self.name = name; self.poster = poster; self.background = background
        self.description = description; self.year = year; self.runtime = runtime; self.genres = genres
        self.rating = rating; self.videos = videos; self.cast = cast; self.director = director
    }
}

/// A subtitle file an add-on offers for a film or episode. [lang] as the add-on writes it ("ara", "en", "Arabic").
public struct AddonSub: Hashable, Sendable {
    public var addonName: String
    public var lang: String
    public var url: String

    public init(addonName: String, lang: String, url: String) {
        self.addonName = addonName; self.lang = lang; self.url = url
    }
}

/// A link the player can open, from one add-on.
public struct AddonStream: Hashable, Identifiable, Sendable {
    public var addonName: String
    public var url: String
    /// The add-on's short name for it (often the quality: "1080p").
    public var name: String
    /// More about it: file name, size, source (several lines).
    public var description: String
    public var userAgent: String
    public var referrer: String
    /// Subtitles that come with this link itself.
    public var subs: [AddonSub]

    public var id: String { url }

    public init(addonName: String, url: String, name: String, description: String = "", userAgent: String = "",
                referrer: String = "", subs: [AddonSub] = []) {
        self.addonName = addonName; self.url = url; self.name = name; self.description = description
        self.userAgent = userAgent; self.referrer = referrer; self.subs = subs
    }
}

public struct AddonStreams: Hashable, Sendable {
    public var playable: [AddonStream]
    /// Torrent links: counted and left out (no torrent engine on iPhone).
    public var torrents: Int
    /// Other links left out (YouTube, "open in a browser").
    public var others: Int
    /// Add-ons that didn't answer.
    public var failed: [String]

    public init(playable: [AddonStream] = [], torrents: Int = 0, others: Int = 0, failed: [String] = []) {
        self.playable = playable; self.torrents = torrents; self.others = others; self.failed = failed
    }
}

public enum AddonProblem: LocalizedError, Equatable {
    case notAnAddon(String)
    case status(Int)
    case tooBig

    public var errorDescription: String? {
        switch self {
        case .notAnAddon(let why): return why
        case .status(let code): return "It answered with error \(code)."
        case .tooBig: return "Its answer is too big for an add-on."
        }
    }
}

public enum Addons {
    /// Cinemeta, Stremio's own lists of films and series (posters and descriptions, no links): offered in one
    /// tap when the add-ons added only find links. Never added by itself.
    public static let standardLists = "https://v3-cinemeta.strem.io"

    /// A link as people paste it → the add-on's base link, or nil when it isn't one.
    /// "stremio://host/path/manifest.json" → "https://host/path"; a trailing "/manifest.json" or "/" goes;
    /// plain "host/path" gets https.
    public static func normalize(_ link: String) -> String? {
        var s = link.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty || s.contains(where: { $0.isWhitespace }) { return nil }
        let lower = s.lowercased()
        if lower.hasPrefix("stremio://") {
            s = "https://" + s.dropFirst("stremio://".count)
        } else if lower.hasPrefix("http://") || lower.hasPrefix("https://") {
            // as it is
        } else if s.contains("://") {
            return nil
        } else {
            s = "https://" + s
        }
        if let hash = s.firstIndex(of: "#") { s = String(s[..<hash]) }
        if s.lowercased().hasSuffix("/manifest.json") { s = String(s.dropLast("/manifest.json".count)) }
        while s.hasSuffix("/") { s.removeLast() }
        let afterScheme = s.components(separatedBy: "://").dropFirst().joined(separator: "://")
        let host = afterScheme.split(separator: "/", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? ""
        if host.isEmpty || (!host.contains(".") && !host.hasPrefix("localhost") && !host.contains(":")) { return nil }
        return s
    }

    public static func manifestURL(_ base: String) -> String { base + "/manifest.json" }

    // MARK: Continue watching (newest first)

    static let maxWatch = 40

    /// Something starts playing: its title goes first (where it was left is kept if it's the same film or episode).
    public static func noteStart(_ list: [AddonWatch], _ e: AddonWatch, now: Int64) -> [AddonWatch] {
        let before = list.first { $0.type == e.type && $0.id == e.id }
        let same = (before?.videoId == e.videoId && before?.done == false) ? before : nil
        var entry = e
        entry.pos = same?.pos ?? 0
        entry.dur = same?.dur ?? 0
        entry.at = now
        entry.done = false
        return Array(([entry] + list.filter { !($0.type == e.type && $0.id == e.id) }).prefix(maxWatch))
    }

    /// The player says how far it is (ms). Watched to the end: a film leaves the row, a series stays (its next
    /// episode is picked on its page). Closed in the first half minute without having been watched before: it was
    /// only looked at, and leaves too. Nil: nothing changes.
    public static func noteProgress(_ list: [AddonWatch], videoId: String, pos: Int64, dur: Int64, finished: Bool,
                                    now: Int64) -> [AddonWatch]? {
        guard var e = list.first(where: { $0.videoId == videoId }) else { return nil }
        var next: AddonWatch?
        if finished {
            if e.type == "series" {
                e.pos = 0; e.dur = dur; e.at = now; e.done = true
                next = e
            }
        } else if pos < 30_000 {
            if !(e.pos == 0 && !e.done) { return nil }
        } else {
            e.pos = pos; e.dur = dur; e.at = now; e.done = false
            next = e
        }
        let rest = list.filter { $0.videoId != videoId }
        return next.map { [$0] + rest } ?? rest
    }

    /// Which add-ons find links (Torrentio and the like), and which only bring lists and details (Cinemeta).
    public static func hasLinks(_ a: Addon) -> Bool { a.resources.contains { $0.name == "stream" } }

    // MARK: Paths

    /// "catalog/movie/top.json", or with a pick, a search or a later page:
    /// "catalog/movie/top/genre=Action&skip=100.json", "catalog/movie/top/search=the%20matrix.json".
    public static func catalogPath(_ c: AddonCatalog, search: String? = nil, skip: Int = 0, genre: String? = nil) -> String {
        var extras: [String] = []
        if let genre, !genre.trimmingCharacters(in: .whitespaces).isEmpty { extras.append("genre=" + enc(genre)) }
        if let search, !search.trimmingCharacters(in: .whitespaces).isEmpty {
            extras.append("search=" + enc(search.trimmingCharacters(in: .whitespaces)))
        }
        if skip > 0 { extras.append("skip=\(skip)") }
        let tail = extras.isEmpty ? "" : "/" + extras.joined(separator: "&")
        return "catalog/\(enc(c.type))/\(enc(c.id))\(tail).json"
    }

    public static func metaPath(type: String, id: String) -> String { "meta/\(enc(type))/\(enc(id)).json" }
    public static func streamPath(type: String, id: String) -> String { "stream/\(enc(type))/\(enc(id)).json" }
    public static func subtitlesPath(type: String, id: String) -> String { "subtitles/\(enc(type))/\(enc(id)).json" }

    /// As Java's URLEncoder with spaces as %20, and ":" left as it is (how ids such as "tt…:1:2" are asked for).
    static func enc(_ s: String) -> String {
        var allowed = CharacterSet.alphanumerics.intersection(CharacterSet(charactersIn: "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"))
        allowed.insert(charactersIn: "-_.*:")
        return s.addingPercentEncoding(withAllowedCharacters: allowed) ?? s
    }

    // MARK: Reading what add-ons answer (leniently: add-ons differ)

    public static func parseManifest(base: String, _ data: Data) throws -> Addon {
        guard let o = object(data) else { throw AddonProblem.notAnAddon("Not an add-on (no manifest).") }
        let id = str(o, "id")
        let name = str(o, "name")
        if id.isEmpty && name.isEmpty { throw AddonProblem.notAnAddon("Not an add-on (no name).") }
        let resources: [AddonResource] = (o["resources"] as? [Any] ?? []).compactMap { r in
            if let s = r as? String { return AddonResource(name: s, types: nil, idPrefixes: nil) }
            if let d = r as? [String: Any] {
                let n = str(d, "name")
                return n.isEmpty ? nil : AddonResource(name: n, types: strings(d, "types"), idPrefixes: strings(d, "idPrefixes"))
            }
            return nil
        }
        let catalogs: [AddonCatalog] = (o["catalogs"] as? [Any] ?? []).compactMap { c in
            guard let cat = c as? [String: Any] else { return nil }
            let extras = (cat["extra"] as? [Any] ?? []).compactMap { $0 as? [String: Any] }
            let required = extras.filter { bool($0, "isRequired") }.map { str($0, "name") } + (strings(cat, "extraRequired") ?? [])
            let supported = extras.map { str($0, "name") } + (strings(cat, "extraSupported") ?? [])
            // The picks: the "genre" extra's options, or the older "genres" list beside it.
            let options = extras.first { str($0, "name") == "genre" }.flatMap { strings($0, "options") } ?? []
            var genres: [String] = []
            for g in (options.isEmpty ? (strings(cat, "genres") ?? []) : options)
            where !g.trimmingCharacters(in: .whitespaces).isEmpty && !genres.contains(g) { genres.append(g) }
            let genreRequired = required.contains("genre")
            let catalog = AddonCatalog(
                type: str(cat, "type"),
                id: str(cat, "id"),
                name: str(cat, "name").isEmpty ? str(cat, "id") : str(cat, "name"),
                searchable: supported.contains("search") || required.contains("search"),
                // A list that needs a pick is shown with its first one; one that needs a search (or anything
                // else) only answers when asked.
                needsExtra: required.contains { $0 != "genre" } || (genreRequired && genres.isEmpty),
                genres: genres,
                genreRequired: genreRequired,
                paged: supported.contains("skip")
            )
            return catalog.type.isEmpty || catalog.id.isEmpty ? nil : catalog
        }
        let hints = o["behaviorHints"] as? [String: Any]
        return Addon(
            url: base,
            id: id.isEmpty ? base : id,
            name: name.isEmpty ? id : name,
            description: str(o, "description"),
            logo: str(o, "logo"),
            types: strings(o, "types") ?? [],
            catalogs: catalogs,
            resources: resources,
            idPrefixes: strings(o, "idPrefixes"),
            configurationRequired: hints.map { bool($0, "configurationRequired") } ?? false
        )
    }

    public static func parseCatalog(addonUrl: String, _ data: Data) -> [AddonItem] {
        guard let o = object(data) else { return [] }
        var seen = Set<String>()
        return (o["metas"] as? [Any] ?? []).compactMap { m in
            guard let it = m as? [String: Any] else { return nil }
            let year = str(it, "releaseInfo").isEmpty ? str(it, "year") : str(it, "releaseInfo")
            let item = AddonItem(addonUrl: addonUrl, id: str(it, "id"), type: str(it, "type"), name: str(it, "name"),
                                 poster: str(it, "poster"), year: year, rating: str(it, "imdbRating"))
            guard !item.id.isEmpty, !item.name.isEmpty, seen.insert(item.id).inserted else { return nil }
            return item
        }
    }

    public static func parseMeta(_ data: Data) -> AddonMeta? {
        guard let o = object(data), let m = o["meta"] as? [String: Any] else { return nil }
        let videos: [AddonVideo] = (m["videos"] as? [Any] ?? []).compactMap { v in
            guard let it = v as? [String: Any] else { return nil }
            let ep = int(it, "episode")
            let video = AddonVideo(
                id: str(it, "id"),
                title: str(it, "title").isEmpty ? str(it, "name") : str(it, "title"),
                season: int(it, "season"),
                episode: ep > 0 ? ep : int(it, "number"),
                released: String(str(it, "released").prefix(10)),
                overview: str(it, "overview").isEmpty ? str(it, "description") : str(it, "overview")
            )
            return video.id.isEmpty ? nil : video
        }.sorted { a, b in
            let sa = a.season == 0 ? Int.max : a.season, sb = b.season == 0 ? Int.max : b.season
            return sa != sb ? sa < sb : a.episode < b.episode
        }
        return AddonMeta(
            id: str(m, "id"),
            type: str(m, "type"),
            name: str(m, "name"),
            poster: str(m, "poster"),
            background: str(m, "background"),
            description: str(m, "description"),
            year: str(m, "releaseInfo").isEmpty ? str(m, "year") : str(m, "releaseInfo"),
            runtime: str(m, "runtime"),
            genres: strings(m, "genres") ?? strings(m, "genre") ?? [],
            rating: str(m, "imdbRating"),
            videos: videos,
            cast: people(m, "cast", "Cast"),
            director: people(m, "director", "Directors")
        )
    }

    public static func parseStreams(addonName: String, _ data: Data) -> AddonStreams {
        guard let o = object(data) else { return AddonStreams() }
        var out = AddonStreams()
        for e in o["streams"] as? [Any] ?? [] {
            guard let s = e as? [String: Any] else { continue }
            let url = str(s, "url")
            let lower = url.lowercased()
            if !str(s, "infoHash").isEmpty || lower.hasPrefix("magnet:") {
                // A torrent (a broken one counts with the links for other apps, as on Android).
                if torrentHash(str(s, "infoHash")) != nil || magnetHash(url) != nil { out.torrents += 1 } else { out.others += 1 }
            } else if lower.hasPrefix("http://") || lower.hasPrefix("https://") {
                let headers = ((s["behaviorHints"] as? [String: Any])?["proxyHeaders"] as? [String: Any])?["request"] as? [String: Any]
                out.playable.append(AddonStream(
                    addonName: addonName,
                    url: url,
                    name: str(s, "name"),
                    description: str(s, "description").isEmpty ? str(s, "title") : str(s, "description"),
                    userAgent: headers.flatMap { header($0, "User-Agent") } ?? "",
                    referrer: headers.flatMap { header($0, "Referer") ?? header($0, "Referrer") } ?? "",
                    subs: subs(addonName, s)
                ))
            } else {
                out.others += 1
            }
        }
        return out
    }

    /// A torrent's 40-letter hex (or 32-letter base32) info hash, lower case; nil when it isn't one.
    static func torrentHash(_ s: String) -> String? {
        let h = s.trimmingCharacters(in: .whitespaces)
        if h.count == 40, h.allSatisfy({ $0.isHexDigit }) { return h.lowercased() }
        if h.count == 32, h.uppercased().allSatisfy({ "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".contains($0) }) { return h.uppercased() }
        return nil
    }

    static func magnetHash(_ url: String) -> String? {
        guard let r = url.range(of: "xt=urn:btih:", options: .caseInsensitive) else { return nil }
        let rest = url[r.upperBound...]
        return torrentHash(String(rest.prefix { $0 != "&" }))
    }

    // MARK: Subtitles

    /// {"subtitles":[{"id":…,"url":"https://…","lang":"ara"}]}: the ones with a link.
    public static func parseSubtitles(addonName: String, _ data: Data) -> [AddonSub] {
        guard let o = object(data) else { return [] }
        return subs(addonName, o)
    }

    static func subs(_ addonName: String, _ o: [String: Any]) -> [AddonSub] {
        (o["subtitles"] as? [Any] ?? []).compactMap { e in
            guard let s = e as? [String: Any] else { return nil }
            let url = str(s, "url")
            let lower = url.lowercased()
            guard lower.hasPrefix("http://") || lower.hasPrefix("https://") else { return nil }
            return AddonSub(addonName: addonName, lang: str(s, "lang").isEmpty ? str(s, "language") : str(s, "lang"), url: url)
        }
    }

    /// Codes add-ons use that the system names differently (bibliographic ISO 639-2, and a few odd ones).
    static let otherCodes: [String: String] = [
        "fre": "fra", "ger": "deu", "chi": "zho", "dut": "nld", "gre": "ell", "cze": "ces", "rum": "ron",
        "per": "fas", "slo": "slk", "alb": "sqi", "arm": "hye", "baq": "eus", "bur": "mya", "geo": "kat",
        "ice": "isl", "mac": "mkd", "may": "msa", "wel": "cym", "pob": "por", "pb": "pt", "ze": "zh",
    ]

    /// The two-letter languages the system knows, with their three-letter codes and English names.
    private static let languages: [(two: String, three: String, name: String)] = {
        let english = Locale(identifier: "en")
        return Locale.LanguageCode.isoLanguageCodes.compactMap { code in
            let two = code.identifier
            guard two.count == 2 else { return nil }
            let three = code.identifier(.alpha3) ?? ""
            let name = english.localizedString(forLanguageCode: two) ?? ""
            return (two, three.lowercased(), name)
        }
    }()

    /// "ara", "ar", "Arabic" → "ar" (two letters where there are two); what isn't known stays as written, lower case.
    public static func langCode(_ lang: String) -> String {
        let trimmed = lang.trimmingCharacters(in: .whitespaces)
        let l = trimmed.lowercased()
        if l.isEmpty { return "" }
        let code = otherCodes[l] ?? l
        if code.count == 2 { return code }
        if code.count == 3 {
            return languages.first { $0.three == code }?.two ?? code
        }
        // A name: "Arabic", "Brazilian Portuguese".
        return languages.first { $0.name.caseInsensitiveCompare(trimmed) == .orderedSame }?.two ?? l
    }

    /// "ara" → "Arabic"; what isn't known as it is written.
    public static func langName(_ lang: String) -> String {
        let code = langCode(lang)
        if code.isEmpty { return "Unknown" }
        let name = code.count == 2 ? (Locale(identifier: "en").localizedString(forLanguageCode: code) ?? "") : ""
        return name.isEmpty || name.caseInsensitiveCompare(code) == .orderedSame ? lang.trimmingCharacters(in: .whitespaces) : name
    }

    /// The subtitles in your language first ([want]: "ar"), then English, then the rest by language.
    public static func sortSubs(_ subs: [AddonSub], want: String) -> [AddonSub] {
        let w = langCode(want)
        func rank(_ s: AddonSub) -> Int { let c = langCode(s.lang); return c == w ? 0 : (c == "en" ? 1 : 2) }
        return subs.enumerated().sorted { a, b in
            let ra = rank(a.element), rb = rank(b.element)
            if ra != rb { return ra < rb }
            let na = langName(a.element.lang), nb = langName(b.element.lang)
            if na != nb { return na < nb }
            return a.offset < b.offset
        }.map(\.element)
    }

    /// A subtitle file as text. Most are UTF-8 (or say what they are with a mark at the start); the rest are old
    /// Windows files in the writing of their language: read as that, so Arabic (or Russian, Greek, Turkish,
    /// Hebrew…) doesn't come out as rows of odd letters.
    public static func subtitleText(_ data: Data, lang: String) -> String {
        let b = [UInt8](data)
        func starts(_ p: [UInt8]) -> Bool { b.count >= p.count && Array(b.prefix(p.count)) == p }
        if starts([0xEF, 0xBB, 0xBF]) { return String(decoding: b.dropFirst(3), as: UTF8.self) }
        if starts([0xFF, 0xFE]) || starts([0xFE, 0xFF]) {
            let s = String(data: data, encoding: .utf16) ?? ""
            return s.hasPrefix("\u{FEFF}") ? String(s.dropFirst()) : s
        }
        if let utf8 = String(data: data, encoding: .utf8) { return utf8 }
        func windows(_ e: CFStringEncodings) -> String.Encoding {
            String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(e.rawValue)))
        }
        let page: String.Encoding
        switch langCode(lang) {
        case "ar", "fa", "ur": page = windows(.windowsArabic)
        case "ru", "uk", "bg", "sr", "mk", "be": page = .windowsCP1251
        case "el": page = .windowsCP1253
        case "tr": page = .windowsCP1254
        case "he": page = windows(.windowsHebrew)
        case "pl", "cs", "sk", "hu", "ro", "hr", "sl": page = .windowsCP1250
        case "lt", "lv", "et": page = windows(.windowsBalticRim)
        case "vi": page = windows(.windowsVietnamese)
        case "th": page = windows(.dosThai)
        default: page = .windowsCP1252
        }
        return String(data: data, encoding: page) ?? String(data: data, encoding: .isoLatin1) ?? ""
    }

    // MARK: One-tap Play

    /// "2160p", "1080p", "720p", "480p" from what the add-on wrote about a link; "" when it doesn't say.
    public static func quality(_ s: AddonStream) -> String {
        let words = (s.name + " " + s.description).lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init)
        func has(_ any: [String]) -> Bool { words.contains { any.contains($0) } }
        if has(["2160p", "4k", "uhd"]) { return "2160p" }
        if has(["1080p", "fhd"]) { return "1080p" }
        if has(["720p"]) { return "720p" }
        if has(["480p", "sd"]) { return "480p" }
        return ""
    }

    /// What kind of link it is, kept when you pick one: "Torrentio|1080p|h" (h: a web link; t: a torrent, on Android).
    public static func linkKind(_ s: AddonStream) -> String { [s.addonName, quality(s), "h"].joined(separator: "|") }

    /// The link one tap plays: the one most like the kind picked last (the same quality counts most, then the
    /// same add-on, then torrent or not), the earliest of those (add-ons put their best first). Nothing picked
    /// before: the first link.
    public static func pickLink(_ links: [AddonStream], last: String) -> AddonStream? {
        guard let first = links.first else { return nil }
        let want = last.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard want.count == 3 else { return first }
        var best = first
        var bestScore = -1
        for s in links {
            let score = (quality(s) == want[1] ? 4 : 0) + (s.addonName == want[0] ? 2 : 0) + (want[2] == "h" ? 1 : 0)
            if score > bestScore { best = s; bestScore = score }
        }
        return best
    }

    // MARK: Helpers

    private static func object(_ data: Data) -> [String: Any]? {
        (try? JSONSerialization.jsonObject(with: data, options: [.fragmentsAllowed])) as? [String: Any]
    }

    private static func str(_ o: [String: Any], _ key: String) -> String {
        switch o[key] {
        case let s as String: return s
        case let n as NSNumber: return n.stringValue
        default: return ""
        }
    }

    private static func int(_ o: [String: Any], _ key: String) -> Int {
        switch o[key] {
        case let n as NSNumber: return n.intValue
        case let s as String: return Double(s).map { Int($0) } ?? 0
        default: return 0
        }
    }

    private static func bool(_ o: [String: Any], _ key: String) -> Bool {
        switch o[key] {
        case let n as NSNumber: return CFGetTypeID(n) == CFBooleanGetTypeID() && n.boolValue
        case let s as String: return s == "true"
        default: return false
        }
    }

    private static func strings(_ o: [String: Any], _ key: String) -> [String]? {
        switch o[key] {
        case let a as [Any]: return a.compactMap { $0 as? String }
        case let s as String: return [s]
        default: return nil
        }
    }

    private static func header(_ o: [String: Any], _ name: String) -> String? {
        o.first { $0.key.caseInsensitiveCompare(name) == .orderedSame }?.value as? String
    }

    /// People of a title's page: the add-on's list ([key], "cast"), else its links of that [category] (Cinemeta's
    /// newer pages: {"name":…, "category":"Cast", "url":"stremio:///search…"}).
    private static func people(_ m: [String: Any], _ key: String, _ category: String) -> [String] {
        var listed: [String] = []
        for s in strings(m, key) ?? [] {
            for part in s.split(separator: ",") {
                let p = part.trimmingCharacters(in: .whitespaces)
                if !p.isEmpty && !listed.contains(p) { listed.append(p) }
            }
        }
        if !listed.isEmpty { return Array(listed.prefix(15)) }
        var linked: [String] = []
        for e in m["links"] as? [Any] ?? [] {
            guard let o = e as? [String: Any], str(o, "category").caseInsensitiveCompare(category) == .orderedSame else { continue }
            let n = str(o, "name").trimmingCharacters(in: .whitespaces)
            if !n.isEmpty && !linked.contains(n) { linked.append(n) }
        }
        return Array(linked.prefix(15))
    }
}

/// Asks add-ons over the network (each answer is small JSON).
public struct AddonClient: Sendable {
    let session: URLSession
    static let maxBytes = 8_000_000

    public init(session: URLSession = .shared) { self.session = session }

    func get(_ link: String) async throws -> Data {
        guard let url = URL(string: link) else { throw AddonProblem.notAnAddon("That isn't a link the app can open.") }
        var req = URLRequest(url: url, timeoutInterval: 30)
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, response) = try await session.data(for: req)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) { throw AddonProblem.status(http.statusCode) }
        // An add-on's answer is small; a huge one isn't an add-on.
        if data.count > Self.maxBytes { throw AddonProblem.tooBig }
        return data
    }

    public func manifest(_ base: String) async throws -> Addon {
        try Addons.parseManifest(base: base, try await get(Addons.manifestURL(base)))
    }

    public func catalog(_ a: Addon, _ c: AddonCatalog, search: String? = nil, skip: Int = 0, genre: String? = nil) async throws -> [AddonItem] {
        Addons.parseCatalog(addonUrl: a.url, try await get(a.url + "/" + Addons.catalogPath(c, search: search, skip: skip, genre: genre)))
    }

    /// The details, from the add-on the item came from if it can, else the first one that can.
    public func meta(_ addons: [Addon], type: String, id: String, from addonUrl: String) async -> AddonMeta? {
        let order = addons.filter { $0.url == addonUrl } + addons.filter { $0.url != addonUrl }
        for a in order where a.supports("meta", type: type, id: id) {
            if let data = try? await get(a.url + "/" + Addons.metaPath(type: type, id: id)),
               let meta = Addons.parseMeta(data), !meta.name.isEmpty { return meta }
        }
        return nil
    }

    /// Links from every add-on that has them for this film or episode, asked at the same time.
    public func streams(_ addons: [Addon], type: String, id: String) async -> AddonStreams {
        let asked = addons.filter { $0.supports("stream", type: type, id: id) }
        let answers = await withTaskGroup(of: (Int, AddonStreams).self) { group in
            for (i, a) in asked.enumerated() {
                group.addTask {
                    do {
                        return (i, Addons.parseStreams(addonName: a.name, try await get(a.url + "/" + Addons.streamPath(type: type, id: id))))
                    } catch {
                        return (i, AddonStreams(failed: [a.name]))
                    }
                }
            }
            var got: [(Int, AddonStreams)] = []
            for await r in group { got.append(r) }
            return got.sorted { $0.0 < $1.0 }.map(\.1)
        }
        var seen = Set<String>()
        return AddonStreams(
            playable: answers.flatMap(\.playable).filter { seen.insert($0.url).inserted },
            torrents: answers.reduce(0) { $0 + $1.torrents },
            others: answers.reduce(0) { $0 + $1.others },
            failed: answers.flatMap(\.failed)
        )
    }

    /// The subtitles the add-ons have for a film or episode (the ones that don't answer are left out).
    public func subtitles(_ addons: [Addon], type: String, id: String) async -> [AddonSub] {
        let asked = addons.filter { $0.supports("subtitles", type: type, id: id) }
        let lists = await withTaskGroup(of: (Int, [AddonSub]).self) { group in
            for (i, a) in asked.enumerated() {
                group.addTask {
                    let data = try? await get(a.url + "/" + Addons.subtitlesPath(type: type, id: id))
                    return (i, data.map { Addons.parseSubtitles(addonName: a.name, $0) } ?? [])
                }
            }
            var got: [(Int, [AddonSub])] = []
            for await r in group { got.append(r) }
            return got.sorted { $0.0 < $1.0 }.flatMap(\.1)
        }
        var seen = Set<String>()
        return lists.filter { seen.insert($0.url).inserted }
    }

    /// A subtitle file's bytes.
    public func file(_ link: String) async throws -> Data { try await get(link) }
}
