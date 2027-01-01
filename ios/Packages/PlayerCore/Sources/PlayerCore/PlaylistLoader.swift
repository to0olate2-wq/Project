import Foundation

/// A playlist as loaded from its provider.
public struct LoadedPlaylist: Sendable {
    public var channels: [Channel]
    /// The provider's guide link ("" when it gives none).
    public var epgUrl: String
    /// Xtream server time zone (IANA id), needed to ask for replays at the right time.
    public var serverTz: String
    public var savedAt: Int64
    /// MAC portals: what their list leaves out for films and series (by item id).
    public var extras: [String: PortalExtra]
    /// Kinds the provider didn't answer for this time.
    public var missing: Set<Kind> = []

    /// This, with [old]'s channels of the kinds that didn't come: films must not vanish because the server was slow today.
    public func keeping(_ old: [Channel]) -> LoadedPlaylist {
        let lost = missing.filter { k in old.contains { $0.kind == k } }
        guard !lost.isEmpty else { return self }
        var out = self
        out.channels = LoadStory.order.flatMap { k in (lost.contains(k) ? old : channels).filter { $0.kind == k } }
        out.missing = missing.subtracting(lost)
        return out
    }

    public init(channels: [Channel], epgUrl: String, serverTz: String, savedAt: Int64, extras: [String: PortalExtra] = [:]) {
        self.channels = channels
        self.epgUrl = epgUrl
        self.serverTz = serverTz
        self.savedAt = savedAt
        self.extras = extras
    }
}

/// One session per MAC portal, kept while the app runs (portals don't like a new one for every call).
final class PortalSessions: @unchecked Sendable {
    static let shared = PortalSessions()
    private let lock = NSLock()
    private var apis: [String: PortalAPI] = [:]

    func api(for p: Playlist, http: HTTPClient) throws -> PortalAPI {
        let key = "\(p.url)|\(p.mac)|\(p.userAgent)"
        return try lock.withLock {
            if let a = apis[key] { return a }
            let a = try PortalAPI(portalUrl: p.url, mac: p.mac, userAgent: p.userAgent, http: http)
            apis[key] = a
            return a
        }
    }
}

/// Loads a playlist the way Android does: Xtream logins through the Xtream API, get.php-style M3U links
/// through the Xtream API too (many providers block get.php downloads), other links as M3U files.
public struct PlaylistLoader: Sendable {
    let http: HTTPClient

    public init(http: HTTPClient = URLSessionHTTP()) { self.http = http }

    /// User agents tried in turn when an M3U download is refused (the same list as Android).
    static let fallbackAgents = [
        defaultUserAgent,
        "IPTVSmartersPro",
        "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36",
    ]

    /// Xtream access for this playlist: Xtream logins and get.php-style M3U links.
    public func xtream(for p: Playlist) -> XtreamAPI? {
        if p.isPortal { return nil }
        switch p.type {
        case .xtream: return XtreamAPI(server: p.url, user: p.username, pass: p.password, userAgent: p.userAgent, http: http)
        case .m3uURL:
            guard let x = XtreamAPI.fromM3uLink(p.url) else { return nil }
            return XtreamAPI(server: x.server, user: x.user, pass: x.pass, userAgent: p.userAgent, http: http)
        case .m3uFile: return nil
        }
    }

    /// The MAC portal session of a portal playlist.
    public func portal(for p: Playlist) throws -> PortalAPI? {
        p.isPortal ? try PortalSessions.shared.api(for: p, http: http) : nil
    }

    /// What to hand the player: a portal channel's link is asked of the portal now (they last a short while).
    public func playable(_ ch: Channel, in p: Playlist?) async throws -> Channel {
        guard let link = Portal.parseLink(ch.url) else { return ch }
        guard let p, let api = try portal(for: p) else { throw LoadError.empty("This channel's portal isn't in your playlists any more.") }
        var out = ch
        out.url = try await api.playLink(link)
        if out.userAgent.isEmpty { out.userAgent = p.userAgent.isEmpty ? Portal.magUA : p.userAgent }
        return out
    }

    public func load(_ p: Playlist, progress: (@Sendable (Int) -> Void)? = nil, step: (@Sendable (LoadStep) -> Void)? = nil) async throws -> LoadedPlaylist {
        var out: LoadedPlaylist
        if let api = try portal(for: p) {
            let (list, extras) = try await api.loadAll(progress: progress, step: step)
            if list.isEmpty { throw LoadError.empty("The portal accepted the MAC address but sent no channels.") }
            out = LoadedPlaylist(channels: list, epgUrl: "", serverTz: "", savedAt: nowMs(), extras: extras)
            // (A portal that fails for films only gives none.)
            for k in [Kind.movie, .series] where !list.contains(where: { $0.kind == k }) { out.missing.insert(k) }
            if !p.epgUrl.trimmingCharacters(in: .whitespaces).isEmpty { out.epgUrl = p.epgUrl.trimmingCharacters(in: .whitespaces) }
            return out
        }
        switch p.type {
        case .xtream:
            let api = xtream(for: p)!
            step?(.connected(ends: try await api.login()))
            let got = try await api.loadEverything(progress: progress, step: step)
            out = LoadedPlaylist(channels: got.channels, epgUrl: api.epgUrl, serverTz: await api.serverTimezone(), savedAt: nowMs())
            out.missing = got.missing
        case .m3uURL:
            if let viaApi = await xtreamStyleLink(p, progress: progress, step: step) {
                out = viaApi
            } else {
                out = try await downloadM3U(p, progress: { progress?($0); step?(.reading($0)) })
            }
        case .m3uFile:
            let r = try M3UParser.parse(file: URL(fileURLWithPath: p.url), progress: { progress?($0); step?(.reading($0)) })
            out = LoadedPlaylist(channels: r.channels, epgUrl: r.epgUrl, serverTz: "", savedAt: nowMs())
        }
        out.channels = ensureUniqueIds(out.channels)
        if let step, p.type != .xtream { for k in LoadStory.order { step(Self.summary(k, out.channels)) } }
        if !p.epgUrl.trimmingCharacters(in: .whitespaces).isEmpty { out.epgUrl = p.epgUrl.trimmingCharacters(in: .whitespaces) }
        return out
    }

    static func summary(_ k: Kind, _ list: [Channel]) -> LoadStep {
        var n = 0, groups = Set<String>()
        for ch in list where ch.kind == k { n += 1; groups.insert(ch.group) }
        return .done(k, count: n, groups: groups.count)
    }

    func xtreamStyleLink(_ p: Playlist, progress: (@Sendable (Int) -> Void)?, step: (@Sendable (LoadStep) -> Void)? = nil) async -> LoadedPlaylist? {
        guard let api = xtream(for: p) else { return nil }
        guard let got = try? await api.loadEverything(progress: progress, step: step), !got.channels.isEmpty else { return nil } // fall back to the M3U file
        var out = LoadedPlaylist(channels: got.channels, epgUrl: api.epgUrl, serverTz: await api.serverTimezone(), savedAt: nowMs())
        out.missing = got.missing
        return out
    }

    func downloadM3U(_ p: Playlist, progress: (@Sendable (Int) -> Void)?) async throws -> LoadedPlaylist {
        guard let url = URL(string: p.url.trimmingCharacters(in: .whitespacesAndNewlines)), url.scheme != nil else {
            throw LoadError.empty("The playlist link isn't valid. Check it and try again.")
        }
        let agents = p.userAgent.trimmingCharacters(in: .whitespaces).isEmpty ? Self.fallbackAgents : [p.userAgent]
        var lastCode = 0
        for ua in agents {
            do {
                let file = try await Downloads.withRetries { try await http.download(url, userAgent: ua) }
                defer { try? FileManager.default.removeItem(at: file) }
                let r = try M3UParser.parse(file: file, progress: progress)
                return LoadedPlaylist(channels: r.channels, epgUrl: r.epgUrl, serverTz: "", savedAt: nowMs())
            } catch LoadError.status(let code) {
                lastCode = code
            }
        }
        if lastCode == 404 { throw LoadError.empty("Playlist not found (HTTP 404). Check the link.") }
        throw LoadError.empty(
            "Your provider refused the playlist download (HTTP \(lastCode)). "
                + "Try adding it with the Xtream option, or check the subscription is active.")
    }

    /// Downloads and reads one guide source for [channels].
    public func guide(url: String, channels: [Channel], overrides: [String: String] = [:], shiftMinutes: Int = 0, userAgent: String = "") async throws -> ParsedGuide {
        guard let u = URL(string: url.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            throw LoadError.empty("The guide link isn't valid")
        }
        let file = try await Downloads.withRetries { try await http.download(u, userAgent: userAgent) }
        defer { try? FileManager.default.removeItem(at: file) }
        let now = nowMs()
        return try await Task.detached(priority: .utility) {
            try Epg.parse(file: file, matcher: GuideMatcher(channels: channels, overrides: overrides), now: now,
                          shiftMs: Int64(shiftMinutes) * 60_000)
        }.value
    }

    /// "Wrong TV guide?": one guide source read for the channels with names like [ch]'s.
    public func guidesLike(_ ch: Channel, url: String, shiftMinutes: Int = 0, userAgent: String = "") async throws -> [GuideFix.Offer] {
        guard let u = URL(string: url.trimmingCharacters(in: .whitespacesAndNewlines)) else { return [] }
        let file = try await http.download(u, userAgent: userAgent)
        defer { try? FileManager.default.removeItem(at: file) }
        let now = nowMs()
        return try await Task.detached(priority: .utility) {
            try GuideFix.look(file: file, for: ch, now: now, shiftMs: Int64(shiftMinutes) * 60_000)
        }.value
    }
}
