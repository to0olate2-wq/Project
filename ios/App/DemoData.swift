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
            ("Arabic", ["MBC 1", "MBC 2", "Rotana Cinema", "Al Jazeera", "Nile Drama", "قناة النيل للدراما الأولى HD",
                        "روتانا سينما مصر بلس"]),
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
            ("Action", ["The Long Night", "Harbour Run", "Red Signal", "Iron Coast", "Desert Road (2019)", "Desert Road 2 (2022)",
                        "Desert Road 3 (2025)", "4K - Harbour Run"]),
            ("Drama", ["Quiet Streets", "A Year in Alexandria", "The Letter", "Northern Light"]),
            ("Family", ["The Lost Kite", "Moon Garden", "Paper Boats"]),
        ]
        for (group, names) in films {
            for name in names {
                out.append(Channel(id: "m\(n)", name: name, group: group, url: "http://demo.example/movie/d/d/\(n).mp4",
                                   kind: .movie, added: Int64(1_765_000_000 + n * 3_600), rating: String(format: "%.1f", 6 + Double(n % 30) / 10)))
                n += 1
            }
        }
        for (group, names) in [("Series", ["The Crossing", "Cairo Nights", "Deep Water", "The Archive"]),
                               ("مسلسلات رمضان 2027", ["The Lantern Street", "Sea of Dates", "Grandmother's House"])] {
            for name in names {
                out.append(Channel(id: "s\(n)", name: name, group: group, url: "", kind: .series, seriesId: "\(n)", added: Int64(n)))
                n += 1
            }
        }
        // "-demoProvider YES": a provider's Live TV shaped like the owner's (Dec 25): ~920 groups with marks in their
        // names, headings listed as channels, "UK:" in front of every name, the quality in the name, no guide.
        if UserDefaults.standard.bool(forKey: "demoProvider") {
            var k = 0
            // One logo for every Sky Cinema channel, as his provider sends; made-up wordmarks for the Arabic ones
            // (Egypt's have none, as many providers send none).
            let skyLogo = "demologo:SKY CINEMA|0B2A63|0"
            let arLogos = ["AR| MBC": "demologo:MBC|1D57A6|2", "AR| OSN": "demologo:OSN|1A1A1A|1",
                           "AR| BEIN SPORTS": "demologo:beIN SPORTS|5A2A8C|0",
                           "AR| قنوات الدراما المصرية والخليجية": "demologo:دراما|8C1D2B|0"]
            func add(_ name: String, _ group: String) {
                var logo = name.hasPrefix("#") ? "" : (group.contains("SKY") ? skyLogo : (arLogos[group] ?? ""))
                if group == "AR| MBC", let n = name.split(separator: " ").dropLast().last { logo = "demologo:MBC \(n)|1D57A6|2" }
                out.append(Channel(id: "p\(k)", name: name, group: group, url: "http://demo.example/live/p/p/\(k).ts",
                                   logo: logo))
                k += 1
            }
            let sky = "UK| SKY CINEMA"
            add("#### SKY CINEMA HD/4K ####", sky)
            for t in ["ACTION", "COMEDY", "DRAMA", "FAMILY", "GREATS", "HITS", "PREMIERE", "THRILLER", "ANIMATION", "SCI-FI & HORROR"] {
                add("UK: SKY CINEMA \(t) HD", sky)
                add("UK: SKY CINEMA \(t) 4K", sky)
            }
            add("#### SKY CINEMA SD ####", sky)
            for t in ["ACTION", "COMEDY", "DRAMA", "FAMILY"] { add("UK: SKY CINEMA \(t) SD", sky) }
            let arabic = ["AR| مصر", "AR| قنوات الدراما المصرية والخليجية", "AR| MBC", "AR| OSN", "AR| BEIN SPORTS"]
            for g in arabic {
                if g == "AR| مصر" {
                    for n in ["AR: قناة النيل للدراما FHD", "AR: الحياة HD", "AR: صدى البلد FHD", "AR: ON E HD",
                              "AR: DMC دراما FHD", "AR: القاهرة والناس HD"] { add(n, g) }
                    continue
                }
                for i in 1...6 { add(g.hasPrefix("AR| BEIN") ? "AR: BEIN SPORTS \(i) HD" : "AR: \(g.dropFirst(4)) \(i) FHD", g) }
            }
            let heads = ["4K", "8K", "UK", "US", "CA", "FR", "DE", "IT", "ES", "PT", "NL", "TR", "IN", "PK", "AF", "EX-YU", "AL", "GR", "PL", "RO"]
            let kinds = ["UHD 3840P", "RELAX UHD 3840P", "SPORT", "NEWS", "ENTERTAINMENT", "MOVIES", "KIDS", "DOCUMENTARY", "MUSIC",
                         "LOCAL", "REGIONAL", "PPV EVENTS", "RADIO", "RELIGIOUS", "LIFESTYLE"]
            var made = 1 + arabic.count
            outer: for h in heads {
                for (i, kd) in kinds.enumerated() {
                    for n in 0..<3 {
                        let g = "\(h)| \(kd)" + (n == 0 ? "" : " \(n + 1)")
                        for c in 1...4 { add("\(h): \(kd.split(separator: " ").first ?? "") \(i * 3 + n + 1)-\(c) \(c % 2 == 0 ? "4K" : "HD")", g) }
                        made += 1
                        if made >= 923 { break outer }
                    }
                }
            }
        }
        if UserDefaults.standard.bool(forKey: "demoProvider") {
            // Films and series in groups of the same names, as many providers have them.
            for (n, g) in ["EN - ACTION", "EN - DRAMA", "EN - NETFLIX", "AR| NETFLIX", "AR| SHAHID", "AR| RAMADAN 2026", "TR| DRAMA", "4K MOVIES"].enumerated() {
                for i in 1...(3 + n) {
                    out.append(Channel(id: "pm\(n)-\(i)", name: "Sample Film \(n * 10 + i)", group: g, url: "http://demo.example/movie/p/p/\(n)\(i).mkv", kind: .movie))
                    if g != "4K MOVIES" { out.append(Channel(id: "ps\(n)-\(i)", name: "Sample Series \(n * 10 + i)", group: g, url: "", kind: .series, seriesId: "ps\(n)-\(i)")) }
                }
            }
        }
        // "-demoArt YES": free stock photos (picsum.photos) as the films' and series' pictures, for screenshots.
        if UserDefaults.standard.bool(forKey: "demoArt") {
            for i in out.indices where out[i].kind != .live {
                let seed = out[i].name.lowercased().filter { $0.isASCII && ($0.isLetter || $0.isNumber) }
                out[i].logo = "https://picsum.photos/seed/\(seed.isEmpty ? out[i].id : seed)/600/900"
            }
        }
        // "-demoBig 120000": a provider's size of list (live, films with sequels and copies, series) to time the app with.
        let big = UserDefaults.standard.integer(forKey: "demoBig")
        if big > 0 {
            let tags = ["EN - ", "AR - ", "4K - ", "", "", "MULTI | "]
            for i in 0..<big {
                switch i % 10 {
                case 0, 1, 2:
                    out.append(Channel(id: "bl\(i)", name: "Channel \(i) HD", group: "Live \(i % 400)",
                                       url: "http://demo.example/live/d/d/b\(i).ts", tvgId: "big\(i)"))
                case 3, 4, 5, 6, 7:
                    let title = "Film \(i / 30)" + (i % 30 < 3 ? "" : " \(i % 30 / 3 + 1)") + " (\(1990 + i % 35))"
                    out.append(Channel(id: "bm\(i)", name: tags[i % tags.count] + title, group: "Films \(i % 250)",
                                       url: "http://demo.example/movie/d/d/b\(i).mkv", kind: .movie,
                                       added: Int64(1_700_000_000 + i)))
                default:
                    out.append(Channel(id: "bs\(i)", name: "Series \(i)", group: "Series \(i % 150)", url: "", kind: .series,
                                       seriesId: "b\(i)", added: Int64(1_700_000_000 + i)))
                }
            }
        }
        return out
    }

    /// Home's "For this hour": a few channels watched around now on the past evenings.
    static func habits() -> [Habits.Seen] {
        let byName = Dictionary(channels().map { ($0.name, $0.id) }, uniquingKeysWith: { a, _ in a })
        var out: [Habits.Seen] = []
        let now = nowMs()
        for (name, days) in [("Al Jazeera English", [1, 2, 3, 5]), ("MBC 1", [1, 3, 7]), ("beIN Sports 1", [2, 6])] {
            guard let id = byName[name] else { continue }
            for d in days { out.append(Habits.Seen(key: playlist.id, id: id, at: now - Int64(d) * 86_400_000 - 600_000)) }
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

    /// Recordings in each state, for the Recordings screenshot.
    static func recordings() -> RecordBook {
        let live = channels().filter { $0.kind == .live }
        let now = nowMs()
        func rec(_ ch: Channel, _ title: String, _ state: RecState, start: Int64, mins: Int64, size: Int64 = 0, note: String = "") -> Recording {
            let prog = Program(start: start, stop: start + mins * 60_000, title: title)
            var r = Recording(id: "r\(ch.id)\(start)", playlistId: playlist.id, channel: ch, program: prog, start: start,
                              stop: prog.stop, url: ch.url, userAgent: "", now: now)
            r.state = state; r.size = size; r.note = note
            if state == .done { r.file = "demo.ts" }
            return r
        }
        var b = RecordBook()
        b.recordings = [
            rec(live[0], "Six O'Clock News", .recording, start: now - 20 * 60_000, mins: 30, size: 412_000_000),
            rec(live[8], "Match of the Day", .scheduled, start: now + 3 * 3_600_000, mins: 90),
            rec(live[15], "Evening Drama", .scheduled, start: now + 26 * 3_600_000, mins: 60),
            rec(live[2], "Coronation Street", .done, start: now - 26 * 3_600_000, mins: 30, size: 980_000_000),
            rec(live[4], "World Tonight", .failed, start: now - 50 * 3_600_000, mins: 30, note: "The Player wasn't open while it was on."),
        ]
        b.rules = [SeriesRule(id: "rule1", playlistId: playlist.id, channelId: live[15].id, channelName: live[15].name,
                              title: "Evening Drama", addedAt: now)]
        return b
    }

    /// Downloads in each state, for the Downloads screenshot.
    static func downloads() -> [OfflineItem] {
        let films = channels().filter { $0.kind == .movie }
        let show = Channel(id: "s90", name: "Cairo Nights", group: "Series", url: "", kind: .series, seriesId: "90")
        func item(_ ch: Channel, _ state: OfflineState, _ done: Int64, _ size: Int64, note: String = "", show: Channel? = nil) -> OfflineItem {
            var i = OfflineItem(channel: ch, playlistId: playlist.id, userAgent: "", show: show, now: 0)
            i.state = state; i.done = done; i.size = size; i.note = note
            if state == .done { i.file = "demo.mp4" }
            return i
        }
        let ep1 = Channel(id: "e1", name: "The Old Market", group: "", url: "http://demo.example/series/d/d/1.mkv", kind: .series, info: "S1 · E1 · 48 min")
        let ep2 = Channel(id: "e2", name: "Night Train", group: "", url: "http://demo.example/series/d/d/2.mkv", kind: .series, info: "S1 · E2 · 51 min")
        return [
            item(films[1], .done, 1_800_000_000, 1_800_000_000),
            item(ep1, .done, 950_000_000, 950_000_000, show: show),
            item(films[4], .running, 620_000_000, 2_100_000_000),
            item(ep2, .queued, 0, 0, show: show),
            item(films[7], .failed, 120_000_000, 1_400_000_000, note: "The internet connection dropped. Tap to carry on."),
        ]
    }

    static func guide(for channels: [Channel]) -> [String: [Program]] {
        let shows = ["Breakfast", "Morning Live", "Match of the Day", "World News", "The Big Quiz", "Evening Film",
                     "Late Debate", "Football Tonight", "Documentary: The Nile", "Cooking Together", "Weather"]
        let hour: Int64 = 3_600_000
        let now = nowMs()
        let start = now - now % hour - 6 * hour
        var out: [String: [Program]] = [:]
        // Made-up matches for the sports channels (beIN Sports 1 and 2 show the same one now).
        let matches = ["LIVE: Harbour City v Riverside", "Football Tonight", "Northfield v Eastport", "Grand Prix Qualifying",
                       "Sports News", "Westbrook v Lakeside", "Basketball: Northgate v Summit"]
        // One channel has no guide at all, as many do.
        for (i, ch) in channels.enumerated() where ch.kind == .live && !ch.name.hasPrefix("روتانا") && !ch.id.hasPrefix("p") {
            let sports = Sports.isSportsChannel(ch)
            let k = sports && ch.name.hasPrefix("beIN") ? 0 : i
            var t = start - Int64(k % 4) * 15 * 60_000
            var list: [Program] = []
            for j in 0..<40 {
                let len = Int64(30 + (k + j) % 4 * 30) * 60_000
                let title = sports ? matches[(k + j + 4) % matches.count] : shows[(i + j) % shows.count]
                list.append(Program(start: t, stop: t + len, title: title, desc: "A made-up programme for the demo.",
                                    film: title == "Evening Film", tag: j % 5 == 2 ? "New" : ""))
                t += len
            }
            out[ch.epgKey] = list
        }
        return out
    }

    /// Made-up answers for "Wrong TV guide?".
    static func guideOffers(_ ch: Channel) -> [GuideFix.Offer] {
        let now = nowMs(), hour: Int64 = 3_600_000
        func one(_ id: String, _ name: String, _ title: String, _ next: String) -> GuideFix.Offer {
            .init(guideId: id, name: name, programs: [Program(start: now - hour / 2, stop: now + hour / 2, title: title),
                                                      Program(start: now + hour / 2, stop: now + hour, title: next)])
        }
        return [one(GuideFix.provider, ch.name, "The Night Ferry", "Late Debate"), one("a.ae", "\(ch.name) AE", "Harbour Quiz", "News"),
                one("b.uk", "\(ch.name) +1", "Garden Stories", "Weather")]
    }

    /// A made-up series page, for "-openSeries" (and "-demoFollow" follows it).
    static func seriesInfo(_ show: Channel) -> SeriesInfo {
        let names = ["Arrival", "The Bridge", "Low Tide", "Old Friends", "The Storm", "Home"]
        let eps = names.enumerated().map { i, n in
            Channel(id: "\(show.id)-e\(i + 1)", name: n, group: "", url: "http://demo.example/series/d/d/\(i + 1).mkv",
                    kind: .series, seriesId: show.seriesId, info: "S1 · E\(i + 1) · \(44 + i) min")
        }
        return SeriesInfo(plot: "A ferry captain and a customs officer keep running into each other on the night crossing.",
                          cover: "", seasons: [Season(number: 1, episodes: eps)], genre: "Drama", year: "2025", rating: "8.1")
    }
}
#endif
