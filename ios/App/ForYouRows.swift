import Foundation
import Observation
import PlayerCore

/// What fills Home's "Popular now" and "Because you watched": asked quietly some seconds after Home is there, kept a day
/// (popular) or a week (alike), matched to the playlist away from the screen. Nothing is asked for the Kids profile.
@Observable
@MainActor
final class ForYouRows {
    static let shared = ForYouRows()

    private(set) var popular: [Channel] = []
    /// The film or series watched last, and what the playlist has that is most like it.
    private(set) var because: (watched: Channel, titles: [Channel])?
    @ObservationIgnored private var asked = ""
    @ObservationIgnored private var asking = false

    /// Home is on the screen: brings both up to date when the playlist, the day or what was watched last changed.
    func update(_ library: Library) async {
        #if DEBUG
        if DemoData.on || UserDefaults.standard.bool(forKey: "demo") { showDemo(library); return }
        #endif
        guard !Prefs.shared.kidsActive, let id = library.currentId, !library.opening, library.loading == nil else { return }
        let last = lastWatched(library)
        let films = library.items(.movie), series = library.items(.series)
        guard films.count + series.count >= 20 else { popular = []; because = nil; return }
        let key = "\(id)|\(films.count)|\(series.count)|\(last?.id ?? "")|\(nowMs() / 86_400_000)"
        guard key != asked, !asking else { return }
        try? await Task.sleep(for: .seconds(4))
        guard !Task.isCancelled, !asking, Net.shared.online else { return }
        asking = true
        defer { asking = false }
        let title = last.map { Versions.title($0.name) }
        let isSeries = last?.kind == .series
        let work = Task.detached(priority: .utility) { () -> ([Channel]?, [Channel]?) in
            let names = People.Names(films + series)
            var pop: [Channel]?, like: [Channel]?
            if let t = await Kept.get("popular-\(id)", days: 1, { await ForYou.popularNow(names, Kept.ask) }) {
                pop = People.inLibrary(t, names).map(\.1)
            }
            if let title, !title.0.isEmpty,
               let t = await Kept.get("like-\(isSeries)-\(TitleMatch.norm(title.0))-\(title.1 ?? 0)", days: 7, {
                   await ForYou.like(title.0, year: title.1, series: isSeries, Kept.ask)
               }) {
                let own = TitleMatch.norm(title.0)
                like = People.inLibrary(t, names).map(\.1).filter { TitleMatch.norm(Versions.title($0.name).0) != own }
            }
            return (pop, like)
        }
        let (pop, like) = await work.value
        guard library.currentId == id, !Prefs.shared.kidsActive else { return }
        if let pop { popular = Array(pop.filter { library.isShown($0) }.prefix(20)) }
        if let last, let like {
            let good = like.filter { library.isShown($0) }.prefix(20)
            because = good.count >= 3 ? (last, Array(good)) : nil
        } else if last == nil {
            because = nil
        }
        // (With no answer it's asked again the next time Home opens.)
        if pop != nil && (last == nil || like != nil) { asked = key }
    }

    private func lastWatched(_ library: Library) -> Channel? {
        guard let scope = library.scope else { return nil }
        let start = scope + "|"
        // The newest are last.
        for k in library.watching.progressOrder.reversed() where k.hasPrefix(start) {
            guard let w = library.watching.progress[k], w.kind != .live else { continue }
            let id = w.kind == .series ? w.seriesId : String(k.dropFirst(start.count))
            if let ch = library.channel(id: id), ch.kind != .live, library.isShown(ch) { return ch }
        }
        return nil
    }

    #if DEBUG
    private func showDemo(_ library: Library) {
        guard popular.isEmpty else { return }
        let films = library.items(.movie).prefix(60).filter { library.isShown($0) }, series = Array(library.items(.series).prefix(60))
        popular = Array(zip(films.reversed(), series.reversed()).flatMap { [$0, $1] }.prefix(10))
        if let w = lastWatched(library) ?? films.first { because = (w, Array(films.filter { $0.id != w.id }.shuffledSteadily.prefix(10))) }
    }
    #endif
}

#if DEBUG
private extension Array where Element == Channel {
    var shuffledSteadily: [Channel] { sorted { $0.name.reversed().map(String.init).joined() < $1.name.reversed().map(String.init).joined() } }
}
#endif

/// Answers kept in the caches folder, so nothing is asked twice in a row; an old one is used when offline.
private enum Kept {
    private static var dir: URL {
        let d = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("foryou")
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    static func get(_ name: String, days: Double, _ make: () async -> [People.Title]?) async -> [People.Title]? {
        let safe = name.unicodeScalars.map { CharacterSet.alphanumerics.contains($0) || $0 == "-" ? String($0) : "_" }.joined()
        let file = dir.appendingPathComponent(String(safe.prefix(80)) + ".json")
        let old = (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode([People.Title].self, from: $0) }
        let made = (try? FileManager.default.attributesOfItem(atPath: file.path)[.modificationDate]) as? Date
        if let old, let made, Date().timeIntervalSince(made) < days * 86_400 { return old }
        guard let new = await make() else { return old }
        if let d = try? JSONEncoder().encode(new) { try? d.write(to: file, options: .atomic) }
        return new
    }

    static let ask: ForYou.Get = { url, accept in
        guard let u = URL(string: url) else { return nil }
        var r = URLRequest(url: u, timeoutInterval: 30)
        r.setValue(People.agent, forHTTPHeaderField: "User-Agent")
        r.setValue(accept, forHTTPHeaderField: "Accept")
        guard let (d, resp) = try? await URLSession.shared.data(for: r), (resp as? HTTPURLResponse)?.statusCode == 200 else { return nil }
        return d
    }
}
