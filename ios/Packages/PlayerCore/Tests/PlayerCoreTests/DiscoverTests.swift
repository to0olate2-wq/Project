import XCTest
@testable import PlayerCore

/// One poster per title, collections, the sports hub and clean titles: the same cases as Android's DiscoverTest
/// and TitleMatchTest.
final class DiscoverTests: XCTestCase {
    private func film(_ id: String, _ name: String, _ group: String = "Films") -> Channel {
        Channel(id: id, name: name, group: group, url: "http://x/\(id)", kind: .movie)
    }

    private func pair(_ t: (String, Int?)) -> String { "\(t.0)|\(t.1.map(String.init) ?? "-")" }

    func testNamesAsProvidersWriteThem() {
        let y = 2026
        XCTAssertEqual(pair(TitleMatch.clean("EN - The Matrix (1999) 4K", thisYear: y)), "The Matrix|1999")
        XCTAssertEqual(pair(TitleMatch.clean("The Matrix 1999", thisYear: y)), "The Matrix|1999")
        XCTAssertEqual(pair(TitleMatch.clean("|AR| Breaking Bad", thisYear: y)), "Breaking Bad|-")
        XCTAssertEqual(pair(TitleMatch.clean("[MULTI] Breaking Bad (2008) [FHD]", thisYear: y)), "Breaking Bad|2008")
        XCTAssertEqual(pair(TitleMatch.clean("4K - Dune: Part Two (2024) HEVC", thisYear: y)), "Dune: Part Two|2024")
        XCTAssertEqual(pair(TitleMatch.clean("1917 (2019)", thisYear: y)), "1917|2019")
        XCTAssertEqual(pair(TitleMatch.clean("Blade Runner 2049", thisYear: y)), "Blade Runner 2049|-")
        XCTAssertEqual(pair(TitleMatch.clean("UFO: Robot Grendizer", thisYear: y)), "UFO: Robot Grendizer|-")
        XCTAssertEqual(pair(TitleMatch.clean("AR: الرسالة (1976)", thisYear: y)), "الرسالة|1976")
        XCTAssertEqual(pair(TitleMatch.clean("ENG | Spider-Man: No Way Home (2021) 1080p", thisYear: y)), "Spider-Man: No Way Home|2021")
        XCTAssertEqual(TitleMatch.norm("Amélie & Co."), "amelie and co")
    }

    func testCopiesOfOneTitleGoTogether() {
        let l = [
            film("1", "EN - Dune (2021)", "EN Films"),
            film("2", "4K - Dune (2021) 4K", "4K Films"),
            film("3", "Dune (1984)"),
            film("4", "MULTI-SUB | Dune (2021)"),
            film("5", "Heat"),
        ]
        let keys = Versions.keys(l, thisYear: 2026)
        XCTAssertNotNil(keys["1"])
        XCTAssertEqual(keys["1"], keys["2"])
        XCTAssertEqual(keys["2"], keys["4"])
        XCTAssertNil(keys["3"]) // another year: another film
        XCTAssertEqual(Versions.oneEach(l, keys).map(\.id), ["1", "3", "5"])
        XCTAssertEqual(Versions.labels([l[0], l[1], l[3]], thisYear: 2026), ["EN", "4K", "MULTI · SUB"])
        // Series by their folders; episodes never.
        let s1 = Channel(id: "s1", name: "EN - Breaking Bad", group: "EN", url: "", kind: .series, seriesId: "11")
        let s2 = Channel(id: "s2", name: "AR - Breaking Bad", group: "AR", url: "", kind: .series, seriesId: "12")
        let ep = Channel(id: "e1", name: "Breaking Bad S01E01", group: "S1", url: "http://e", kind: .series)
        XCTAssertEqual(Set(Versions.keys([s1, s2, ep], thisYear: 2026).keys), ["s1", "s2"])
        // A title in capitals isn't taken for a tag.
        XCTAssertEqual(Versions.withoutTags("Mission: Impossible (1996)"), "Mission: Impossible (1996)")
    }

    func testFindsCollectionsInNames() {
        XCTAssertEqual(pairB(Collections.stem("John Wick: Chapter 3 - Parabellum")), "John Wick|true")
        XCTAssertEqual(pairB(Collections.stem("The Godfather Part II")), "The Godfather|true")
        XCTAssertEqual(pairB(Collections.stem("Heat")), "Heat|false")
        XCTAssertEqual(pairB(Collections.stem("2012")), "2012|false")
        let names = [
            "Toy Story (1995)", "Toy Story 2 (1999)", "Toy Story 3 (2010)", "John Wick (2014)", "John Wick: Chapter 2 (2017)",
            "Mission: Impossible (1996)", "Mission: Impossible - Fallout (2018)", "Mission: Impossible 2 (2000)",
            "Avengers: Endgame (2019)", "Avengers: Infinity War (2018)", "Alien (1979)", "Aliens (1986)",
            "الفيل الأزرق (2014)", "الفيل الأزرق 2 (2019)", "Dune (2021)", "Dune (1984)",
        ]
        let films = names.enumerated().map { film("c\($0.offset)", $0.element) }
        var found: [String: [String]] = [:]
        for c in Collections.find(films, thisYear: 2026) { found[c.name] = c.films.map(\.name) }
        XCTAssertEqual(found["Toy Story"], ["Toy Story (1995)", "Toy Story 2 (1999)", "Toy Story 3 (2010)"])
        XCTAssertEqual(found["Mission: Impossible"],
                       ["Mission: Impossible (1996)", "Mission: Impossible 2 (2000)", "Mission: Impossible - Fallout (2018)"])
        XCTAssertEqual(found["Avengers"], ["Avengers: Infinity War (2018)", "Avengers: Endgame (2019)"])
        XCTAssertEqual(found["الفيل الأزرق"]?.count, 2)
        XCTAssertNotNil(found["John Wick"])
        // Same name, no sequel mark: two films, not a collection.
        XCTAssertNil(found["Dune"])
        XCTAssertFalse(found.keys.contains { $0.hasPrefix("Alien") })
    }

    private func pairB(_ t: (String, Bool)) -> String { "\(t.0)|\(t.1)" }

    func testTheTwoSidesOfAMatch() {
        func s(_ t: String) -> String { Sports.sides(t).map { "\($0.0)/\($0.1)" } ?? "-" }
        XCTAssertEqual(s("LIVE: Arsenal vs. Chelsea"), "Arsenal/Chelsea")
        XCTAssertEqual(s("Premier League: Harbour City v Riverside - Week 9"), "Harbour City/Riverside")
        XCTAssertEqual(s("La Liga - Real Madrid x Barcelona (Replay in Arabic)"), "Real Madrid/Barcelona")
        XCTAssertEqual(s("مباشر: الهلال ضد النصر"), "الهلال/النصر")
        XCTAssertEqual(s("Formula 1: Abu Dhabi Grand Prix - Race"), "-")
        XCTAssertEqual(s("Super v"), "-")
        XCTAssertEqual(Sports.initials("Arsenal FC"), "AR")
        XCTAssertEqual(Sports.initials("Harbour City"), "HC")
        XCTAssertEqual(Sports.initials("الهلال"), "هل")
        XCTAssertEqual(Sports.initials(""), "?")
    }

    func testFindsMatchesInTheGuide() {
        XCTAssertTrue(Sports.isMatch("Real Madrid v Barcelona"))
        XCTAssertTrue(Sports.isMatch("LIVE: Arsenal vs. Chelsea"))
        XCTAssertTrue(Sports.isMatch("Formula 1: Abu Dhabi Grand Prix - Race"))
        XCTAssertTrue(Sports.isMatch("مباشر: الهلال ضد النصر"))
        XCTAssertFalse(Sports.isMatch("Premier League Highlights"))
        XCTAssertFalse(Sports.isMatch("ملخص مباراة الهلال والنصر"))
        XCTAssertFalse(Sports.isMatch("Football Classics: Liverpool v Milan"))
        XCTAssertFalse(Sports.isMatch("Sky Sports News"))
        XCTAssertEqual(Sports.display("LIVE: Arsenal vs. Chelsea"), "Arsenal vs. Chelsea")

        let now: Int64 = 1_000_000_000_000
        let b1 = Channel(id: "l1", name: "beIN Sports 1 HD", group: "AR | Sports", url: "u1", tvgId: "b1")
        let b2 = Channel(id: "l2", name: "beIN Sports 1 FHD", group: "AR | Sports", url: "u2", tvgId: "b1b")
        let other = Channel(id: "l3", name: "MBC 1", group: "AR | General", url: "u3", tvgId: "m1")
        let epg: [String: [Program]] = [
            b1.epgKey: [
                Program(start: now - 3_600_000, stop: now + 1_800_000, title: "LIVE: Real Madrid v Barcelona"),
                Program(start: now + 7_200_000, stop: now + 13_000_000, title: "Arsenal v Chelsea"),
            ],
            b2.epgKey: [Program(start: now - 3_600_000, stop: now + 1_800_000, title: "Real Madrid v Barcelona")],
            other.epgKey: [Program(start: now, stop: now + 60_000, title: "Tom v Jerry")],
        ]
        let ms = Sports.find([b1, b2, other], epg, now: now)
        XCTAssertEqual(ms.map(\.title), ["Real Madrid v Barcelona", "Arsenal v Chelsea"])
        XCTAssertEqual(ms[0].channels.map(\.id), ["l1", "l2"])
        XCTAssertTrue(ms[0].live(now))
        XCTAssertFalse(ms[1].live(now))
    }

    func testFilmsOnNow() {
        let now: Int64 = 1_000_000_000_000
        let a = Channel(id: "f1", name: "MBC 2", group: "AR | Movies", url: "u1", tvgId: "a")
        let b = Channel(id: "f2", name: "Rotana Cinema", group: "AR | Cinema", url: "u2", tvgId: "b")
        let c = Channel(id: "f3", name: "Al Jazeera", group: "AR | News", url: "u3", tvgId: "c")
        let gone = Channel(id: "f4", name: "Cinema TV", group: "IN | Movies", url: "u4", tvgId: "d")
        let epg: [String: [Program]] = [
            gone.epgKey: [Program(start: now - 600_000, stop: now + 9_000_000, title: "Channel No Longer Available")],
            a.epgKey: [Program(start: now - 600_000, stop: now + 5_400_000, title: "The Message")],
            b.epgKey: [Program(start: now - 3_000_000, stop: now + 300_000, title: "Nearly Over")],
            c.epgKey: [Program(start: now - 600_000, stop: now + 3_000_000, title: "A Film About Rivers", film: true)],
        ]
        let found = FilmsOnNow.find([a, b, c, gone], epg, now: now)
        XCTAssertEqual(found.map(\.title), ["The Message", "A Film About Rivers"])
    }
}
