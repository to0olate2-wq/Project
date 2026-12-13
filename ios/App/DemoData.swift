import Foundation
import PlayerCore

#if DEBUG
/// Made-up channels and guide for the screenshots the build takes (launch argument "-demo YES").
/// Never saved, and left out of release builds.
enum DemoData {
    static var on: Bool { UserDefaults.standard.bool(forKey: "demo") }

    static let playlist = Playlist(id: "demo", name: "Demo TV", type: .xtream, url: "http://demo.example", username: "demo", password: "demo")

    static func channels() -> [Channel] {
        var out: [Channel] = []
        let live: [(String, [String])] = [
            ("UK | General", ["BBC One", "BBC Two", "ITV 1", "Channel 4", "Sky News", "BBC One +1"]),
            ("Sports", ["beIN Sports 1", "beIN Sports 2", "Sky Sports Main Event", "TNT Sports 1", "Eurosport 1"]),
            ("News", ["Al Jazeera English", "BBC World News", "CNN International", "France 24"]),
            ("Arabic", ["MBC 1", "MBC 2", "Rotana Cinema", "Al Jazeera", "Nile Drama"]),
            ("Kids", ["Cartoon Network", "Nickelodeon", "Spacetoon"]),
        ]
        var n = 1
        for (group, names) in live {
            for name in names {
                out.append(Channel(id: "l\(n)", name: name, group: group, url: "http://demo.example/live/d/d/\(n).ts",
                                   tvgId: "demo\(n)", catchupDays: n % 3 == 0 ? 7 : 0, catchupType: n % 3 == 0 ? "xc" : ""))
                n += 1
            }
        }
        let films: [(String, [String])] = [
            ("Action", ["The Long Night", "Harbour Run", "Red Signal", "Iron Coast"]),
            ("Drama", ["Quiet Streets", "A Year in Alexandria", "The Letter", "Northern Light"]),
            ("Family", ["The Lost Kite", "Moon Garden", "Paper Boats"]),
        ]
        for (group, names) in films {
            for name in names {
                out.append(Channel(id: "m\(n)", name: name, group: group, url: "http://demo.example/movie/d/d/\(n).mp4",
                                   kind: .movie, rating: String(format: "%.1f", 6 + Double(n % 30) / 10)))
                n += 1
            }
        }
        for (group, names) in [("Series", ["The Crossing", "Cairo Nights", "Deep Water", "The Archive"])] {
            for name in names {
                out.append(Channel(id: "s\(n)", name: name, group: group, url: "", kind: .series, seriesId: "\(n)"))
                n += 1
            }
        }
        return out
    }

    /// A few favourites, recent channels and films stopped part-way.
    static func watching(_ channels: [Channel]) -> Watching {
        var w = Watching()
        let byName = Dictionary(channels.map { ($0.name, $0) }, uniquingKeysWith: { a, _ in a })
        for n in ["BBC One", "beIN Sports 1", "MBC 1", "Al Jazeera English"] { if let c = byName[n] { w.toggleFavorite(playlist.id, c.id) } }
        for n in ["Sky News", "MBC 1", "BBC One"] { if let c = byName[n] { w.addRecent(playlist.id, c.id) } }
        for (n, part) in [("Red Signal", 0.35), ("A Year in Alexandria", 0.7)] {
            if let c = byName[n] {
                w.saveProgress(progressKey(playlist.id, c.id), pos: Int64(6_000_000 * part), dur: 6_000_000, item: c)
            }
        }
        return w
    }

    static func guide(for channels: [Channel]) -> [String: [Program]] {
        let shows = ["Breakfast", "Morning Live", "Match of the Day", "World News", "The Big Quiz", "Evening Film",
                     "Late Debate", "Football Tonight", "Documentary: The Nile", "Cooking Together", "Weather"]
        let hour: Int64 = 3_600_000
        let now = nowMs()
        let start = now - now % hour - 6 * hour
        var out: [String: [Program]] = [:]
        for (i, ch) in channels.enumerated() where ch.kind == .live {
            var t = start - Int64(i % 4) * 15 * 60_000
            var list: [Program] = []
            for j in 0..<16 {
                let len = Int64(30 + (i + j) % 4 * 30) * 60_000
                list.append(Program(start: t, stop: t + len, title: shows[(i + j) % shows.count], desc: "A made-up programme for the demo.",
                                    tag: j % 5 == 2 ? "New" : ""))
                t += len
            }
            out[ch.epgKey] = list
        }
        return out
    }
}
#endif
