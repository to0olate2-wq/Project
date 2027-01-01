import Foundation

/// Where a playlist comes from. The raw values are Android's, so saved and synced data read the same.
public enum SourceType: String, Codable, Sendable, CaseIterable {
    case m3uURL = "M3U_URL"
    case m3uFile = "M3U_FILE"
    case xtream = "XTREAM"
}

/// A live channel, a film or a series (or one of its episodes).
public enum Kind: String, Codable, Sendable, CaseIterable {
    case live = "LIVE"
    case movie = "MOVIE"
    case series = "SERIES"
}

/// One playlist the user added. Same fields, names and defaults as Android's `Playlist`.
public struct Playlist: Codable, Hashable, Identifiable, Sendable {
    public var id: String
    public var name: String
    public var type: SourceType
    /// M3U link, local file path, or Xtream server address (or a MAC portal's address).
    public var url: String
    public var username: String
    public var password: String
    /// Optional XMLTV link that replaces the provider's.
    public var epgUrl: String
    public var userAgent: String
    /// Extra XMLTV guides read after the provider's.
    public var extraEpg: [String]
    /// Fix for guides published with the wrong time zone, in minutes.
    public var epgShiftMinutes: Int
    public var epgSourceShift: [String: Int]
    /// A combined playlist: the ids of the playlists it puts together.
    public var sources: [String]
    /// A MAC portal: the box's MAC address the provider activated.
    public var mac: String

    public init(
        id: String, name: String, type: SourceType, url: String,
        username: String = "", password: String = "", epgUrl: String = "", userAgent: String = "",
        extraEpg: [String] = [], epgShiftMinutes: Int = 0, epgSourceShift: [String: Int] = [:],
        sources: [String] = [], mac: String = ""
    ) {
        self.id = id; self.name = name; self.type = type; self.url = url
        self.username = username; self.password = password; self.epgUrl = epgUrl; self.userAgent = userAgent
        self.extraEpg = extraEpg; self.epgShiftMinutes = epgShiftMinutes; self.epgSourceShift = epgSourceShift
        self.sources = sources; self.mac = mac
    }

    public var isCombined: Bool { !sources.isEmpty }
    public var isPortal: Bool { !mac.isEmpty }

    private enum CodingKeys: String, CodingKey {
        case id, name, type, url, username, password, epgUrl, userAgent, extraEpg, epgShiftMinutes, epgSourceShift, sources, mac
    }

    /// Missing fields take their defaults, as Android's JSON reader does.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decode(String.self, forKey: .name)
        type = try c.decode(SourceType.self, forKey: .type)
        url = try c.decode(String.self, forKey: .url)
        username = try c.decodeIfPresent(String.self, forKey: .username) ?? ""
        password = try c.decodeIfPresent(String.self, forKey: .password) ?? ""
        epgUrl = try c.decodeIfPresent(String.self, forKey: .epgUrl) ?? ""
        userAgent = try c.decodeIfPresent(String.self, forKey: .userAgent) ?? ""
        extraEpg = try c.decodeIfPresent([String].self, forKey: .extraEpg) ?? []
        epgShiftMinutes = try c.decodeIfPresent(Int.self, forKey: .epgShiftMinutes) ?? 0
        epgSourceShift = try c.decodeIfPresent([String: Int].self, forKey: .epgSourceShift) ?? [:]
        sources = try c.decodeIfPresent([String].self, forKey: .sources) ?? []
        mac = try c.decodeIfPresent(String.self, forKey: .mac) ?? ""
    }
}

/// A channel, film, series or episode of a playlist. Same fields, names and defaults as Android's `Channel`.
///
/// The fields live in one shared box, copied only when a copy is changed. A provider's list can hold 300,000 of
/// these and the app keeps it in several orders (by group, by kind, as shown): with the fields inside the struct
/// each of those lists was a full copy (some 270 bytes and 15 reference counts an item), slow to make and heavy
/// enough for iOS to close the app in the background. Now a copy is one pointer.
public struct Channel: Codable, Hashable, Identifiable, Sendable {
    private final class Box: @unchecked Sendable {
        var id: String
        var name: String
        var group: String
        var url: String
        var logo: String
        var tvgId: String
        var kind: Kind
        var userAgent: String
        var referrer: String
        var seriesId: String
        var info: String
        var added: Int64
        var rating: String
        var catchupDays: Int
        var catchupType: String
        var catchupSource: String
        var guideKey: String?
        var tidyQuality: String?

        init(id: String, name: String, group: String, url: String, logo: String, tvgId: String, kind: Kind, userAgent: String, referrer: String, seriesId: String, info: String, added: Int64, rating: String, catchupDays: Int, catchupType: String, catchupSource: String, guideKey: String?, tidyQuality: String?) {
            self.id = id; self.name = name; self.group = group; self.url = url; self.logo = logo; self.tvgId = tvgId
            self.kind = kind; self.userAgent = userAgent; self.referrer = referrer; self.seriesId = seriesId; self.info = info; self.added = added
            self.rating = rating; self.catchupDays = catchupDays; self.catchupType = catchupType; self.catchupSource = catchupSource; self.guideKey = guideKey; self.tidyQuality = tidyQuality
        }

        func copy() -> Box {
            Box(id: id, name: name, group: group, url: url, logo: logo, tvgId: tvgId,
                kind: kind, userAgent: userAgent, referrer: referrer, seriesId: seriesId, info: info, added: added,
                rating: rating, catchupDays: catchupDays, catchupType: catchupType, catchupSource: catchupSource, guideKey: guideKey, tidyQuality: tidyQuality)
        }
    }

    private var box: Box

    private mutating func own() {
        if !isKnownUniquelyReferenced(&box) { box = box.copy() }
    }

    public var id: String { get { box.id } set { own(); box.id = newValue } }
    public var name: String { get { box.name } set { own(); box.name = newValue } }
    public var group: String { get { box.group } set { own(); box.group = newValue } }
    public var url: String { get { box.url } set { own(); box.url = newValue } }
    public var logo: String { get { box.logo } set { own(); box.logo = newValue } }
    public var tvgId: String { get { box.tvgId } set { own(); box.tvgId = newValue } }
    public var kind: Kind { get { box.kind } set { own(); box.kind = newValue } }
    public var userAgent: String { get { box.userAgent } set { own(); box.userAgent = newValue } }
    public var referrer: String { get { box.referrer } set { own(); box.referrer = newValue } }
    /// Xtream series id: set on series entries, which open an episode list instead of playing.
    public var seriesId: String { get { box.seriesId } set { own(); box.seriesId = newValue } }
    /// Extra line shown under the name, e.g. "S1 · E3 · 45 min".
    public var info: String { get { box.info } set { own(); box.info = newValue } }
    /// When the provider added it (epoch seconds, Xtream only).
    public var added: Int64 { get { box.added } set { own(); box.added = newValue } }
    public var rating: String { get { box.rating } set { own(); box.rating = newValue } }
    /// Days of replay the provider keeps for this live channel; 0 = none.
    public var catchupDays: Int { get { box.catchupDays } set { own(); box.catchupDays = newValue } }
    /// "xc" (Xtream), "default", "append", "shift", "flussonic"…
    public var catchupType: String { get { box.catchupType } set { own(); box.catchupType = newValue } }
    public var catchupSource: String { get { box.catchupSource } set { own(); box.catchupSource = newValue } }
    /// Tidy channel list: the guide key of the provider's own name, kept when the name shown is cleaned. Not saved.
    public var guideKey: String? { get { box.guideKey } set { own(); box.guideKey = newValue } }
    /// Tidy channel list: the cleaned-away name's quality ("FHD"), shown as a small mark. Not saved.
    /// The name to write on the screen: a film's or a series' without the provider's codes around it (the channels' are
    /// tidied with their list). [name] itself stays as sent: copies, searches and what is remembered go by it.
    public var shownName: String {
        switch kind {
        case .live: return name
        case .movie: return Self.tidiesTitles ? Versions.shown(name) : name
        case .series: return Self.tidiesTitles && isSeriesFolder ? Versions.shown(name) : name
        }
    }
    /// Settings → Live TV → Tidy names.
    nonisolated(unsafe) public static var tidiesTitles = true

    public var tidyQuality: String? { get { box.tidyQuality } set { own(); box.tidyQuality = newValue } }

    public init(
        id: String, name: String, group: String, url: String, logo: String = "", tvgId: String = "",
        kind: Kind = .live, userAgent: String = "", referrer: String = "", seriesId: String = "", info: String = "",
        added: Int64 = 0, rating: String = "", catchupDays: Int = 0, catchupType: String = "", catchupSource: String = ""
    ) {
        box = Box(id: id, name: name, group: group, url: url, logo: logo, tvgId: tvgId, kind: kind, userAgent: userAgent,
                  referrer: referrer, seriesId: seriesId, info: info, added: added, rating: rating, catchupDays: catchupDays,
                  catchupType: catchupType, catchupSource: catchupSource, guideKey: nil, tidyQuality: nil)
    }

    public static func == (a: Channel, b: Channel) -> Bool {
        let x = a.box, y = b.box
        if x === y { return true }
        return x.id == y.id && x.name == y.name && x.group == y.group && x.url == y.url && x.logo == y.logo
            && x.tvgId == y.tvgId && x.kind == y.kind && x.userAgent == y.userAgent && x.referrer == y.referrer
            && x.seriesId == y.seriesId && x.info == y.info && x.added == y.added && x.rating == y.rating
            && x.catchupDays == y.catchupDays && x.catchupType == y.catchupType && x.catchupSource == y.catchupSource
            && x.guideKey == y.guideKey && x.tidyQuality == y.tidyQuality
    }

    /// The id says nearly everything; the rest is for [==] to tell apart.
    public func hash(into h: inout Hasher) {
        h.combine(box.id)
        h.combine(box.kind)
    }

    private enum CodingKeys: String, CodingKey {
        case id, name, group, url, logo, tvgId, kind, userAgent, referrer, seriesId, info, added, rating
        case catchupDays, catchupType, catchupSource
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        func text(_ k: CodingKeys) throws -> String { try c.decodeIfPresent(String.self, forKey: k) ?? "" }
        self.init(
            id: try c.decode(String.self, forKey: .id), name: try c.decode(String.self, forKey: .name),
            group: try c.decode(String.self, forKey: .group), url: try c.decode(String.self, forKey: .url),
            logo: try text(.logo), tvgId: try text(.tvgId), kind: try c.decodeIfPresent(Kind.self, forKey: .kind) ?? .live,
            userAgent: try text(.userAgent), referrer: try text(.referrer), seriesId: try text(.seriesId),
            info: try text(.info), added: try c.decodeIfPresent(Int64.self, forKey: .added) ?? 0, rating: try text(.rating),
            catchupDays: try c.decodeIfPresent(Int.self, forKey: .catchupDays) ?? 0,
            catchupType: try text(.catchupType), catchupSource: try text(.catchupSource))
    }

    public func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(name, forKey: .name)
        try c.encode(group, forKey: .group)
        try c.encode(url, forKey: .url)
        try c.encode(logo, forKey: .logo)
        try c.encode(tvgId, forKey: .tvgId)
        try c.encode(kind, forKey: .kind)
        try c.encode(userAgent, forKey: .userAgent)
        try c.encode(referrer, forKey: .referrer)
        try c.encode(seriesId, forKey: .seriesId)
        try c.encode(info, forKey: .info)
        try c.encode(added, forKey: .added)
        try c.encode(rating, forKey: .rating)
        try c.encode(catchupDays, forKey: .catchupDays)
        try c.encode(catchupType, forKey: .catchupType)
        try c.encode(catchupSource, forKey: .catchupSource)
    }

    /// Guide key: the tvg-id, or the cleaned-up name (with its country) when the playlist has no id.
    public var epgKey: String {
        if let guideKey { return guideKey }
        let id = tvgId.lowercased()
        if !id.isEmpty { return id }
        return "name:" + (countryOf(name: name, group: group) ?? "") + ":" + normName(name)
    }

    /// A copy shown as [display] (Tidy channel list): the same id and guide, the old name's [quality] as a mark.
    public func tidied(_ display: String, quality: String?) -> Channel {
        var c = self
        c.guideKey = epgKey
        c.name = display
        c.tidyQuality = quality
        return c
    }

    public var isSeriesFolder: Bool { !seriesId.isEmpty && url.isEmpty }
    public var hasCatchup: Bool { kind == .live && catchupDays > 0 }
}

/// One guide entry. Times are epoch milliseconds.
public struct Program: Codable, Hashable, Sendable, Identifiable {
    public var id: Int64 { start }
    public var start: Int64
    public var stop: Int64
    public var title: String
    public var desc: String
    /// The guide says it's a film.
    public var film: Bool
    /// "New", "S2 E5" or "New · S2 E5"; "" for nothing.
    public var tag: String

    public init(start: Int64, stop: Int64, title: String, desc: String = "", film: Bool = false, tag: String = "") {
        self.start = start; self.stop = stop; self.title = title; self.desc = desc; self.film = film; self.tag = tag
    }

    public func contains(_ t: Int64) -> Bool { t >= start && t < stop }
}

public struct Season: Hashable, Sendable {
    public var number: Int
    public var episodes: [Channel]
    public init(number: Int, episodes: [Channel]) { self.number = number; self.episodes = episodes }
}

/// A series' details and episodes (Xtream get_series_info).
public struct SeriesInfo: Hashable, Sendable {
    public var plot: String
    public var cover: String
    public var seasons: [Season]
    public var backdrop: String = ""
    public var genre: String = ""
    public var cast: String = ""
    public var year: String = ""
    public var rating: String = ""

    public init(plot: String, cover: String, seasons: [Season], backdrop: String = "", genre: String = "",
                cast: String = "", year: String = "", rating: String = "") {
        self.plot = plot; self.cover = cover; self.seasons = seasons; self.backdrop = backdrop
        self.genre = genre; self.cast = cast; self.year = year; self.rating = rating
    }
}

/// A film's details (Xtream get_vod_info).
public struct VodInfo: Hashable, Sendable {
    public var plot: String
    public var poster: String
    public var backdrop: String
    public var genre: String
    public var cast: String
    public var director: String
    public var year: String
    public var duration: String
    public var rating: String
    public var trailer: String

    public init(plot: String = "", poster: String = "", backdrop: String = "", genre: String = "", cast: String = "",
                director: String = "", year: String = "", duration: String = "", rating: String = "", trailer: String = "") {
        self.plot = plot; self.poster = poster; self.backdrop = backdrop; self.genre = genre; self.cast = cast
        self.director = director; self.year = year; self.duration = duration; self.rating = rating; self.trailer = trailer
    }
}

/// An Xtream account as the provider reports it ("user_info").
public struct Account: Codable, Hashable, Sendable {
    /// "Active", "Expired", "Banned"… as the provider says; "Login failed" when it refused the login.
    public var status: String = ""
    /// When it ends, epoch ms; nil when it has no end date.
    public var expires: Int64?
    public var trial: Bool = false
    public var active: Int?
    public var max: Int?
    public var checkedAt: Int64 = 0

    public init(status: String = "", expires: Int64? = nil, trial: Bool = false, active: Int? = nil, max: Int? = nil,
                checkedAt: Int64 = 0) {
        self.status = status; self.expires = expires; self.trial = trial; self.active = active; self.max = max
        self.checkedAt = checkedAt
    }

    public var isActive: Bool { status.isEmpty || status.caseInsensitiveCompare("Active") == .orderedSame }
    /// Every connection the account allows is in use.
    public var allInUse: Bool {
        guard let max, let active else { return false }
        return max > 0 && active >= max
    }

    /// The account from Xtream's "user_info" fields ([field] gives "" for a missing one).
    public static func parse(_ field: (String) -> String, now: Int64) -> Account {
        let auth = field("auth")
        if !auth.isEmpty && auth != "1" { return Account(status: "Login failed", checkedAt: now) }
        func num(_ k: String) -> Double? { Double(field(k).trimmingCharacters(in: .whitespaces)) }
        var a = Account()
        a.status = field("status").trimmingCharacters(in: .whitespaces)
        if let e = num("exp_date"), e > 0 {
            let v = Int64(e)
            // Seconds, as Xtream panels give it (a few give milliseconds).
            a.expires = v < 100_000_000_000 ? v * 1000 : v
        }
        a.trial = field("is_trial").trimmingCharacters(in: .whitespaces) == "1"
        a.active = num("active_cons").map { Int($0) }
        if let m = num("max_connections").map({ Int($0) }), m > 0 { a.max = m }
        a.checkedAt = now
        return a
    }
}

/// Epoch milliseconds now.
public func nowMs() -> Int64 { Int64((Date().timeIntervalSince1970 * 1000).rounded()) }
