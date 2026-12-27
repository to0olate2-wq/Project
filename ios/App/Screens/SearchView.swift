import PlayerCore
import SwiftUI

/// One search over everything in the playlist: live channels, films, series, and what's on the TV guide; then the other
/// playlists' channels, films and series.
struct SearchView: View {
    @Environment(Library.self) private var library
    @State private var query = UserDefaults.standard.string(forKey: "searchFor") ?? ""
    @State private var found = Found()
    @State private var elsewhere: [Elsewhere.Found] = []
    /// Another playlist is being opened for what was picked in it.
    @State private var going: String?
    @State private var playing: Channel?
    @State private var path = NavigationPath()
    @State private var picked: GuideHit?
    @AppStorage("recentSearches") private var recentText = ""
    /// The page comes in steps the first time: the search box, what's under it a frame later.
    @State private var step = 0

    struct Found: Sendable {
        var live: [Channel] = []
        var films: [Channel] = []
        var series: [Channel] = []
        var guide: [GuideHit] = []
        var isEmpty: Bool { live.isEmpty && films.isEmpty && series.isEmpty && guide.isEmpty }
    }

    var body: some View {
        NavigationStack(path: $path) {
            Group { if step > 0 || !query.isBlank { content } else { Color(.systemBackground) } }
                .navigationTitle("Search")
                .toolbar { ToolbarItem(placement: .topBarTrailing) { AccountButton() } }
                .navigationDestination(for: Channel.self) { series in SeriesView(series: series, playing: $playing) }
                .navigationDestination(for: FilmLink.self) { f in FilmView(film: f.film, playing: $playing) }
                .navigationDestination(for: PersonLink.self) { p in PersonView(name: p.name, playing: $playing) }
                .navigationDestination(for: GuideFor.self) { g in ScheduleView(channel: g.channel, playing: $playing) }
                .navigationDestination(for: SearchMore.self) { more in
                    List(more.items) { ch in ChannelRow(channel: ch, playing: $playing) }
                        .listStyle(.plain)
                        .navigationTitle(more.title)
                        .navigationBarTitleDisplayMode(.inline)
                }
                .navigationDestination(for: ElsewhereMore.self) { more in
                    List(more.items) { ch in ElsewhereRow(channel: ch) { go(more.playlist, ch) } }
                        .listStyle(.plain)
                        .navigationTitle(more.playlist.name)
                        .navigationBarTitleDisplayMode(.inline)
                }
                .overlay {
                    if let going {
                        VStack(spacing: 12) {
                            ProgressView().controlSize(.large)
                            Text("Opening \(going)").font(.subheadline.weight(.semibold))
                        }
                        .padding(26)
                        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                    }
                }
                .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                            prompt: "Channels, films, series, programmes")
                .onSubmit(of: .search) { remember(query) }
        }
        .onDisappear { Elsewhere.shared.forget() }
        .environment(\.openGuide) { ch in path.append(GuideFor(channel: ch)) }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
        .sheet(item: $picked) { hit in
            ProgramSheet(channel: hit.channel, program: hit.program, playing: $playing)
                .presentationDetents([.medium, .large])
        }
        .task(id: query + "|" + (library.currentId ?? "") + "|\(library.channels.count)") { await look() }
        .task {
            if step == 0 { try? await Task.sleep(for: .milliseconds(20)); step = 1 }
            // The names are made ready once the page stands, one list after the other.
            try? await Task.sleep(for: .milliseconds(400))
            for k in [Kind.live, .movie, .series] where !Task.isCancelled { _ = await library.nameIndex(k, ahead: true).value }
        }
    }

    @ViewBuilder private var content: some View {
        if query.isBlank {
            List {
                let recent = recents
                if !recent.isEmpty {
                    Section {
                        ForEach(recent, id: \.self) { r in
                            Button { query = r } label: { Label(r, systemImage: "clock.arrow.circlepath") }
                                .foregroundStyle(.primary)
                        }
                        .onDelete { set in
                            var l = recent
                            l.remove(atOffsets: set)
                            recentText = l.joined(separator: "\n")
                        }
                    } header: {
                        Text("Recent searches")
                    }
                }
            }
            .overlay {
                if recents.isEmpty {
                    ContentUnavailableView("Search everything", systemImage: "magnifyingglass",
                                           description: Text("Live channels, films, series and what's on the TV guide, in one place. Arabic and English both work."))
                }
            }
        } else {
            List {
                part("Live TV", found.live, all: .live)
                if !found.guide.isEmpty {
                    Section("On the TV guide") {
                        ForEach(found.guide.prefix(12)) { hit in guideRow(hit) }
                    }
                }
                part("Films", found.films, all: .movie)
                part("Series", found.series, all: .series)
                ForEach(elsewhere) { e in others(e) }
            }
            .listStyle(.insetGrouped)
            .overlay {
                if found.isEmpty && elsewhere.isEmpty && !looking { ContentUnavailableView.search(text: query) }
            }
        }
    }

    @State private var looking = false

    @ViewBuilder private func part(_ title: String, _ items: [Channel], all kind: Kind) -> some View {
        if !items.isEmpty && NewLook.on && kind != .live {
            // Films and series as posters to swipe through.
            Section(title) {
                ScrollView(.horizontal, showsIndicators: false) {
                    LazyHStack(alignment: .top, spacing: 12) {
                        ForEach(items.prefix(20)) { ch in PosterTile(channel: ch, playing: $playing) }
                    }
                    .padding(.top, 2).padding(.bottom, 16)
                }
                .scrollClipDisabled()
                .listRowInsets(EdgeInsets())
                .listRowBackground(Color.clear)
                .listRowSeparator(.hidden)
                if items.count > 20 {
                    NavigationLink("All \(items.count)\(items.count >= limit ? "+" : "")",
                                   value: SearchMore(title: title, items: items))
                }
            }
        } else if !items.isEmpty {
            Section(title) {
                ForEach(items.prefix(6)) { ch in ChannelRow(channel: ch, playing: $playing, onPage: false) }
                if items.count > 6 {
                    NavigationLink("All \(items.count)\(items.count >= limit ? "+" : "")",
                                   value: SearchMore(title: title, items: items))
                }
            }
        }
    }

    /// What another playlist has, after everything in the open one.
    private func others(_ e: Elsewhere.Found) -> some View {
        Section {
            ForEach(e.items.prefix(6)) { ch in ElsewhereRow(channel: ch) { go(e.playlist, ch) } }
            if e.items.count > 6 {
                NavigationLink("All \(e.items.count)\(e.items.count >= Elsewhere.limit ? "+" : "")", value: ElsewhereMore(playlist: e.playlist, items: e.items))
            }
        } header: {
            Text("In \(e.playlist.name)")
        } footer: {
            if e.id == elsewhere.last?.id { Text("Opening one of these changes to its playlist.") }
        }
    }

    /// Its playlist opens, then it: a channel plays, a film or series shows its page.
    private func go(_ p: Playlist, _ ch: Channel) {
        guard going == nil else { return }
        remember(query)
        going = p.name
        Task {
            let there = await library.go(to: p, for: ch)
            going = nil
            guard let there else { return }
            path = NavigationPath()
            if there.kind == .movie {
                path.append(FilmLink(film: there))
            } else if there.isSeriesFolder {
                path.append(there)
            } else {
                playing = there
            }
        }
    }

    private func guideRow(_ hit: GuideHit) -> some View {
        let now = nowMs()
        let on = hit.program.contains(now)
        return Button { picked = hit } label: {
            HStack(spacing: 12) {
                Logo(url: hit.channel.logo.isEmpty ? (library.guideLogos[hit.channel.epgKey] ?? "") : hit.channel.logo,
                     name: hit.channel.name)
                VStack(alignment: .leading, spacing: 2) {
                    Text(hit.program.title).lineLimit(1)
                    Text("\(hit.channel.name) · \(when(hit.program, now: now))")
                        .font(.subheadline).foregroundStyle(on ? Theme.accent : .secondary).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func when(_ p: Program, now: Int64) -> String {
        if p.contains(now) { return "On now" }
        let d = Date(timeIntervalSince1970: Double(p.start) / 1000)
        let time = d.formatted(date: .omitted, time: .shortened)
        if Calendar.current.isDateInToday(d) { return (p.stop <= now ? "Earlier today " : "Today ") + time }
        if Calendar.current.isDateInTomorrow(d) { return "Tomorrow " + time }
        if Calendar.current.isDateInYesterday(d) { return "Yesterday " + time }
        return d.formatted(.dateTime.weekday(.abbreviated).hour().minute())
    }

    private let limit = 500

    private func look() async {
        let q = query
        guard !q.isBlank else { found = Found(); elsewhere = []; Elsewhere.shared.forget(); return }
        looking = true
        defer { looking = false }
        async let live = library.find(.live, q, limit: limit)
        async let films = library.find(.movie, q, limit: limit)
        async let series = library.find(.series, q, limit: limit)
        var got = Found(live: await live, films: await films, series: await series)
        if Task.isCancelled { return }
        // The names at once; the guide's programmes, which are many more, after a pause in the typing.
        got.guide = found.guide.filter { Search.score($0.program.title, Search.words(q)) != nil }
        found = got
        let words = Search.words(q)
        elsewhere = library.others.compactMap { p in
            guard let e = elsewhere.first(where: { $0.id == p.id }) else { return nil }
            let left = e.items.filter { Search.score($0.name, words) != nil }
            return left.isEmpty ? nil : Elsewhere.Found(playlist: p, items: left)
        }
        try? await Task.sleep(nanoseconds: 220_000_000)
        if Task.isCancelled { return }
        let channels = library.items(.live), guide = library.guide
        let stop = StopFlag()
        got.guide = await withTaskCancellationHandler {
            await Task.detached(priority: .userInitiated) { Self.programmes(q, channels, guide, stop) }.value
        } onCancel: { stop.set() }
        if Task.isCancelled { return }
        found = got
        // Then the other playlists, once the typing rests.
        try? await Task.sleep(for: .milliseconds(150))
        if Task.isCancelled { return }
        var all: [Elsewhere.Found] = []
        await Elsewhere.shared.find(q, in: library) { e in
            all.append(e)
            elsewhere = elsewhere.filter { old in !all.contains { $0.id == old.id } } + all
        }
        if !Task.isCancelled { elsewhere = all }
    }

    /// Programmes from an hour ago on, soonest first, one for each channel and title.
    nonisolated private static func programmes(_ q: String, _ live: [Channel], _ guide: [String: [Program]], _ stop: StopFlag) -> [GuideHit] {
        let w = Search.byteWords(q)
        var room: [UInt8] = []
        let from = nowMs() - 3_600_000
        var hits: [GuideHit] = []
        var seen = Set<String>(), keys = Set<String>()
        for ch in live where !ch.epgKey.isEmpty && keys.insert(ch.epgKey).inserted {
            guard let progs = guide[ch.epgKey] else { continue }
            if stop.on { return [] }
            for p in progs where p.stop > from && Search.quickScore(p.title, w, &room) != nil {
                if seen.insert(ch.epgKey + "|" + p.title).inserted { hits.append(GuideHit(channel: ch, program: p)) }
            }
            if hits.count > 2_000 { break }
        }
        hits.sort { $0.program.start < $1.program.start }
        return Array(hits.prefix(60))
    }

    private var recents: [String] { recentText.split(separator: "\n").map(String.init) }

    private func remember(_ q: String) {
        let t = q.trimmingCharacters(in: .whitespaces)
        guard !t.isEmpty else { return }
        recentText = ([t] + recents.filter { $0.caseInsensitiveCompare(t) != .orderedSame }).prefix(8).joined(separator: "\n")
    }
}

struct GuideHit: Identifiable, Sendable {
    let channel: Channel
    let program: Program
    var id: String { channel.id + "|\(program.start)" }
}

struct SearchMore: Hashable {
    let title: String
    let items: [Channel]
}
