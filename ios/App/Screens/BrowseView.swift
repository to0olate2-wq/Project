import PlayerCore
import UIKit
import SwiftUI
import TipKit

/// One tab: the groups of live channels, films or series, and a search over them.
struct BrowseView: View {
    let kind: Kind
    let title: String
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var search = ""
    @State private var playing: Channel?
    @State private var path = NavigationPath()
    @State private var openedAtStart = false
    /// A locked group waiting for the PIN.
    @State private var askingPin: String?
    /// Arrange groups is open.
    @State private var arranging: ArrangeAsk?
    /// What can I finish? The minutes picked.
    @State private var finishIn: Int?
    /// Films and Series' own search field is open (the new look has no title bar to hold it).
    @State private var searching = false
    @FocusState private var searchFocused: Bool
    /// The Live TV group picked in the chips ("★" for Favourites).
    @AppStorage("liveGroup") private var liveGroup = ""
    /// Channels that didn't work are shown too.
    @State private var showDead = false
    /// Every Live TV group is open to pick from.
    @State private var pickingGroup = false

    var body: some View {
        NavigationStack(path: $path) {
            page
                .navigationTitle(title)
                .toolbar {
                    if kind != .live && !library.continueWatching(kind).isEmpty {
                        ToolbarItem(placement: .topBarLeading) {
                            Menu {
                                Section("What can I finish in…") {
                                    ForEach([20, 30, 45, 60, 90, 120], id: \.self) { m in
                                        Button(m < 60 ? "\(m) minutes" : (m % 60 == 0 ? "\(m / 60) h" : "1 h 30 min")) { finishIn = m }
                                    }
                                }
                            } label: { Image(systemName: "timer") }
                            .accessibilityLabel("What can I finish?")
                        }
                    }
                    ToolbarItem(placement: .topBarTrailing) { AccountButton() }
                }
                .sheet(item: Binding(get: { finishIn.map(FinishAsk.init) }, set: { finishIn = $0?.minutes })) { ask in
                    FinishView(kind: kind, minutes: ask.minutes, playing: $playing)
                }
                .navigationDestination(for: String.self) { group in
                    ChannelList(kind: kind, group: group, playing: $playing)
                }
                .navigationDestination(for: GuideFor.self) { g in
                    ScheduleView(channel: g.channel, playing: $playing)
                }
                .navigationDestination(for: Shelf.self) { shelf in
                    ShelfList(kind: kind, shelf: shelf, playing: $playing)
                }
                .navigationDestination(for: Channel.self) { series in
                    SeriesView(series: series, playing: $playing)
                }
                .navigationDestination(for: DownloadsLink.self) { _ in DownloadsView() }
                .navigationDestination(for: RecordingsLink.self) { _ in RecordingsView() }
                .navigationDestination(for: GuideGridLink.self) { g in GuideGridView(group: g.group, playing: $playing) }
                .navigationDestination(for: FilmLink.self) { f in FilmView(film: f.film, playing: $playing) }
                .navigationDestination(for: PersonLink.self) { p in PersonView(name: p.name, playing: $playing) }
                .navigationDestination(for: AllGroupsLink.self) { _ in
                    List { ForEach(library.groups(kind), id: \.self) { g in groupRow(g) } }
                        .navigationTitle("All groups")
                        .navigationBarTitleDisplayMode(.inline)
                }
                .searchable(text: $search, placement: kind == .live ? .navigationBarDrawer(displayMode: .always) : .automatic,
                            prompt: kind == .live ? "Search channels" : "Search \(title.lowercased())")
                .refreshable {
                    if let p = library.current { library.open(p, refresh: true) }
                }
        }
        .environment(\.openGuide) { ch in path.append(GuideFor(channel: ch)) }
        .onChange(of: library.wantedSeries, initial: true) { _, id in
            // A "new episode" notification was tapped: open that series.
            guard kind == .series, let id,
                  let show = library.items(.series).first(where: { $0.seriesId == id }) else { return }
            library.wantedSeries = nil
            path = NavigationPath()
            path.append(show)
        }
        .fullScreenCover(item: $playing) { ch in
            PlayerScreen(channel: ch)
        }
        .sheet(item: $arranging) { ask in ArrangeView(kind: kind, group: ask.group) }
        .sheet(isPresented: $pickingGroup) { GroupPicker(current: chosenLive) { chooseLive($0) } }
        .sheet(item: Binding(get: { askingPin.map { PinAsk(group: $0) } }, set: { askingPin = $0?.group })) { ask in
            PinEntry(title: "Enter the PIN", message: "\(ask.group) is locked.") {
                prefs.unlocked = true
                path.append(ask.group)
            }
        }
        .onAppear {
            // The screenshots open a group with the launch argument "-openGroup".
            if !openedAtStart, kind == .live, let g = UserDefaults.standard.string(forKey: "openGroup") {
                path.append(g)
            }
            if !openedAtStart, kind == .live, let name = UserDefaults.standard.string(forKey: "openGuide"),
               let ch = library.items(.live).first(where: { $0.name == name }) {
                path.append(GuideFor(channel: ch))
            }
            if !openedAtStart, kind == .live, UserDefaults.standard.bool(forKey: "openRecordings") {
                path.append(RecordingsLink())
            }
            // "-demoMulti 3": the player with three pictures at once.
            if !openedAtStart, kind == .live, UserDefaults.standard.integer(forKey: "demoMulti") > 1,
               let ch = library.items(.live).first(where: { $0.group == "UK | General" }) {
                library.requested = ch
            }
            // "-playLive YES": one channel in the player, with its buttons (cast, record, sleep).
            if !openedAtStart, kind == .live, UserDefaults.standard.bool(forKey: "playLive"),
               let ch = library.items(.live).first(where: { $0.group == "UK | General" }) {
                library.requested = ch
            }
            // "-openSeries <name>": that series' page ("-demoFollow YES" follows it first).
            if !openedAtStart, kind == .series, let name = UserDefaults.standard.string(forKey: "openSeries"),
               let show = library.items(.series).first(where: { $0.name == name }) {
                if UserDefaults.standard.bool(forKey: "demoFollow") { FollowCenter.follow(show, episodes: 6, library) }
                path.append(show)
            }
            if !openedAtStart, kind == .movie, UserDefaults.standard.bool(forKey: "openDownloads") {
                path.append(DownloadsLink())
            }
            if !openedAtStart, kind == .live, UserDefaults.standard.bool(forKey: "openGroupPicker") {
                pickingGroup = true
            }
            if !openedAtStart, kind == .live, UserDefaults.standard.bool(forKey: "openArrange") {
                arranging = ArrangeAsk(group: nil)
            }
            if !openedAtStart, kind == .live, UserDefaults.standard.string(forKey: "openShelf") == "favorites" {
                path.append(Shelf.favorites)
            }
            if !openedAtStart, kind == .movie, let who = UserDefaults.standard.string(forKey: "openPerson") {
                path.append(PersonLink(name: who))
            }
            if !openedAtStart, kind == .movie, let g = UserDefaults.standard.string(forKey: "openVodGroup") {
                path.append(g)
            }
            if !openedAtStart, kind == .movie, UserDefaults.standard.bool(forKey: "openFilm"),
               let film = library.newest(.movie, limit: 1).first {
                path.append(FilmLink(film: film))
            }
            if !openedAtStart, kind == .live, UserDefaults.standard.string(forKey: "openShelf") == "guide" {
                path.append(GuideGridLink(group: ""))
            }
            openedAtStart = true
        }
    }

    // MARK: The new look

    @ViewBuilder private var page: some View {
        if NewLook.on && kind == .live && search.isBlank {
            switch LiveLayout.picked {
            case "rails": LiveRails(ctx: liveContext, playing: $playing)
            case "guide": LivePreviewList(ctx: liveContext, playing: $playing)
            case "grid": LiveWall(ctx: liveContext, playing: $playing)
            case "stage":
                if searching { searchPage } else { LiveStage(ctx: liveContext, playing: $playing) { searching = true } }
            default: liveCards
            }
        } else if NewLook.on && kind == .live && searching {
            searchPage
        } else if NewLook.on && kind != .live {
            if searching {
                searchPage
            } else {
                vodPage
            }
        } else {
            content
        }
    }

    /// The new look's own search field and what it finds (its pages have no title bar to hold one).
    private var searchPage: some View {
                VStack(spacing: 0) {
                    HStack(spacing: 10) {
                        HStack(spacing: 6) {
                            Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                            TextField("Search \(title.lowercased())", text: $search)
                                .focused($searchFocused)
                                .submitLabel(.search)
                                .autocorrectionDisabled()
                        }
                        .padding(.horizontal, 12).padding(.vertical, 10)
                        .background(NewLook.chip, in: Capsule())
                        Button("Cancel") { search = ""; searching = false }
                    }
                    .padding(.horizontal, 16).padding(.vertical, 8)
                    if search.isBlank {
                        ContentUnavailableView("Search \(title.lowercased())", systemImage: "magnifyingglass",
                                               description: Text("Arabic and English both work."))
                    } else {
                        content
                    }
                }
                .toolbar(.hidden, for: .navigationBar)
                .onAppear { searchFocused = true }
    }

    /// Films or Series as a place to browse: a big picture of something new, what's left to finish, the Top 10,
    /// your lists, the groups as picture tiles, a row for each group, then every group.
    private var vodPage: some View {
        GeometryReader { g in
            let groups = library.groups(kind)
            let kids = prefs.kidsActive
            let hero = noHero ? [] : Array(library.newest(kind, limit: 20).prefix(6))
            let going = library.continueWatching(kind)
            let top = kids ? [] : library.topTen(kind)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 28) {
                    ZStack(alignment: .top) {
                        if hero.isEmpty {
                            Color.clear.frame(height: g.safeAreaInsets.top + 64)
                        } else {
                            NLHero(items: hero, playing: $playing)
                        }
                        NLTopBar(top: g.safeAreaInsets.top, overPicture: !hero.isEmpty) {
                            Text(title)
                        } trailing: {
                            Button { searching = true } label: { GlassCircle { Image(systemName: "magnifyingglass") } }
                                .accessibilityLabel("Search \(title.lowercased())")
                            if !going.isEmpty {
                                Menu {
                                    Section("What can I finish in…") {
                                        ForEach([20, 30, 45, 60, 90, 120], id: \.self) { m in
                                            Button(m < 60 ? "\(m) minutes" : (m % 60 == 0 ? "\(m / 60) h" : "1 h 30 min")) { finishIn = m }
                                        }
                                    }
                                } label: { GlassCircle { Image(systemName: "timer") } }
                                .accessibilityLabel("What can I finish?")
                            }
                            GlassCircle { AccountButton() }
                        }
                    }
                    if let error = library.error {
                        Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.orange).padding(.horizontal)
                    }
                    TipSlot(tip: PosterTip()).padding(.horizontal)
                    if !going.isEmpty {
                        NLShelf(title: "Continue watching", all: going.count > 3 ? Shelf.continuing : nil) {
                            ForEach(going.prefix(20), id: \.0.id) { ch, w in UpNextCard(channel: ch, watch: w, playing: $playing) }
                        }
                    }
                    if !top.isEmpty { TopTenRow(items: top, playing: $playing) }
                    vodPills
                    if groups.count > 1 {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Browse").font(.title3.bold()).padding(.horizontal, 16)
                            ScrollView(.horizontal, showsIndicators: false) {
                                LazyHGrid(rows: [GridItem(.fixed(96), spacing: 12), GridItem(.fixed(96))], spacing: 12) {
                                    ForEach(groups.prefix(20), id: \.self) { grp in groupTile(grp) }
                                }
                                .padding(.horizontal, 16)
                            }
                        }
                    }
                    ForEach(groups.filter { !(library.isLocked($0) && !prefs.unlocked) }.prefix(6), id: \.self) { grp in
                        let items = Array(library.groupItems(kind, grp).prefix(15))
                        if !items.isEmpty {
                            VStack(alignment: .leading, spacing: 12) {
                                Button { path.append(grp) } label: {
                                    HStack(spacing: 4) {
                                        Text(grp).font(.title3.bold()).lineLimit(1)
                                        Image(systemName: "chevron.right").font(.subheadline.weight(.bold)).foregroundStyle(.secondary)
                                    }
                                }
                                .buttonStyle(.plain)
                                .padding(.horizontal, 16)
                                ScrollView(.horizontal, showsIndicators: false) {
                                    LazyHStack(alignment: .top, spacing: 12) {
                                        ForEach(items) { ch in PosterTile(channel: ch, playing: $playing) }
                                    }
                                    .padding(.horizontal, 16)
                                }
                            }
                        }
                    }
                    if !groups.isEmpty {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("All groups").font(.title3.bold()).padding(.horizontal, 16)
                            // The first twelve here, every one on its own page: a provider's hundreds of groups
                            // drawn on the page made its first opening wait (Dec 25, 120,000 titles).
                            let firstFew = Array(groups.prefix(12))
                            VStack(spacing: 0) {
                                ForEach(firstFew, id: \.self) { grp in
                                    allGroupsLine(grp)
                                    if grp != firstFew.last || groups.count > firstFew.count { Divider().padding(.leading, 16) }
                                }
                                if groups.count > firstFew.count {
                                    Button { path.append(AllGroupsLink()) } label: {
                                        HStack {
                                            Text("See all \(groups.count) groups").foregroundStyle(Theme.accent)
                                            Spacer()
                                            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                                        }
                                        .padding(.horizontal, 16).padding(.vertical, 13)
                                        .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .background(NewLook.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .padding(.horizontal, 16)
                        }
                    }
                }
                .padding(.bottom, 24)
            }
            .ignoresSafeArea(edges: .top)
            .overlay {
                if groups.isEmpty {
                    if let loading = library.loading {
                        ProgressView(loading)
                    } else {
                        ContentUnavailableView("Nothing here", systemImage: "tray",
                                               description: Text("This playlist has no \(title.lowercased())."))
                    }
                }
            }
            .refreshable {
                if let p = library.current { library.open(p, refresh: true) }
            }
        }
        .toolbar(.hidden, for: .navigationBar)
    }

    /// The screenshots' "-nlNoHero": Films without the picture at the top, to show what's under it.
    private var noHero: Bool {
        #if DEBUG
        UserDefaults.standard.bool(forKey: "nlNoHero")
        #else
        false
        #endif
    }

    /// The tab's own lists as pills: Ramadan, Collections, Favourites, Following, Recently watched, Downloads.
    @ViewBuilder private var vodPills: some View {
        let kids = prefs.kidsActive
        let ramadan = kids ? nil : RamadanNow.phase()
        let ramadanCount: Int = {
            guard let r = ramadan, !r.1.isEid else { return 0 }
            let t = RamadanNow.titles(library, r.0).0
            return t.first?.kind == kind ? t.count : 0
        }()
        let collections = kind == .movie && !kids ? library.collections().count : 0
        let favs = library.favorites(kind).count
        let following = kind == .series ? library.followedShows().count : 0
        let recent = library.recents(kind).count
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                if ramadanCount > 0 { pill(Shelf.ramadan, "Ramadan", "moon.stars.fill", .teal, ramadanCount) }
                if collections > 0 { pill(Shelf.collections, "Collections", "square.stack.fill", .orange, collections) }
                if favs > 0 { pill(Shelf.favorites, "Favourites", "star.fill", .yellow, favs) }
                if following > 0 { pill(Shelf.following, "Following", "bell.fill", .red, following) }
                if recent > 0 { pill(Shelf.recent, "Recently watched", "clock.fill", .blue, recent) }
                if hasDownloads {
                    Button { path.append(DownloadsLink()) } label: {
                        ListPill(title: "Downloads", symbol: "arrow.down.circle.fill", color: .blue, count: "\(DownloadCenter.shared.items.count)")
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
        }
    }

    private func pill(_ shelf: Shelf, _ title: String, _ symbol: String, _ color: Color, _ count: Int) -> some View {
        Button { path.append(shelf) } label: { ListPill(title: title, symbol: symbol, color: color, count: "\(count)") }
            .buttonStyle(.plain)
    }

    /// A group as a picture tile; a locked one asks for the PIN first.
    @ViewBuilder private func groupTile(_ g: String) -> some View {
        let locked = library.isLocked(g) && !prefs.unlocked
        Button {
            if locked { askingPin = g } else { path.append(g) }
        } label: {
            GroupTile(kind: kind, group: g, locked: locked)
        }
        .buttonStyle(.plain)
        .contextMenu { if !prefs.kidsActive { groupMenu(g) } }
    }

    /// One line of "All groups": its name and size; a locked one asks for the PIN first.
    private func allGroupsLine(_ g: String) -> some View {
        let locked = library.isLocked(g) && !prefs.unlocked
        return Button {
            if locked { askingPin = g } else { path.append(g) }
        } label: {
            HStack {
                Text(g).foregroundStyle(.primary).lineLimit(1)
                if locked { Image(systemName: "lock.fill").font(.caption).foregroundStyle(.secondary) }
                Spacer()
                if !locked { Text("\(count(g))").foregroundStyle(.secondary).monospacedDigit() }
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .padding(.horizontal, 16).padding(.vertical, 13)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu { if !prefs.kidsActive { groupMenu(g) } }
    }

    /// The Live TV group picked ("★" for Favourites): the last one picked while it is still there and open.
    private var chosenLive: String {
        let favs = library.favorites(.live)
        if liveGroup == "★" && !favs.isEmpty { return "★" }
        let groups = library.groups(.live)
        if groups.contains(liveGroup) && !(library.isLocked(liveGroup) && !prefs.unlocked) { return liveGroup }
        if !favs.isEmpty { return "★" }
        return groups.first { !(library.isLocked($0) && !prefs.unlocked) } ?? ""
    }

    private var liveContext: LiveContext {
        let chosen = chosenLive
        let all = chosen == "★" ? library.favorites(.live) : library.groupItems(.live, chosen)
        let dead = showDead ? [] : library.deadNow()
        let list = dead.isEmpty ? all : all.filter { !dead.contains($0.id) }
        return LiveContext(chosen: chosen, title: chosen == "★" ? "Favourites" : chosen, list: list,
                           pick: { chooseLive($0) }, openPicker: { pickingGroup = true })
    }

    /// A group picked: a locked one asks for the PIN first; it joins the ones used lately.
    private func chooseLive(_ g: String) {
        if g != "★" && library.isLocked(g) && !prefs.unlocked { askingPin = g; return }
        liveGroup = g
        LiveGroups.used(g)
    }

    /// Live TV: the groups as chips, the channel last watched in a big card, quick links, then the channels as
    /// cards with what's on and what's next (iMPlayer).
    private var liveCards: some View {
        let groups = library.groups(.live)
        let favs = library.favorites(.live)
        let open = groups.filter { !(library.isLocked($0) && !prefs.unlocked) }
        let chosen: String = {
            if liveGroup == "★" && !favs.isEmpty { return "★" }
            if open.contains(liveGroup) { return liveGroup }
            return favs.isEmpty ? (open.first ?? "") : "★"
        }()
        let all = chosen == "★" ? favs : library.groupItems(.live, chosen)
        let dead = showDead ? [] : library.deadNow()
        let list = dead.isEmpty ? all : all.filter { !dead.contains($0.id) }
        let hidden = all.count - list.count
        let last = library.recents(.live).first
        return List {
            if let error = library.error {
                Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.orange).plainRow()
            }
            TipSlot(tip: LiveTip()).plainRow()
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(spacing: 8) {
                    if !favs.isEmpty {
                        Button { liveGroup = "★" } label: { GroupChip(title: "Favourites", on: chosen == "★") }.buttonStyle(.plain)
                    }
                    ForEach(groups, id: \.self) { g in
                        let locked = library.isLocked(g) && !prefs.unlocked
                        Button {
                            if locked { askingPin = g } else { liveGroup = g }
                        } label: { GroupChip(title: g, on: chosen == g, locked: locked) }
                        .buttonStyle(.plain)
                        .contextMenu { if !prefs.kidsActive { groupMenu(g) } }
                    }
                }
                .padding(.horizontal, 16).padding(.vertical, 6)
            }
            .plainRow()
            if let last {
                NLOnNow(channel: last, playing: $playing).padding(.horizontal, 16).padding(.vertical, 4).plainRow()
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 10) {
                    if !library.guide.isEmpty {
                        Button { path.append(GuideGridLink(group: chosen == "★" ? "" : chosen)) } label: {
                            ListPill(title: "TV Guide", symbol: "calendar.day.timeline.left", color: .indigo)
                        }
                        .buttonStyle(.plain)
                    }
                    if library.recents(.live).count > 1 {
                        Button { path.append(Shelf.recent) } label: {
                            ListPill(title: "Recently watched", symbol: "clock.fill", color: .blue)
                        }
                        .buttonStyle(.plain)
                    }
                    if hasRecordings {
                        Button { path.append(RecordingsLink()) } label: {
                            ListPill(title: "Recordings", symbol: "record.circle", color: .red)
                        }
                        .buttonStyle(.plain)
                    }
                    if groups.count > 1 {
                        Button { path.append(AllGroupsLink()) } label: {
                            ListPill(title: "All groups", symbol: "square.grid.2x2.fill", color: .gray, count: "\(groups.count)")
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16).padding(.vertical, 4)
            }
            .plainRow()
            ForEach(list) { ch in ChannelRow(channel: ch, playing: $playing, card: true) }
            if hidden > 0 {
                Button { showDead = true } label: {
                    Text(hidden == 1 ? "1 channel that didn't work lately is hidden. Show it"
                                     : "\(hidden) channels that didn't work lately are hidden. Show them")
                        .font(.footnote)
                }
                .padding(.horizontal, 16).padding(.vertical, 8)
                .plainRow()
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .overlay {
            if groups.isEmpty {
                if let loading = library.loading {
                    ProgressView(loading)
                } else {
                    ContentUnavailableView("Nothing here", systemImage: "tray", description: Text("This playlist has no live channels."))
                }
            }
        }
    }

    // MARK: The earlier look, and the search results of both

    @ViewBuilder private var content: some View {
        if !search.isBlank {
            let words = search.lowercased().split(separator: " ")
            let found: [Channel] = Array(library.lowerNames(kind).lazy
                .filter { pair in words.allSatisfy { pair.1.contains($0) } }
                .prefix(300)
                .map { $0.0 })
            List(found) { ch in
                ChannelRow(channel: ch, playing: $playing)
            }
            .listStyle(.plain)
            .overlay {
                if found.isEmpty { ContentUnavailableView.search(text: search) }
            }
        } else {
            let groups = library.groups(kind)
            let going = kind == .live ? [] : library.continueWatching(kind)
            let favs = library.favorites(kind).count
            let recent = library.recents(kind).count
            let following = kind == .series ? library.followedShows().count : 0
            // Ramadan: the provider's Ramadan series (or films, when it has none); the countdown is on Home.
            let ramadan = Prefs.shared.kidsActive ? nil : RamadanNow.phase()
            let ramadanTitles: [Channel] = {
                guard let r = ramadan, !r.1.isEid, kind != .live else { return [] }
                let t = RamadanNow.titles(library, r.0).0
                return t.first?.kind == kind ? t : []
            }()
            let collections = kind == .movie && !Prefs.shared.kidsActive ? library.collections() : []
            let newest = kind == .live ? [] : library.newest(kind, limit: 20)
            List {
                if let error = library.error {
                    Section { Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.orange) }
                }
                if kind == .live {
                    TipSlot(tip: LiveTip()).listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                } else {
                    TipSlot(tip: PosterTip()).listRowBackground(Color.clear).listRowInsets(EdgeInsets())
                }
                if !ramadanTitles.isEmpty {
                    Section {
                        shelfRow(Shelf.ramadan, "Ramadan series", "moon.stars.fill", .teal, "\(ramadanTitles.count)")
                    }
                }
                if !collections.isEmpty {
                    Section {
                        shelfRow(Shelf.collections, "Collections", "square.stack.fill", .orange, "\(collections.count)")
                    } footer: {
                        Text("Films that go together, found in their names: \(collections.prefix(3).map(\.name).joined(separator: ", ")).")
                    }
                }
                if !going.isEmpty {
                    Section {
                        posterShelf(going.prefix(20).map { ($0.0, Optional($0.1)) })
                    } header: {
                        shelfHeader("Continue watching", all: going.count > 3 ? Shelf.continuing : nil)
                    }
                }
                if kind != .live && !newest.isEmpty {
                    Section {
                        posterShelf(newest.map { ($0, nil) })
                    } header: {
                        shelfHeader("Newly added", all: nil)
                    }
                }
                let top = kind == .live || Prefs.shared.kidsActive ? [] : library.topTen(kind)
                if !top.isEmpty {
                    Section {
                        ScrollView(.horizontal, showsIndicators: false) {
                            LazyHStack(alignment: .top, spacing: 14) {
                                ForEach(Array(top.enumerated()), id: \.element.id) { i, ch in
                                    HStack(alignment: .bottom, spacing: 2) {
                                        Text("\(i + 1)")
                                            .font(.system(size: 54, weight: .heavy, design: .rounded))
                                            .foregroundStyle(.tertiary)
                                            .frame(minWidth: 30)
                                        PosterTile(channel: ch, playing: $playing)
                                    }
                                }
                            }
                            .padding(.horizontal, 16)
                        }
                        .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
                        .listRowBackground(Color.clear)
                    } header: {
                        shelfHeader("Top 10 of the new", all: nil)
                    }
                }
                if favs > 0 || recent > 0 || following > 0 || hasDownloads || hasRecordings || (kind == .live && !library.guide.isEmpty) {
                    Section {
                        if favs > 0 {
                            shelfRow(Shelf.favorites, "Favourites", "star.fill", .yellow, "\(favs)")
                        }
                        if kind == .live && !library.guide.isEmpty {
                            NavigationLink(value: GuideGridLink(group: "")) {
                                HStack(spacing: 12) {
                                    IconTile(symbol: "calendar.day.timeline.left", color: .indigo)
                                    Text("TV Guide")
                                }
                            }
                        }
                        if following > 0 {
                            shelfRow(Shelf.following, "Following", "bell.fill", .red, "\(following)")
                        }
                        if recent > 0 {
                            shelfRow(Shelf.recent, "Recently watched", "clock.fill", .blue, "\(recent)")
                        }
                        if hasRecordings {
                            NavigationLink(value: RecordingsLink()) {
                                HStack(spacing: 12) {
                                    IconTile(symbol: "record.circle", color: .red)
                                    Text("Recordings")
                                    Spacer()
                                    if !RecordCenter.shared.book.recordings.filter({ $0.state == .recording }).isEmpty {
                                        Text("Recording").font(.caption.weight(.semibold)).foregroundStyle(.red)
                                    } else {
                                        Text("\(RecordCenter.shared.book.recordings.count)").foregroundStyle(.secondary).monospacedDigit()
                                    }
                                }
                            }
                        }
                        if hasDownloads {
                            NavigationLink(value: DownloadsLink()) {
                                HStack(spacing: 12) {
                                    IconTile(symbol: "arrow.down.circle.fill", color: .blue)
                                    Text("Downloads")
                                    Spacer()
                                    Text("\(DownloadCenter.shared.items.count)").foregroundStyle(.secondary).monospacedDigit()
                                }
                            }
                        }
                    }
                }
                Section(favs > 0 || recent > 0 || hasDownloads || hasRecordings || !going.isEmpty ? "Groups" : "") {
                    ForEach(groups, id: \.self) { g in groupRow(g) }
                }
            }
            .overlay {
                if groups.isEmpty {
                    if let loading = library.loading {
                        ProgressView(loading)
                    } else {
                        ContentUnavailableView("Nothing here", systemImage: "tray",
                                               description: Text("This playlist has no \(title.lowercased())."))
                    }
                }
            }
        }
    }

    /// A row to one of the tab's own lists, with a coloured picture as the iPhone's Settings has.
    private func shelfRow(_ shelf: Shelf, _ title: String, _ symbol: String, _ color: Color, _ count: String) -> some View {
        NavigationLink(value: shelf) {
            HStack(spacing: 12) {
                IconTile(symbol: symbol, color: color)
                Text(title)
                Spacer()
                Text(count).foregroundStyle(.secondary).monospacedDigit()
            }
        }
    }

    /// A title over a row of posters, with See All when there are more.
    private func shelfHeader(_ title: String, all: Shelf?) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(title).brandHeading(21, relativeTo: .title3).foregroundStyle(Color.primary)
            Spacer()
            if let all {
                NavigationLink("See All", value: all).font(.subheadline)
            }
        }
        .textCase(nil)
        .padding(.horizontal, -4)
    }

    /// Posters side by side, swiped across, as the iPhone's TV app shows them.
    private func posterShelf(_ items: [(Channel, Watch?)]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: 12) {
                ForEach(items, id: \.0.id) { ch, w in PosterTile(channel: ch, playing: $playing, watch: w) }
            }
            .padding(.horizontal, 16)
        }
        .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
        .listRowBackground(Color.clear)
    }

    @ViewBuilder private func groupRow(_ g: String) -> some View {
        let locked = library.isLocked(g) && !prefs.unlocked
        Group {
            if locked {
                Button {
                    askingPin = g
                } label: {
                    HStack {
                        Text(g).foregroundStyle(.primary)
                        Spacer()
                        Image(systemName: "lock.fill").foregroundStyle(.secondary)
                            .accessibilityLabel("Locked")
                    }
                }
                .tint(.primary)
            } else {
                NavigationLink(value: g) {
                    HStack {
                        Text(g)
                        if library.isLocked(g) {
                            Image(systemName: "lock.open").font(.caption).foregroundStyle(.secondary)
                                .accessibilityLabel("Locked, open for now")
                        }
                        Spacer()
                        Text("\(count(g))").foregroundStyle(.secondary).monospacedDigit()
                    }
                }
            }
        }
        .swipeActions {
            // Children can't hide or lock groups.
            if !prefs.kidsActive {
                Button { library.setHidden(g, true) } label: { Label("Hide", systemImage: "eye.slash") }
            }
        }
        .contextMenu {
            if !prefs.kidsActive { groupMenu(g) }
        }
    }

    @ViewBuilder private func groupMenu(_ g: String) -> some View {
        if library.groups(kind).first != g {
            Button { library.groupToTop(kind, g) } label: { Label("Move to top", systemImage: "arrow.up.to.line") }
        }
        if let pid = library.currentId {
            let pinned = prefs.settings.homePins.contains(AppSettings.pinKey(pid, kind, g))
            Button { prefs.settings.togglePin(pid, kind, g) } label: {
                Label(pinned ? "Unpin from Home" : "Pin to Home", systemImage: pinned ? "pin.slash" : "pin")
            }
        }
        Button { arranging = ArrangeAsk(group: nil) } label: { Label("Arrange groups", systemImage: "arrow.up.arrow.down") }
        Button { library.setHidden(g, true) } label: { Label("Hide this group", systemImage: "eye.slash") }
        if !prefs.settings.pin.isEmpty && !(prefs.settings.lockAdult && isAdultGroup(g)) {
            let on = prefs.settings.lockedGroups[library.currentId ?? ""]?.contains(g) ?? false
            Button { library.setLocked(g, !on) } label: {
                Label(on ? "Don't lock this group" : "Lock with the PIN", systemImage: on ? "lock.open" : "lock")
            }
        }
    }

    /// Films and Series show the Downloads link once anything is saved or on its way.
    private var hasDownloads: Bool { kind != .live && !prefs.kidsActive && !DownloadCenter.shared.items.isEmpty }
    /// Live TV shows the Recordings link once anything is recorded or planned.
    private var hasRecordings: Bool {
        kind == .live && !prefs.kidsActive && (!RecordCenter.shared.book.recordings.isEmpty || !RecordCenter.shared.book.rules.isEmpty)
    }

    private func count(_ group: String) -> Int {
        library.groupCount(kind, group)
    }
}

struct ChannelList: View {
    let kind: Kind
    let group: String
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var arranging: ArrangeAsk?
    /// Channels that didn't work are shown too.
    @State private var showDead = false

    var body: some View {
        let all = library.groupItems(kind, group)
        let dead = kind == .live && !showDead ? library.deadNow() : []
        let list = dead.isEmpty ? all : all.filter { !dead.contains($0.id) }
        let hidden = all.count - list.count
        Group {
            if kind == .live {
                channelList(list, hidden: hidden)
            } else {
                // Films and series: their posters in a grid, as the iPhone's TV app.
                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 104, maximum: 150), spacing: 12, alignment: .top)],
                              spacing: 18) {
                        ForEach(list) { ch in PosterTile(channel: ch, playing: $playing, fill: true) }
                    }
                    .padding(16)
                }
            }
        }
        .navigationTitle(group)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if kind == .live && list.contains(where: { !library.schedule($0).isEmpty }) {
                ToolbarItem(placement: .primaryAction) {
                    NavigationLink(value: GuideGridLink(group: group)) {
                        Label("TV Guide", systemImage: "calendar.day.timeline.left")
                    }
                }
            }
            if !prefs.kidsActive && list.count > 1 {
                ToolbarItem(placement: .primaryAction) {
                    Button { arranging = ArrangeAsk(group: group) } label: {
                        Label("Arrange", systemImage: "arrow.up.arrow.down")
                    }
                }
            }
        }
        .sheet(item: $arranging) { ask in ArrangeView(kind: kind, group: ask.group) }
    }

    private func channelList(_ list: [Channel], hidden: Int) -> some View {
        List {
            ForEach(list) { ch in ChannelRow(channel: ch, playing: $playing) }
            if hidden > 0 {
                Section {
                    Button {
                        showDead = true
                    } label: {
                        Text(hidden == 1 ? "1 channel that didn't work lately is hidden. Show it"
                                         : "\(hidden) channels that didn't work lately are hidden. Show them")
                            .font(.footnote)
                    }
                }
            }
        }
        .listStyle(.plain)
    }
}

/// Arrange asked for: the groups (nil) or one group's channels.
struct ArrangeAsk: Identifiable {
    let group: String?
    var id: String { group ?? "" }
}

/// Opens a channel's guide (a separate type from Channel, which opens a series).
struct GuideFor: Hashable {
    let channel: Channel
}

extension EnvironmentValues {
    /// Shows a channel's guide in the tab it was picked in.
    @Entry var openGuide: (Channel) -> Void = { _ in }
}

/// The lists every tab has above its groups.
struct DownloadsLink: Hashable {}
struct RecordingsLink: Hashable {}

enum Shelf: Hashable {
    case favorites, recent, continuing, following, ramadan, collections
    /// A group pinned to Home, in full.
    case group(String)

    var title: String {
        switch self {
        case .favorites: "Favourites"
        case .recent: "Recently watched"
        case .continuing: "Continue watching"
        case .following: "Following"
        case .ramadan: "Ramadan series"
        case .collections: "Collections"
        case .group(let g): g
        }
    }
}

struct ShelfList: View {
    let kind: Kind
    let shelf: Shelf
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        List {
            switch shelf {
            case .favorites:
                ForEach(library.favorites(kind)) { ch in ChannelRow(channel: ch, playing: $playing) }
            case .recent:
                ForEach(library.recents(kind)) { ch in ChannelRow(channel: ch, playing: $playing) }
            case .continuing:
                ForEach(library.continueWatching(kind), id: \.0.id) { ch, w in
                    ChannelRow(channel: ch, playing: $playing, watch: w)
                }
            case .ramadan:
                if let span = RamadanNow.span() {
                    ForEach(RamadanNow.titles(library, span).0) { ch in ChannelRow(channel: ch, playing: $playing) }
                }
            case .group(let g):
                ForEach(library.groupItems(kind, g)) { ch in ChannelRow(channel: ch, playing: $playing) }
            case .collections:
                ForEach(library.collections(), id: \.name) { c in
                    Section(c.name) {
                        ForEach(c.films) { ch in ChannelRow(channel: ch, playing: $playing) }
                    }
                }
            case .following:
                ForEach(library.followedShows()) { ch in ChannelRow(channel: ch, playing: $playing) }
                    .onDelete { rows in
                        let shows = library.followedShows()
                        for i in rows { FollowCenter.unfollow(shows[i], library) }
                    }
            }
        }
        .listStyle(.plain)
        .navigationTitle(shelf.title)
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct ChannelRow: View {
    let channel: Channel
    @Binding var playing: Channel?
    /// Where a film was left, to show how far in it is.
    var watch: Watch? = nil
    /// In a plain list the row lies on the page's own background; in a card list it keeps the card.
    var onPage = true
    /// The new look's Live TV: each channel on a card of its own.
    var card = false
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @Environment(\.openGuide) private var openGuide
    @State private var editing = false

    var body: some View {
        Group {
            if channel.kind == .series && channel.isSeriesFolder {
                NavigationLink(value: channel) { row }
            } else if channel.kind == .movie && watch == nil {
                NavigationLink(value: FilmLink(film: channel)) { row }
            } else {
                Button { playing = DownloadCenter.shared.playable(channel) } label: { row }
                    .buttonStyle(.plain)
            }
        }
        .listRowBackground(rowBackground)
        .listRowSeparator(card ? .hidden : .automatic)
        .listRowInsets(card ? EdgeInsets(top: 14, leading: 28, bottom: 14, trailing: 24) : nil)
        .swipeActions(edge: .leading) {
            Button { library.toggleFavorite(channel) } label: {
                Label(fav ? "Remove from Favourites" : "Add to Favourites", systemImage: fav ? "star.slash" : "star")
            }
            .tint(.yellow)
        }
        .contextMenu {
            Button { library.toggleFavorite(channel) } label: {
                Label(fav ? "Remove from Favourites" : "Add to Favourites", systemImage: fav ? "star.slash" : "star")
            }
            if channel.kind == .live {
                Button { openGuide(channel) } label: { Label("TV guide", systemImage: "list.bullet.rectangle") }
            } else {
                DownloadMenuItem(channel: channel)
                VersionsMenu(channel: channel, playing: $playing)
            }
            if !channel.url.isEmpty {
                Button { UIPasteboard.general.string = channel.name } label: { Label("Copy name", systemImage: "doc.on.doc") }
            }
            if !prefs.kidsActive && library.channel(id: channel.id) != nil {
                if library.groupItems(channel.kind, channel.group).first?.id != channel.id {
                    Button { library.channelToTop(channel) } label: { Label("Move to top", systemImage: "arrow.up.to.line") }
                }
                Button { editing = true } label: { Label("Rename or change picture", systemImage: "pencil") }
            }
        }
        .sheet(isPresented: $editing) { EditChannelView(channel: channel) }
        .shortGuide(channel)
    }

    private var fav: Bool { library.isFavorite(channel) }

    private var rowBackground: AnyView? {
        if card {
            return AnyView(RoundedRectangle(cornerRadius: 18, style: .continuous).fill(NewLook.card)
                .padding(.vertical, 5).padding(.horizontal, 16))
        }
        return onPage ? AnyView(Color.clear) : nil
    }

    private var row: some View {
        HStack(spacing: 12) {
            Logo(url: channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo,
                 name: channel.name, wide: channel.kind == .live)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text(channel.name).font(.body.weight(.semibold)).lineLimit(1)
                    if let q = channel.tidyQuality {
                        Text(q).font(.caption2.weight(.semibold)).foregroundStyle(.secondary)
                            .padding(.horizontal, 4).padding(.vertical, 1)
                            .overlay(RoundedRectangle(cornerRadius: 3).stroke(.secondary.opacity(0.6), lineWidth: 0.5))
                    }
                    if fav {
                        Image(systemName: "star.fill").font(.caption2).foregroundStyle(.yellow)
                            .accessibilityLabel("Favourite")
                    }
                    if channel.kind != .live { DownloadMark(id: channel.id) }
                }
                if let w = watch ?? library.watch(channel), !w.done, channel.kind != .live {
                    Text(left(w)).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    ProgressView(value: w.fraction).tint(Theme.accent)
                } else if channel.kind == .live, let now = library.nowPlaying(channel) {
                    Text(now.title).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    ProgressView(value: progress(now)).tint(Theme.accent)
                    if let next = library.schedule(channel).first(where: { $0.start >= now.stop }) {
                        Text("\(clock(next.start))  \(next.title)")
                            .font(.footnote).foregroundStyle(.tertiary).lineLimit(1)
                    }
                } else if !channel.info.isEmpty {
                    Text(channel.info).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                } else if !channel.rating.isEmpty {
                    Label(channel.rating, systemImage: "star.fill").font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
            if channel.kind == .live && (channel.hasCatchup || !library.schedule(channel).isEmpty) {
                Button { openGuide(channel) } label: {
                    Image(systemName: channel.hasCatchup ? "clock.arrow.circlepath" : "list.bullet.rectangle")
                        .foregroundStyle(.tint)
                        .frame(width: 36, height: 36)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .accessibilityLabel(channel.hasCatchup ? "TV guide and replay" : "TV guide")
            }
        }
        .contentShape(Rectangle())
    }

    private func left(_ w: Watch) -> String {
        let mins = Int((w.dur - w.pos) / 60_000)
        return mins >= 60 ? "\(mins / 60) h \(mins % 60) min left" : "\(max(mins, 1)) min left"
    }

    private func clock(_ ms: Int64) -> String {
        Date(timeIntervalSince1970: Double(ms) / 1000).formatted(date: .omitted, time: .shortened)
    }

    private func progress(_ p: Program) -> Double {
        let len = Double(p.stop - p.start)
        return len > 0 ? min(max(Double(nowMs() - p.start) / len, 0), 1) : 0
    }
}

/// A channel's logo or a film's poster, with the name's first letters while it loads or when there is none.
struct Logo: View {
    let url: String
    let name: String
    var wide = true

    var body: some View {
        if NewLook.on && wide { tile } else { plain }
    }

    /// The new look: the logo on a square of the channel's colour (UHF, iMPlayer).
    private var tile: some View {
        ZStack {
            LinearGradient(colors: [Artwork.hue(name).0, Artwork.hue(name).1], startPoint: .topLeading, endPoint: .bottomTrailing)
            RemoteImage(url: url, points: 64, fit: true) {
                Text(initials).font(.headline.weight(.heavy)).foregroundStyle(.white)
            }
            .padding(8)
        }
        .frame(width: 58, height: 58)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .accessibilityHidden(true)
    }

    @ViewBuilder private var plain: some View {
        let size = wide ? CGSize(width: 64, height: 40) : CGSize(width: 44, height: 64)
        RemoteImage(url: url, points: max(size.width, size.height), fit: wide) {
            if wide {
                DrawnLogo(name: name).padding(.vertical, 2)
            } else {
                let (top, bottom) = Artwork.hue(name)
                ZStack {
                    LinearGradient(colors: [top, bottom], startPoint: .top, endPoint: .bottom)
                    Text(initials).font(.caption.bold()).foregroundStyle(.white.opacity(0.9))
                }
            }
        }
        .frame(width: size.width, height: size.height)
        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
        .accessibilityHidden(true)
    }

    private var initials: String {
        String(name.split(separator: " ").prefix(2).compactMap(\.first)).uppercased()
    }
}

/// "Other versions": the same film listed again by the provider (another language or quality), to play instead.
struct VersionsMenu: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let copies = library.versions(of: channel)
        if copies.count > 1 {
            Menu {
                ForEach(copies, id: \.0.id) { ch, label in
                    Button { playing = DownloadCenter.shared.playable(ch) } label: {
                        if ch.id == channel.id { Label(label, systemImage: "checkmark") } else { Text(label) }
                    }
                }
            } label: {
                Label("Versions (\(copies.count))", systemImage: "square.on.square")
            }
        }
    }
}

struct FinishAsk: Identifiable {
    let minutes: Int
    var id: Int { minutes }
}

/// What can I finish? (as on Android): of what you were watching, what has no more than the time you have left.
struct FinishView: View {
    let kind: Kind
    let minutes: Int
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    private var spanText: String {
        minutes < 60 ? "\(minutes) min" : minutes % 60 == 0 ? "\(minutes / 60) h" : "\(minutes / 60) h \(minutes % 60) min"
    }

    var body: some View {
        let fit = library.continueWatching(kind).filter { _, w in w.dur > 0 && w.dur - w.pos <= Int64(minutes) * 60_000 }
        NavigationStack {
            List(fit, id: \.0.id) { ch, w in
                Button {
                    dismiss()
                    let c = DownloadCenter.shared.playable(ch)
                    Task { @MainActor in
                        try? await Task.sleep(for: .milliseconds(400))
                        playing = c
                    }
                } label: {
                    HStack(spacing: 12) {
                        Logo(url: ch.logo, name: ch.name, wide: false)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(ch.name).lineLimit(2)
                            Text("\(max(Int((w.dur - w.pos) / 60_000), 1)) min left").font(.subheadline).foregroundStyle(.secondary)
                            ProgressView(value: w.fraction).tint(Theme.accent)
                        }
                    }
                }
                .buttonStyle(.plain)
            }
            .overlay {
                if fit.isEmpty {
                    ContentUnavailableView("Nothing that short",
                                           systemImage: "timer",
                                           description: Text("None of what you were watching ends within \(minutes) minutes."))
                }
            }
            .navigationTitle("Done within " + spanText)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

extension View {
    /// A list row with no background, separator or insets (chips, cards and pills in the new look's lists).
    func plainRow() -> some View {
        listRowInsets(EdgeInsets()).listRowBackground(Color.clear).listRowSeparator(.hidden)
    }
}
