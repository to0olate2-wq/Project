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
                    hero
                    rows
                }
                .padding(.bottom, 30)
            }
            .ignoresSafeArea(edges: .top)
            .background(Color.black)
            .toolbar(.hidden, for: .navigationBar)
            .overlay(alignment: .top) { topBar }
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
        .frame(height: 560)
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
