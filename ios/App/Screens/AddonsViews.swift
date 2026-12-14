import PlayerCore
import SwiftUI
import UIKit

/// The add-ons' own place (Android's add-on portal): Home, Films, Series and My list, a search across the
/// add-ons, each list opened whole, a title's page with its seasons and episodes, and its links.
struct AddonsPortal: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(Prefs.self) private var prefs
    private var store: AddonStore { AddonStore.shared }
    @State private var tab = AddonStore.Tab.home
    @State private var query = ""
    @State private var results: [AddonItem]?
    @State private var searching = false
    @State private var playing: Channel?
    @State private var adding = false
    @State private var managing = false
    @State private var path = NavigationPath()

    var body: some View {
        NavigationStack(path: $path) {
            Group {
                if store.links.isEmpty {
                    AddonsIntro { adding = true }
                } else if !query.trimmingCharacters(in: .whitespaces).isEmpty {
                    searchResults
                } else {
                    browse
                }
            }
            .navigationTitle("Add-ons")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        Button { adding = true } label: { Label("Add an add-on", systemImage: "plus") }
                        if !store.links.isEmpty {
                            Button { managing = true } label: { Label("Your add-ons", systemImage: "puzzlepiece.extension") }
                            Button { store.load(force: true) } label: { Label("Reload the lists", systemImage: "arrow.clockwise") }
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                    .accessibilityLabel("More")
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .automatic), prompt: "Search your add-ons")
            .navigationDestination(for: AddonItem.self) { item in AddonTitleView(item: item, playing: $playing) }
            .navigationDestination(for: AddonStore.Row.self) { r in AddonListView(row: r) }
            .navigationDestination(for: AddonResume.self) { r in AddonTitleView(item: r.item, onSeason: r.season, playing: $playing) }
        }
        .task { store.load() }
        .task(id: query) { await search() }
        .sheet(isPresented: $adding) { AddAddonSheet() }
        .sheet(isPresented: $managing) { NavigationStack { AddonsManageView() } }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
        #if DEBUG
        .task {
            let d = UserDefaults.standard
            if d.bool(forKey: "addonTitle"), let item = AddonStore.demoItems.first(where: { $0.type == "series" }) {
                path.append(item)
            }
        }
        #endif
    }

    private var browse: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 24) {
                Picker("Page", selection: $tab) {
                    ForEach(AddonStore.Tab.allCases) { Text($0.rawValue).tag($0) }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                if tab == .mine {
                    mine
                } else {
                    notes
                    if tab == .home && !store.watching.isEmpty { continueShelf }
                    ForEach(store.rows(for: tab)) { r in rowShelf(r) }
                }
            }
            .padding(.vertical, 12)
        }
        .refreshable { store.load(force: true) }
    }

    @ViewBuilder private var notes: some View {
        if store.loading && store.rows.isEmpty {
            HStack(spacing: 10) {
                ProgressView()
                Text("Asking your add-ons for their lists…").foregroundStyle(.secondary)
            }
            .padding(.horizontal)
        }
        ForEach(store.links.filter { store.broken[$0] != nil }, id: \.self) { link in
            Label("\(store.name(for: link)): \(store.broken[link] ?? "")", systemImage: "exclamationmark.triangle")
                .font(.footnote)
                .foregroundStyle(.orange)
                .padding(.horizontal)
        }
        if store.needsLists {
            StandardListsCard()
                .padding(.horizontal)
        }
    }

    private var continueShelf: some View {
        AddonShelf(title: "Continue watching") {
            ForEach(store.watching) { w in
                NavigationLink(value: AddonResume(w)) {
                    VStack(alignment: .leading, spacing: 6) {
                        AddonArt(url: w.poster, title: w.name)
                            .frame(width: 112, height: 168)
                            .overlay(alignment: .bottom) {
                                if w.dur > 0, !w.done {
                                    ProgressView(value: Double(w.pos), total: Double(w.dur))
                                        .tint(Theme.accent)
                                        .padding(6)
                                }
                            }
                        Text(w.name).font(.footnote.weight(.medium)).lineLimit(1)
                        Text(w.done ? "Next episode" : (w.label.isEmpty ? Self.left(w) : w.label))
                            .font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                    }
                    .frame(width: 112)
                }
                .buttonStyle(.plain)
                .contextMenu {
                    Button(role: .destructive) { store.forget(w) } label: {
                        Label("Remove from Continue watching", systemImage: "xmark")
                    }
                }
            }
        }
    }

    private static func left(_ w: AddonWatch) -> String {
        let mins = Int(max(w.dur - w.pos, 0) / 60_000)
        return mins > 0 ? "\(mins) min left" : "Film"
    }

    private func rowShelf(_ r: AddonStore.Row) -> some View {
        AddonShelf(title: r.title, all: r.catalog.paged || !r.catalog.genres.isEmpty ? r : nil) {
            if let items = store.rows[r.id] {
                if items.isEmpty {
                    Text("Nothing in this list right now.").font(.footnote).foregroundStyle(.secondary)
                } else {
                    ForEach(items.prefix(20)) { item in
                        NavigationLink(value: item) { AddonPoster(item: item) }.buttonStyle(.plain)
                    }
                }
            } else if let why = store.rowErrors[r.id] {
                Text(why).font(.footnote).foregroundStyle(.secondary).frame(width: 260, alignment: .leading)
            } else {
                ForEach(0..<4, id: \.self) { _ in
                    RoundedRectangle(cornerRadius: 10).fill(.quaternary).frame(width: 112, height: 168)
                }
            }
        }
    }

    @ViewBuilder private var mine: some View {
        let saved = prefs.settings.addonSaved
        if saved.isEmpty {
            ContentUnavailableView("Nothing in My list yet", systemImage: "bookmark",
                                   description: Text("Open a film or series and tap Add to My list to keep it here."))
                .padding(.top, 40)
        } else {
            AddonGrid(items: saved)
        }
    }

    @ViewBuilder private var searchResults: some View {
        if !store.canSearch {
            ContentUnavailableView("Your add-ons can't search", systemImage: "magnifyingglass",
                                   description: Text("Add one whose lists can be searched, like the standard lists."))
        } else if let results {
            if results.isEmpty {
                ContentUnavailableView.search(text: query)
            } else {
                ScrollView { AddonGrid(items: results).padding(.vertical, 12) }
            }
        } else {
            ProgressView("Searching…").frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespaces)
        results = nil
        guard !q.isEmpty else { return }
        try? await Task.sleep(for: .milliseconds(450))
        if Task.isCancelled { return }
        let found = await store.search(q)
        if !Task.isCancelled { results = found }
    }
}

/// A Continue watching card opens its title on the season it was left in.
struct AddonResume: Hashable {
    let item: AddonItem
    let season: Int?

    init(_ w: AddonWatch) {
        item = AddonItem(addonUrl: "", id: w.id, type: w.type, name: w.name, poster: w.poster)
        season = w.season
    }
}

/// No add-on yet: what they are, and what plays.
private struct AddonsIntro: View {
    let add: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                Image(systemName: "puzzlepiece.extension.fill")
                    .font(.system(size: 44))
                    .foregroundStyle(Theme.accent)
                Text("Films and series from add-ons").font(.title2.weight(.bold))
                VStack(alignment: .leading, spacing: 10) {
                    Text("Add-ons work like Stremio's: each one brings lists of films and series, and links to play them.")
                    Text("Add one with its link (it ends in manifest.json). The app comes with none: you choose your own.")
                    Text("Some add-ons bring the lists (the standard lists are Stremio's own); others only find links for the films in those lists. You need one of each.")
                    Text("Web links play in the app. Torrent links don't play on iPhone, so they are left out.")
                }
                .foregroundStyle(.secondary)
                Button(action: add) {
                    Label("Add an add-on", systemImage: "plus").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .padding(.top, 6)
            }
            .padding(24)
        }
    }
}

/// The add-ons added only find links: one tap adds Stremio's own lists to pick films from.
private struct StandardListsCard: View {
    @State private var busy = false
    @State private var problem: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("No lists to pick films from").font(.headline)
            Text("Your add-ons find links, but none of them brings lists of films and series. Stremio's standard lists bring posters and details, with no links of their own.")
                .font(.subheadline).foregroundStyle(.secondary)
            if let problem { Text(problem).font(.footnote).foregroundStyle(.orange) }
            Button {
                Task {
                    busy = true
                    defer { busy = false }
                    do { AddonStore.shared.add(try await AddonStore.shared.check(Addons.standardLists)) } catch { problem = AddonStore.reason(error) }
                }
            } label: {
                if busy { ProgressView() } else { Text("Add the standard lists") }
            }
            .buttonStyle(.bordered)
            .disabled(busy)
        }
        .padding()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 14))
    }
}

/// A row of posters with its heading, and See all when the list goes on.
private struct AddonShelf<Content: View>: View {
    let title: String
    var all: AddonStore.Row? = nil
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).font(.title3.weight(.semibold)).lineLimit(1)
                Spacer()
                if let all { NavigationLink("See all", value: all).font(.subheadline) }
            }
            .padding(.horizontal)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) { content }.padding(.horizontal)
            }
        }
    }
}

/// A poster, or the title on a soft colour while there's none.
struct AddonArt: View {
    let url: String
    let title: String

    var body: some View {
        AsyncImage(url: URL(string: url)) { phase in
            if let image = phase.image {
                image.resizable().scaledToFill()
            } else {
                ZStack {
                    LinearGradient(colors: [Theme.accent.opacity(0.55), Theme.accent.opacity(0.2)], startPoint: .topLeading, endPoint: .bottomTrailing)
                    Text(title)
                        .font(.footnote.weight(.semibold))
                        .multilineTextAlignment(.center)
                        .foregroundStyle(.white)
                        .padding(8)
                }
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: 10))
    }
}

struct AddonPoster: View {
    let item: AddonItem
    var width: CGFloat = 112

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            AddonArt(url: item.poster, title: item.name)
                .frame(width: width, height: width * 1.5)
            Text(item.name).font(.footnote.weight(.medium)).lineLimit(1)
            Text([item.year, item.rating.isEmpty ? "" : "★ \(item.rating)"].filter { !$0.isEmpty }.joined(separator: " · "))
                .font(.caption2).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(width: width)
        .accessibilityElement(children: .combine)
    }
}

private struct AddonGrid: View {
    let items: [AddonItem]
    var onLast: (() -> Void)? = nil

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 104), spacing: 12, alignment: .top)], spacing: 16) {
            ForEach(items) { item in
                NavigationLink(value: item) { AddonPoster(item: item, width: 104) }
                    .buttonStyle(.plain)
                    .onAppear { if item.id == items.last?.id { onLast?() } }
            }
        }
        .padding(.horizontal)
    }
}

/// One list opened whole: its picks (genre or year) and page after page.
struct AddonListView: View {
    let row: AddonStore.Row
    @State private var genre: String?
    @State private var items: [AddonItem] = []
    @State private var skip = 0
    @State private var end = false
    @State private var busy = false
    @State private var problem: String?

    var body: some View {
        ScrollView {
            AddonGrid(items: items) { Task { await more() } }
                .padding(.vertical, 12)
            if busy {
                ProgressView().padding()
            } else if let problem {
                VStack(spacing: 8) {
                    Text(problem).foregroundStyle(.secondary)
                    Button("Try again") { Task { await more() } }
                }
                .padding()
            } else if items.isEmpty && end {
                ContentUnavailableView("Nothing in this list", systemImage: "film")
            }
        }
        .navigationTitle(row.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !row.catalog.genres.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Menu {
                        if !row.catalog.genreRequired {
                            Button { pick(nil) } label: { pickLabel("Everything", genre == nil) }
                        }
                        ForEach(row.catalog.genres, id: \.self) { g in
                            Button { pick(g) } label: { pickLabel(g, genre == g) }
                        }
                    } label: {
                        Label(genre ?? "Everything", systemImage: "line.3.horizontal.decrease.circle")
                    }
                }
            }
        }
        .task {
            guard items.isEmpty && !end else { return }
            genre = row.firstPick
            await more()
        }
    }

    @ViewBuilder private func pickLabel(_ text: String, _ on: Bool) -> some View {
        if on { Label(text, systemImage: "checkmark") } else { Text(text) }
    }

    private func pick(_ g: String?) {
        genre = g
        items = []
        skip = 0
        end = false
        problem = nil
        Task { await more() }
    }

    private func more() async {
        guard !busy, !end else { return }
        busy = true
        problem = nil
        defer { busy = false }
        let asked = genre
        do {
            let page = try await AddonStore.shared.page(row, genre: asked, skip: skip)
            guard asked == genre else { return }
            let known = Set(items.map(\.id))
            let fresh = page.filter { !known.contains($0.id) }
            items += fresh
            skip += page.count
            if !row.catalog.paged || fresh.isEmpty { end = true }
        } catch {
            problem = AddonStore.reason(error)
        }
    }
}

/// A film's or series' page: its details, My list, and its links (a series' by episode).
struct AddonTitleView: View {
    let item: AddonItem
    var onSeason: Int? = nil
    @Binding var playing: Channel?
    @Environment(Prefs.self) private var prefs
    private var store: AddonStore { AddonStore.shared }
    @State private var meta: AddonMeta?
    @State private var loaded = false
    @State private var season: Int?
    @State private var streams: AddonStreams?
    @State private var episode: AddonVideo?

    private var isSeries: Bool { item.type == "series" }
    private var seasons: [Int] {
        var out: [Int] = []
        for v in meta?.videos ?? [] where !out.contains(v.season) { out.append(v.season) }
        return out
    }

    var body: some View {
        List {
            Section { header }
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
            if !loaded {
                Section { HStack { ProgressView(); Text("Getting the details…").foregroundStyle(.secondary) } }
            } else if meta == nil {
                Section { Text("Your add-ons have no details for this title. Its links may still play.").foregroundStyle(.secondary) }
            }
            if isSeries {
                episodesSection
            } else {
                AddonLinksSection(streams: streams, playWord: watchFor(item.id).map { _ in "Resume" } ?? "Play") { s in
                    playing = store.play(s, title: item, meta: meta, video: nil)
                }
            }
            if let meta, !meta.cast.isEmpty || !meta.director.isEmpty {
                Section("People") {
                    if !meta.director.isEmpty { LabeledContent("Directed by", value: meta.director.joined(separator: ", ")) }
                    if !meta.cast.isEmpty { Text(meta.cast.joined(separator: ", ")).font(.subheadline) }
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle(meta?.name ?? item.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { store.toggleSaved(savedItem) } label: {
                    Image(systemName: store.isSaved(savedItem) ? "bookmark.fill" : "bookmark")
                }
                .accessibilityLabel(store.isSaved(savedItem) ? "Remove from My list" : "Add to My list")
            }
        }
        .task {
            guard !loaded else { return }
            if store.addons.isEmpty { store.load() }
            meta = await store.meta(item)
            loaded = true
            season = onSeason.flatMap { s in seasons.contains(s) ? s : nil } ?? seasons.first(where: { $0 > 0 }) ?? seasons.first
            if !isSeries { streams = await store.streams(type: item.type, id: item.id) }
        }
        .sheet(item: $episode) { v in
            AddonEpisodeLinks(item: item, meta: meta, video: v) { ch in
                episode = nil
                playing = ch
            }
            .presentationDetents([.medium, .large])
        }
    }

    /// What My list keeps: the title as the list showed it, with its poster.
    private var savedItem: AddonItem {
        var s = item
        if s.poster.isEmpty { s.poster = meta?.poster ?? "" }
        if s.year.isEmpty { s.year = meta?.year ?? "" }
        if s.name.isEmpty { s.name = meta?.name ?? "" }
        return s
    }

    private func watchFor(_ videoId: String) -> AddonWatch? {
        store.watching.first { $0.videoId == videoId && !$0.done && $0.pos > 0 }
    }

    private var header: some View {
        HStack(alignment: .top, spacing: 14) {
            AddonArt(url: item.poster.isEmpty ? (meta?.poster ?? "") : item.poster, title: item.name)
                .frame(width: 110, height: 165)
            VStack(alignment: .leading, spacing: 6) {
                Text(meta?.name ?? item.name).font(.title3.weight(.bold)).lineLimit(3)
                let facts = [meta?.year ?? item.year, meta?.runtime ?? "", (meta?.rating ?? item.rating).isEmpty ? "" : "★ \(meta?.rating ?? item.rating)"]
                    .filter { !$0.isEmpty }
                if !facts.isEmpty { Text(facts.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary) }
                if let g = meta?.genres, !g.isEmpty { Text(g.prefix(3).joined(separator: ", ")).font(.caption).foregroundStyle(.secondary) }
                if let d = meta?.description, !d.isEmpty {
                    Text(d).font(.footnote).lineLimit(6).padding(.top, 2)
                }
            }
        }
        .padding(.vertical, 8)
    }

    @ViewBuilder private var episodesSection: some View {
        if let meta, !meta.videos.isEmpty {
            if let up = upNext(meta) {
                Section {
                    Button { episode = up.1 } label: {
                        Label(up.0, systemImage: "play.fill").font(.headline)
                    }
                }
            }
            Section {
                ForEach(meta.videos.filter { $0.season == season }) { v in
                    Button { episode = v } label: { EpisodeLine(video: v, watch: watchFor(v.id)) }
                        .buttonStyle(.plain)
                }
            } header: {
                if seasons.count > 1 {
                    Picker("Season", selection: Binding(get: { season ?? seasons[0] }, set: { season = $0 })) {
                        ForEach(seasons, id: \.self) { s in Text(s == 0 ? "Extras" : "Season \(s)").tag(s) }
                    }
                    .pickerStyle(.menu)
                    .textCase(nil)
                } else {
                    Text(seasons.first == 0 ? "Extras" : "Season \(seasons.first ?? 1)")
                }
            }
        } else if loaded {
            Section { Text("No episodes listed.").foregroundStyle(.secondary) }
        }
    }

    /// The big button: the episode left off, or the next one after it, or the first.
    private func upNext(_ meta: AddonMeta) -> (String, AddonVideo)? {
        let eps = meta.videos.filter { $0.season > 0 }
        guard let first = eps.first else { return nil }
        guard let left = store.watching.first(where: { $0.type == "series" && $0.id == item.id }),
              let i = eps.firstIndex(where: { $0.id == left.videoId }) else {
            return ("Play S\(first.season) E\(first.episode)", first)
        }
        if left.done {
            return i + 1 < eps.count ? ("Next: S\(eps[i + 1].season) E\(eps[i + 1].episode)", eps[i + 1]) : nil
        }
        return ("Resume S\(eps[i].season) E\(eps[i].episode)", eps[i])
    }
}

private struct EpisodeLine: View {
    let video: AddonVideo
    let watch: AddonWatch?

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("\(video.episode). \(video.title.isEmpty ? "Episode \(video.episode)" : video.title)")
                    .font(.body.weight(.medium)).lineLimit(2)
                Spacer()
                if !video.released.isEmpty { Text(video.released).font(.caption).foregroundStyle(.secondary) }
            }
            if !video.overview.isEmpty { Text(video.overview).font(.caption).foregroundStyle(.secondary).lineLimit(2) }
            if let watch, watch.dur > 0 {
                ProgressView(value: Double(watch.pos), total: Double(watch.dur)).tint(Theme.accent)
            }
        }
        .contentShape(Rectangle())
    }
}

/// An episode's links, over the series' page.
private struct AddonEpisodeLinks: View {
    let item: AddonItem
    let meta: AddonMeta?
    let video: AddonVideo
    let play: (Channel) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var streams: AddonStreams?

    var body: some View {
        NavigationStack {
            List {
                AddonLinksSection(streams: streams, playWord: "Play") { s in
                    play(AddonStore.shared.play(s, title: item, meta: meta, video: video))
                }
            }
            .navigationTitle(AddonStore.episodeLabel(video))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .task { streams = await AddonStore.shared.streams(type: item.type, id: video.id) }
    }
}

/// The links: one-tap Play with the best one (like the one picked last), then all of them, and what was left out.
struct AddonLinksSection: View {
    let streams: AddonStreams?
    let playWord: String
    let play: (AddonStream) -> Void

    var body: some View {
        if let streams {
            if let best = AddonStore.shared.best(streams) {
                Section {
                    Button { play(best) } label: {
                        let what = [Addons.quality(best), best.addonName].filter { !$0.isEmpty }.joined(separator: " · ")
                        Label(what.isEmpty ? playWord : "\(playWord) · \(what)", systemImage: "play.fill")
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 8, trailing: 0))
                    .listRowBackground(Color.clear)
                }
            }
            Section("Links") {
                if streams.playable.isEmpty {
                    Text("No links that play in the app.").foregroundStyle(.secondary)
                }
                ForEach(streams.playable) { s in
                    Button { play(s) } label: { StreamLine(stream: s) }.buttonStyle(.plain)
                }
            }
            let left = leftOut(streams)
            if !left.isEmpty {
                Section { Text(left).font(.footnote).foregroundStyle(.secondary) }
            }
        } else {
            Section { HStack { ProgressView(); Text("Asking your add-ons…").foregroundStyle(.secondary) } }
        }
    }

    private func leftOut(_ st: AddonStreams) -> String {
        var lines: [String] = []
        if st.torrents > 0 { lines.append("\(st.torrents) torrent link\(st.torrents == 1 ? "" : "s") not shown: torrents don't play on iPhone.") }
        if st.others > 0 { lines.append("\(st.others) link\(st.others == 1 ? "" : "s") for other apps not shown.") }
        if !st.failed.isEmpty { lines.append("Didn't answer: \(st.failed.joined(separator: ", ")).") }
        return lines.joined(separator: "\n")
    }
}

private struct StreamLine: View {
    let stream: AddonStream

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            let q = Addons.quality(stream)
            Text(q.isEmpty ? "Link" : q)
                .font(.caption.weight(.bold))
                .frame(width: 52)
                .padding(.vertical, 4)
                .background(Theme.accent.opacity(0.2), in: RoundedRectangle(cornerRadius: 6))
            VStack(alignment: .leading, spacing: 2) {
                Text(stream.name.replacingOccurrences(of: "\n", with: " · ")).font(.subheadline.weight(.medium)).lineLimit(2)
                if !stream.description.isEmpty {
                    Text(stream.description).font(.caption).foregroundStyle(.secondary).lineLimit(3)
                }
                if !stream.subs.isEmpty {
                    Label("Subtitles", systemImage: "captions.bubble").font(.caption2).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
        }
        .contentShape(Rectangle())
    }
}

/// Paste an add-on's link: it's checked before it's added.
struct AddAddonSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var link = ""
    @State private var checking = false
    @State private var problem: String?
    @FocusState private var focused: Bool

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("https://…/manifest.json", text: $link, axis: .vertical)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .keyboardType(.URL)
                        .focused($focused)
                        .onSubmit { Task { await add() } }
                    if UIPasteboard.general.hasStrings || UIPasteboard.general.hasURLs {
                        Button { link = UIPasteboard.general.string ?? UIPasteboard.general.url?.absoluteString ?? link } label: {
                            Label("Paste", systemImage: "doc.on.clipboard")
                        }
                    }
                } header: {
                    Text("The add-on's link")
                } footer: {
                    Text(problem ?? "It ends in manifest.json. The app comes with no add-ons: you choose your own.")
                        .foregroundStyle(problem == nil ? Color.secondary : Color.orange)
                }
                if !AddonStore.shared.links.contains(Addons.standardLists) {
                    Section {
                        Button("Use Stremio's standard lists") { link = Addons.standardLists + "/manifest.json" }
                    } footer: {
                        Text("Posters and details of films and series, with no links of their own. Add an add-on that finds links too.")
                    }
                }
            }
            .navigationTitle("Add an add-on")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if checking { ProgressView() } else {
                        Button("Add") { Task { await add() } }
                            .disabled(link.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
            .onAppear { focused = true }
            .onChange(of: link) { problem = nil }
        }
    }

    private func add() async {
        guard !checking else { return }
        checking = true
        defer { checking = false }
        do {
            let a = try await AddonStore.shared.check(link)
            AddonStore.shared.add(a)
            dismiss()
        } catch {
            problem = AddonStore.reason(error)
        }
    }
}

/// The add-ons added: what each brings, in order, and removing one.
struct AddonsManageView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(Prefs.self) private var prefs
    @State private var adding = false
    var inSettings = false

    var body: some View {
        List {
            AddonsSettingsRows()
            Section {
                Button { adding = true } label: { Label("Add an add-on", systemImage: "plus") }
            } footer: {
                Text("Lists show in the order of the add-ons here. Torrent links don't play on iPhone and are left out.")
            }
        }
        .navigationTitle("Your add-ons")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !inSettings { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            ToolbarItem(placement: .topBarLeading) { EditButton() }
        }
        .sheet(isPresented: $adding) { AddAddonSheet() }
        .task { AddonStore.shared.load() }
    }
}

/// One row per add-on: its name and what it brings.
struct AddonsSettingsRows: View {
    @Environment(Prefs.self) private var prefs

    var body: some View {
        let store = AddonStore.shared
        Section {
            if prefs.settings.addons.isEmpty {
                Text("None yet").foregroundStyle(.secondary)
            }
            ForEach(prefs.settings.addons, id: \.self) { link in
                VStack(alignment: .leading, spacing: 2) {
                    Text(store.name(for: link)).font(.body.weight(.medium))
                    Text(store.line(for: link)).font(.caption)
                        .foregroundStyle(store.broken[link] != nil ? Color.orange : Color.secondary)
                    Text(AddonStore.host(link)).font(.caption2).foregroundStyle(.tertiary).lineLimit(1)
                }
                .contextMenu {
                    Button { UIPasteboard.general.string = Addons.manifestURL(link) } label: { Label("Copy its link", systemImage: "doc.on.doc") }
                    Button(role: .destructive) { store.remove(link) } label: { Label("Remove", systemImage: "trash") }
                }
            }
            .onDelete { idx in for i in idx.sorted(by: >) { store.remove(prefs.settings.addons[i]) } }
            .onMove { from, to in store.move(from: from, to: to) }
        }
    }
}
