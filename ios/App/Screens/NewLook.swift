import PlayerCore
import SwiftUI

// A proposed new look, after the best-rated iPhone players (UHF and iMPlayer), shown to the owner before every
// screen changes. On only with the screenshots' "-newLook YES" for now.
//
// - Always dark and quiet, so the posters and channel colours carry the colour (UHF, iMPlayer).
// - Home opens on a full picture of something new, then rows (UHF's Home and film page).
// - Live TV: the groups as chips along the top and channels as cards with what's on and how far in (iMPlayer).
// - A film opens on its picture full width, with Play and the rest centred under its name (UHF).
// - The guide's rows take each channel's colour (UHF; iMPlayer's "channel colour as EPG background").

enum NewLook {
    static var on: Bool {
        #if DEBUG
        UserDefaults.standard.bool(forKey: "newLook")
        #else
        false
        #endif
    }
    static let card = Color(white: 0.11)
    static let card2 = Color(white: 0.16)
}

/// Rating badge in a poster's corner (iMPlayer).
struct RatingBadge: View {
    let rating: String
    var body: some View {
        if let r = Double(rating.replacingOccurrences(of: ",", with: ".")), r > 0 {
            Label(String(format: "%.1f", r), systemImage: "star.fill")
                .labelStyle(.titleAndIcon)
                .font(.caption2.weight(.bold))
                .padding(.horizontal, 6).padding(.vertical, 3)
                .background(.black.opacity(0.65), in: Capsule())
                .foregroundStyle(.white)
                .padding(6)
        }
    }
}

struct NewLookDark: ViewModifier {
    func body(content: Content) -> some View {
        if NewLook.on { content.preferredColorScheme(.dark) } else { content }
    }
}

// MARK: Home

struct NLHome: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var playing: Channel?
    @State private var path = NavigationPath()
    @State private var page = 0

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(alignment: .leading, spacing: 28) {
                    ZStack(alignment: .top) { hero; topBar }
                    rows
                }
                .padding(.bottom, 30)
            }
            .ignoresSafeArea(edges: .top)
            .background(Color.black)
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: Channel.self) { s in SeriesView(series: s, playing: $playing) }
            .navigationDestination(for: FilmLink.self) { f in NLFilm(film: f.film, playing: $playing) }
        }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
    }

    /// The playlist's name with a chevron to switch it, and search and settings (UHF's "Home ⌄").
    private var topBar: some View {
        HStack {
            Menu {
                ForEach(library.playlists) { p in Button(p.name) { library.open(p) } }
            } label: {
                HStack(spacing: 5) {
                    Text(library.current?.name ?? "Home").font(.title3.bold())
                    Image(systemName: "chevron.down").font(.footnote.weight(.bold))
                }
                .foregroundStyle(.white)
            }
            Spacer()
            Image(systemName: "magnifyingglass").font(.title3).foregroundStyle(.white)
                .frame(width: 40, height: 40).background(.ultraThinMaterial, in: Circle())
            AccountButton()
                .foregroundStyle(.white)
                .frame(width: 40, height: 40).background(.ultraThinMaterial, in: Circle())
        }
        .padding(.horizontal, 16)
        .padding(.top, 54)
    }

    private var heroItems: [Channel] {
        let films = library.newest(.movie).prefix(3)
        let series = library.newest(.series).prefix(3)
        return Array(zip(films, series).flatMap { [$0, $1] }) + films.dropFirst(series.count) + series.dropFirst(films.count)
    }

    private var hero: some View {
        let items = heroItems
        return TabView(selection: $page) {
            ForEach(Array(items.enumerated()), id: \.element.id) { i, ch in
                ZStack(alignment: .bottom) {
                    Color.clear.overlay {
                        RemoteImage(url: ch.logo, points: 500) { DrawnPoster(name: ch.name) }
                    }
                    .clipped()
                    LinearGradient(colors: [.black.opacity(0.35), .clear, .clear, .black.opacity(0.85), .black],
                                   startPoint: .top, endPoint: .bottom)
                    VStack(spacing: 10) {
                        Text(ch.kind == .series ? "NEW SERIES" : "NEW FILM")
                            .font(.caption.weight(.heavy)).tracking(1.5).foregroundStyle(Theme.accent)
                        Text(ch.name).font(.system(size: 34, weight: .heavy)).multilineTextAlignment(.center)
                            .lineLimit(2).minimumScaleFactor(0.7)
                        if !ch.rating.isEmpty {
                            Text("★ \(ch.rating)  ·  \(ch.group)").font(.subheadline).foregroundStyle(.white.opacity(0.75))
                        }
                        HStack(spacing: 12) {
                            Group {
                                if ch.kind == .series {
                                    NavigationLink(value: ch) { playLabel("Episodes") }
                                } else {
                                    NavigationLink(value: FilmLink(film: ch)) { playLabel("Play") }
                                }
                            }
                            Button { library.toggleFavorite(ch) } label: {
                                Image(systemName: library.isFavorite(ch) ? "heart.fill" : "heart")
                                    .font(.headline).foregroundStyle(.white)
                                    .frame(width: 46, height: 46).background(.ultraThinMaterial, in: Circle())
                            }
                        }
                        .padding(.top, 4)
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 24)
                    .padding(.bottom, 34)
                }
                .tag(i)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .always))
        .frame(height: 500)
    }

    private func playLabel(_ t: String) -> some View {
        Label(t, systemImage: "play.fill")
            .font(.headline).foregroundStyle(.black)
            .padding(.horizontal, 34).padding(.vertical, 13)
            .background(.white, in: Capsule())
    }

    @ViewBuilder private var rows: some View {
        let going = library.continueWatching().filter { $0.0.kind != .live }
        let hour = library.forThisHour()
        let favs = library.favorites(.live)
        let films = library.newest(.movie)
        let series = library.newest(.series)
        if !going.isEmpty {
            NLRow(title: "Continue watching") {
                ForEach(going.prefix(12), id: \.0.id) { ch, w in UpNextCard(channel: ch, watch: w, playing: $playing) }
            }
        }
        if !(hour + favs).isEmpty {
            NLRow(title: "Your channels") {
                ForEach(Array((hour + favs).prefix(12).enumerated()), id: \.offset) { _, ch in NLChannelTile(channel: ch, playing: $playing) }
            }
        }
        if !films.isEmpty {
            NLRow(title: "New films") {
                ForEach(films) { ch in NLPoster(channel: ch, playing: $playing) }
            }
        }
        if !series.isEmpty {
            NLRow(title: "New series") {
                ForEach(series) { ch in NLPoster(channel: ch, playing: $playing) }
            }
        }
    }
}

struct NLRow<Content: View>: View {
    let title: String
    @ViewBuilder let content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text(title).font(.title3.bold())
                Spacer()
                Text("See all").font(.subheadline).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 16)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) { content }.padding(.horizontal, 16)
            }
        }
        .foregroundStyle(.white)
    }
}

/// A channel as a square of its colour with its logo (UHF's channel tiles).
struct NLChannelTile: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        TileButton(channel: channel, playing: $playing) {
            VStack(alignment: .leading, spacing: 6) {
                ZStack {
                    RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Artwork.hue(channel.name).0.gradient)
                    RemoteImage(url: channel.logo, points: 120, fit: true) {
                        Text(Artwork.initials(channel.name)).font(.system(size: 30, weight: .heavy, design: .rounded))
                            .foregroundStyle(.white)
                    }
                    .padding(18)
                }
                .frame(width: 104, height: 104)
                Text(channel.name).font(.caption.weight(.semibold)).lineLimit(1).frame(width: 104, alignment: .leading)
                if let now = library.nowPlaying(channel) {
                    Text(now.title).font(.caption2).foregroundStyle(.secondary).lineLimit(1).frame(width: 104, alignment: .leading)
                }
            }
        }
    }
}

/// A poster with its rating in the corner (iMPlayer).
struct NLPoster: View {
    let channel: Channel
    @Binding var playing: Channel?

    var body: some View {
        TileButton(channel: channel, playing: $playing) {
            VStack(alignment: .leading, spacing: 6) {
                Color.clear
                    .frame(width: 120, height: 180)
                    .overlay { RemoteImage(url: channel.logo, points: 180) { DrawnPoster(name: channel.name) } }
                    .overlay(alignment: .topLeading) { RatingBadge(rating: channel.rating) }
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                Text(channel.name).font(.caption.weight(.medium)).lineLimit(1).frame(width: 120, alignment: .leading)
            }
        }
    }
}

// MARK: Live TV

struct NLLive: View {
    @Environment(Library.self) private var library
    @State private var playing: Channel?
    @State private var group = ""
    @State private var path = NavigationPath()

    var body: some View {
        let groups = library.groups(.live)
        let chosen = group.isEmpty ? (library.favorites(.live).isEmpty ? (groups.first ?? "") : "★") : group
        let list = chosen == "★" ? library.favorites(.live) : library.groupItems(.live, chosen)
        NavigationStack(path: $path) {
            VStack(spacing: 0) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        chip("Favourites", on: chosen == "★") { group = "★" }
                        ForEach(groups, id: \.self) { g in chip(g, on: chosen == g) { group = g } }
                    }
                    .padding(.horizontal, 16).padding(.vertical, 10)
                }
                ScrollView {
                    LazyVStack(spacing: 10) {
                        if let first = (library.recents(.live).first ?? list.first) {
                            NLOnNow(channel: first, playing: $playing).padding(.bottom, 6)
                        }
                        ForEach(list) { ch in NLChannelCard(channel: ch, playing: $playing) }
                    }
                    .padding(.horizontal, 16).padding(.bottom, 20)
                }
            }
            .background(Color.black)
            .navigationTitle("Live TV")
            .toolbarBackground(Color.black, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    NavigationLink(value: GuideGridLink(group: chosen == "★" ? "" : chosen)) {
                        Image(systemName: "calendar.day.timeline.left")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) { AccountButton() }
            }
            .navigationDestination(for: GuideGridLink.self) { g in GuideGridView(group: g.group, playing: $playing) }
            .onAppear {
                #if DEBUG
                if path.isEmpty, UserDefaults.standard.string(forKey: "openShelf") == "guide" { path.append(GuideGridLink(group: "")) }
                #endif
            }
        }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
    }

    private func chip(_ title: String, on: Bool, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title).font(.subheadline.weight(on ? .bold : .medium))
                .foregroundStyle(on ? .black : .white)
                .padding(.horizontal, 14).padding(.vertical, 8)
                .background(on ? AnyShapeStyle(Color.white) : AnyShapeStyle(NewLook.card2), in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

/// A channel as a card: its logo on its colour, name, what's on, how far in and what's next (iMPlayer).
struct NLChannelCard: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        Button { playing = DownloadCenter.shared.playable(channel) } label: {
            HStack(spacing: 14) {
                ZStack {
                    RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Artwork.hue(channel.name).0.gradient)
                    RemoteImage(url: channel.logo, points: 80, fit: true) {
                        Text(Artwork.initials(channel.name)).font(.headline.weight(.heavy)).foregroundStyle(.white)
                    }
                    .padding(8)
                }
                .frame(width: 64, height: 64)
                VStack(alignment: .leading, spacing: 4) {
                    Text(channel.name).font(.headline).foregroundStyle(.white).lineLimit(1)
                    if let now = library.nowPlaying(channel) {
                        Text(now.title).font(.subheadline).foregroundStyle(.white.opacity(0.75)).lineLimit(1)
                        let len = Double(now.stop - now.start)
                        ProgressView(value: len > 0 ? min(max(Double(nowMs() - now.start) / len, 0), 1) : 0)
                            .tint(Theme.accent)
                        if let next = library.schedule(channel).first(where: { $0.start >= now.stop }) {
                            Text("Next  \(next.title)").font(.caption).foregroundStyle(.white.opacity(0.5)).lineLimit(1)
                        }
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(12)
            .background(NewLook.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

// MARK: A film

struct NLFilm: View {
    let film: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var info: VodInfo?

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                ZStack(alignment: .bottom) {
                    Color.clear.frame(height: 520)
                        .overlay { RemoteImage(url: film.logo, points: 520) { DrawnPoster(name: film.name) } }
                        .clipped()
                    LinearGradient(colors: [.clear, .clear, .black], startPoint: .top, endPoint: .bottom)
                    Text(film.name).font(.system(size: 36, weight: .heavy)).multilineTextAlignment(.center)
                        .padding(.horizontal, 24).padding(.bottom, 8)
                }
                HStack(spacing: 10) {
                    let r = (info?.rating).flatMap { $0.isEmpty ? nil : $0 } ?? film.rating
                    if !r.isEmpty {
                        Text("★ \(r)").font(.subheadline.weight(.bold))
                            .padding(.horizontal, 8).padding(.vertical, 3).background(NewLook.card2, in: RoundedRectangle(cornerRadius: 6))
                    }
                    Text([info?.year ?? "", info?.duration ?? ""].filter { !$0.isEmpty }.joined(separator: "  ·  "))
                        .font(.subheadline).foregroundStyle(.white.opacity(0.75))
                }
                if let g = info?.genre, !g.isEmpty { Text(g).font(.subheadline).foregroundStyle(.white.opacity(0.75)) }
                Button { playing = DownloadCenter.shared.playable(film) } label: {
                    Label("Play", systemImage: "play.fill").font(.headline).foregroundStyle(.white)
                        .frame(maxWidth: .infinity).padding(.vertical, 15)
                        .background(Theme.accent, in: Capsule())
                }
                .padding(.horizontal, 20).padding(.top, 6)
                HStack(spacing: 12) {
                    round(library.isFavorite(film) ? "heart.fill" : "heart") { library.toggleFavorite(film) }
                    round("arrow.down.to.line") {}
                    Menu {
                        VersionsMenu(channel: film, playing: $playing)
                    } label: {
                        Text("Other versions").font(.subheadline.weight(.semibold)).foregroundStyle(.white)
                            .frame(maxWidth: .infinity).frame(height: 48).background(NewLook.card2, in: Capsule())
                    }
                }
                .padding(.horizontal, 20)
                if let plot = info?.plot, !plot.isEmpty {
                    Text(plot).font(.callout).foregroundStyle(.white.opacity(0.85)).padding(.horizontal, 20).padding(.top, 6)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                if let cast = info?.cast, !cast.isEmpty { CastRow(line: cast).padding(.horizontal, 20) }
            }
            .foregroundStyle(.white)
            .padding(.bottom, 30)
        }
        .ignoresSafeArea(edges: .top)
        .background(Color.black)
        .toolbarBackground(.hidden, for: .navigationBar)
        .task { info = await library.filmInfo(film) }
    }

    private func round(_ symbol: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.headline).foregroundStyle(.white)
                .frame(width: 48, height: 48).background(NewLook.card2, in: Circle())
        }
    }
}

// MARK: Zoom into a poster (iOS 18; a plain push before)

struct ZoomSource: ViewModifier {
    let id: String
    let ns: Namespace.ID?
    func body(content: Content) -> some View {
        if #available(iOS 18.0, *), let ns { content.matchedTransitionSource(id: id, in: ns) } else { content }
    }
}

struct ZoomInto: ViewModifier {
    let id: String
    let ns: Namespace.ID?
    func body(content: Content) -> some View {
        if #available(iOS 18.0, *), let ns { content.navigationTransition(.zoom(sourceID: id, in: ns)) } else { content }
    }
}

// MARK: Films and Series

/// Films or Series as a place to browse, not a list of groups: a big picture of something new, what's left to
/// finish, the Top 10 with big numbers, the groups as picture tiles, collections, then rows. A poster zooms
/// open into its page.
struct NLVod: View {
    let kind: Kind
    @Environment(Library.self) private var library
    @State private var playing: Channel?
    @State private var path = NavigationPath()
    @State private var page = 0
    @Namespace private var zoom

    var body: some View {
        NavigationStack(path: $path) {
            ScrollView {
                VStack(alignment: .leading, spacing: 30) {
                    ZStack(alignment: .top) {
                        if noHero { Color.clear.frame(height: 110) } else { hero }
                        topBar
                    }
                    sections
                }
                .padding(.bottom, 30)
            }
            .ignoresSafeArea(edges: .top)
            .background(Color.black)
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: FilmLink.self) { f in
                NLFilm(film: f.film, playing: $playing).modifier(ZoomInto(id: f.film.id, ns: zoom))
            }
            .navigationDestination(for: Channel.self) { s in
                SeriesView(series: s, playing: $playing).modifier(ZoomInto(id: s.id, ns: zoom))
            }
            .navigationDestination(for: String.self) { g in NLGrid(kind: kind, group: g, zoom: zoom) }
            .onAppear {
                #if DEBUG
                if path.isEmpty, kind == .movie, UserDefaults.standard.bool(forKey: "openFilm"),
                   let film = library.newest(.movie, limit: 1).first { path.append(FilmLink(film: film)) }
                if path.isEmpty, let g = UserDefaults.standard.string(forKey: "openGroup"), !g.isEmpty { path.append(g) }
                #endif
            }
        }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
    }

    private var title: String { kind == .series ? "Series" : "Films" }
    private var noHero: Bool {
        #if DEBUG
        UserDefaults.standard.bool(forKey: "nlNoHero")
        #else
        false
        #endif
    }

    private var topBar: some View {
        HStack {
            Text(title).font(.largeTitle.bold()).foregroundStyle(.white)
            Spacer()
            AccountButton()
                .foregroundStyle(.white)
                .frame(width: 40, height: 40).background(.ultraThinMaterial, in: Circle())
        }
        .padding(.horizontal, 16)
        .padding(.top, 54)
    }

    private var hero: some View {
        let items = Array(library.newest(kind).prefix(6))
        return TabView(selection: $page) {
            ForEach(Array(items.enumerated()), id: \.element.id) { i, ch in
                VodLink(item: ch) {
                    ZStack(alignment: .bottom) {
                        Color.clear.overlay { RemoteImage(url: ch.logo, points: 500) { DrawnPoster(name: ch.name) } }.clipped()
                        LinearGradient(colors: [.black.opacity(0.5), .clear, .clear, .black.opacity(0.85), .black],
                                       startPoint: .top, endPoint: .bottom)
                        VStack(spacing: 8) {
                            Text("NEW").font(.caption.weight(.heavy)).tracking(2).foregroundStyle(Theme.accent)
                            Text(ch.name).font(.system(size: 32, weight: .heavy)).multilineTextAlignment(.center)
                                .lineLimit(2).minimumScaleFactor(0.7)
                            Text([ch.rating.isEmpty ? "" : "★ \(ch.rating)", ch.group].filter { !$0.isEmpty }.joined(separator: "  ·  "))
                                .font(.subheadline).foregroundStyle(.white.opacity(0.75))
                            Label(kind == .series ? "Episodes" : "Play", systemImage: "play.fill")
                                .font(.headline).foregroundStyle(.black)
                                .padding(.horizontal, 34).padding(.vertical, 12)
                                .background(.white, in: Capsule())
                                .padding(.top, 6)
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 24).padding(.bottom, 36)
                    }
                    .modifier(ZoomSource(id: ch.id, ns: zoom))
                }
                .buttonStyle(.plain)
                .tag(i)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .always))
        .frame(height: 470)
    }


    @ViewBuilder private var sections: some View {
        let going = library.continueWatching(kind)
        let top = library.topTen(kind)
        let groups = library.groups(kind)
        let sets = kind == .movie ? library.collections() : []
        if !going.isEmpty {
            NLRow(title: "Continue watching") {
                ForEach(going.prefix(12), id: \.0.id) { ch, w in UpNextCard(channel: ch, watch: w, playing: $playing) }
            }
        }
        if !top.isEmpty {
            NLRow(title: "Top 10") {
                ForEach(Array(top.enumerated()), id: \.element.id) { i, ch in
                    VodLink(item: ch) {
                        HStack(alignment: .bottom, spacing: -14) {
                            Text("\(i + 1)").font(.system(size: 96, weight: .black, design: .rounded))
                                .foregroundStyle(Color(white: 0.16))
                                .shadow(color: .white.opacity(0.7), radius: 0, x: 1, y: 1)
                                .shadow(color: .white.opacity(0.7), radius: 0, x: -1, y: -1)
                                .frame(height: 100, alignment: .bottom)
                                .offset(y: 14)
                            poster(ch, width: 110)
                        }
                    }
                    .buttonStyle(.plain)
                    .modifier(ZoomSource(id: ch.id, ns: zoom))
                }
            }
        }
        if groups.count > 1 {
            VStack(alignment: .leading, spacing: 12) {
                Text("Browse").font(.title3.bold()).foregroundStyle(.white).padding(.horizontal, 16)
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHGrid(rows: [GridItem(.fixed(96)), GridItem(.fixed(96))], spacing: 12) {
                        ForEach(groups.prefix(24), id: \.self) { g in
                            NavigationLink(value: g) { GroupTile(kind: kind, group: g) }.buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                }
            }
        }
        if !sets.isEmpty {
            NLRow(title: "Collections") {
                ForEach(sets.prefix(10), id: \.name) { c in CollectionTile(collection: c) }
            }
        }
        ForEach(groups.prefix(8), id: \.self) { g in
            let list = Array(library.groupItems(kind, g).prefix(20))
            if !list.isEmpty {
                VStack(alignment: .leading, spacing: 12) {
                    NavigationLink(value: g) {
                        HStack(spacing: 4) {
                            Text(g).font(.title3.bold()).lineLimit(1)
                            Image(systemName: "chevron.right").font(.subheadline.weight(.bold)).foregroundStyle(.secondary)
                            Spacer()
                        }
                        .foregroundStyle(.white)
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 16)
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(alignment: .top, spacing: 12) {
                            ForEach(list) { ch in
                                VodLink(item: ch) { poster(ch, width: 120) }
                                    .buttonStyle(.plain)
                                    .modifier(ZoomSource(id: ch.id, ns: zoom))
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                }
            }
        }
    }

    private func poster(_ ch: Channel, width: CGFloat) -> some View {
        Color.clear
            .frame(width: width, height: width * 1.5)
            .overlay { RemoteImage(url: ch.logo, points: width * 1.5) { DrawnPoster(name: ch.name) } }
            .overlay(alignment: .topLeading) { RatingBadge(rating: ch.rating) }
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

/// A group as a wide tile: its name over three of its posters fanned out, on a colour of its own.
struct GroupTile: View {
    let kind: Kind
    let group: String
    @Environment(Library.self) private var library

    var body: some View {
        let three = Array(library.groupItems(kind, group).prefix(3))
        ZStack(alignment: .bottomLeading) {
            RoundedRectangle(cornerRadius: 16, style: .continuous).fill(Artwork.hue(group).0.gradient)
            HStack(spacing: -22) {
                ForEach(Array(three.enumerated()), id: \.element.id) { i, ch in
                    Color.clear.frame(width: 48, height: 72)
                        .overlay { RemoteImage(url: ch.logo, points: 72) { DrawnPoster(name: ch.name) } }
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                        .rotationEffect(.degrees(Double(i - 1) * 8))
                        .shadow(radius: 4)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .trailing)
            .padding(.trailing, 14)
            Text(group).font(.headline.weight(.bold)).foregroundStyle(.white).lineLimit(2)
                .frame(width: 110, alignment: .leading)
                .padding(12)
        }
        .frame(width: 236, height: 96)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}

/// A film collection as a wide card: its posters side by side and how many films.
struct CollectionTile: View {
    let collection: Collections.Collection

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 2) {
                ForEach(collection.films.prefix(3)) { ch in
                    Color.clear.frame(width: 80, height: 120)
                        .overlay { RemoteImage(url: ch.logo, points: 120) { DrawnPoster(name: ch.name) } }
                        .clipped()
                }
            }
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Text(collection.name).font(.caption.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
            Text("\(collection.films.count) films").font(.caption2).foregroundStyle(.secondary)
        }
    }
}

/// One group in full: posters three across, each zooming open.
struct NLGrid: View {
    let kind: Kind
    let group: String
    let zoom: Namespace.ID
    @Environment(Library.self) private var library

    var body: some View {
        let list = library.groupItems(kind, group)
        ScrollView {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 3), spacing: 14) {
                ForEach(list) { ch in
                    VodLink(item: ch) {
                        VStack(alignment: .leading, spacing: 5) {
                            Color.clear.aspectRatio(2 / 3, contentMode: .fit)
                                .overlay { RemoteImage(url: ch.logo, points: 180) { DrawnPoster(name: ch.name) } }
                                .overlay(alignment: .topLeading) { RatingBadge(rating: ch.rating) }
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            Text(ch.name).font(.caption).foregroundStyle(.white).lineLimit(1)
                        }
                    }
                    .buttonStyle(.plain)
                    .modifier(ZoomSource(id: ch.id, ns: zoom))
                }
            }
            .padding(16)
        }
        .background(Color.black)
        .navigationTitle(group)
        .toolbarBackground(Color.black, for: .navigationBar)
    }
}

/// Opens a film's page or a series' episodes.
struct VodLink<Label: View>: View {
    let item: Channel
    @ViewBuilder let label: Label
    var body: some View {
        if item.kind == .series {
            NavigationLink(value: item) { label }
        } else {
            NavigationLink(value: FilmLink(film: item)) { label }
        }
    }
}

/// The channel last watched as a big card at the top of Live TV: its colour, logo, what's on, how far in and
/// what's next, one tap back into it (the preview iMPlayer keeps at the top of its live screen).
struct NLOnNow: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let now = library.nowPlaying(channel)
        Button { playing = DownloadCenter.shared.playable(channel) } label: {
            ZStack(alignment: .bottomLeading) {
                LinearGradient(colors: [Artwork.hue(channel.name).0, Artwork.hue(channel.name).1.opacity(0.6), .black],
                               startPoint: .topTrailing, endPoint: .bottomLeading)
                RemoteImage(url: channel.logo, points: 140, fit: true) {
                    Text(Artwork.initials(channel.name)).font(.system(size: 54, weight: .heavy, design: .rounded))
                        .foregroundStyle(.white.opacity(0.9))
                }
                .frame(width: 130, height: 80)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                .padding(18)
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        Circle().fill(.red).frame(width: 8, height: 8)
                        Text("LIVE  ·  \(channel.name)").font(.caption.weight(.heavy)).tracking(0.8)
                    }
                    Text(now?.title ?? channel.name).font(.title2.bold()).lineLimit(2)
                    if let now {
                        let len = Double(now.stop - now.start)
                        ProgressView(value: len > 0 ? min(max(Double(nowMs() - now.start) / len, 0), 1) : 0)
                            .tint(.white)
                        if let next = library.schedule(channel).first(where: { $0.start >= now.stop }) {
                            Text("Next  \(next.title)").font(.footnote).foregroundStyle(.white.opacity(0.7)).lineLimit(1)
                        }
                    }
                }
                .foregroundStyle(.white)
                .padding(18)
                Image(systemName: "play.circle.fill").font(.system(size: 44)).foregroundStyle(.white)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    .padding(18)
            }
            .frame(height: 210)
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}
