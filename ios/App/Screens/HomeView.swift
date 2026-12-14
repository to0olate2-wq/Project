import PlayerCore
import SwiftUI

/// The viewings "For this hour" learns from (Habits), kept on this iPhone only.
@MainActor
enum HabitBook {
    private static var file: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        return base.appendingPathComponent("ThePlayer/habits.json")
    }

    private static var cached: [Habits.Seen]?

    static var seen: [Habits.Seen] {
        if let c = cached { return c }
        #if DEBUG
        if DemoData.on { cached = DemoData.habits(); return cached! }
        #endif
        let list = (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode([Habits.Seen].self, from: $0) } ?? []
        cached = list
        return list
    }

    /// A live channel watched for two minutes.
    static func record(_ ch: Channel, scope: String) {
        let list = Habits.record(seen, key: scope, id: ch.id, now: nowMs())
        cached = list
        #if DEBUG
        if DemoData.on { return }
        #endif
        if let data = try? JSONEncoder().encode(list) { try? data.write(to: file, options: .atomic) }
    }

    /// Everything learned goes (Settings → "Forget what I usually watch").
    static func forget() {
        cached = []
        try? FileManager.default.removeItem(at: file)
    }
}

extension Library {
    /// The live channels usually watched around now, best first.
    func forThisHour() -> [Channel] {
        guard let key = scope else { return [] }
        return Habits.forNow(HabitBook.seen, key: key, now: nowMs()).compactMap { channel(id: $0) }.filter { $0.kind == .live && isShown($0) }
    }
}

/// A shelf on Home that opens in full.
struct HomeAll: Hashable {
    let kind: Kind
    let shelf: Shelf
}

/// Home: Ramadan, Continue watching, the channels usually watched at this hour, favourites and what's new, in
/// shelves to swipe through, as on Android's Home.
struct HomeView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var playing: Channel?
    @State private var path = NavigationPath()

    var body: some View {
        NavigationStack(path: $path) {
            let hero = heroItems
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 28) {
                    if !hero.isEmpty { HomeHero(items: hero, playing: $playing) }
                    shelves
                }
                .padding(.bottom, 12)
                .padding(.top, hero.isEmpty ? 12 : 0)
            }
            .ignoresSafeArea(edges: hero.isEmpty ? [] : .top)
            .brandPage()
            .navigationTitle(hero.isEmpty ? (prefs.settings.profilesOn || prefs.kidsActive ? "Hi, \(prefs.activeName)" : "Home") : "")
            .navigationBarTitleDisplayMode(hero.isEmpty ? .large : .inline)
            .toolbarBackground(hero.isEmpty ? .automatic : .hidden, for: .navigationBar)
            .toolbar {
                if AddonStore.enabled && !prefs.kidsActive && !prefs.settings.addons.isEmpty {
                    ToolbarItem(placement: .topBarLeading) {
                        Button { prefs.addonsOpen = true } label: { Image(systemName: "puzzlepiece.extension") }
                            .accessibilityLabel("Add-ons")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) { AccountButton() }
            }
            .navigationDestination(for: Channel.self) { series in SeriesView(series: series, playing: $playing) }
            .navigationDestination(for: HomeAll.self) { all in ShelfList(kind: all.kind, shelf: all.shelf, playing: $playing) }
            .navigationDestination(for: GuideFor.self) { g in ScheduleView(channel: g.channel, playing: $playing) }
            .refreshable {
                if let p = library.current { library.open(p, refresh: true) }
            }
        }
        .environment(\.openGuide) { ch in path.append(GuideFor(channel: ch)) }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
    }

    /// The top of Home: the newest films and series with a picture (those without after), a few of each.
    private var heroItems: [(Channel, String)] {
        if prefs.kidsActive { return [] }
        let films = library.newest(.movie).sorted { !$0.logo.isEmpty && $1.logo.isEmpty }.prefix(3).map { ($0, "New film") }
        let series = library.newest(.series).sorted { !$0.logo.isEmpty && $1.logo.isEmpty }.prefix(3).map { ($0, "New series") }
        var out: [(Channel, String)] = []
        for i in 0..<max(films.count, series.count) {
            if i < films.count { out.append(films[i]) }
            if i < series.count { out.append(series[i]) }
        }
        return out
    }

    @ViewBuilder private var shelves: some View {
        let kids = prefs.kidsActive
        let ramadan = kids ? nil : RamadanNow.phase()
        let ramadanTitles: [Channel] = ramadan.map { r in r.1.isEid ? [] : RamadanNow.titles(library, r.0).0 } ?? []
        let going = library.continueWatching().filter { $0.0.kind != .live }
        let hour = library.forThisHour()
        let favLive = library.favorites(.live)
        let recentLive = library.recents(.live)
        let newFilms = library.newest(.movie)
        let newSeries = library.newest(.series)
        let favVod = library.favorites(.movie) + library.favorites(.series)

        if let error = library.error {
            Label(error, systemImage: "exclamationmark.triangle")
                .foregroundStyle(.orange)
                .padding(.horizontal)
        }
        if ramadan != nil {
            RamadanCard()
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.secondary.opacity(0.15), in: RoundedRectangle(cornerRadius: 16))
                .padding(.horizontal)
        }
        if !ramadanTitles.isEmpty {
            HomeShelf(title: ramadanTitles.first?.kind == .movie ? "Ramadan films" : "Ramadan series") {
                ForEach(ramadanTitles) { ch in PosterTile(channel: ch, playing: $playing) }
            }
        }
        if !going.isEmpty {
            HomeShelf(title: "Continue watching") {
                ForEach(going.prefix(20), id: \.0.id) { ch, w in PosterTile(channel: ch, playing: $playing, watch: w) }
            }
        }
        if !hour.isEmpty {
            HomeShelf(title: "For this hour") {
                ForEach(hour) { ch in LiveTile(channel: ch, playing: $playing) }
            }
        }
        if !kids {
            OnTVShelves(playing: $playing)
        }
        if !favLive.isEmpty {
            HomeShelf(title: "Favourite channels", all: favLive.count > 8 ? HomeAll(kind: .live, shelf: .favorites) : nil) {
                ForEach(favLive.prefix(12)) { ch in LiveTile(channel: ch, playing: $playing) }
            }
        }
        if !recentLive.isEmpty {
            HomeShelf(title: "Recently watched", all: recentLive.count > 8 ? HomeAll(kind: .live, shelf: .recent) : nil) {
                ForEach(recentLive.prefix(12)) { ch in LiveTile(channel: ch, playing: $playing) }
            }
        }
        if !newFilms.isEmpty {
            HomeShelf(title: "New films") {
                ForEach(newFilms) { ch in PosterTile(channel: ch, playing: $playing) }
            }
        }
        if !newSeries.isEmpty {
            HomeShelf(title: "New series") {
                ForEach(newSeries) { ch in PosterTile(channel: ch, playing: $playing) }
            }
        }
        if !favVod.isEmpty {
            HomeShelf(title: "Favourite films & series") {
                ForEach(favVod) { ch in PosterTile(channel: ch, playing: $playing) }
            }
        }
        if going.isEmpty && hour.isEmpty && favLive.isEmpty && recentLive.isEmpty && newFilms.isEmpty && newSeries.isEmpty
            && favVod.isEmpty && ramadan == nil {
            if let loading = library.loading {
                ProgressView(loading).frame(maxWidth: .infinity).padding(.top, 80)
            } else {
                ContentUnavailableView("Your Home fills up as you watch",
                                       systemImage: "house",
                                       description: Text("Favourites, what you were watching, the channels you usually watch at this hour and new films and series show here."))
                    .padding(.top, 40)
            }
        }
    }
}

/// A titled row of tiles that swipes sideways.
struct HomeShelf<Content: View>: View {
    let title: String
    var all: HomeAll? = nil
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).brandHeading(21, relativeTo: .title3)
                Spacer()
                if let all {
                    NavigationLink(value: all) {
                        HStack(spacing: 3) { Text("See all"); Image(systemName: "arrow.right") }
                    }
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(.secondary)
                }
            }
            .padding(.horizontal)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) { content }
                    .padding(.horizontal)
            }
        }
    }
}

/// Opens a tile: a series' page, or the player.
private struct TileButton<Face: View>: View {
    let channel: Channel
    @Binding var playing: Channel?
    @ViewBuilder let label: Face
    @Environment(Library.self) private var library
    @Environment(\.openGuide) private var openGuide

    var body: some View {
        Group {
            if channel.kind == .series && channel.isSeriesFolder {
                NavigationLink(value: channel) { label }
            } else {
                Button { playing = DownloadCenter.shared.playable(channel) } label: { label }
            }
        }
        .buttonStyle(.plain)
        .contextMenu {
            let fav = library.isFavorite(channel)
            Button { library.toggleFavorite(channel) } label: {
                Label(fav ? "Remove from Favourites" : "Add to Favourites", systemImage: fav ? "star.slash" : "star")
            }
            if channel.kind == .live {
                Button { openGuide(channel) } label: { Label("TV guide", systemImage: "list.bullet.rectangle") }
            } else {
                DownloadMenuItem(channel: channel)
                VersionsMenu(channel: channel, playing: $playing)
            }
        }
    }
}

/// A film or series: its poster, name and, part-watched, how far in.
struct PosterTile: View {
    let channel: Channel
    @Binding var playing: Channel?
    var watch: Watch? = nil
    /// As wide as its column in a grid (a group's films), instead of the shelves' fixed width.
    var fill = false
    @Environment(Library.self) private var library

    var body: some View {
        TileButton(channel: channel, playing: $playing) {
            VStack(alignment: .leading, spacing: 6) {
                ZStack(alignment: .bottom) {
                    Color.clear
                        .aspectRatio(116.0 / 172.0, contentMode: .fit)
                        .frame(width: fill ? nil : 116)
                        .overlay {
                            RemoteImage(url: channel.logo, points: fill ? 160 : 172) { DrawnPoster(name: channel.name) }
                        }
                        .clipped()
                    if let w = watch ?? library.watch(channel), !w.done, channel.kind != .live {
                        ProgressView(value: w.fraction)
                            .tint(Theme.accent)
                            .padding(.horizontal, 8)
                            .padding(.bottom, 8)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(.white.opacity(0.08), lineWidth: 0.5))
                Text(channel.name)
                    .font(.footnote)
                    .lineLimit(2)
                    .frame(width: fill ? nil : 116, alignment: .leading)
                    .frame(maxWidth: fill ? .infinity : nil, alignment: .leading)
            }
            .contentShape(Rectangle())
        }
        .accessibilityLabel(channel.name)
    }
}

/// A live channel: its logo, name and what's on now.
struct LiveTile: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        TileButton(channel: channel, playing: $playing) {
            VStack(alignment: .leading, spacing: 6) {
                RemoteImage(url: channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo, points: 140, fit: true) {
                    DrawnLogo(name: channel.name).frame(width: 52, height: 52)
                }
                .padding(14)
                .frame(width: 164, height: 92)
                .background(Palette.current.ink3, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                Text(channel.name).font(.footnote.weight(.semibold)).lineLimit(1)
                if let now = library.nowPlaying(channel) {
                    Text(now.title).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    let len = Double(now.stop - now.start)
                    ProgressView(value: len > 0 ? min(max(Double(nowMs() - now.start) / len, 0), 1) : 0)
                        .tint(Theme.accent)
                }
            }
            .frame(width: 164, alignment: .leading)
            .contentShape(Rectangle())
        }
        .accessibilityLabel(channel.name)
    }
}

/// The button at the top right of each tab that opens Settings; with profiles, it shows who is watching.
struct AccountButton: View {
    @Environment(Prefs.self) private var prefs

    var body: some View {
        Button { prefs.settingsOpen = true } label: {
            if prefs.kidsActive {
                KidsBadge(size: 30)
            } else if prefs.settings.profilesOn {
                ProfileBadge(avatar: Avatars.all(prefs.settings)[prefs.activeProfile] ?? Avatars.of(prefs.activeProfile), size: 30)
            } else {
                Image(systemName: "gearshape")
            }
        }
        .accessibilityLabel("Settings")
        .guideAnchor("settings")
    }
}

/// Matches and races today, and films on TV now, from the TV guide (as Android's sports hub and "Films on now").
/// Worked out away from the screen, again every few minutes and when the guide changes.
private struct OnTVShelves: View {
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var sports: [OnNow] = []
    @State private var films: [OnNow] = []

    var body: some View {
        TimelineView(.periodic(from: .now, by: 300)) { t in
            VStack(alignment: .leading, spacing: 28) {
                if !sports.isEmpty {
                    HomeShelf(title: "Sports today") {
                        ForEach(sports) { m in OnTVTile(item: m, sports: true, playing: $playing) }
                    }
                }
                if !films.isEmpty {
                    HomeShelf(title: "Films on TV now") {
                        ForEach(films) { m in OnTVTile(item: m, sports: false, playing: $playing) }
                    }
                }
            }
            .task(id: "\(library.currentId ?? "")|\(library.guide.count)|\(library.items(.live).count)|\(Int(t.date.timeIntervalSince1970 / 300))") {
                let live = library.items(.live)
                let guide = library.guide
                let now = nowMs()
                let found = await Task.detached(priority: .utility) {
                    (Sports.find(live, guide, now: now, limit: 20), FilmsOnNow.find(live, guide, now: now, limit: 20))
                }.value
                sports = found.0
                films = found.1
            }
        }
    }
}

/// A match or a film on TV: what it is, when, and where; tapping plays the first channel showing it.
private struct OnTVTile: View {
    let item: OnNow
    let sports: Bool
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let now = nowMs()
        let live = item.live(now)
        Button {
            if let ch = item.channels.first { playing = ch }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 6) {
                    if live && sports {
                        Text("LIVE").font(.caption2.weight(.bold)).padding(.horizontal, 6).padding(.vertical, 2)
                            .background(Color.red, in: Capsule()).foregroundStyle(.white)
                    }
                    Text(when(now, live: live)).font(.caption.weight(.medium)).foregroundStyle(.secondary)
                }
                Text(item.title).font(.subheadline.weight(.semibold)).lineLimit(2).multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Text(item.channels.map(\.name).prefix(2).joined(separator: ", ")
                     + (item.channels.count > 2 ? " +\(item.channels.count - 2)" : ""))
                    .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                if live {
                    let len = Double(item.stop - item.start)
                    ProgressView(value: len > 0 ? min(max(Double(now - item.start) / len, 0), 1) : 0).tint(Theme.accent)
                }
            }
            .padding(12)
            .frame(width: 220, height: 128, alignment: .topLeading)
            .background(.quaternary, in: RoundedRectangle(cornerRadius: 12))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu {
            ForEach(item.channels) { ch in
                Button { playing = ch } label: { Label("Watch on \(ch.name)", systemImage: "play") }
            }
        }
        .accessibilityLabel("\(item.title), \(when(now, live: live))")
    }

    private func when(_ now: Int64, live: Bool) -> String {
        if live {
            let left = max(0, (item.stop - now) / 60_000)
            return sports ? "Ends in \(Self.span(left))" : "\(Self.span(left)) left"
        }
        let f = DateFormatter()
        f.timeStyle = .short
        f.dateStyle = .none
        return "At " + f.string(from: Date(timeIntervalSince1970: Double(item.start) / 1000))
    }

    private static func span(_ m: Int64) -> String { m >= 60 ? "\(m / 60) h \(m % 60) min" : "\(m) min" }
}
