import Foundation
import Observation
import PlayerCore

/// The app's playlists, the open one's channels and its guide. Saved on the phone only.
@Observable
@MainActor
final class Library {
    private(set) var playlists: [Playlist] = []
    private(set) var currentId: String?
    private(set) var channels: [Channel] = []
    private(set) var guide: [String: [Program]] = [:]
    private(set) var guideLogos: [String: String] = [:]
    /// Words for what's loading right now, or nil.
    private(set) var loading: String?
    private(set) var error: String?
    private(set) var savedAt: Int64 = 0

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
            return
        }
        #endif
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        if let data = try? Data(contentsOf: dir.appendingPathComponent("playlists.json")) {
            playlists = (try? JSONDecoder().decode([Playlist].self, from: data)) ?? []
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
        loadGuide(p, url: got.epgUrl)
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
            if let epg = cachedEpgUrl(p) { loadGuide(p, url: epg) }
        }
    }

    func remove(_ p: Playlist) {
        playlists.removeAll { $0.id == p.id }
        savePlaylists()
        try? FileManager.default.removeItem(at: cacheFile(p))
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
        savedAt = got.savedAt
        epgUrls[p.id] = got.epgUrl
    }

    @ObservationIgnored private var epgUrls: [String: String] = [:]
    private func cachedEpgUrl(_ p: Playlist) -> String? {
        let u = (epgUrls[p.id] ?? "").trimmingCharacters(in: .whitespaces)
        return u.isEmpty ? nil : u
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
    }

    private func writeCache(_ p: Playlist, _ got: LoadedPlaylist) {
        let c = Cache(channels: got.channels, epgUrl: got.epgUrl, serverTz: got.serverTz, savedAt: got.savedAt)
        let file = cacheFile(p)
        Task.detached(priority: .utility) {
            if let data = try? JSONEncoder().encode(c) { try? data.write(to: file, options: .atomic) }
        }
    }

    private func readCache(_ p: Playlist) -> LoadedPlaylist? {
        guard let data = try? Data(contentsOf: cacheFile(p)), let c = try? JSONDecoder().decode(Cache.self, from: data) else { return nil }
        return LoadedPlaylist(channels: c.channels, epgUrl: c.epgUrl, serverTz: c.serverTz, savedAt: c.savedAt)
    }
}
