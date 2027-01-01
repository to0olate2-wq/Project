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
    /// The same, while a player is open already: that player changes to it.
    var forOpenPlayer: Channel?
    /// The minute it is, for what's on now: goes up while the app is on the screen, so names and bars move on.
    private(set) var minute = nowMs() / 60_000

    /// Plays [ch] for something outside the app's pages (a reminder, Siri, the iPhone's search).
    func request(_ ch: Channel) {
        if LivePreviewGate.shared.playersOpen > 0 { forOpenPlayer = ch; return }
        Prefs.shared.settingsOpen = false
        requested = ch
    }

    func tick() {
        let now = nowMs() / 60_000
        if now != minute { minute = now }
    }
    /// Live TV is asked to show the day's matches.
    var wantedSports = false
    /// A tab asked for from outside (the icon's menu).
    var wantedTab: Int?
    /// A series asked for from outside (a "new episode" notification), by its series id.
    var wantedSeries: String?
    /// A film's or series' page to open again (LastPlace).
    var wantedPage: WantedPage?
    /// A playlist file opened with The Player, waiting to be added.
    var openedFile: URL?
    private(set) var playlists: [Playlist] = []
    private(set) var currentId: String?
    private(set) var channels: [Channel] = []
    private(set) var guide: [String: [Program]] = [:]
    private(set) var guideLogos: [String: String] = [:]
    /// The open playlist's saved copy is being read (away from the screen): the lists come in a moment.
    private(set) var opening = false
    /// Words for what's loading right now, or nil.
    private(set) var loading: String?
    /// A playlist being added: what has come in of it so far.
    var story: LoadStory?
    /// The first playlist is in: "What do you want to see?" comes once over the tabs.
    var choosing = false
    /// Why the lists may be empty for now: the saved copy is being read, or a download is under way.
    var waiting: String? { loading ?? (opening ? "Opening your playlist…" : nil) }
    private(set) var error: String?
    private(set) var savedAt: Int64 = 0
    /// Favourites, recently watched and where films were left, for every playlist.
    private(set) var watching = Watching()
    @ObservationIgnored private var byId: [String: Channel] = [:]
    /// The open playlist as the provider lists it (before Tidy channel list).
    @ObservationIgnored private var raw: [Channel] = []
    /// Tidy channel list: a merged channel's versions, best first, by the shown one's id.
    @ObservationIgnored private(set) var versions: [String: [Channel]] = [:]
    @ObservationIgnored private var tidiedAs: (Bool, Bool) = (false, false)
    /// What tidying decided for [raw], kept so the lists can be made again without reading every name.
    @ObservationIgnored private var tidyPlan: Tidy.Plan?
    /// The playlist the lists belong to (the open one's may still be on their way).
    @ObservationIgnored private var listsOf: String?

    @ObservationIgnored let dir: URL
    @ObservationIgnored private let loader = PlaylistLoader()
    @ObservationIgnored private var openTask: Task<Void, Never>?

    init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        dir = base.appendingPathComponent("ThePlayer", isDirectory: true)
        #if DEBUG
        if UserDefaults.standard.bool(forKey: "noLists") { return }
        if DemoData.on {
            playlists = [DemoData.playlist]
            currentId = DemoData.playlist.id
            // Tidied as a real list is, so the pictures show what the owner sees.
            show(DemoData.channels())
            guide = DemoData.guide(for: Array(channels.prefix(3_000)))
            savedAt = nowMs() - 20 * 60_000
            watching = DemoData.watching(channels)
            return
        }
        #endif
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        playlists = Disk.read([Playlist].self, dir.appendingPathComponent("playlists.json")) ?? []
        watching = Disk.read(Watching.self, dir.appendingPathComponent("watching.json")) ?? Watching()
        let last = UserDefaults.standard.string(forKey: "currentPlaylist")
        currentId = playlists.contains { $0.id == last } ? last : playlists.first?.id
        if let p = current { open(p) }
    }

    var current: Playlist? { playlists.first { $0.id == currentId } }

    /// Everything of [kind] the lists show: hidden groups left out, locked ones until the PIN is given,
    /// and, in the Kids profile, every group not chosen for kids.
    func items(_ kind: Kind) -> [Channel] {
        let stamp = shownStamp
        if let m = itemsMade[kind], m.0 == stamp { return m.1 }
        let list = Slow.measure("items \(kind)") { makeItems(kind) }
        itemsMade[kind] = (stamp, list)
        return list
    }

    private func makeItems(_ kind: Kind) -> [Channel] {
        let s = Prefs.shared.settings
        let open = Prefs.shared.unlocked
        let kids = Prefs.shared.kidsActive
        guard let id = currentId, kids || s.hiddenGroups[id] != nil || (!s.pin.isEmpty && !open) else {
            return kindItems[kind] ?? []
        }
        // Channels come group after group: a group's answer holds until the next one.
        var shown: [String: Bool] = [:]
        var last: (String, Bool)?
        let off = s.hidden(kind, in: id)
        return (kindItems[kind] ?? []).filter { ch in
            let g = ch.group
            if let l = last, l.0 == g { return l.1 }
            let ok = shown[g] ?? groupShown(g, off.contains(g), in: id, s, open: open, kids: kids)
            shown[g] = ok
            last = (g, ok)
            return ok
        }
    }

    private func groupShown(_ g: String, _ hidden: Bool, in id: String, _ s: AppSettings, open: Bool, kids: Bool) -> Bool {
        if kids && !s.isKidsGroup(g, in: id) { return false }
        return !hidden && (open || !s.isLocked(g, in: id))
    }

    /// Groups in the order the playlist gives them; [hidden] ones only when asked for. The Kids profile
    /// sees only its own groups.
    func groups(_ kind: Kind, hidden: Bool = false) -> [String] {
        let stamp = shownStamp, key = "\(kind.rawValue)|\(hidden)"
        if let m = groupsMade[key], m.0 == stamp { return m.1 }
        let list = Slow.measure("groups \(kind)") { makeGroups(kind, hidden: hidden) }
        groupsMade[key] = (stamp, list)
        return list
    }

    private func makeGroups(_ kind: Kind, hidden: Bool) -> [String] {
        let s = Prefs.shared.settings
        let kids = Prefs.shared.kidsActive && !hidden
        guard let id = currentId else { return allGroups(kind) }
        let off = s.hidden(kind, in: id)
        return allGroups(kind).filter { g in off.contains(g) == hidden && (!kids || s.isKidsGroup(g, in: id)) }
    }

    /// Every group of [kind], hidden or not (for choosing the Kids profile's groups).
    func allGroups(_ kind: Kind) -> [String] {
        _ = listVersion
        return kindGroups[kind] ?? []
    }

    /// Groups whose names look made for children: a starting point the first time kids mode is set up.
    func kidsSuggestions() -> [String] {
        Kind.allCases.flatMap { allGroups($0).filter(looksForKids) }
    }

    func setKidsGroups(_ groups: [String], _ on: Bool) {
        guard let id = currentId else { return }
        Prefs.shared.settings.setKidsGroups(groups, in: id, on)
    }

    func isLocked(_ group: String) -> Bool {
        guard let id = currentId else { return false }
        return Prefs.shared.settings.isLocked(group, in: id)
    }

    /// Hides [group] of [kind], or shows it again; a group of another kind with the same name is left as it is.
    func setHidden(_ kind: Kind, _ group: String, _ on: Bool) {
        var off = hiddenNow()
        if on { off[kind, default: []].insert(group) } else { off[kind]?.remove(group) }
        setHidden(off)
    }

    /// The hidden groups of each kind.
    func hiddenNow() -> [Kind: Set<String>] {
        guard let id = currentId else { return [:] }
        return Dictionary(uniqueKeysWithValues: Kind.allCases.map { ($0, Prefs.shared.settings.hidden($0, in: id)) })
    }

    /// Exactly these groups hidden, all at once.
    func setHidden(_ off: [Kind: Set<String>]) {
        guard let id = currentId else { return }
        Prefs.shared.settings.setHidden(off, all: Kind.allCases.map { ($0, allGroups($0)) }, in: id)
    }

    /// Every group of [kind] was switched off: its tab goes too.
    func isOff(_ kind: Kind) -> Bool {
        !Prefs.shared.kidsActive && !allGroups(kind).isEmpty && groups(kind).isEmpty
    }

    func setLocked(_ group: String, _ on: Bool) {
        guard let id = currentId else { return }
        Prefs.shared.settings.setLocked(group, in: id, on)
    }

    /// Tidy channel list switched on or off: the lists are made again from the provider's.
    func retidy() {
        let s = Prefs.shared.settings
        guard tidiedAs != (s.cleanNames, s.mergeDuplicates) else { return }
        show(raw)
    }

    /// What the lists are made with, to make them away from the screen.
    private struct Making: Sendable {
        var clean: Bool
        var merge: Bool
        var edits: [String: ChannelEdit]
        var order: Arrangement
    }

    private func making(_ id: String?) -> Making {
        let s = Prefs.shared.settings
        return Making(clean: s.cleanNames, merge: s.mergeDuplicates, edits: s.channelEdits[id ?? ""] ?? [:],
                      order: s.arranged[id ?? ""] ?? Arrangement())
    }

    /// The lists made now, while the screen waits: for changes by hand (your order, a name), quick because the
    /// names were read before.
    private func show(_ list: [Channel], same: Bool = false) {
        let m = making(currentId)
        let plan = same && tidiedAs == (m.clean, m.merge) ? tidyPlan : nil
        put(PreparedList.make(list, plan: plan, clean: m.clean, merge: m.merge, edits: m.edits, order: m.order))
    }

    private func put(_ l: PreparedList) {
        tidiedAs = (l.clean, l.merge)
        tidyPlan = l.plan
        raw = l.raw
        natural = l.natural
        kindItems = l.byKind
        kindGroups = l.groups
        kindNewest = l.newest
        versions = l.versions
        byId = l.byId
        listsOf = currentId
        channels = l.shown
        listVersion &+= 1
        byGroupMade = (listVersion, l.byGroup)
        prewarm()
    }

    @ObservationIgnored private var kindItems: [Kind: [Channel]] = [:]
    @ObservationIgnored private var kindGroups: [Kind: [String]] = [:]
    @ObservationIgnored private var kindNewest: [Kind: [Channel]] = [:]

    /// Waits until the open playlist's lists are in (the app was just started by Siri, a notification or iOS).
    func ready() async {
        while opening && !Task.isCancelled { try? await Task.sleep(for: .milliseconds(40)) }
    }

    @ObservationIgnored private var warming: Task<Void, Never>?

    /// Makes each tab's lists a moment after a new list is in, a piece at a time, so the first open of
    /// Films or Series with a big list doesn't make the screen wait.
    private func prewarm() {
        warming?.cancel()
        warming = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(400))
            guard let self, !Task.isCancelled else { return }
            for kind in [Kind.movie, .series, .live] {
                await Task.yield()
                if Task.isCancelled { return }
                _ = self.items(kind)
                await Task.yield()
                if Task.isCancelled { return }
                _ = self.groups(kind)
                if kind != .live {
                    await Task.yield()
                    if Task.isCancelled { return }
                    _ = self.newestAll(kind)
                }
            }
            _ = self.titleKeys()
            // What Films and Series show at the top, so their first opening doesn't stop.
            for kind in [Kind.movie, .series] {
                await Task.yield()
                if Task.isCancelled { return }
                _ = self.newest(kind)
                await Task.yield()
                if Task.isCancelled { return }
                _ = self.topTen(kind)
            }
            await Task.yield()
            if Task.isCancelled { return }
            _ = self.collections()
        }
    }

    /// Which live channels failed lately and wait for another to play (see DeadChannels).
    @ObservationIgnored let deadTracker = DeadChannels.Tracker()

    /// The open playlist's lists in the provider's order (with the hand-made names): what Arrange measures against.
    @ObservationIgnored private var natural: [Channel] = []

    /// Your order or a name changed: the lists are made again.
    private func reshow() { show(raw, same: true) }

    // MARK: Your own order, and names changed by hand

    /// [kind]'s groups, hidden ones too, in the order shown.
    func arrangedGroups(_ kind: Kind) -> [String] { allGroups(kind) }

    /// A whole new order of [kind]'s groups.
    func setGroupOrder(_ kind: Kind, _ order: [String]) {
        guard let id = currentId else { return }
        var seen = Set<String>()
        let natural = self.natural.compactMap { $0.kind == kind && seen.insert($0.group).inserted ? $0.group : nil }
        let a = Prefs.shared.settings.arranged[id] ?? Arrangement()
        let new = Arrange.settingGroups(a, kind, order, natural: natural)
        Prefs.shared.settings.arranged[id] = new.isEmpty ? nil : new
        reshow()
    }

    func groupToTop(_ kind: Kind, _ group: String) {
        let now = arrangedGroups(kind)
        setGroupOrder(kind, [group] + now.filter { $0 != group })
    }

    /// The channels (films, series) of [group] as shown.
    func groupItems(_ kind: Kind, _ group: String) -> [Channel] {
        byGroup()["\(kind.rawValue)|\(group)"] ?? []
    }

    /// The same for a page of its own (a row on Home, the guide): nothing while the group is hidden or locked, and none
    /// of the provider's headings.
    func openItems(_ kind: Kind, _ group: String) -> [Channel] {
        let list = groupItems(kind, group)
        guard let first = list.first, isShown(first) else { return [] }
        return kind == .live ? list.filter { !$0.isSeparator } : list
    }

    /// How many [group] of [kind] holds.
    func groupCount(_ kind: Kind, _ group: String) -> Int { groupItems(kind, group).count }

    /// Every list's channels, by kind and group, made once for each new list.
    private func byGroup() -> [String: [Channel]] {
        let v = listVersion
        if let m = byGroupMade, m.0 == v { return m.1 }
        let by = PreparedList.grouped(channels)
        byGroupMade = (v, by)
        return by
    }

    /// [kind]'s shown items with their names ready to be searched, made once for each list, away from the screen.
    @discardableResult
    func nameIndex(_ kind: Kind, ahead: Bool = false) -> Task<([Channel], NameIndex), Never> {
        let stamp = shownStamp
        if let m = indexMade[kind], m.0 == stamp { return m.1 }
        let list = items(kind)
        // Made ahead of a search it takes its time, on one core; a search that waits for it gives it its own hurry.
        let work = Task.detached(priority: ahead ? .utility : .userInitiated) { (list, NameIndex(list.map(\.name), cores: ahead ? 1 : 4)) }
        indexMade[kind] = (stamp, work)
        return work
    }

    /// [kind]'s items that have every word of [query] in their names, best first. A letter typed after it stops it.
    func find(_ kind: Kind, _ query: String, limit: Int) async -> [Channel] {
        let work = nameIndex(kind)
        let (list, index) = await work.value
        if Task.isCancelled { return [] }
        let stop = StopFlag()
        return await withTaskCancellationHandler {
            await Task.detached(priority: .userInitiated) {
                index.find(query, limit: limit, stop: { stop.on }).map { list[$0] }
            }.value
        } onCancel: { stop.set() }
    }

    // MARK: Made once, not on every redraw (a provider's lists can hold 100,000 titles)

    /// Goes up each time the lists are made again.
    private(set) var listVersion = 0
    /// Goes up when something made in the background (one poster per title, collections) is ready.
    private(set) var madeVersion = 0
    /// What the shown lists depend on: the list, the settings, the PIN given, the profile.
    var shownStamp: String {
        "\(currentId ?? "")|\(listVersion)|\(Prefs.shared.settingsVersion)|\(Prefs.shared.unlocked)|\(Prefs.shared.kidsActive)"
    }
    @ObservationIgnored private var itemsMade: [Kind: (String, [Channel])] = [:]
    @ObservationIgnored private var groupsMade: [String: (String, [String])] = [:]
    @ObservationIgnored private var indexMade: [Kind: (String, Task<([Channel], NameIndex), Never>)] = [:]
    @ObservationIgnored private var byGroupMade: (Int, [String: [Channel]])?
    @ObservationIgnored private var newestMade: [Kind: (String, [Channel])] = [:]
    @ObservationIgnored private var showsMade: (String, [String: Channel])?
    @ObservationIgnored private var ramadanMade: (String, ([Channel], String?))?

    /// A whole new order of a group's channels, by id.
    func setChannelOrder(_ kind: Kind, _ group: String, _ ids: [String]) {
        guard let id = currentId else { return }
        let natural = self.natural.filter { $0.kind == kind && $0.group == group }.map(\.id)
        let a = Prefs.shared.settings.arranged[id] ?? Arrangement()
        let new = Arrange.settingChannels(a, kind, group, ids, natural: natural)
        Prefs.shared.settings.arranged[id] = new.isEmpty ? nil : new
        reshow()
    }

    func channelToTop(_ ch: Channel) {
        let now = groupItems(ch.kind, ch.group).map(\.id)
        setChannelOrder(ch.kind, ch.group, [ch.id] + now.filter { $0 != ch.id })
    }

    /// Back to the playlist's own order for [kind] (groups and the channels in them).
    func resetOrder(_ kind: Kind) {
        guard let id = currentId, var a = Prefs.shared.settings.arranged[id] else { return }
        a.groups[kind.rawValue] = nil
        a.channels = a.channels.filter { !$0.key.hasPrefix(kind.rawValue + "|") }
        Prefs.shared.settings.arranged[id] = a.isEmpty ? nil : a
        reshow()
    }

    func hasOwnOrder(_ kind: Kind) -> Bool {
        guard let id = currentId, let a = Prefs.shared.settings.arranged[id] else { return false }
        return !(a.groups[kind.rawValue] ?? []).isEmpty
            || a.channels.contains { !$0.value.isEmpty && $0.key.hasPrefix(kind.rawValue + "|") }
    }

    /// The name and picture [ch] was given by hand, if any.
    func edit(of ch: Channel) -> ChannelEdit? {
        guard let id = currentId else { return nil }
        return Prefs.shared.settings.channelEdits[id]?[ch.id]
    }

    /// The name the provider gives [ch] (after Tidy channel list).
    func originalName(_ ch: Channel) -> String {
        raw.first { $0.id == ch.id }?.name ?? ch.name
    }

    /// Renames [ch] or gives it another picture; empty fields put back the provider's.
    func setEdit(_ ch: Channel, _ e: ChannelEdit) {
        guard let id = currentId else { return }
        var all = Prefs.shared.settings.channelEdits[id] ?? [:]
        all[ch.id] = e.isEmpty ? nil : e
        Prefs.shared.settings.channelEdits[id] = all.isEmpty ? nil : all
        reshow()
    }

    func nowPlaying(_ ch: Channel) -> Program? { _ = minute; return Epg.current(programs(ch), nowMs()) }
    func schedule(_ ch: Channel) -> [Program] { programs(ch) ?? [] }

    /// The guide file's programmes for a channel, or else what the provider's short guide said for it.
    private func programs(_ ch: Channel) -> [Program]? {
        if let g = guide[ch.epgKey], !g.isEmpty { return g }
        if pickedGuide(ch) == "" { return nil } // "show no guide"
        return ShortGuide.shared.programs[ch.id]
    }
    func scheduleFor(key: String) -> [Program]? { guide[key] }

    // MARK: Favourites, recently watched, Continue watching

    /// Where the open playlist's personal lists are kept for the profile watching: the playlist id for the main
    /// profile, "<playlist id>@<profile>" for the others (Android's keys, so backups and linking agree).
    var scope: String? {
        guard let id = currentId else { return nil }
        let who = Prefs.shared.activeProfile
        return who.isEmpty ? id : "\(id)@\(who)"
    }

    /// A profile was deleted: its lists go too.
    func forgetProfile(_ profile: String) {
        watching.forgetProfile(profile)
        saveWatching()
    }

    func isFavorite(_ ch: Channel) -> Bool {
        guard let id = scope else { return false }
        return watching.isFavorite(id, ch.id)
    }

    func toggleFavorite(_ ch: Channel) {
        guard let id = scope else { return }
        watching.toggleFavorite(id, ch.id)
        saveWatching()
    }

    func favorites(_ kind: Kind) -> [Channel] {
        guard let id = scope else { return [] }
        return (watching.favorites[id] ?? []).compactMap { byId[$0] }.filter { $0.kind == kind && isShown($0) }
    }

    func recents(_ kind: Kind) -> [Channel] {
        guard let id = scope else { return [] }
        return (watching.recents[id] ?? []).compactMap { byId[$0] }.filter { $0.kind == kind && isShown($0) }
    }

    func continueWatching(_ kind: Kind? = nil) -> [(Channel, Watch)] {
        guard let id = scope else { return [] }
        return Slow.measure("continueWatching") { watching.continueWatching(id, byId: byId, limit: 60) }.filter { (kind == nil || $0.0.kind == kind) && isShown($0.0) }
    }

    func started(_ ch: Channel) {
        guard let id = scope else { return }
        // Only what the lists can show again: an episode counts as its series; a recording or a replay isn't kept. (They
        // took the places of the channels watched lately, 40 in all.)
        let listed = byId[ch.id] != nil ? ch.id
            : ch.kind == .series ? currentShow.flatMap { $0.seriesId == ch.seriesId && !ch.seriesId.isEmpty ? $0.id : nil } : nil
        if let listed {
            watching.addRecent(id, listed)
            saveWatching()
        }
        if ch.kind == .live { ShortcutsDonation.update() }
    }

    func channel(id: String) -> Channel? { byId[id] }

    /// Plays a channel asked for from outside the app (the icon's menu, the iPhone's search).
    func play(id: String) {
        if opening {
            // The app was started for it: once the lists are in.
            Task { await ready(); if !opening { play(id: id) } }
            return
        }
        guard let ch = byId[id], isShown(ch) else { return }
        Prefs.shared.askWho = false // asked for from outside: play it for the profile last watching
        request(ch)
    }

    /// The episodes of the series last opened, every season in order (for the next episode).
    @ObservationIgnored var episodes: [Channel] = []
    /// The series those episodes belong to.
    @ObservationIgnored var currentShow: Channel?

    /// The show's own name for an episode (for searching subtitles), else the film's name.
    func titleForSearch(_ ch: Channel) -> String {
        if ch.kind == .series {
            if let show = currentShow, !ch.seriesId.isEmpty, show.seriesId == ch.seriesId { return show.name }
            return Intros.showName(ch.name)
        }
        return ch.name
    }

    func nextEpisode(after ch: Channel) -> Channel? {
        guard let i = episodes.firstIndex(where: { $0.id == ch.id }), i + 1 < episodes.count else { return nil }
        return episodes[i + 1]
    }

    /// Not in a hidden group, and not in a locked one while it is locked.
    func isShown(_ ch: Channel) -> Bool {
        guard let id = currentId else { return true }
        let s = Prefs.shared.settings
        return groupShown(ch.group, s.isHidden(ch.group, ch.kind, in: id), in: id, s, open: Prefs.shared.unlocked, kids: Prefs.shared.kidsActive)
    }

    /// The same for a channel of a playlist that isn't open.
    func isShown(_ ch: Channel, in p: Playlist) -> Bool {
        let s = Prefs.shared.settings
        return groupShown(ch.group, s.isHidden(ch.group, ch.kind, in: p.id), in: p.id, s, open: Prefs.shared.unlocked, kids: Prefs.shared.kidsActive)
    }

    /// The playlists a search looks in besides the open one: not the combined ones (their own playlists are here), nor
    /// what the open one is made of. None for Kids, who stay in the playlist they are given.
    var others: [Playlist] {
        guard !Prefs.shared.kidsActive else { return [] }
        let mine = current?.sources ?? []
        return playlists.filter { $0.id != currentId && !$0.isCombined && !mine.contains($0.id) }
    }

    /// [p]'s saved copy: when it was written and how its lists are made, and what reads it (away from the screen).
    func savedCopy(_ p: Playlist) -> (String, @Sendable () -> [Channel]?) {
        let m = making(p.id), file = Saved(dir: dir, id: p.id)
        return ("\(file.writtenAt)|\(m.clean)|\(m.merge)|\(m.edits.count)", { file.open(m.clean, m.merge, m.edits, m.order)?.lists.shown })
    }

    /// Opens [p] and answers with its own [ch], once its lists are here.
    func go(to p: Playlist, for ch: Channel) async -> Channel? {
        open(p)
        await ready()
        guard currentId == p.id, let found = byId[ch.id], isShown(found) else { return nil }
        return found
    }

    /// Live channels whose names have every word of [text] (for Siri and the Shortcuts app).
    func findLive(_ text: String, limit: Int = 30) -> [Channel] {
        let words = text.lowercased().split(separator: " ")
        if words.isEmpty { return [] }
        var out: [Channel] = []
        for ch in channels where ch.kind == .live && isShown(ch) {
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
        guard let id = scope, ch.kind != .live else { return 0 }
        return watching.resumeAt(id, ch.id)
    }

    func watch(_ ch: Channel) -> Watch? {
        guard let id = scope else { return nil }
        return watching.progress[progressKey(id, ch.id)]
    }

    /// Called when a film or episode stops: keeps where it was left (Android's rules).
    func stopped(_ ch: Channel, at pos: Int64, of dur: Int64, ended: Bool) {
        guard let id = scope, ch.kind != .live, dur > 0 else { return }
        let kept = Watching.kept(pos: pos, dur: dur, ended: ended)
        let key = progressKey(id, ch.id)
        if kept == 0 && watching.progress[key] == nil { return }
        // Kept with the provider's own link: a downloaded copy can be deleted, and a recording has only its file (it goes on
        // where it was left, from the Recordings page).
        var item = ch
        if ch.url.hasPrefix("file:") { item.url = DownloadCenter.shared.item(ch.id)?.url ?? "" }
        if ch.id.hasPrefix("rec:") || ch.id.hasPrefix("cu:") { item.url = "" }
        watching.saveProgress(key, pos: kept, dur: dur, item: item, seriesId: ch.seriesId)
        saveWatching()
    }

    private func saveWatching() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        let now = watching, file = dir.appendingPathComponent("watching.json")
        Disk.write("watching") {
            if let data = try? JSONEncoder().encode(now) { try? data.write(to: file, options: .atomic) }
        }
    }

    /// Finished (or not seen) by hand: out of Continue watching either way.
    func setWatched(_ ch: Channel, _ watched: Bool) {
        guard let id = scope, ch.kind != .live else { return }
        watching.setWatched(progressKey(id, ch.id), watched, item: ch)
        saveWatching()
    }

    /// Where a film is now, kept every so often while it plays: the app can be closed (by iOS, or the battery) without a
    /// word, and the place was lost then.
    func keepPlace(_ ch: Channel, at pos: Int64, of dur: Int64) {
        guard pos > 30_000, dur > 0, pos < dur - 120_000 else { return }
        stopped(ch, at: pos, of: dur, ended: false)
    }

    /// The episodes of [ch]'s series, read when it was opened from Home or Continue watching: the next episode and the
    /// player's list need them.
    func loadEpisodes(for ch: Channel) async {
        guard ch.kind == .series, !episodes.contains(where: { $0.id == ch.id }) else { return }
        let sid = ch.seriesId.isEmpty ? (watch(ch)?.seriesId ?? "") : ch.seriesId
        guard !sid.isEmpty, let show = items(.series).first(where: { $0.seriesId == sid && $0.isSeriesFolder })
            ?? items(.series).first(where: { $0.seriesId == sid }), var got = try? await seriesInfo(show) else { return }
        got.belong(to: sid)
        let all = got.seasons.flatMap(\.episodes)
        guard all.contains(where: { $0.id == ch.id }) else { return }
        episodes = all
        currentShow = show
        episodesVersion &+= 1
    }
    private(set) var episodesVersion = 0

    // MARK: Adding and opening

    /// Loads [p] first, so a wrong address or login is said at once and nothing is saved.
    func add(_ p: Playlist) async throws {
        loading = "Loading \(p.name)…"
        error = nil
        story = LoadStory()
        defer { loading = nil; story = nil }
        await SecureDns.check(p.url)
        let got = p.isCombined ? try await loadCombined(p, refresh: false) : try await loader.load(resolved(p), step: { s in
                Task { @MainActor in self.story?.take(s) }
            })
        if got.channels.isEmpty { throw LoadError.empty("The playlist is empty.") }
        try Task.checkCancellation()
        story?.opening = true
        openTask?.cancel()
        opening = false
        playlists.append(p)
        savePlaylists()
        select(p.id)
        await apply(p, got)
        let links = Combined.guideLinks(got.epgUrl, extra: p.extraEpg)
        if p.isPortal && links.isEmpty { loadPortalGuide(p) } else { loadGuide(p, urls: links) }
    }

    /// A new combined playlist made of `sources` (in that order), as Android makes them.
    func addCombined(name: String, sources: [String]) async throws {
        var seen = Set<String>()
        let ids = sources.filter { id in seen.insert(id).inserted && playlists.contains { $0.id == id && !$0.isCombined } }
        guard ids.count >= 2 else { throw LoadError.empty("Choose at least two playlists.") }
        // A file playlist with no file, as on Android (older versions there leave it alone).
        let p = Playlist(id: UUID().uuidString.lowercased(), name: name.isEmpty ? "All my playlists" : name, type: .m3uFile,
                         url: "", sources: ids)
        try await add(p)
    }

    /// A combined playlist's name and playlists changed.
    func editCombined(_ p: Playlist, name: String, sources: [String]) {
        guard let i = playlists.firstIndex(where: { $0.id == p.id }) else { return }
        var seen = Set<String>()
        let ids = sources.filter { id in seen.insert(id).inserted && playlists.contains { $0.id == id && !$0.isCombined } }
        guard ids.count >= 2 else { return }
        var changed = p
        if !name.isEmpty { changed.name = name }
        changed.sources = ids
        guard changed != p else { return }
        playlists[i] = changed
        savePlaylists()
        if changed.sources != p.sources {
            // Other playlists in it: put together again from their saved copies.
            Saved(dir: dir, id: p.id).remove()
            if currentId == p.id { open(changed) }
        }
    }

    /// A playlist's details changed in Settings. New logins or a new link download it afresh; a new guide reads the
    /// guide again.
    func editPlaylist(_ changed: Playlist) {
        guard let i = playlists.firstIndex(where: { $0.id == changed.id }) else { return }
        let old = playlists[i]
        guard changed != old else { return }
        playlists[i] = changed
        savePlaylists()
        let reached = old.type != changed.type || old.url != changed.url || old.username != changed.username
            || old.password != changed.password || old.mac != changed.mac || old.userAgent != changed.userAgent
        if reached {
            Saved(dir: dir, id: old.id).remove()
            DownloadCenter.shared.loginChanged()
        }
        if currentId == changed.id { open(changed, refresh: reached) }
    }

    func select(_ id: String) {
        currentId = id
        UserDefaults.standard.set(id, forKey: "currentPlaylist")
    }

    /// Shows the saved copy (read away from the screen, a moment), and downloads afresh when there is none or it is
    /// over 6 hours old.
    func open(_ p: Playlist, refresh: Bool = false) {
        select(p.id)
        openTask?.cancel()
        error = nil
        loading = nil
        if listsOf != p.id {
            if !channels.isEmpty { put(PreparedList.make([], clean: false, merge: false)) }
            guide = [:]
            guideRead = nil
        }
        // Asked to download again what's already on screen: it stays there until the new one is in.
        let onScreen = refresh && listsOf == p.id && !channels.isEmpty
        opening = !onScreen
        let m = making(p.id), file = Saved(dir: dir, id: p.id)
        openTask = Task {
            var kept: Saved.Opened?
            if !onScreen {
                kept = await Task.detached(priority: .userInitiated) { file.open(m.clean, m.merge, m.edits, m.order) }.value
                if Task.isCancelled { return }
                if let kept {
                    put(kept.lists)
                    took(p, savedAt: kept.savedAt, epgUrl: kept.epgUrl, serverTz: kept.serverTz, extras: kept.extras)
                    await showSavedGuide(p)
                    if Task.isCancelled { return }
                } else if !channels.isEmpty {
                    put(PreparedList.make([], clean: false, merge: false))
                }
                opening = false
            }
            let hours = Int64(Prefs.shared.settings.autoRefreshHours)
            let stale = kept.map { hours > 0 && nowMs() - $0.savedAt > hours * 3_600_000 } ?? true
            if refresh || stale {
                loading = "Loading \(p.name)…"
                if kept == nil && !onScreen { story = LoadStory() }
                defer { story = nil }
                await SecureDns.check(p.url)
                do {
                    let got = p.isCombined ? try await loadCombined(p, refresh: refresh) : try await loader.load(resolved(p), step: { s in
                        Task { @MainActor in if self.currentId == p.id { self.story?.take(s) } }
                    })
                    if Task.isCancelled { return }
                    if got.channels.isEmpty {
                        throw LoadError.empty(channels.isEmpty ? "The playlist is empty."
                            : "Your provider sent an empty list, so the one saved on this \(Device.word) stays.")
                    }
                    await apply(p, got)
                    if Task.isCancelled { return }
                } catch {
                    if Task.isCancelled { return }
                    // Keep showing the saved copy; say what went wrong.
                    self.error = error.localizedDescription
                }
                loading = nil
            }
            if !(refresh || stale) { await SecureDns.check(p.url) }
            Task { await FollowCenter.check(self) }
            let links = Combined.guideLinks(epgUrls[p.id] ?? "", extra: p.extraEpg)
            if !links.isEmpty {
                loadGuide(p, urls: links, again: refresh)
            } else if p.isPortal {
                loadPortalGuide(p)
            }
        }
    }

    /// What linked devices and this one made together.
    func take(_ s: SyncState) {
        let was = playlists
        for p in was where !s.playlists.contains(where: { $0.id == p.id }) { remove(p) }
        let openChanged = s.playlists.first { $0.id == currentId }.flatMap { p in was.first { $0.id == p.id && $0 != p } } != nil
        for p in s.playlists {
            guard let old = was.first(where: { $0.id == p.id }) else { continue }
            if old.type != p.type || old.url != p.url || old.username != p.username || old.password != p.password || old.mac != p.mac {
                Saved(dir: dir, id: p.id).remove()
            }
        }
        if playlists != s.playlists {
            playlists = s.playlists
            savePlaylists()
        }
        if watching != s.watching {
            watching = s.watching
            saveWatching()
        }
        let old = Prefs.shared.settings
        if old != s.settings {
            Prefs.shared.settings = s.settings
            if old.arranged != s.settings.arranged || old.channelEdits != s.settings.channelEdits { reshow() }
        }
        if let p = current, openChanged { open(p) } else if current == nil, let first = playlists.first { open(first) }
    }

    func remove(_ p: Playlist) {
        playlists.removeAll { $0.id == p.id }
        savePlaylists()
        Saved(dir: dir, id: p.id).remove()
        try? FileManager.default.removeItem(at: guideFile(p.id))
        dropFile(p)
        watching.forget(p.id)
        saveWatching()
        Prefs.shared.settings.forget(p.id)
        if currentId == p.id {
            show([])
            guide = [:]
            currentId = nil
            if let next = playlists.first { open(next) }
        }
    }

    // MARK: Other devices (Wi-Fi copy with The Player on Android)

    /// A file playlist copied from another device keeps its file here, by a path from this folder (the app's
    /// folder can move when iOS updates the app, so no full path is saved).
    private func resolved(_ p: Playlist) -> Playlist {
        guard p.type == .m3uFile, !p.url.hasPrefix("/") else { return p }
        var r = p
        r.url = dir.appendingPathComponent(p.url).path
        return r
    }

    /// Copies a picked playlist file into the app (the picked one may be in iCloud or go away), and gives the
    /// path to save in the playlist. Away from the screen: a file still in iCloud can take a while to come.
    nonisolated static func keepFile(_ picked: URL, id: String, in dir: URL) async throws -> String {
        let scoped = picked.startAccessingSecurityScopedResource()
        defer { if scoped { picked.stopAccessingSecurityScopedResource() } }
        let folder = dir.appendingPathComponent("imports", isDirectory: true)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let kept = folder.appendingPathComponent("\(id).m3u")
        try? FileManager.default.removeItem(at: kept)
        var failed: Error?
        // Files in iCloud Drive may still need downloading: the coordinator waits for them.
        var refused: NSError?
        NSFileCoordinator().coordinate(readingItemAt: picked, options: [], error: &refused) { url in
            do { try FileManager.default.copyItem(at: url, to: kept) } catch { failed = error }
        }
        if let e = failed ?? refused { throw e }
        return "imports/\(id).m3u"
    }

    /// A kept file whose playlist is gone (or never got added).
    func dropFile(_ p: Playlist) {
        guard p.type == .m3uFile, !p.url.hasPrefix("/") else { return }
        try? FileManager.default.removeItem(at: dir.appendingPathComponent(p.url))
    }

    /// Everything another device needs to show the same playlists and favourites.
    func exportBundle(device: String) -> SyncBundle {
        let list = playlists.map { p -> SyncPlaylist in
            guard p.type == .m3uFile else { return SyncPlaylist(playlist: p) }
            let url = URL(fileURLWithPath: resolved(p).url)
            let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            let text = size > 0 && size < 40 * 1024 * 1024 ? (try? String(contentsOf: url, encoding: .utf8)) : nil
            return SyncPlaylist(playlist: p, m3u: text)
        }
        return SyncBundle(device: device, createdAt: nowMs(), playlists: list,
                          favorites: watching.favorites, hiddenGroups: Prefs.shared.settings.hiddenGroups)
    }

    /// A backup file of what this iPhone has (the same file Android makes and reads).
    /// What a backup holds as things stand now; the work of writing and locking it can then be done on any thread.
    func backupWork(device: String, password: String?) -> @Sendable () throws -> Data {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
        let playlists = playlists, watching = watching, settings = Prefs.shared.settings, now = nowMs()
        return {
            try Backup.make(playlists: playlists, watching: watching, settings: settings,
                            device: device, version: version, now: now, password: password)
        }
    }

    /// Brings back what a backup has, joined with what is here (nothing here is removed).
    func restore(_ b: BackupFile) -> ImportResult {
        let bundle = Backup.bundle(b)
        let (result, idMap) = mergeBundle(bundle)
        /// "<their playlist id>[@<profile>]" as kept here.
        func here(_ scope: String) -> String? {
            let bits = scope.split(separator: "@", maxSplits: 1).map(String.init)
            guard let first = bits.first, let id = idMap[first] else { return nil }
            return bits.count == 2 ? "\(id)@\(bits[1])" : id
        }
        func union(_ a: [String], _ b: [String]) -> [String] {
            var seen = Set<String>()
            return (a + b).filter { seen.insert($0).inserted }
        }
        // The main profile's favourites came with the playlists; the other profiles' come here.
        for (scope, list) in Backup.ids(b, "fav") where scope.contains("@") {
            if let k = here(scope) { watching.favorites[k] = union(watching.favorites[k] ?? [], list) }
        }
        for (scope, list) in Backup.ids(b, "recents") {
            if let k = here(scope) { watching.mergeRecents(k, list) }
        }
        var s = Prefs.shared.settings
        for (scope, list) in Backup.ids(b, "locked") where !scope.contains("@") {
            if let id = here(scope) { s.lockedGroups[id] = union(s.lockedGroups[id] ?? [], list) }
        }
        for (scope, list) in Backup.ids(b, "kidsg") where !scope.contains("@") {
            if let id = here(scope) { s.kidsGroups[id] = union(s.kidsGroups[id] ?? [], list) }
        }
        // OpenSubtitles: the key and account, when this iPhone has none yet.
        if s.osApiKey.isEmpty, case .string(let k)? = Backup.setting(b, "osApiKey") { s.osApiKey = k }
        if s.osUser.isEmpty, case .string(let u)? = Backup.setting(b, "osUser") {
            s.osUser = u
            if Keychain.get("osPass").isEmpty, case .string(let pw)? = Backup.setting(b, "osPass") { Keychain.set("osPass", pw) }
        }
        // Your own order and hand-made names: the backup's where this iPhone has none; names this iPhone changed stay.
        for (scope, a) in Backup.arranged(b) where !scope.contains("@") {
            if let id = here(scope), s.arranged[id]?.isEmpty ?? true { s.arranged[id] = a }
        }
        for (scope, e) in Backup.edits(b) where !scope.contains("@") {
            if let id = here(scope) { s.channelEdits[id] = e.merging(s.channelEdits[id] ?? [:]) { _, ours in ours } }
        }
        // Followed series: one list, each series once (the one looked at last).
        for (scope, list) in Backup.followed(b) where !scope.contains("@") {
            if let id = here(scope) { s.followed[id] = Follow.merged(s.followed[id] ?? [], list) }
        }
        // Learned intros: this iPhone's own stay; shows it hasn't learned come from the backup.
        for (scope, m) in Backup.intros(b) where !scope.contains("@") {
            if let id = here(scope) { s.intros[id] = m.merging(s.intros[id] ?? [:]) { _, ours in ours } }
        }
        // Kids screen time, and the PIN when this iPhone has none yet (so the locks it brings work).
        if let m = Backup.intSetting(b, "kidsDailyMinutes"), m >= 0 { s.kidsDailyMinutes = m }
        if let m = Backup.intSetting(b, "kidsBedtime"), m < 24 * 60 { s.kidsBedtime = max(m, -1) }
        if let m = Backup.intSetting(b, "kidsWakeUp"), (0..<(24 * 60)).contains(m) { s.kidsWakeUp = m }
        if s.pin.isEmpty, case .string(let pin)? = Backup.setting(b, "pin"), (4...8).contains(pin.count),
           pin.allSatisfy(\.isNumber) {
            s.pin = pin
        }
        for pr in Backup.profiles(b) where !s.profiles.contains(where: { $0.id == pr.id }) && s.profiles.count < Profile.most {
            s.profiles.append(pr)
        }
        if Backup.setting(b, "profilesOn") == .bool(true) { s.profilesOn = true }
        if case .string(let name)? = Backup.setting(b, "mainProfileName"), s.mainProfileName == "Me", !name.isEmpty {
            s.mainProfileName = name
        }
        Prefs.shared.settings = s
        reshow()
        var progress: [String: Watch] = [:]
        for (key, w) in b.snapshot.progress {
            let bits = key.split(separator: "|", maxSplits: 1).map(String.init)
            guard bits.count == 2, let scope = here(bits[0]) else { continue }
            progress["\(scope)|\(bits[1])"] = w
        }
        watching.mergeProgress(progress)
        saveWatching()
        return result
    }

    /// Adds what [bundle] has and this iPhone doesn't (Android's rules: nothing here is removed).
    func importBundle(_ bundle: SyncBundle) -> ImportResult { mergeBundle(bundle).0 }

    private func mergeBundle(_ bundle: SyncBundle) -> (ImportResult, [String: String]) {
        let plan = BundleMerge.plan(bundle, into: playlists, favorites: watching.favorites,
                                    hiddenGroups: Prefs.shared.settings.hiddenGroups,
                                    fileURL: { "imports/\($0).m3u" })
        let folder = dir.appendingPathComponent("imports", isDirectory: true)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var result = plan.result
        for p in plan.playlists {
            if let text = plan.files[p.id] {
                let file = folder.appendingPathComponent("\(p.id).m3u")
                do {
                    try Data(text.utf8).write(to: file, options: .atomic)
                } catch {
                    result.added -= 1
                    continue
                }
            }
            if let i = playlists.firstIndex(where: { $0.id == p.id }) {
                playlists[i] = p
                // Its logins or link changed: the saved channels may be out of date.
                Saved(dir: dir, id: p.id).remove()
            } else {
                playlists.append(p)
            }
        }
        savePlaylists()
        watching.favorites = plan.favorites
        saveWatching()
        Prefs.shared.settings.hiddenGroups = plan.hiddenGroups
        if let p = current, plan.playlists.contains(where: { $0.id == p.id }) {
            open(p, refresh: true)
        } else if current == nil, let first = playlists.first {
            open(first)
        }
        return (result, plan.idMap)
    }

    /// A playlist just downloaded: its lists are made and saved away from the screen, then shown.
    private func apply(_ p: Playlist, _ got: LoadedPlaylist) async {
        let m = making(p.id), file = Saved(dir: dir, id: p.id)
        let got = await whole(got, file)
        let lists = await Task.detached(priority: .userInitiated) {
            PreparedList.make(got.channels, clean: m.clean, merge: m.merge, edits: m.edits, order: m.order)
        }.value
        Task.detached(priority: .utility) { file.save(got, lists) }
        guard p.id == currentId else { return }
        put(lists)
        took(p, savedAt: got.savedAt, epgUrl: got.epgUrl, serverTz: got.serverTz, extras: got.extras)
    }

    /// [got], with the saved films (channels, series) when the provider didn't answer for them this time.
    private func whole(_ got: LoadedPlaylist, _ file: Saved) async -> LoadedPlaylist {
        guard !got.missing.isEmpty else { return got }
        return await Task.detached(priority: .userInitiated) {
            guard let old = file.read() else { return got }
            var out = got.keeping(old.channels)
            if !old.extras.isEmpty { out.extras = got.extras.merging(old.extras) { new, _ in new } }
            return out
        }.value
    }

    private func took(_ p: Playlist, savedAt at: Int64, epgUrl: String, serverTz tz: String, extras more: [String: PortalExtra]) {
        savedAt = at
        epgUrls[p.id] = epgUrl
        serverTz = tz
        extras = more
        ShortcutsDonation.update()
    }

    @ObservationIgnored private var epgUrls: [String: String] = [:]
    @ObservationIgnored private(set) var serverTz = ""

    /// MAC portals: what their list leaves out for films and series, for the open playlist.
    @ObservationIgnored private var extras: [String: PortalExtra] = [:]

    /// The open playlist's followed series, as the lists have them (newest followed first).
    func followedShows() -> [Channel] {
        guard let id = currentId else { return [] }
        let list = Prefs.shared.settings.followed[id] ?? []
        let stamp = shownStamp
        let shows: [String: Channel]
        if let m = showsMade, m.0 == stamp {
            shows = m.1
        } else {
            shows = Dictionary(items(.series).filter { !$0.seriesId.isEmpty }.map { ($0.seriesId, $0) },
                               uniquingKeysWith: { a, _ in a })
            showsMade = (stamp, shows)
        }
        return list.reversed().compactMap { shows[$0.seriesId] }
    }

    // MARK: One poster per title, and collections (as Android's Discover)

    @ObservationIgnored private var keysMade: (String, [String: String])?
    @ObservationIgnored private var collectionsMade: (String, [Collections.Collection])?
    /// Which collection each film is in (its place in the list), made with them.
    @ObservationIgnored private var collectionAt: [String: Int] = [:]

    /// What the lists are made of now (a new list makes these again).
    private var listStamp: String { "\(currentId ?? "")|\(listVersion)" }
    @ObservationIgnored private var keysMaking: String?
    @ObservationIgnored private var collectionsMaking: String?

    /// Films and series listed more than once (copies of one title): id → the title they share. Worked out in the
    /// background (every title's name is read); the last ones (or none) until it's ready.
    func titleKeys() -> [String: String] {
        _ = madeVersion
        let stamp = listStamp
        if let k = keysMade, k.0 == stamp { return k.1 }
        if keysMaking != stamp {
            keysMaking = stamp
            let vod = (kindItems[.movie] ?? []) + (kindItems[.series] ?? [])
            Task { [weak self] in
                // The copies of each title too, so the first Films page (whose posters ask for them) doesn't
                // work them out over every title while the screen waits.
                let (keys, by) = await Task.detached(priority: .userInitiated) { () -> ([String: String], [String: [String]]) in
                    let keys = Versions.keys(vod)
                    var by: [String: [String]] = [:]
                    for c in vod { if let key = keys[c.id] { by[key, default: []].append(c.id) } }
                    return (keys, by)
                }.value
                guard let self, self.listStamp == stamp else { return }
                self.keysMade = (stamp, keys)
                self.copiesMade = (stamp, by)
                self.madeVersion &+= 1
            }
        }
        return keysMade?.1 ?? [:]
    }

    @ObservationIgnored private var copiesMade: (String, [String: [String]])?

    /// A film's copies (the same title listed again, "EN - Dune (2021)", "4K - Dune (2021)") with what tells each
    /// apart, in the list's order; empty when it has none.
    func versions(of ch: Channel) -> [(Channel, String)] {
        guard ch.kind == .movie, let k = titleKeys()[ch.id] else { return [] }
        let stamp = listStamp
        if copiesMade?.0 != stamp {
            Slow.note("copies made while the screen waited")
            let keys = titleKeys()
            var by: [String: [String]] = [:]
            for c in channels { if let key = keys[c.id] { by[key, default: []].append(c.id) } }
            copiesMade = (stamp, by)
        }
        let copies = (copiesMade?.1[k] ?? []).compactMap { channel(id: $0) }
        guard copies.count > 1 else { return [] }
        return Array(zip(copies, Versions.labels(copies)))
    }

    /// The film collections found in the names ("Desert Road", "Desert Road 2"…), as shown (hidden groups left out).
    func collections() -> [Collections.Collection] {
        _ = madeVersion
        let keys = titleKeys()
        // Made with one poster per title, so only once those are known.
        guard keysMade?.0 == listStamp else { return [] }
        let stamp = shownStamp
        if let c = collectionsMade, c.0 == stamp { return c.1 }
        if collectionsMaking != stamp {
            collectionsMaking = stamp
            let films = items(.movie)
            Task { [weak self] in
                let (found, at) = await Task.detached(priority: .userInitiated) { () -> ([Collections.Collection], [String: Int]) in
                    let found = Collections.find(Versions.oneEach(films, keys))
                    var at: [String: Int] = [:]
                    for (i, c) in found.enumerated() { for f in c.films { at[f.id] = i } }
                    return (found, at)
                }.value
                guard let self else { return }
                self.collectionsMade = (stamp, found)
                self.collectionAt = at
                self.madeVersion &+= 1
            }
        }
        return collectionsMade?.1 ?? []
    }

    /// The collection [film] is in.
    func collection(with film: String) -> Collections.Collection? {
        let all = collections()
        return collectionAt[film].flatMap { all.indices.contains($0) ? all[$0] : nil }
    }

    /// The newest of [kind] by the date the provider added them, one poster per title (none when it doesn't say).
    func newest(_ kind: Kind, limit: Int = 20) -> [Channel] {
        _ = madeVersion
        let stamp = shownStamp + "|\(keysMade?.0 ?? "")|\(limit)"
        if let m = newestMade[kind], m.0 == stamp { return m.1 }
        let top = Array(newestAll(kind).prefix(limit * 3))
        let list = Array(Versions.oneEach(top, titleKeys()).prefix(limit))
        newestMade[kind] = (stamp, list)
        return list
    }

    /// Top 10: the best rated of the 300 newest, one poster per title (none when the provider gives no ratings).
    func topTen(_ kind: Kind) -> [Channel] {
        _ = madeVersion
        let stamp = shownStamp + "|\(keysMade?.0 ?? "")|top"
        if let m = topMade[kind], m.0 == stamp { return m.1 }
        let rated = newestAll(kind).compactMap { c -> (Channel, Double)? in
            guard let r = Double(c.rating.replacingOccurrences(of: ",", with: ".")), r > 0 else { return nil }
            return (c, r)
        }
        let sorted = rated.sorted { $0.1 > $1.1 }.map(\.0)
        let list = sorted.count < 5 ? [] : Array(Versions.oneEach(sorted, titleKeys()).prefix(10))
        topMade[kind] = (stamp, list)
        return list
    }
    @ObservationIgnored private var topMade: [Kind: (String, [Channel])] = [:]

    /// The 300 newest of [kind] by the date the provider added them, sorted once for each list.
    private func newestAll(_ kind: Kind) -> [Channel] {
        let stamp = shownStamp
        if let m = addedMade[kind], m.0 == stamp { return m.1 }
        // Sorted when the lists were made; the hidden groups' are left out here.
        let kept = kindNewest[kind] ?? []
        var top = Array(kept.lazy.filter { self.isShown($0) }.prefix(300))
        if top.count < 300 && kept.count >= PreparedList.newestKept {
            let all = items(kind).filter { $0.added > 0 && (kind != .series || $0.isSeriesFolder) }
            top = Array(all.sorted { $0.added > $1.added }.prefix(300))
        }
        addedMade[kind] = (stamp, top)
        return top
    }
    @ObservationIgnored private var addedMade: [Kind: (String, [Channel])] = [:]

    /// The Ramadan titles, made once for each list and Ramadan.
    func ramadanTitles(_ tag: String, make: () -> ([Channel], String?)) -> ([Channel], String?) {
        let stamp = shownStamp + "|" + tag
        if let m = ramadanMade, m.0 == stamp { return m.1 }
        let got = make()
        ramadanMade = (stamp, got)
        return got
    }

    /// A series' seasons and episodes, from Xtream or a MAC portal.
    func seriesInfo(_ series: Channel) async throws -> SeriesInfo {
        #if DEBUG
        if DemoData.on { return DemoData.seriesInfo(series) }
        #endif
        guard let p = current else { throw LoadError.empty("Pick a playlist first.") }
        return try await seriesInfo(series, of: p, extra: extras[series.id])
    }

    /// An Xtream playlist's subscription as the provider reports it (status, end date, connections); nil for
    /// other kinds or when the provider doesn't answer.
    func account(_ p: Playlist) async -> Account? {
        #if DEBUG
        if DemoData.on { return Account(status: "Active", expires: nowMs() + 78 * 86_400_000, active: 0, max: 2) }
        #endif
        if p.isPortal { return try? await loader.portal(for: p)?.account() }
        guard !p.isCombined, let api = loader.xtream(for: p) else { return nil }
        return try? await api.account()
    }

    /// A film's details from an Xtream provider (story, cast, year, length, backdrop); nil when the provider
    /// has none or the playlist isn't Xtream.
    func filmInfo(_ film: Channel) async -> VodInfo? {
        #if DEBUG
        if DemoData.on {
            return VodInfo(plot: "Two strangers share a long night on a river boat, and by morning neither is quite who they were.",
                           poster: film.logo, backdrop: "", genre: "Drama", cast: "Mona Zaki, Ahmed Helmy",
                           director: "Yousry Nasrallah", year: "2024", duration: "1h 52m", rating: film.rating, trailer: "")
        }
        #endif
        guard let p = current, !p.isCombined, !p.isPortal, film.kind == .movie, film.id.hasPrefix("m"),
              let api = loader.xtream(for: p) else { return nil }
        return try? await api.vodInfo(String(film.id.dropFirst()))
    }

    /// A series' seasons and episodes in [p], which need not be the open playlist.
    func seriesInfo(_ series: Channel, of p: Playlist, extra: PortalExtra?) async throws -> SeriesInfo {
        if p.isCombined {
            // A combined playlist: asked of the playlist the series came from, its episodes marked with it.
            guard let t = Combined.tagOf(series.seriesId),
                  let src = Combined.sourcesOf(p, playlists).first(where: { $0.1 == t })?.0 else {
                throw LoadError.empty("This series' playlist isn't in your playlists any more.")
            }
            var plain = series
            plain.id = Combined.untag(series.id)
            plain.seriesId = Combined.untag(series.seriesId)
            return Combined.markEpisodes(try await seriesInfo(plain, in: src, extra: nil), src, t)
        }
        return try await seriesInfo(series, in: p, extra: extra)
    }

    /// A playlist's series as last read (the open one's as shown, any other's from its saved copy).
    func savedSeries(_ p: Playlist) async -> (shows: [Channel], extras: [String: PortalExtra])? {
        if p.id == listsOf, !channels.isEmpty { return (kindItems[.series] ?? [], extras) }
        let file = Saved(dir: dir, id: p.id)
        return await Task.detached(priority: .utility) { () -> (shows: [Channel], extras: [String: PortalExtra])? in
            guard let c = file.read() else { return nil }
            return (c.channels.filter { $0.kind == .series }, c.extras)
        }.value
    }

    private func seriesInfo(_ series: Channel, in p: Playlist, extra: PortalExtra?) async throws -> SeriesInfo {
        if let portal = try loader.portal(for: p) {
            return try await portal.seriesInfo(series.seriesId, extra: extra)
        }
        guard let api = loader.xtream(for: p) else { throw LoadError.empty("This playlist can't list episodes.") }
        return try await api.seriesInfo(series.seriesId)
    }

    /// A combined playlist: each of its playlists from its saved copy (or downloaded when there is none, it's
    /// old, or [refresh]), put together.
    private func loadCombined(_ p: Playlist, refresh: Bool) async throws -> LoadedPlaylist {
        let hours = Int64(Prefs.shared.settings.autoRefreshHours)
        var parts: [(Playlist, String, LoadedPlaylist)] = []
        var failed: Error?
        for (src, t) in Combined.sourcesOf(p, playlists) {
            let file = Saved(dir: dir, id: src.id)
            let saved = await Task.detached(priority: .userInitiated) { file.read() }.value
            let old = saved.map { hours > 0 && nowMs() - $0.savedAt > hours * 3_600_000 } ?? true
            if let saved, !refresh, !old {
                parts.append((src, t, saved))
                continue
            }
            do {
                let got = await whole(try await loader.load(resolved(src)), file)
                if got.channels.isEmpty { throw LoadError.empty("\(src.name) is empty.") }
                Task.detached(priority: .utility) { file.save(got, nil) }
                parts.append((src, t, got))
            } catch {
                if Task.isCancelled { throw error }
                failed = error
                if let saved { parts.append((src, t, saved)) }
            }
        }
        if parts.isEmpty { throw failed ?? LoadError.empty("This combined playlist has none of your playlists in it any more.") }
        return Combined.combine(parts)
    }

    /// What the player opens: a MAC portal's link is asked for now; others as they are.
    func playable(_ ch: Channel) async throws -> Channel { try await playable(ch, in: current) }

    /// The same for [ch] of [p] (a recording or a download of a playlist that may not be the open one).
    func playable(_ ch: Channel, in p: Playlist?) async throws -> Channel {
        guard Portal.parseLink(ch.url) != nil else { return ch }
        guard let src = p.flatMap({ $0.isCombined ? Combined.sourceFor($0, id: ch.id, playlists) : $0 }) else {
            throw LoadError.empty("This channel's portal isn't in your playlists any more.")
        }
        let loader = loader
        let out = ch.kind == .live
            ? try await LiveShare.linked(ch, of: src.id) { try await loader.playable(ch, in: src) }
            : try await loader.playable(ch, in: src)
        if let api = try? loader.portal(for: src) { PortalKeeper.shared.keep(api) }
        return out
    }

    /// The replay of a past programme, ready to play, or nil when the channel keeps none for it.
    func replay(_ ch: Channel, _ prog: Program) -> Channel? {
        let now = nowMs()
        guard Catchup.canReplay(ch, prog, now: now),
              let url = Catchup.url(ch, prog, serverTz: Combined.zoneFor(serverTz, id: ch.id), now: now) else { return nil }
        return Catchup.item(ch, prog, url: url)
    }

    /// The guide was read: "Record series" rules plan what's coming up.
    func planRecordings() {
        guard let p = current else { return }
        guard RecordCenter.shared.book.rules.contains(where: { $0.playlistId == p.id }) else { return }
        let live = Dictionary((kindItems[.live] ?? []).filter { RecordCenter.canRecord($0) }.map { ($0.id, $0) },
                              uniquingKeysWith: { a, _ in a })
        let g = guide
        RecordCenter.shared.planRules(p, programsOf: { g[$0] }, channels: live)
    }

    /// A MAC portal's own guide (two days), when no guide link is set.
    private func loadPortalGuide(_ p: Playlist) {
        Task {
            guard let api = try? loader.portal(for: p), let got = try? await api.guide(hours: 48), !got.isEmpty,
                  p.id == currentId else { return }
            var g: [String: [Program]] = [:]
            for ch in kindItems[.live] ?? [] { if let list = got[ch.id] { g[ch.epgKey] = list } }
            guide = g
            guideRead = (p.id, nowMs(), "portal")
            planRecordings()
        }
    }

    /// The guide kept from last time, on the screen with the lists.
    private func showSavedGuide(_ p: Playlist) async {
        guard guide.isEmpty else { return }
        let file = guideFile(p.id)
        let kept = await Task.detached(priority: .userInitiated) {
            (try? Data(contentsOf: file, options: .mappedIfSafe)).flatMap(GuidePack.decode)
        }.value
        guard let kept, p.id == currentId, guide.isEmpty else { return }
        guide = kept.programs
        guideLogos = kept.logos
        guideRead = (p.id, kept.savedAt, kept.from)
    }

    // MARK: "Wrong TV guide?"

    /// The guide picked by hand for a channel: nil = automatic, "" = none.
    func pickedGuide(_ ch: Channel) -> String? {
        guard let id = currentId else { return nil }
        return Prefs.shared.settings.guideOverrides[id]?[ch.epgKey]
    }

    /// Looks for the guide channels like [ch]: the provider's own word first, then the guide files, one after another.
    func findGuides(_ ch: Channel, _ found: @escaping ([GuideFix.Offer]) -> Void) async {
        guard let p = current else { return }
        var all: [GuideFix.Offer] = []
        #if DEBUG
        if DemoData.on { found(DemoData.guideOffers(ch)); return }
        #endif
        let own = await ShortGuide.fetch(ch)
        if !own.isEmpty { all.append(.init(guideId: GuideFix.provider, name: ch.name, programs: own)); found(all) }
        for url in Combined.guideLinks(epgUrls[p.id] ?? "", extra: p.extraEpg).prefix(4) where !Task.isCancelled {
            let got = (try? await loader.guidesLike(ch, url: url, shiftMinutes: p.epgShiftMinutes + (p.epgSourceShift[url] ?? 0), userAgent: p.userAgent)) ?? []
            if !got.isEmpty { all += got; found(all) }
        }
    }

    /// [ch] shows this guide from now on (nil: none).
    func pickGuide(_ ch: Channel, _ o: GuideFix.Offer?) {
        guard let p = current else { return }
        Prefs.shared.settings.guideOverrides[p.id, default: [:]][ch.epgKey] = o?.guideId ?? ""
        let provider = o?.guideId == GuideFix.provider
        guide[ch.epgKey] = provider ? nil : o?.programs
        if provider, let o { ShortGuide.shared.put(ch, o.programs) }
        keepGuide(p)
    }

    /// Matched by itself again: the guides are read once more.
    func unpickGuide(_ ch: Channel) {
        guard let p = current else { return }
        Prefs.shared.settings.guideOverrides[p.id]?[ch.epgKey] = nil
        guide[ch.epgKey] = nil
        ShortGuide.shared.want(ch)
        let links = Combined.guideLinks(epgUrls[p.id] ?? "", extra: p.extraEpg)
        if !links.isEmpty { loadGuide(p, urls: links, again: true) }
    }

    private func keepGuide(_ p: Playlist) {
        guard let r = guideRead, r.id == p.id else { return }
        let pack = GuidePack(programs: guide, logos: guideLogos, savedAt: r.at, from: r.from), file = guideFile(p.id)
        Task.detached(priority: .utility) { try? pack.encoded().write(to: file, options: .atomic) }
    }

    /// A download's address with the login its playlist has now, when that changed.
    func movedLink(_ d: OfflineItem) -> String? {
        guard let p = playlists.first(where: { $0.id == d.playlistId }) else { return nil }
        guard let src = p.isCombined ? Combined.sourceFor(p, id: d.id, playlists) : p, let api = loader.xtream(for: src) else { return nil }
        return Offline.moved(d.url, to: api, server: src.type == .xtream)
    }

    private func guideFile(_ id: String) -> URL { dir.appendingPathComponent("\(id).tpguide") }
    /// Whose guide is on the screen, when it was read and from which links.
    @ObservationIgnored private var guideRead: (id: String, at: Int64, from: String)?
    @ObservationIgnored private var guideLoading: String?
    /// The provider's guide is read again after this long.
    static let guideFresh: Int64 = 6 * 3_600_000

    /// Back on the screen: a list or a guide that got old meanwhile (iOS keeps an app for days) is read again, quietly.
    func freshen() {
        tick()
        guard !opening, loading == nil, let p = current, listsOf == p.id else { return }
        let hours = Int64(Prefs.shared.settings.autoRefreshHours)
        if hours > 0 && savedAt > 0 && nowMs() - savedAt > hours * 3_600_000 {
            open(p, refresh: true)
            return
        }
        let links = Combined.guideLinks(epgUrls[p.id] ?? "", extra: p.extraEpg)
        if !links.isEmpty { loadGuide(p, urls: links) } else if p.isPortal, guideRead.map({ nowMs() - $0.at > Self.guideFresh }) ?? true { loadPortalGuide(p) }
    }

    /// Reads the guide links in turn (a combined playlist has one per provider, and any playlist can have extra
    /// ones): the first that has a channel's programmes gives them, the others fill the gaps. Kept for the next start;
    /// read again only when it's hours old, comes from other links, or [again].
    private func loadGuide(_ p: Playlist, urls: [String], again: Bool = false) {
        let live = kindItems[.live] ?? []
        guard !urls.isEmpty, !live.isEmpty else { return }
        let from = urls.map { "\($0)|\(p.epgShiftMinutes + (p.epgSourceShift[$0] ?? 0))" }.joined(separator: "\n")
        if !again, let g = guideRead, g.id == p.id, g.from == from, nowMs() - g.at < Self.guideFresh { planRecordings(); return }
        guard guideLoading != p.id + from else { return }
        guideLoading = p.id + from
        let picked = Prefs.shared.settings.guideOverrides[p.id] ?? [:]
        let file = guideFile(p.id)
        // After what's on screen: reading a big guide must not slow a channel that is starting.
        Task(priority: .utility) {
            defer { if guideLoading == p.id + from { guideLoading = nil } }
            var programs: [String: [Program]] = [:]
            var logos: [String: String] = [:]
            var whole = true
            for url in urls {
                guard let g = try? await loader.guide(url: url, channels: live, overrides: picked, shiftMinutes: p.epgShiftMinutes + (p.epgSourceShift[url] ?? 0),
                                                      userAgent: p.userAgent),
                      p.id == currentId else { whole = false; continue }
                // The guide is extra: channels play without it, so a link that fails is passed over.
                programs.merge(g.programs) { mine, _ in mine }
                logos.merge(g.logos) { mine, _ in mine }
                // What's there from last time stays until all of the new one is in.
                if guideRead?.id != p.id {
                    guide = programs
                    guideLogos = logos
                }
            }
            guard p.id == currentId, !programs.isEmpty else { return }
            if whole || guideRead?.id != p.id {
                // A guide picked while this one was being read: its programmes stay, and the next reading has them.
                for key in (Prefs.shared.settings.guideOverrides[p.id] ?? [:]).keys where picked[key] == nil { programs[key] = guide[key] }
                guide = programs
                guideLogos = logos
                let at = nowMs()
                // A link that failed is tried again at the next start.
                guideRead = (p.id, whole ? at : 0, from)
                let pack = GuidePack(programs: programs, logos: logos, savedAt: whole ? at : 0, from: from)
                Task.detached(priority: .utility) { try? pack.encoded().write(to: file, options: .atomic) }
            }
            planRecordings()
        }
    }

    // MARK: Saving

    private func savePlaylists() {
        if let data = try? JSONEncoder().encode(playlists) {
            try? data.write(to: dir.appendingPathComponent("playlists.json"), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        }
    }
}

/// A playlist's saved copy on the phone. Everything here runs away from the screen.
struct Saved: Sendable {
    let dir: URL
    let id: String

    private var file: URL { dir.appendingPathComponent("\(id).tplist") }
    /// The copy as kept until Dec 25, 2026 (JSON, slow to read); turned into the new one the first time.
    private var old: URL { dir.appendingPathComponent("\(id).channels.json") }

    struct Opened: Sendable {
        var lists: PreparedList
        var epgUrl: String
        var serverTz: String
        var savedAt: Int64
        var extras: [String: PortalExtra]
    }

    private struct OldCopy: Codable {
        var channels: [Channel]
        var epgUrl: String
        var serverTz: String
        var savedAt: Int64
        var extras: [String: PortalExtra]?
    }

    var writtenAt: Double {
        ((try? FileManager.default.attributesOfItem(atPath: file.path))?[.modificationDate] as? Date)?.timeIntervalSince1970 ?? 0
    }

    private func pack() -> ChannelPack? {
        if let data = try? Data(contentsOf: file, options: .mappedIfSafe), let p = ChannelPack.decode(data) { return p }
        guard let data = try? Data(contentsOf: old), let c = try? JSONDecoder().decode(OldCopy.self, from: data) else { return nil }
        let extra = c.extras.flatMap { try? JSONEncoder().encode($0) } ?? Data()
        return ChannelPack(channels: c.channels, epgUrl: c.epgUrl, serverTz: c.serverTz, savedAt: c.savedAt, extra: extra)
    }

    private func extras(_ p: ChannelPack) -> [String: PortalExtra] {
        p.extra.isEmpty ? [:] : (try? JSONDecoder().decode([String: PortalExtra].self, from: p.extra)) ?? [:]
    }

    /// The channels as saved.
    func read() -> LoadedPlaylist? {
        guard let p = pack() else { return nil }
        return LoadedPlaylist(channels: p.channels, epgUrl: p.epgUrl, serverTz: p.serverTz, savedAt: p.savedAt, extras: extras(p))
    }

    /// The saved copy with its lists made. What tidying decided is kept with it, so names are read only the first time.
    func open(_ clean: Bool, _ merge: Bool, _ edits: [String: ChannelEdit], _ order: Arrangement) -> Opened? {
        guard var p = pack() else { return nil }
        let plan = p.clean == clean && p.merge == merge ? p.plan : nil
        let lists = PreparedList.make(p.channels, plan: plan, clean: clean, merge: merge, edits: edits, order: order)
        if plan == nil {
            p.channels = lists.raw
            p.plan = lists.plan
            p.clean = clean
            p.merge = merge
            write(p)
        }
        return Opened(lists: lists, epgUrl: p.epgUrl, serverTz: p.serverTz, savedAt: p.savedAt, extras: extras(p))
    }

    func save(_ got: LoadedPlaylist, _ lists: PreparedList?) {
        let extra = got.extras.isEmpty ? Data() : (try? JSONEncoder().encode(got.extras)) ?? Data()
        write(ChannelPack(channels: lists?.raw ?? got.channels, epgUrl: got.epgUrl, serverTz: got.serverTz, savedAt: got.savedAt,
                          extra: extra, plan: lists?.plan, clean: lists?.clean ?? false, merge: lists?.merge ?? false))
    }

    private func write(_ p: ChannelPack) {
        do {
            try p.encoded().write(to: file, options: .atomic)
            try? FileManager.default.removeItem(at: old)
        } catch {} // no room: the next start reads the old copy, or downloads again
    }

    func remove() {
        try? FileManager.default.removeItem(at: file)
        try? FileManager.default.removeItem(at: old)
    }
}

/// In the checks on GitHub ("-stallCheck YES"): what took long while the screen waited, written under the stalls.
enum Slow {
    @MainActor static var lines: [String] = []
    @MainActor static func measure<T>(_ label: String, _ work: () -> T) -> T {
        #if DEBUG
        let t0 = CFAbsoluteTimeGetCurrent()
        let out = work()
        let ms = Int((CFAbsoluteTimeGetCurrent() - t0) * 1000)
        if ms >= 20 { lines.append("\(label): \(ms) ms") }
        return out
        #else
        return work()
        #endif
    }
    @MainActor static func note(_ s: String) {
        #if DEBUG
        lines.append(s)
        #endif
    }
}

extension Library {
    /// The film a programme's name is, when the playlist has it.
    func film(called title: String) async -> Channel? {
        let films = items(.movie)
        return await Task.detached(priority: .userInitiated) { () -> Channel? in
            let wanted = TitleMatch.norm(title)
            guard wanted.count >= 3 else { return nil }
            // Reading every name closely takes long: only those with the same words in them.
            return films.first { ch in
                TitleMatch.norm(ch.name).contains(wanted) && TitleMatch.norm(Versions.title(ch.name).0) == wanted
            }
        }.value
    }
}

extension Library {
    /// What goes with a film: the others of its collection, then the best rated of its group, one copy of each.
    func alike(_ film: Channel) async -> [Channel] {
        let set: [Channel] = collection(with: film.id)?.films ?? []
        let group = groupItems(.movie, film.group)
        return await Task.detached(priority: .userInitiated) { Library.goingWith(film, set: set, group: group) }.value
    }

    nonisolated private static func goingWith(_ film: Channel, set: [Channel], group: [Channel]) -> [Channel] {
        var rated: [(Channel, Double)] = []
        for ch in group where !ch.isSeparator {
            let r: Double = Double(ch.rating.replacingOccurrences(of: ",", with: ".")) ?? 0
            rated.append((ch, r))
        }
        rated.sort { (a: (Channel, Double), b: (Channel, Double)) -> Bool in
            if a.1 != b.1 { return a.1 > b.1 }
            return a.0.added > b.0.added
        }
        var seen: Set<String> = [TitleMatch.norm(Versions.title(film.name).0)]
        var out: [Channel] = []
        for ch in set + rated.prefix(80).map(\.0) where ch.id != film.id {
            if seen.insert(TitleMatch.norm(Versions.title(ch.name).0)).inserted { out.append(ch) }
            if out.count == 15 { break }
        }
        return out
    }
}

extension SeriesInfo {
    /// Each episode knows its series (Continue watching, the show's learned intro, subtitles search).
    mutating func belong(to id: String) {
        for s in seasons.indices {
            for e in seasons[s].episodes.indices where seasons[s].episodes[e].seriesId.isEmpty { seasons[s].episodes[e].seriesId = id }
        }
    }
}

/// Tells work on another thread that nobody is waiting for it any more.
final class StopFlag: @unchecked Sendable {
    private let lock = NSLock()
    private var stopped = false
    var on: Bool { lock.lock(); defer { lock.unlock() }; return stopped }
    func set() { lock.lock(); stopped = true; lock.unlock() }
}
