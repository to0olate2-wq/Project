import Foundation
import Observation
import PlayerCore

/// The app's playlists, the open one's channels and its guide. Saved on the phone only.
@Observable
@MainActor
final class Library {
    /// The one the app and Siri's shortcuts share.
    static let shared = Library()

    /// Something to play that came from outside the lists: a Siri shortcut, the Shortcuts app.
    var requested: Channel?
    private(set) var playlists: [Playlist] = []
    private(set) var currentId: String?
    private(set) var channels: [Channel] = []
    private(set) var guide: [String: [Program]] = [:]
    private(set) var guideLogos: [String: String] = [:]
    /// Words for what's loading right now, or nil.
    private(set) var loading: String?
    private(set) var error: String?
    private(set) var savedAt: Int64 = 0
    /// Favourites, recently watched and where films were left, for every playlist.
    private(set) var watching = Watching()
    @ObservationIgnored private var byId: [String: Channel] = [:]

    @ObservationIgnored private let dir: URL
    @ObservationIgnored private let loader = PlaylistLoader()
    @ObservationIgnored private var openTask: Task<Void, Never>?

    init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        dir = base.appendingPathComponent("ThePlayer", isDirectory: true)
        #if DEBUG
        if DemoData.on {
            playlists = [DemoData.playlist]
            currentId = DemoData.playlist.id
            channels = DemoData.channels()
            guide = DemoData.guide(for: channels)
            savedAt = nowMs() - 20 * 60_000
            byId = Dictionary(channels.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
            watching = DemoData.watching(channels)
            return
        }
        #endif
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        if let data = try? Data(contentsOf: dir.appendingPathComponent("playlists.json")) {
            playlists = (try? JSONDecoder().decode([Playlist].self, from: data)) ?? []
        }
        if let data = try? Data(contentsOf: dir.appendingPathComponent("watching.json")) {
            watching = (try? JSONDecoder().decode(Watching.self, from: data)) ?? Watching()
        }
        let last = UserDefaults.standard.string(forKey: "currentPlaylist")
        currentId = playlists.contains { $0.id == last } ? last : playlists.first?.id
        if let p = current { open(p) }
    }

    var current: Playlist? { playlists.first { $0.id == currentId } }

    func items(_ kind: Kind) -> [Channel] { channels.filter { $0.kind == kind } }

    /// Groups in the order the playlist gives them.
    func groups(_ kind: Kind) -> [String] {
        var seen = Set<String>()
        var out: [String] = []
        for ch in channels where ch.kind == kind && seen.insert(ch.group).inserted { out.append(ch.group) }
        return out
    }

    func nowPlaying(_ ch: Channel) -> Program? { Epg.current(guide[ch.epgKey], nowMs()) }
    func upNext(_ ch: Channel) -> Program? { Epg.next(guide[ch.epgKey], nowMs()) }
    func schedule(_ ch: Channel) -> [Program] { guide[ch.epgKey] ?? [] }

    // MARK: Favourites, recently watched, Continue watching

    func isFavorite(_ ch: Channel) -> Bool {
        guard let id = currentId else { return false }
        return watching.isFavorite(id, ch.id)
    }

    func toggleFavorite(_ ch: Channel) {
        guard let id = currentId else { return }
        watching.toggleFavorite(id, ch.id)
        saveWatching()
    }

    func favorites(_ kind: Kind) -> [Channel] {
        guard let id = currentId else { return [] }
        return (watching.favorites[id] ?? []).compactMap { byId[$0] }.filter { $0.kind == kind }
    }

    func recents(_ kind: Kind) -> [Channel] {
        guard let id = currentId else { return [] }
        return (watching.recents[id] ?? []).compactMap { byId[$0] }.filter { $0.kind == kind }
    }

    func continueWatching(_ kind: Kind? = nil) -> [(Channel, Watch)] {
        guard let id = currentId else { return [] }
        return watching.continueWatching(id, byId: byId, limit: 60).filter { kind == nil || $0.0.kind == kind }
    }

    func started(_ ch: Channel) {
        guard let id = currentId else { return }
        watching.addRecent(id, ch.id)
        saveWatching()
        if ch.kind == .live { ShortcutsDonation.update() }
    }

    func channel(id: String) -> Channel? { byId[id] }

    /// Live channels whose names have every word of [text] (for Siri and the Shortcuts app).
    func findLive(_ text: String, limit: Int = 30) -> [Channel] {
        let words = text.lowercased().split(separator: " ")
        if words.isEmpty { return [] }
        var out: [Channel] = []
        for ch in channels where ch.kind == .live {
            let n = ch.name.lowercased()
            if words.allSatisfy({ n.contains($0) }) {
                out.append(ch)
                if out.count >= limit { break }
            }
        }
        // Exact names first ("BBC One" before "BBC One HD").
        return out.sorted { ($0.name.lowercased() == text.lowercased() ? 0 : 1, $0.name.count) < ($1.name.lowercased() == text.lowercased() ? 0 : 1, $1.name.count) }
    }

    /// Where to start a film again, in ms.
    func resumeAt(_ ch: Channel) -> Int64 {
        guard let id = currentId, ch.kind != .live else { return 0 }
        return watching.resumeAt(id, ch.id)
    }

    func watch(_ ch: Channel) -> Watch? {
        guard let id = currentId else { return nil }
        return watching.progress[progressKey(id, ch.id)]
    }

    /// Called when a film or episode stops: keeps where it was left (Android's rules).
    func stopped(_ ch: Channel, at pos: Int64, of dur: Int64, ended: Bool) {
        guard let id = currentId, ch.kind != .live, dur > 0 else { return }
        let kept = Watching.kept(pos: pos, dur: dur, ended: ended)
        let key = progressKey(id, ch.id)
        if kept == 0 && watching.progress[key] == nil { return }
        watching.saveProgress(key, pos: kept, dur: dur, item: ch, seriesId: ch.seriesId)
        saveWatching()
    }

    private func saveWatching() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        if let data = try? JSONEncoder().encode(watching) {
            try? data.write(to: dir.appendingPathComponent("watching.json"), options: .atomic)
        }
    }

    // MARK: Adding and opening

    /// Loads [p] first, so a wrong address or login is said at once and nothing is saved.
    func add(_ p: Playlist) async throws {
        loading = "Loading \(p.name)…"
        error = nil
        defer { loading = nil }
        let got = try await loader.load(p)
        if got.channels.isEmpty { throw LoadError.empty("The playlist is empty.") }
        playlists.append(p)
        savePlaylists()
        select(p.id)
        apply(p, got)
        writeCache(p, got)
        if p.isPortal && got.epgUrl.isEmpty { loadPortalGuide(p) } else { loadGuide(p, url: got.epgUrl) }
    }

    func select(_ id: String) {
        currentId = id
        UserDefaults.standard.set(id, forKey: "currentPlaylist")
    }

    /// Shows the saved copy at once, and downloads afresh when there is none or it is over 6 hours old.
    func open(_ p: Playlist, refresh: Bool = false) {
        select(p.id)
        openTask?.cancel()
        error = nil
        let cached = readCache(p)
        if let cached {
            apply(p, cached)
        } else {
            channels = []
            byId = [:]
            guide = [:]
        }
        let stale = cached.map { nowMs() - $0.savedAt > 6 * 3_600_000 } ?? true
        openTask = Task {
            if refresh || stale {
                loading = "Loading \(p.name)…"
                do {
                    let got = try await loader.load(p)
                    if Task.isCancelled { return }
                    apply(p, got)
                    writeCache(p, got)
                } catch {
                    if Task.isCancelled { return }
                    // Keep showing the saved copy; say what went wrong.
                    self.error = error.localizedDescription
                }
                loading = nil
            }
            if let epg = cachedEpgUrl(p) {
                loadGuide(p, url: epg)
            } else if p.isPortal {
                loadPortalGuide(p)
            }
        }
    }

    func remove(_ p: Playlist) {
        playlists.removeAll { $0.id == p.id }
        savePlaylists()
        try? FileManager.default.removeItem(at: cacheFile(p))
        watching.forget(p.id)
        saveWatching()
        if currentId == p.id {
            channels = []
            guide = [:]
            currentId = nil
            if let next = playlists.first { open(next) }
        }
    }

    func clearError() { error = nil }

    private func apply(_ p: Playlist, _ got: LoadedPlaylist) {
        guard p.id == currentId else { return }
        channels = got.channels
        byId = Dictionary(got.channels.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        savedAt = got.savedAt
        epgUrls[p.id] = got.epgUrl
        serverTz = got.serverTz
        extras = got.extras
        ShortcutsDonation.update()
    }

    @ObservationIgnored private var epgUrls: [String: String] = [:]
    @ObservationIgnored private(set) var serverTz = ""

    /// MAC portals: what their list leaves out for films and series, for the open playlist.
    @ObservationIgnored private var extras: [String: PortalExtra] = [:]

    /// A series' seasons and episodes, from Xtream or a MAC portal.
    func seriesInfo(_ series: Channel) async throws -> SeriesInfo {
        guard let p = current else { throw LoadError.empty("Pick a playlist first.") }
        if let portal = try loader.portal(for: p) {
            return try await portal.seriesInfo(series.seriesId, extra: extras[series.id])
        }
        guard let api = loader.xtream(for: p) else { throw LoadError.empty("This playlist can't list episodes.") }
        return try await api.seriesInfo(series.seriesId)
    }

    /// What the player opens: a MAC portal's link is asked for now; others as they are.
    func playable(_ ch: Channel) async throws -> Channel {
        try await loader.playable(ch, in: current)
    }

    /// The replay of a past programme, ready to play, or nil when the channel keeps none for it.
    func replay(_ ch: Channel, _ prog: Program) -> Channel? {
        let now = nowMs()
        guard Catchup.canReplay(ch, prog, now: now),
              let url = Catchup.url(ch, prog, serverTz: serverTz, now: now) else { return nil }
        return Catchup.item(ch, prog, url: url)
    }
    private func cachedEpgUrl(_ p: Playlist) -> String? {
        let u = (epgUrls[p.id] ?? "").trimmingCharacters(in: .whitespaces)
        return u.isEmpty ? nil : u
    }

    /// A MAC portal's own guide (two days), when no guide link is set.
    private func loadPortalGuide(_ p: Playlist) {
        Task {
            guard let api = try? loader.portal(for: p), let got = try? await api.guide(hours: 48), !got.isEmpty,
                  p.id == currentId else { return }
            var g: [String: [Program]] = [:]
            for ch in channels where ch.kind == .live { if let list = got[ch.id] { g[ch.epgKey] = list } }
            guide = g
        }
    }

    private func loadGuide(_ p: Playlist, url: String) {
        let live = channels.filter { $0.kind == .live }
        guard !url.isEmpty, !live.isEmpty else { return }
        Task {
            do {
                let g = try await loader.guide(url: url, channels: live, shiftMinutes: p.epgShiftMinutes, userAgent: p.userAgent)
                guard p.id == currentId else { return }
                guide = g.programs
                guideLogos = g.logos
            } catch {
                // The guide is extra: channels play without it.
            }
        }
    }

    // MARK: Saving

    private func savePlaylists() {
        if let data = try? JSONEncoder().encode(playlists) {
            try? data.write(to: dir.appendingPathComponent("playlists.json"), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        }
    }

    private func cacheFile(_ p: Playlist) -> URL { dir.appendingPathComponent("\(p.id).channels.json") }

    private struct Cache: Codable {
        var channels: [Channel]
        var epgUrl: String
        var serverTz: String
        var savedAt: Int64
        var extras: [String: PortalExtra]?
    }

    private func writeCache(_ p: Playlist, _ got: LoadedPlaylist) {
        let c = Cache(channels: got.channels, epgUrl: got.epgUrl, serverTz: got.serverTz, savedAt: got.savedAt,
                      extras: got.extras.isEmpty ? nil : got.extras)
        let file = cacheFile(p)
        Task.detached(priority: .utility) {
            if let data = try? JSONEncoder().encode(c) { try? data.write(to: file, options: .atomic) }
        }
    }

    private func readCache(_ p: Playlist) -> LoadedPlaylist? {
        guard let data = try? Data(contentsOf: cacheFile(p)), let c = try? JSONDecoder().decode(Cache.self, from: data) else { return nil }
        return LoadedPlaylist(channels: c.channels, epgUrl: c.epgUrl, serverTz: c.serverTz, savedAt: c.savedAt, extras: c.extras ?? [:])
    }
}
