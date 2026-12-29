import PlayerCore
import SwiftUI
import TipKit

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
    /// The page comes in steps as the app opens: the picture first, the shelves a frame later.
    @State private var step = 0
    @State private var rows = ForYouRows.shared

    var body: some View {
        NavigationStack(path: $path) {
            page
            .navigationDestination(for: Channel.self) { series in SeriesView(series: series, playing: $playing) }
            .navigationDestination(for: FilmLink.self) { f in FilmView(film: f.film, playing: $playing) }
            .navigationDestination(for: PersonLink.self) { p in PersonView(name: p.name, playing: $playing) }
            .navigationDestination(for: HomeAll.self) { all in ShelfList(kind: all.kind, shelf: all.shelf, playing: $playing) }
            .navigationDestination(for: GuideFor.self) { g in ScheduleView(channel: g.channel, playing: $playing) }
            .refreshable {
                if let p = library.current { library.open(p, refresh: true) }
            }
        }
        .environment(\.openGuide) { ch in path.append(GuideFor(channel: ch)) }
        .task(id: "\(library.currentId ?? "")|\(library.channels.count)|\(playing == nil)|\(prefs.activeProfile)") { await rows.update(library) }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
        #if DEBUG
        // "-demoSayLook YES": what each part of iOS says the look is, in Documents/look.txt.
        .task {
            guard UserDefaults.standard.bool(forKey: "demoSayLook") else { return }
            func word(_ t: UITraitCollection) -> String { [1: "light", 2: "dark"][t.userInterfaceStyle.rawValue] ?? "none" }
            var said: [String] = []
            for _ in 0..<8 {
                try? await Task.sleep(for: .seconds(2))
                let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
                let window = scene?.windows.first
                let bar = scene?.statusBarManager?.statusBarStyle.rawValue ?? -1
                said.append("Info.plist \(Bundle.main.object(forInfoDictionaryKey: "UIUserInterfaceStyle") ?? "-") · now \(word(.current)) · screen \(word(UIScreen.main.traitCollection))"
                    + " · scene \(scene.map { word($0.traitCollection) } ?? "-") · window \(window.map { word($0.traitCollection) } ?? "-") · clock \(bar)")
                try? said.joined(separator: "\n").write(to: URL.documentsDirectory.appendingPathComponent("look.txt"), atomically: true, encoding: .utf8)
            }
        }
        // "-demoLookAgain YES": Dark picked in Settings, then Automatic again.
        .task {
            guard UserDefaults.standard.bool(forKey: "demoLookAgain") else { return }
            try? await Task.sleep(for: .seconds(6))
            prefs.settings.themeMode = "dark"
            try? await Task.sleep(for: .seconds(4))
            prefs.settings.themeMode = "auto"
        }
        // "-demoPlayClose YES": a channel opened and closed again, for how the page looks after ("-demoPlayStay YES": left open).
        .task {
            let d = UserDefaults.standard
            guard d.bool(forKey: "demoPlayClose") || d.bool(forKey: "demoPlayStay") else { return }
            try? await Task.sleep(for: .seconds(6))
            playing = library.channels.first { $0.kind == .live }
            guard d.bool(forKey: "demoPlayClose") else { return }
            try? await Task.sleep(for: .seconds(6))
            playing = nil
        }
        #endif
    }

    private var page: some View {
        GeometryReader { g in
            let hero = heroItems
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 30) {
                    ZStack(alignment: .top) {
                        if hero.isEmpty {
                            Color.clear.frame(height: g.safeAreaInsets.top + 64)
                        } else {
                            NLHero(items: hero, playing: $playing, whole: step > 0)
                        }
                        NLTopBar(top: g.safeAreaInsets.top, overPicture: !hero.isEmpty) {
                            homeTitle(hero.isEmpty ? Color.primary : Color.white)
                        } trailing: {
                            GlassCircle { AccountButton() }
                        }
                    }
                    if step > 0 { shelves }
                }
                .padding(.bottom, 12)
            }
            .ignoresSafeArea(edges: .top)
            .task {
                guard step == 0 else { return }
                try? await Task.sleep(for: .milliseconds(20))
                step = 1
            }
        }
        .toolbar(.hidden, for: .navigationBar)
    }

    private var greeting: String? { prefs.settings.profilesOn || prefs.kidsActive ? "Hi, \(prefs.activeName)" : nil }

    /// What's new, films and series in turn, for the picture at the top.
    private var heroItems: [Channel] {
        #if DEBUG
        // Screenshots of the rows below: "-noHero YES".
        if UserDefaults.standard.bool(forKey: "noHero") { return [] }
        #endif
        let films = Array(library.newest(.movie).prefix(3))
        let series = Array(library.newest(.series).prefix(3))
        var out: [Channel] = []
        for i in 0..<max(films.count, series.count) {
            if i < films.count { out.append(films[i]) }
            if i < series.count { out.append(series[i]) }
        }
        return out
    }

    /// The greeting, or the playlist's name with a menu to change playlist (UHF's "Home ⌄").
    @ViewBuilder private func homeTitle(_ color: Color) -> some View {
        let title = greeting ?? (library.current?.name ?? "Home")
        if library.playlists.count > 1 && !prefs.kidsActive {
            Menu {
                ForEach(library.playlists) { p in
                    Button {
                        library.open(p)
                    } label: {
                        if p.id == library.currentId { Label(p.name, systemImage: "checkmark") } else { Text(p.name) }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Text(title)
                    Image(systemName: "chevron.down").font(.title3.weight(.bold))
                }
                .foregroundStyle(color)
            }
            .accessibilityLabel("\(title), change playlist")
        } else {
            Text(title)
        }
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
        if !kids { SubscriptionNote() }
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
                ForEach(going.prefix(20), id: \.0.id) { ch, w in UpNextCard(channel: ch, watch: w, playing: $playing) }
            }
        }
        if !kids, let b = rows.because {
            BecauseRow(watched: b.watched, titles: b.titles, playing: $playing)
        }
        if !kids, rows.popular.count >= 5 {
            TopTenRow(title: "Popular now", items: Array(rows.popular.prefix(10)), playing: $playing)
        }
        if !hour.isEmpty {
            HomeShelf(title: "For this hour") {
                ForEach(hour) { ch in LiveTile(channel: ch, playing: $playing) }
            }
        }
        if !kids {
            OnTVShelves(playing: $playing)
        }
        if !kids, let pid = library.currentId {
            ForEach(prefs.settings.pinnedGroups(pid), id: \.1) { kind, group in
                let items = library.openItems(kind, group)
                if !items.isEmpty {
                    HomeShelf(title: group, all: items.count > 12 ? HomeAll(kind: kind, shelf: .group(group)) : nil) {
                        ForEach(items.prefix(12)) { ch in
                            if kind == .live { LiveTile(channel: ch, playing: $playing) } else { PosterTile(channel: ch, playing: $playing) }
                        }
                    }
                }
            }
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
            if let loading = library.waiting {
                WaitingView(text: loading).padding(.top, 60)
            } else {
                ContentUnavailableView("Your Home fills up as you watch",
                                       systemImage: "house",
                                       description: Text("Favourites, what you were watching, the channels you usually watch at this hour and new films and series show here."))
                    .padding(.top, 40)
            }
        }
    }
}

/// "Because you watched …": the poster of what was watched, and what the playlist has that is most like it.
struct BecauseRow: View {
    let watched: Channel
    let titles: [Channel]
    @Binding var playing: Channel?

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 11) {
                Color.clear.frame(width: 34, height: 50)
                    .overlay { RemoteImage(url: watched.logo, points: 50) { DrawnPoster(name: watched.name) } }
                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 1) {
                    Text("Because you watched").font(.footnote).foregroundStyle(.secondary)
                    Text(Versions.title(watched.name).0).font(.title3.bold()).lineLimit(1)
                }
            }
            .padding(.horizontal, 16)
            .accessibilityElement(children: .combine)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(titles) { ch in PosterTile(channel: ch, playing: $playing) }
                }
                .padding(.horizontal, 16)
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
            Group {
                if let all {
                    // As in Apple's TV app: the row's name with a chevron opens all of it.
                    NavigationLink(value: all) {
                        HStack(spacing: 4) {
                            Text(title)
                            Image(systemName: "chevron.right").font(.title3.weight(.semibold)).foregroundStyle(.secondary)
                        }
                    }
                    .buttonStyle(.plain)
                } else {
                    Text(title)
                }
            }
            .font(.title3.bold())
            .padding(.horizontal)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) { content }
                    .padding(.horizontal)
            }
        }
    }
}

/// Opens a tile: a series' page, or the player.
struct TileButton<Face: View>: View {
    let channel: Channel
    @Binding var playing: Channel?
    /// A film opens its page (false: it plays straight away, as Continue watching does).
    var opensPage = true
    @ViewBuilder let label: Face
    @Environment(Library.self) private var library
    @Environment(\.openGuide) private var openGuide

    var body: some View {
        Group {
            if channel.kind == .series && channel.isSeriesFolder {
                NavigationLink(value: channel) { label }
            } else if channel.kind == .movie && opensPage {
                NavigationLink(value: FilmLink(film: channel)) { label }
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
                if !channel.isSeriesFolder { WatchedMenuItem(channel: channel) }
                DownloadMenuItem(channel: channel)
                VersionsMenu(channel: channel, playing: $playing)
                OtherAppsMenu(channel: channel)
            }
        }
    }
}

/// Watched or not, set by hand; something part-watched can also leave Continue watching without being called watched.
struct WatchedMenuItem: View {
    let channel: Channel
    @Environment(Library.self) private var library

    var body: some View {
        let w = library.watch(channel)
        if let w, !w.done {
            Button { library.setWatched(channel, false) } label: { Label("Remove from Continue Watching", systemImage: "xmark.circle") }
        }
        Button { library.setWatched(channel, w?.done != true) } label: {
            Label(w?.done == true ? "Mark as not watched" : "Mark as watched", systemImage: w?.done == true ? "circle" : "checkmark.circle")
        }
    }
}

/// A film or episode you were watching, wide as in Apple's TV app's "Up Next": its picture, its name, the time
/// left and how far in.
struct UpNextCard: View {
    let channel: Channel
    let watch: Watch
    @Binding var playing: Channel?

    var body: some View {
        TileButton(channel: channel, playing: $playing, opensPage: false) {
            VStack(alignment: .leading, spacing: 6) {
                ZStack(alignment: .bottomLeading) {
                    Color.clear
                        .frame(width: 260, height: 146)
                        .overlay {
                            RemoteImage(url: watch.image.isEmpty ? channel.logo : watch.image, points: 260) { DrawnPoster(name: "") }
                        }
                        .clipped()
                    LinearGradient(colors: [.clear, .black.opacity(0.7)], startPoint: .center, endPoint: .bottom)
                    VStack(alignment: .leading, spacing: 6) {
                        if let left = leftText { Text(left).font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.85)) }
                        ProgressView(value: watch.fraction).tint(.white)
                    }
                    .padding(10)
                }
                .frame(width: 260, height: 146)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                Text(channel.name)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                    .frame(width: 260, alignment: .leading)
            }
            .contentShape(Rectangle())
        }
        .accessibilityLabel(channel.name)
    }

    private var leftText: String? {
        let leftMs = max(watch.dur - watch.pos, 0)
        guard watch.dur > 0, leftMs > 0 else { return nil }
        let min = Int((Double(leftMs) / 60_000).rounded(.up))
        return min >= 60 ? "\(min / 60) h \(min % 60) min left" : "\(min) min left"
    }
}

/// A film or series: its poster, name and, part-watched, how far in.
struct PosterTile: View {
    let channel: Channel
    @Binding var playing: Channel?
    var watch: Watch? = nil
    /// As wide as its column in a grid (a group's films), instead of the shelves' fixed width.
    var fill = false
    /// The name under the poster (the Top 10 shows the poster alone).
    var named = true
    @Environment(Library.self) private var library

    var body: some View {
        let width: CGFloat = 120
        TileButton(channel: channel, playing: $playing) {
            VStack(alignment: .leading, spacing: 6) {
                ZStack(alignment: .bottom) {
                    Color.clear
                        .aspectRatio(116.0 / 172.0, contentMode: .fit)
                        .frame(width: fill ? nil : width)
                        .overlay {
                            RemoteImage(url: channel.logo, points: fill ? 160 : 180) { DrawnPoster(name: channel.name) }
                        }
                        .overlay(alignment: .topLeading) {
                            RatingBadge(rating: channel.rating)
                        }
                        .clipped()
                    if let w = watch ?? library.watch(channel), !w.done, channel.kind != .live {
                        ProgressView(value: w.fraction)
                            .tint(Theme.accent)
                            .padding(.horizontal, 8)
                            .padding(.bottom, 8)
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(.quaternary, lineWidth: 0.5))
                if named {
                    Text(channel.name)
                        .font(.footnote.weight(.medium))
                        .lineLimit(2)
                        .frame(width: fill ? nil : width, alignment: .leading)
                        .frame(maxWidth: fill ? .infinity : nil, alignment: .leading)
                }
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
            square
        }
        .accessibilityLabel(channel.name)
    }

    private var logo: String { channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo }

    /// A square of the channel's colour with its logo, its name and what's on (UHF's channel tiles).
    private var square: some View {
        VStack(alignment: .leading, spacing: 5) {
            ZStack {
                LinearGradient(colors: [Artwork.hue(channel.name).0, Artwork.hue(channel.name).1],
                               startPoint: .topLeading, endPoint: .bottomTrailing)
                RemoteImage(url: logo, points: 120, fit: true) {
                    Text(Artwork.initials(channel.name)).font(.system(size: 30, weight: .heavy, design: .rounded))
                        .foregroundStyle(.white)
                }
                .padding(18)
            }
            .frame(width: 108, height: 108)
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            Text(channel.name).font(.caption.weight(.semibold)).lineLimit(1)
            if let now = library.nowPlaying(channel) {
                Text(now.title).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                let len = Double(now.stop - now.start)
                ProgressView(value: len > 0 ? min(max(Double(nowMs() - now.start) / len, 0), 1) : 0)
                    .tint(Theme.accent)
            }
        }
        .frame(width: 108, alignment: .leading)
        .contentShape(Rectangle())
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
                Image(systemName: "gearshape").foregroundStyle(Color.primary)
            }
        }
        .accessibilityLabel("Settings")
        .popoverTip(SettingsTip(), arrowEdge: .top)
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
