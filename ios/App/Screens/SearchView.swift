import PlayerCore
import SwiftUI

/// One search over everything in the playlist: live channels, films, series, and what's on the TV guide.
struct SearchView: View {
    @Environment(Library.self) private var library
    @State private var query = UserDefaults.standard.string(forKey: "searchFor") ?? ""
    @State private var found = Found()
    @State private var playing: Channel?
    @State private var path = NavigationPath()
    @State private var picked: GuideHit?
    @AppStorage("recentSearches") private var recentText = ""

    struct Found: Sendable {
        var live: [Channel] = []
        var films: [Channel] = []
        var series: [Channel] = []
        var guide: [GuideHit] = []
        var isEmpty: Bool { live.isEmpty && films.isEmpty && series.isEmpty && guide.isEmpty }
    }

    var body: some View {
        NavigationStack(path: $path) {
            content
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
                .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always),
                            prompt: "Channels, films, series, programmes")
                .onSubmit(of: .search) { remember(query) }
        }
        .environment(\.openGuide) { ch in path.append(GuideFor(channel: ch)) }
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
        .sheet(item: $picked) { hit in
            ProgramSheet(channel: hit.channel, program: hit.program, playing: $playing)
                .presentationDetents([.medium, .large])
        }
        .task(id: query + "|" + (library.currentId ?? "") + "|\(library.channels.count)") { await look() }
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
            }
            .listStyle(.insetGrouped)
            .overlay {
                if found.isEmpty && !looking { ContentUnavailableView.search(text: query) }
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
                    .padding(.horizontal, 16).padding(.vertical, 6)
                }
                .listRowInsets(EdgeInsets())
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
        guard !q.isBlank else { found = Found(); return }
        // Wait for a pause in the typing.
        try? await Task.sleep(nanoseconds: 220_000_000)
        if Task.isCancelled { return }
        looking = true
        defer { looking = false }
        let live = library.items(.live), films = library.items(.movie), series = library.items(.series)
        let guide = library.guide
        let limit = self.limit
        let got = await Task.detached(priority: .userInitiated) { () -> Found in
            var f = Found()
            f.live = Search.rank(live, q, limit: limit) { $0.name }
            f.films = Search.rank(films, q, limit: limit) { $0.name }
            f.series = Search.rank(series, q, limit: limit) { $0.name }
            // Programmes from an hour ago on, soonest first, one per channel and title.
            let w = Search.words(q)
            let from = nowMs() - 3_600_000
            var byKey: [String: Channel] = [:]
            for ch in live where byKey[ch.epgKey] == nil { byKey[ch.epgKey] = ch }
            var hits: [GuideHit] = []
            var seen = Set<String>()
            for (key, progs) in guide {
                guard let ch = byKey[key] else { continue }
                for p in progs where p.stop > from && Search.score(p.title, w) != nil {
                    if seen.insert(key + "|" + p.title).inserted { hits.append(GuideHit(channel: ch, program: p)) }
                    if hits.count > 2_000 { break }
                }
            }
            hits.sort { $0.program.start < $1.program.start }
            f.guide = Array(hits.prefix(60))
            return f
        }.value
        if Task.isCancelled { return }
        found = got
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
