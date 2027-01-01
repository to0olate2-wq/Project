import Foundation

/// Where a download stands (Android's `OfflineState`).
public enum OfflineState: String, Codable, Sendable {
    case queued = "QUEUED", running = "RUNNING", paused = "PAUSED", failed = "FAILED", done = "DONE"
}

/// A film or episode saved on this iPhone to watch without internet: enough to show and play it with
/// no playlist loaded, where it comes from, and how far the download has got. Same fields as Android's.
public struct OfflineItem: Codable, Hashable, Identifiable, Sendable {
    /// The channel id (a film's or an episode's).
    public var id: String
    public var playlistId: String
    public var name: String
    public var kind: Kind
    public var logo: String
    /// Episodes: "S1 · E2 · Title".
    public var info: String
    public var seriesId: String
    public var group: String
    public var url: String
    public var userAgent: String
    public var referrer: String
    /// The finished file's name in the downloads folder, once done (Android keeps a whole path).
    public var file: String
    /// Whole size in bytes (0 while unknown).
    public var size: Int64
    /// Bytes saved so far.
    public var done: Int64
    public var state: OfflineState
    /// Why it stopped, shown under it.
    public var note: String
    public var addedAt: Int64
    /// Episodes: the series' name and poster.
    public var show: String
    public var showPoster: String

    public init(channel ch: Channel, playlistId: String, userAgent: String, show: Channel? = nil, now: Int64) {
        id = ch.id; self.playlistId = playlistId; name = ch.name; kind = ch.kind; logo = ch.logo
        info = ch.info; seriesId = ch.seriesId; group = ch.group; url = ch.url
        self.userAgent = ch.userAgent.isEmpty ? userAgent : ch.userAgent; referrer = ch.referrer
        file = ""; size = 0; done = 0; state = .queued; note = ""; addedAt = now
        self.show = show?.name ?? ""; showPoster = show?.logo ?? ""
    }

    public var fraction: Double { size > 0 ? min(1, max(0, Double(done) / Double(size))) : 0 }

    /// "S1 · E3" from an episode's "S1 · E3 · 45 min" (empty for films).
    public var episodeMark: String {
        show.isEmpty ? "" : info.components(separatedBy: " · ").prefix(2).joined(separator: " · ")
    }

    /// What to call it on its own: a film's name, or "Harbour Lights · S1 · E3".
    public var title: String {
        show.isEmpty ? channel.shownName : [Channel.tidiesTitles ? Versions.shown(show) : show, episodeMark].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    /// The item as a playable channel.
    public var channel: Channel {
        Channel(id: id, name: name, group: group, url: url, logo: logo, kind: kind,
                userAgent: userAgent, referrer: referrer, seriesId: seriesId, info: info)
    }

    private enum CodingKeys: String, CodingKey {
        case id, playlistId, name, kind, logo, info, seriesId, group, url, userAgent, referrer, file, size, done, state, note, addedAt, show, showPoster
    }

    public init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        func s(_ k: CodingKeys) -> String { (try? c.decodeIfPresent(String.self, forKey: k)) ?? "" }
        func n(_ k: CodingKeys) -> Int64 { (try? c.decodeIfPresent(Int64.self, forKey: k)) ?? 0 }
        id = try c.decode(String.self, forKey: .id)
        url = try c.decode(String.self, forKey: .url)
        playlistId = s(.playlistId); name = s(.name); logo = s(.logo); info = s(.info); seriesId = s(.seriesId)
        group = s(.group); userAgent = s(.userAgent); referrer = s(.referrer); file = s(.file); note = s(.note)
        show = s(.show); showPoster = s(.showPoster)
        kind = (try? c.decodeIfPresent(Kind.self, forKey: .kind)) ?? .movie
        state = (try? c.decodeIfPresent(OfflineState.self, forKey: .state)) ?? .queued
        size = n(.size); done = n(.done); addedAt = n(.addedAt)
    }
}

/// Android's rules for downloads.
public enum Offline {
    private static let withLogin = Pattern(#"^https?://[^?#]+?/(movie|series)/([^/?#]+)/([^/?#]+)/([^/?#]+)((?:[?#].*)?)$"#, caseInsensitive: true)

    /// A download's address with the login its playlist has now: a password (or a server) changed since then would
    /// otherwise refuse every film still waiting. [server]: the address is the playlist's own, so a new server counts
    /// too (a link's films can be on other servers). Nil when nothing in it changed.
    public static func moved(_ url: String, to api: XtreamAPI, server: Bool) -> String? {
        guard !api.user.isEmpty, let m = withLogin.first(in: url) else { return nil }
        let sameLogin = m.group(2) == pathSegment(api.user) && m.group(3) == pathSegment(api.pass)
        if sameLogin && !server { return nil }
        let now = api.prefix(m.group(1).lowercased()) + "/" + m.group(4) + m.group(5)
        return now == url ? nil : now
    }

    /// A file name from an id ("m123" → "m123"; anything odd becomes "_").
    public static func safeName(_ id: String) -> String {
        // Counted in UTF-16 units, as Kotlin does, so both apps name the same download the same way.
        String(id.utf16.prefix(80).map { u -> Character in
            let ok = (u >= 65 && u <= 90) || (u >= 97 && u <= 122) || (u >= 48 && u <= 57) || u == 46 || u == 95 || u == 45
            return ok ? Character(UnicodeScalar(UInt8(u))) : "_"
        })
    }

    /// The finished file's extension: from the address, else the type the server gave, else mp4.
    public static func extensionFor(url: String, contentType: String) -> String {
        let path = url.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? url
        let last = path.split(separator: "/", omittingEmptySubsequences: false).last.map(String.init) ?? ""
        if let dot = last.lastIndex(of: ".") {
            let ext = last[last.index(after: dot)...].lowercased()
            if videoExtensions.contains(ext) { return ext }
        }
        let type = contentType.lowercased()
        if type.contains("matroska") { return "mkv" }
        if type.contains("webm") { return "webm" }
        if type.contains("quicktime") { return "mov" }
        if type.contains("x-msvideo") || type.contains("avi") { return "avi" }
        if type.contains("mp2t") { return "ts" }
        return "mp4"
    }

    /// True for answers that are a list of parts (HLS) or a page, not a video file to save.
    public static func notAFile(contentType: String) -> Bool {
        let t = contentType.lowercased()
        return t.contains("mpegurl") || t.contains("dash+xml") || t.hasPrefix("text/") || t.contains("json")
    }

    /// True when the address itself is a list of parts (HLS or DASH), which can't be saved as one file.
    public static func isStreamList(_ url: String) -> Bool {
        let path = (url.split(separator: "?", maxSplits: 1).first.map(String.init) ?? url).lowercased()
        return path.hasSuffix(".m3u8") || path.hasSuffix(".mpd")
    }

    /// The download to start next: the oldest one waiting (none while one is running).
    public static func next(_ items: [OfflineItem]) -> OfflineItem? {
        if items.contains(where: { $0.state == .running }) { return nil }
        return items.filter { $0.state == .queued }.min { $0.addedAt < $1.addedAt }
    }

    /// Words for how big a download is, "1.2 GB".
    public static func sizeText(_ bytes: Int64) -> String {
        ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
    }

    static let videoExtensions: Set<String> = ["mp4", "mkv", "avi", "mov", "m4v", "webm", "ts", "wmv", "flv", "mpg", "mpeg", "3gp"]
}
