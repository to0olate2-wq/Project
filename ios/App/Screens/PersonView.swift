import PlayerCore
import SwiftUI

/// Opens an actor's or director's page.
struct PersonLink: Hashable {
    let name: String
}

/// The cast as a row of names to touch, each opening the person's page.
struct CastRow: View {
    let line: String
    var label = "Starring"

    var body: some View {
        let names = People.castNames(line)
        if !names.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                Text(label).font(.subheadline).foregroundStyle(.secondary)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(names, id: \.self) { n in
                            NavigationLink(value: PersonLink(name: n)) {
                                Text(n).font(.subheadline.weight(.medium))
                                    .padding(.horizontal, 12).padding(.vertical, 7)
                                    .background(.quaternary, in: Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }
}

/// An actor's page, as on Android (8.29): their photo and story, what of theirs is in your playlist, then all
/// their films and series. From Wikidata and Wikipedia: free, nothing to set up.
struct PersonView: View {
    let name: String
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var person: People.Person?
    @State private var about: People.About?
    @State private var bio = ""
    @State private var films: [People.Title] = []
    @State private var series: [People.Title] = []
    /// Their films and series that your playlist has.
    @State private var yours: [(People.Title, Channel)] = []
    @State private var state = "loading" // loading, found, notFound, failed

    var body: some View {
        List {
            Section {
                HStack(spacing: 16) {
                    RemoteImage(url: about?.photo ?? person?.photo ?? "", points: 100) {
                        Image(systemName: "person.crop.circle.fill").resizable().foregroundStyle(.tertiary)
                    }
                    .frame(width: 92, height: 92)
                    .clipShape(Circle())
                    VStack(alignment: .leading, spacing: 4) {
                        Text(about?.name ?? name).font(.title2.bold())
                        if let line = about?.line, !line.isEmpty { Text(line).font(.subheadline).foregroundStyle(.secondary) }
                        if let born = bornLine { Text(born).font(.footnote).foregroundStyle(.secondary) }
                    }
                }
                .listRowBackground(Color.clear)
                if !bio.isEmpty {
                    Text(bio).font(.callout).lineLimit(8)
                }
            }
            switch state {
            case "loading":
                ProgressView().frame(maxWidth: .infinity)
            case "notFound":
                Text("Wikidata doesn't know this name yet.").foregroundStyle(.secondary)
            case "failed":
                Text("Couldn't reach Wikidata. Check the internet and try again.").foregroundStyle(.secondary)
                Button("Try Again") { state = "loading"; Task { await load() } }
            default:
                if !yours.isEmpty {
                    Section("In your playlist") {
                        ScrollView(.horizontal, showsIndicators: false) {
                            LazyHStack(alignment: .top, spacing: 12) {
                                ForEach(yours, id: \.1.id) { _, ch in PosterTile(channel: ch, playing: $playing) }
                            }
                            .padding(.horizontal, 16)
                        }
                        .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))
                        .listRowBackground(Color.clear)
                    }
                }
                if !films.isEmpty { titles("Films", films) }
                if !series.isEmpty { titles("Series", series) }
            }
        }
        .navigationTitle(about?.name ?? name)
        .navigationBarTitleDisplayMode(.inline)
        .task(id: name) { await load() }
    }

    private var bornLine: String? {
        guard let a = about, !a.born.isEmpty else { return nil }
        var s = "Born " + a.born
        if !a.place.isEmpty { s += " in " + a.place }
        if !a.died.isEmpty { s += " · died " + a.died }
        return s
    }

    private func titles(_ heading: String, _ list: [People.Title]) -> some View {
        Section(heading) {
            ForEach(list.prefix(60)) { t in
                HStack(spacing: 12) {
                    RemoteImage(url: t.poster, points: 60) { DrawnPoster(name: t.name) }
                        .frame(width: 40, height: 60)
                        .clipShape(RoundedRectangle(cornerRadius: 5))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(t.name).lineLimit(2)
                        if let y = t.year { Text(String(y)).font(.footnote).foregroundStyle(.secondary) }
                    }
                }
            }
        }
    }

    private func get(_ url: String, accept: String = "application/json") async -> Data? {
        guard let u = URL(string: url) else { return nil }
        var r = URLRequest(url: u, timeoutInterval: 25)
        r.setValue(People.agent, forHTTPHeaderField: "User-Agent")
        r.setValue(accept, forHTTPHeaderField: "Accept")
        guard let (data, resp) = try? await URLSession.shared.data(for: r),
              (resp as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return data
    }

    private func sparql(_ q: String) async -> Data? {
        await get(People.sparqlUrl(q), accept: "application/sparql-results+json")
    }

    private func load() async {
        guard let found = await get(People.searchUrl(name)) else { state = "failed"; return }
        let all = People.parseSearch(found)
        guard !all.isEmpty else { state = "notFound"; return }
        guard let who = await sparql(People.whoQuery(all.map(\.id))) else { state = "failed"; return }
        guard let p = People.pick(People.keepPeople(all, who), name) else { state = "notFound"; return }
        person = p
        async let aboutData = sparql(People.aboutQuery(p.id))
        async let creditData = sparql(People.creditsQuery(p.id))
        if let a = await aboutData { about = People.parseAbout(a) }
        if let c = await creditData {
            let got = People.parseCredits(c)
            films = got.films
            series = got.series
        }
        state = "found"
        // Every name of the playlist is read closely for this: away from the screen.
        let all2 = films + series, mine = library.items(.movie) + library.items(.series)
        yours = await Task.detached(priority: .userInitiated) { People.inLibrary(all2, mine) }.value
        if let wiki = about?.wiki, let s = People.summaryUrl(wiki), let d = await get(s) {
            bio = People.parseSummary(d)
        }
    }
}
