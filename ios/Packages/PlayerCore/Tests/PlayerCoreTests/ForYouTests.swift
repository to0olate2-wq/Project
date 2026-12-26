import XCTest
@testable import PlayerCore

final class ForYouTests: XCTestCase {
    private func film(_ id: String, _ name: String) -> Channel { Channel(id: id, name: name, group: "", url: "http://x/\(id)", kind: .movie) }

    private func answer(_ rows: [[String: String]]) -> Data {
        let b = rows.map { $0.mapValues { ["type": "literal", "value": $0] } }
        return try! JSONSerialization.data(withJSONObject: ["results": ["bindings": b]])
    }

    func testNamesOfPages() {
        XCTAssertEqual(ForYou.name("Heat_(1995_film)"), "Heat")
        XCTAssertEqual(ForYou.name("Dune:_Part_Two"), "Dune: Part Two")
        XCTAssertNil(ForYou.name("John_Smith_(actor)"))
        XCTAssertNil(ForYou.name("Main_Page"))
        XCTAssertNil(ForYou.name("Special:Search"))
        XCTAssertEqual(ForYou.address("Ocean's_Eleven_(film)"), "https://en.wikipedia.org/wiki/Ocean%27s_Eleven_(film)")
        XCTAssertTrue(ForYou.topUrl(daysAgo: 1, now: Date(timeIntervalSince1970: 1_767_225_600)).hasSuffix("/2025/12/31"))
    }

    func testPopularKeepsTheOrderOfTheDay() async {
        let names = People.Names([film("1", "EN - Heat (1995) 4K"), film("2", "Dune: Part Two (2024)"), film("3", "Paris")])
        let top = #"{"items":[{"articles":[{"article":"Main_Page","views":900},{"article":"Paris","views":80},{"article":"Dune:_Part_Two","views":50},{"article":"Heat_(1995_film)","views":70}]}]}"#
        let a = answer([["w": "http://www.wikidata.org/entity/Q1", "a": ForYou.address("Dune:_Part_Two"), "imdb": "tt15239678", "en": "Dune: Part Two", "date": "2024-02-06", "kinds": "Q11424"],
                        ["w": "http://www.wikidata.org/entity/Q2", "a": ForYou.address("Heat_(1995_film)"), "imdb": "tt0113277", "en": "Heat", "date": "1995-12-15", "kinds": "Q11424"]])
        let got = await ForYou.popularNow(names) { url, _ in url.contains("pageviews") ? Data(top.utf8) : a }
        XCTAssertEqual(got?.map(\.name), ["Heat", "Dune: Part Two"])
        XCTAssertEqual(People.inLibrary(got ?? [], names).map(\.1.id), ["1", "2"])
    }

    func testPicksTheOneWatched() {
        let a = answer([["w": "http://www.wikidata.org/entity/Q1", "imdb": "tt0113277", "en": "Heat", "date": "1995-12-15", "kinds": "Q11424"],
                        ["w": "http://www.wikidata.org/entity/Q2", "imdb": "tt0093164", "en": "Heat", "date": "1986-11-14", "kinds": "Q11424"]])
        XCTAssertEqual(ForYou.pick(a, order: ["Q1", "Q2"], name: "HEAT", year: 1986, series: false)?.imdb, "tt0093164")
        XCTAssertEqual(ForYou.pick(a, order: ["Q1", "Q2"], name: "Heat", year: nil, series: false)?.imdb, "tt0113277")
        XCTAssertNil(ForYou.pick(a, order: ["Q1", "Q2"], name: "Heat", year: 2020, series: false))
        XCTAssertNil(ForYou.pick(a, order: ["Q1", "Q2"], name: "Heat", year: 1995, series: true))
    }

    func testPeopleAreWeighed() {
        let e = "http://www.wikidata.org/entity/"
        var rows = [["s": e + "Q9", "p": e + "Q1", "wt": "3"], ["s": e + "Q9", "p": e + "Q1", "wt": "3"]]
        for i in 10 ..< 20 { rows.append(["s": e + "Q9", "p": e + "Q\(i)", "wt": "1", "links": "\(i)"]) }
        let got = ForYou.parsePeople(answer(rows))
        XCTAssertEqual(got?.source, "Q9")
        XCTAssertEqual(got?.people.count, 9)
        XCTAssertEqual(got?.people[1].id, "Q19")
    }

    /// The real services, only where asked for (LIVE_CHECKS on the CI machine).
    func testTheRealOnes() async throws {
        #if canImport(CryptoKit)
        guard ProcessInfo.processInfo.environment["LIVE_CHECKS"] == "1" else { throw XCTSkip("not asked for") }
        let get: ForYou.Get = { url, accept in
            var r = URLRequest(url: URL(string: url)!, timeoutInterval: 40)
            r.setValue(People.agent, forHTTPHeaderField: "User-Agent")
            r.setValue(accept, forHTTPHeaderField: "Accept")
            guard let (d, resp) = try? await URLSession.shared.data(for: r) else { print("LIVE no answer", url.prefix(90)); return nil }
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            if code != 200 { print("LIVE", code, url.prefix(90)); return nil }
            return d
        }
        // Every page of the day as if the playlist had it.
        let top = ForYou.parseTop(await get(ForYou.topUrl(daysAgo: 2), "application/json") ?? Data())
        XCTAssertGreaterThan(top.count, 500)
        let names = People.Names(top.compactMap { p in ForYou.name(p.article).map { film(p.article, $0) } })
        var t = Date()
        let popular = await ForYou.popularNow(names, get) ?? []
        print("LIVE popular \(Int(Date().timeIntervalSince(t) * 1000)) ms:", popular.map { "\($0.name) (\($0.year ?? 0), \($0.type))" })
        XCTAssertGreaterThan(popular.count, 5)
        for (name, year, series) in [("The Matrix", 1999, false), ("Heat", 1995, false), ("Breaking Bad", 2008, true)] {
            t = Date()
            let like = await ForYou.like(name, year: year, series: series, get) ?? []
            print("LIVE like \(name) \(Int(Date().timeIntervalSince(t) * 1000)) ms:", like.prefix(12).map { "\($0.name) (\($0.year ?? 0))" })
            XCTAssertGreaterThan(like.count, 5, name)
        }
        #endif
    }
}
