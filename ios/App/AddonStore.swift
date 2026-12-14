import Foundation
import Observation
import PlayerCore
import SwiftUI

/// Stremio-style add-ons (Android 8.12): the add-ons added, their lists of films and series, My list, Continue
/// watching, and the links handed to the player. Kept while the app is open, like the playlists.
@Observable
@MainActor
final class AddonStore {
    static let shared = AddonStore()

    /// Add-ons are in the builds people install themselves (as on Android, where they are in the GitHub version
    /// and not on Google Play). An App Store build would set this to false.
    static let enabled = true

    /// What add-on films and episodes are filed under when they play (their place is kept here, not in a playlist).
    static let group = "Add-ons"

    let client = AddonClient()

    /// The portal's pages: what a playlist has, without Live TV, and your own list.
    enum Tab: String, CaseIterable, Identifiable {
        case home = "Home", films = "Films", series = "Series", mine = "My list"
        var id: String { rawValue }
    }

    /// One list of one add-on.
    struct Row: Identifiable, Hashable {
        let addon: Addon
        let catalog: AddonCatalog

        var id: String { addon.url + "|" + catalog.type + "|" + catalog.id }

        /// A list that needs a pick is shown with its first one (Cinemeta's "New": this year).
        var firstPick: String? { catalog.genreRequired ? catalog.genres.first : nil }

        /// "Popular · Films", "New · Series": an add-on names its film and series lists alike.
        var name: String {
            let (kind, said): (String, [String]) = switch catalog.type {
            case "movie": ("Films", ["film", "movie"])
            case "series": ("Series", ["series", "show"])
            default: (catalog.type.prefix(1).uppercased() + catalog.type.dropFirst(), [catalog.type])
            }
            // (Unless its name says so already: "Top movies".)
            return said.contains { catalog.name.localizedCaseInsensitiveContains($0) } ? catalog.name : "\(catalog.name) · \(kind)"
        }

        /// The row's heading: with its pick when it has to have one ("New · Films · 2026").
        var title: String { firstPick.map { "\(name) · \($0)" } ?? name }
    }

    private(set) var addons: [Addon] = []
    /// Links that couldn't be read (the add-on is down, or the link is wrong): link → why.
    private(set) var broken: [String: String] = [:]
    private(set) var loading = false
    /// Each list's titles (missing while loading), and why a list couldn't be read.
    private(set) var rows: [String: [AddonItem]] = [:]
    private(set) var rowErrors: [String: String] = [:]
    /// Add-ons read so far, by link (their names for Settings).
    private(set) var known: [String: Addon] = [:]
    /// The subtitles the add-ons have for what's playing, by the player's channel id.
    private(set) var subtitles: [String: [AddonSub]] = [:]

    private var loadedLinks: [String]?
    private var loadedAt = Date.distantPast
    private var loadTask: Task<Void, Never>?
    /// Lists older than this are read again when the portal is opened.
    private static let fresh: TimeInterval = 30 * 60

    private var prefs: Prefs { Prefs.shared }
    var links: [String] { prefs.settings.addons }

    func rowsToShow() -> [Row] { addons.flatMap { a in a.catalogs.filter { !$0.needsExtra }.map { Row(addon: a, catalog: $0) } } }

    /// The lists of a page: films on Films, series on Series, everything on Home.
    func rows(for tab: Tab) -> [Row] {
        rowsToShow().filter {
            switch tab {
            case .films: $0.catalog.type == "movie"
            case .series: $0.catalog.type == "series"
            default: true
            }
        }
    }

    var canSearch: Bool { addons.contains { $0.catalogs.contains(where: \.searchable) } }

    /// None of the add-ons brings lists to pick films from (only links): the standard lists are offered.
    var needsLists: Bool { !addons.isEmpty && rowsToShow().isEmpty && !links.contains(Addons.standardLists) }

    /// Reads the add-ons, then their lists: when the links changed, when asked to ([force]) and whenever the portal
    /// is opened and the lists are older than half an hour. A refresh keeps what is shown until the new answer is here.
    func load(force: Bool = false) {
        let links = self.links
        let same = links == loadedLinks
        if !force && same && Date().timeIntervalSince(loadedAt) < Self.fresh { return }
        #if DEBUG
        if DemoData.on { showDemo(); return }
        #endif
        loadedLinks = links
        loadedAt = Date()
        loadTask?.cancel()
        if !same { rows = [:] }
        rowErrors = [:]
        guard !links.isEmpty else {
            addons = []
            broken = [:]
            loading = false
            return
        }
        let client = self.client
        loading = true
        loadTask = Task {
            let got = await withTaskGroup(of: (Int, String, Result<Addon, Error>).self) { group in
                for (i, l) in links.enumerated() {
                    group.addTask {
                        do { return (i, l, .success(try await client.manifest(l))) } catch { return (i, l, .failure(error)) }
                    }
                }
                var all: [(Int, String, Result<Addon, Error>)] = []
                for await r in group { all.append(r) }
                return all.sorted { $0.0 < $1.0 }
            }
            if Task.isCancelled { return }
            var read: [Addon] = []
            var bad: [String: String] = [:]
            for (_, link, r) in got {
                switch r {
                case .success(let a):
                    read.append(a)
                    known[link] = a
                case .failure(let e):
                    bad[link] = Self.reason(e)
                    // (An add-on that doesn't answer a refresh stays as it was read before.)
                    if same, let a = known[link] { read.append(a) }
                }
            }
            addons = read
            broken = bad
            loading = false
            let show = rowsToShow()
            let keys = Set(show.map(\.id))
            rows = rows.filter { keys.contains($0.key) }
            await withTaskGroup(of: Void.self) { group in
                for r in show {
                    group.addTask { [weak self] in
                        do {
                            let items = try await client.catalog(r.addon, r.catalog, genre: r.firstPick)
                            await self?.setRow(r.id, items)
                        } catch {
                            await self?.rowFailed(r.id, Self.reason(error))
                        }
                    }
                }
            }
        }
    }

    private func setRow(_ key: String, _ items: [AddonItem]) {
        rows[key] = items
        rowErrors[key] = nil
    }

    private func rowFailed(_ key: String, _ why: String) {
        // (A refresh that fails leaves the list as it was.)
        if rows[key] == nil { rowErrors[key] = why }
    }

    /// Checks a pasted link before it's added: the add-on, or why not.
    func check(_ link: String) async throws -> Addon {
        guard let base = Addons.normalize(link) else { throw AddonProblem.notAnAddon("That isn't an add-on link.") }
        if links.contains(base) { throw AddonProblem.notAnAddon("That add-on is already added.") }
        do {
            let a = try await client.manifest(base)
            if a.configurationRequired {
                throw AddonProblem.notAnAddon("This add-on has to be set up on its own web page first. Set it up there, then paste the link it gives you.")
            }
            return a
        } catch let e as AddonProblem {
            throw e
        } catch {
            throw AddonProblem.notAnAddon(Self.reason(error))
        }
    }

    func add(_ a: Addon) {
        known[a.url] = a
        if !prefs.settings.addons.contains(a.url) { prefs.settings.addons.append(a.url) }
        load(force: true)
    }

    func remove(_ link: String) {
        prefs.settings.addons.removeAll { $0 == link }
        load(force: true)
    }

    func move(from: IndexSet, to: Int) {
        prefs.settings.addons.move(fromOffsets: from, toOffset: to)
        load(force: true)
    }

    // MARK: My list and Continue watching

    func isSaved(_ item: AddonItem) -> Bool { prefs.settings.addonSaved.contains { $0.id == item.id && $0.type == item.type } }

    func toggleSaved(_ item: AddonItem) {
        if isSaved(item) {
            prefs.settings.addonSaved.removeAll { $0.id == item.id && $0.type == item.type }
        } else {
            prefs.settings.addonSaved.insert(item, at: 0)
        }
    }

    var watching: [AddonWatch] { prefs.settings.addonWatch }

    func forget(_ w: AddonWatch) { prefs.settings.addonWatch.removeAll { $0.id == w.id && $0.type == w.type } }

    /// Where a film or episode was left, for the player (ms).
    func resumeAt(_ ch: Channel) -> Int64 {
        guard let w = watching.first(where: { Self.channelId($0.videoId) == ch.id }), !w.done else { return 0 }
        return w.pos
    }

    /// The player stopped (ms): Continue watching keeps the place, as on Android.
    func stopped(_ ch: Channel, at pos: Int64, of dur: Int64, ended: Bool) {
        guard let w = watching.first(where: { Self.channelId($0.videoId) == ch.id }) else { return }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        if let next = Addons.noteProgress(watching, videoId: w.videoId, pos: pos, dur: dur, finished: ended, now: now) {
            prefs.settings.addonWatch = next
        }
    }

    // MARK: Playing

    static func channelId(_ videoId: String) -> String { "addon:" + videoId }

    static func isAddon(_ ch: Channel) -> Bool { ch.group == group && ch.id.hasPrefix("addon:") }

    /// The add-ons asked for links and subtitles.
    func linkAddons() -> [Addon] { addons }

    func streams(type: String, id: String) async -> AddonStreams {
        #if DEBUG
        if DemoData.on { return Self.demoStreams }
        #endif
        return await client.streams(addons, type: type, id: id)
    }

    func meta(_ item: AddonItem) async -> AddonMeta? {
        #if DEBUG
        if DemoData.on { return Self.demoMeta(item) }
        #endif
        return await client.meta(addons, type: item.type, id: item.id, from: item.addonUrl)
    }

    /// The link picked (or chosen by one tap): what the player opens. Continue watching starts it, the kind of
    /// link is remembered for the next tap, and the add-ons are asked for subtitles.
    func play(_ s: AddonStream, title: AddonItem, meta: AddonMeta?, video: AddonVideo?) -> Channel {
        prefs.settings.addonPick = Addons.linkKind(s)
        let videoId = video?.id ?? title.id
        let label = video.map { Self.episodeLabel($0) } ?? ""
        let entry = AddonWatch(type: title.type, id: title.id, name: meta?.name ?? title.name,
                               poster: title.poster.isEmpty ? (meta?.poster ?? "") : title.poster,
                               videoId: videoId, label: label)
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        prefs.settings.addonWatch = Addons.noteStart(watching, entry, now: now)
        let name = video.map { _ in "\(meta?.name ?? title.name) · \(label)" } ?? (meta?.name ?? title.name)
        let ch = Channel(
            id: Self.channelId(videoId), name: name, group: Self.group, url: s.url,
            logo: entry.poster, kind: title.type == "series" ? .series : .movie,
            userAgent: s.userAgent, referrer: s.referrer,
            info: video.map { "S\($0.season) · E\($0.episode)" } ?? ""
        )
        subtitles[ch.id] = s.subs
        let addons = self.addons
        let client = self.client
        Task {
            let more = await client.subtitles(addons, type: title.type, id: videoId)
            var all = s.subs
            for sub in more where !all.contains(where: { $0.url == sub.url }) { all.append(sub) }
            subtitles[ch.id] = Addons.sortSubs(all, want: prefs.settings.subtitleLang)
        }
        return ch
    }

    /// A subtitle file of an add-on, as text the player can draw.
    func subtitleText(_ sub: AddonSub) async throws -> String {
        Addons.subtitleText(try await client.file(sub.url), lang: sub.lang)
    }

    static func episodeLabel(_ v: AddonVideo) -> String {
        let n = "S\(v.season) E\(v.episode)"
        return v.title.isEmpty ? n : "\(n) · \(v.title)"
    }

    /// The links one tap chooses from, and the one it plays.
    func best(_ st: AddonStreams?) -> AddonStream? {
        guard let st else { return nil }
        return Addons.pickLink(st.playable, last: prefs.settings.addonPick)
    }

    /// Search across the add-ons that can search: each list that can be searched, at the same time.
    func search(_ text: String) async -> [AddonItem] {
        let q = text.trimmingCharacters(in: .whitespaces)
        guard q.count >= 2 else { return [] }
        #if DEBUG
        if DemoData.on { return Self.demoItems.filter { $0.name.localizedCaseInsensitiveContains(q) } }
        #endif
        let lists = addons.flatMap { a in a.catalogs.filter(\.searchable).map { (a, $0) } }
        let client = self.client
        let found = await withTaskGroup(of: (Int, [AddonItem]).self) { group in
            for (i, (a, c)) in lists.enumerated() {
                group.addTask { (i, (try? await client.catalog(a, c, search: q)) ?? []) }
            }
            var all: [(Int, [AddonItem])] = []
            for await r in group { all.append(r) }
            return all.sorted { $0.0 < $1.0 }.flatMap(\.1)
        }
        var seen = Set<String>()
        return found.filter { seen.insert($0.type + "|" + $0.id).inserted }
    }

    /// One more page of a list opened whole ("See all"), with its pick.
    func page(_ r: Row, genre: String?, skip: Int) async throws -> [AddonItem] {
        #if DEBUG
        if DemoData.on { return skip == 0 ? Self.demoItems.filter { $0.type == r.catalog.type } : [] }
        #endif
        return try await client.catalog(r.addon, r.catalog, skip: skip, genre: genre)
    }

    nonisolated static func reason(_ e: Error) -> String {
        if let p = e as? AddonProblem { return p.errorDescription ?? "It didn't answer." }
        if let u = e as? URLError {
            switch u.code {
            case .notConnectedToInternet: return "No internet connection."
            case .timedOut: return "It took too long to answer."
            case .cannotFindHost, .dnsLookupFailed: return "That address can't be found."
            default: return "It can't be reached right now."
            }
        }
        if e is DecodingError { return "Not an add-on (its answer can't be read)." }
        return "It can't be reached right now."
    }

    /// "Films · Series", "Links only", or why it can't be reached, for the list in Settings.
    func line(for link: String) -> String {
        if let why = broken[link] { return "Can't be reached: \(why)" }
        guard let a = known[link] ?? addons.first(where: { $0.url == link }) else { return Self.host(link) }
        if a.catalogs.isEmpty { return "Links only · needs a list add-on to pick films from" }
        var kinds: [String] = []
        for t in a.types {
            let k = switch t.lowercased() {
            case "movie": "Films"
            case "series": "Series"
            case "tv": "TV"
            case "channel": "Channels"
            default: t.prefix(1).uppercased() + t.dropFirst()
            }
            if !kinds.contains(k) { kinds.append(k) }
        }
        return kinds.isEmpty ? Self.host(link) : kinds.joined(separator: " · ")
    }

    func name(for link: String) -> String { (known[link] ?? addons.first { $0.url == link })?.name ?? Self.host(link) }

    static func host(_ link: String) -> String {
        let after = link.components(separatedBy: "://").last ?? link
        return after.split(separator: "/").first.map(String.init) ?? link
    }

    // MARK: Pictures for the screenshots (made-up titles, no network)

    #if DEBUG
    static let demoItems: [AddonItem] = [
        AddonItem(addonUrl: "https://lists.example", id: "tt0001", type: "movie", name: "The Long Harbour", year: "2025", rating: "7.8"),
        AddonItem(addonUrl: "https://lists.example", id: "tt0002", type: "movie", name: "Desert Wind", year: "2024", rating: "6.9"),
        AddonItem(addonUrl: "https://lists.example", id: "tt0003", type: "movie", name: "Night Market", year: "2026", rating: "7.2"),
        AddonItem(addonUrl: "https://lists.example", id: "tt0004", type: "movie", name: "Paper Lanterns", year: "2023", rating: "8.1"),
        AddonItem(addonUrl: "https://lists.example", id: "tt0101", type: "series", name: "The Quiet Coast", year: "2022–", rating: "8.4"),
        AddonItem(addonUrl: "https://lists.example", id: "tt0102", type: "series", name: "Old Town Stories", year: "2025–", rating: "7.5"),
        AddonItem(addonUrl: "https://lists.example", id: "tt0103", type: "series", name: "Salt and Stone", year: "2024–", rating: "7.9"),
    ]

    static let demoStreams = AddonStreams(playable: [
        AddonStream(addonName: "Example links", url: "https://media.example/1080.mp4", name: "Example links\n1080p",
                    description: "The.Long.Harbour.2025.1080p.WEB.mp4\n2.1 GB"),
        AddonStream(addonName: "Example links", url: "https://media.example/720.mp4", name: "Example links\n720p",
                    description: "The.Long.Harbour.2025.720p.WEB.mp4\n1.2 GB"),
    ], torrents: 4, others: 1)

    static func demoMeta(_ item: AddonItem) -> AddonMeta {
        let videos = item.type == "series"
            ? (1...2).flatMap { s in (1...4).map { e in
                AddonVideo(id: "\(item.id):\(s):\(e)", title: ["Arrival", "The Lighthouse", "Low Tide", "Homecoming"][e - 1],
                           season: s, episode: e, released: "2025-0\(s)-1\(e)", overview: "")
            } }
            : []
        return AddonMeta(id: item.id, type: item.type, name: item.name, poster: "", background: "",
                         description: "A made-up title for the screenshots: a story told slowly by the sea, with good friends and a long summer.",
                         year: item.year, runtime: item.type == "movie" ? "118 min" : "", genres: ["Drama", "Mystery"],
                         rating: item.rating, videos: videos, cast: ["Sara Nour", "Adam Hale", "Lina Faris"], director: ["Omar Said"])
    }

    private func showDemo() {
        let lists = Addon(
            url: "https://lists.example", id: "example.lists", name: "Example lists", description: "", logo: "",
            types: ["movie", "series"],
            catalogs: [
                AddonCatalog(type: "movie", id: "top", name: "Popular", searchable: true, needsExtra: false, genres: ["Action", "Drama"], paged: true),
                AddonCatalog(type: "series", id: "top", name: "Popular", searchable: true, needsExtra: false, paged: true),
            ],
            resources: [AddonResource(name: "catalog", types: nil, idPrefixes: nil), AddonResource(name: "meta", types: nil, idPrefixes: nil)],
            idPrefixes: ["tt"], configurationRequired: false)
        let finder = Addon(
            url: "https://links.example", id: "example.links", name: "Example links", description: "", logo: "",
            types: ["movie", "series"], catalogs: [],
            resources: [AddonResource(name: "stream", types: nil, idPrefixes: nil)], idPrefixes: ["tt"], configurationRequired: false)
        addons = [lists, finder]
        known = [lists.url: lists, finder.url: finder]
        if prefs.settings.addons.isEmpty { prefs.settings.addons = [lists.url, finder.url] }
        for r in rowsToShow() { rows[r.id] = Self.demoItems.filter { $0.type == r.catalog.type } }
        if prefs.settings.addonWatch.isEmpty {
            prefs.settings.addonWatch = [AddonWatch(type: "series", id: "tt0101", name: "The Quiet Coast", videoId: "tt0101:1:3",
                                                    label: "S1 E3 · Low Tide", pos: 1_200_000, dur: 2_700_000, at: 1)]
        }
        loadedLinks = links
        loadedAt = Date()
    }
    #endif
}
