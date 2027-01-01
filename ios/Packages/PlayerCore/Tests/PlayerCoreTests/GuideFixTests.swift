import XCTest
@testable import PlayerCore

final class GuideFixTests: XCTestCase {
    private let now = Epg.parseTime("20270101120000 +0000")
    private let ch = Channel(id: "1", name: "UK: Sky Sports 1 HD", group: "UK | Sports", url: "u", kind: .live)

    func testTheNearestNamesFirst() {
        let all: [(id: String, names: [String])] = [
            ("news.uk", ["Sky News"]), ("sport2.uk", ["Sky Sports 2"]), ("sport1.de", ["Sky Sports 1"]), ("sport1.uk", ["Sky Sports 1"]), ("x", ["Cartoons"]),
        ]
        let r = GuideFix.rank(ch, all, most: 3).map(\.id)
        XCTAssertEqual(r.first, "sport1.uk")
        XCTAssertTrue(r.contains("sport1.de"))
        XCTAssertFalse(GuideFix.rank(ch, all, most: 9).contains { $0.id == "x" })
    }

    func testReadsOnlyThoseChannels() throws {
        let xml = """
        <tv><channel id="sport1.uk"><display-name>Sky Sports 1</display-name></channel><channel id="x"><display-name>Cartoons</display-name></channel>
        <programme channel="x" start="20270101113000 +0000" stop="20270101123000 +0000"><title>Ducks</title></programme>
        <programme channel="sport1.uk" start="20270101113000 +0000" stop="20270101123000 +0000"><title>Harbour v Riverside</title><desc>Live.</desc></programme>
        <programme channel="sport1.uk" start="20270101123000 +0000" stop="20270101130000 +0000"><title>Studio</title></programme></tv>
        """
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("fix-\(UUID().uuidString).xml")
        try Data(xml.utf8).write(to: file)
        defer { try? FileManager.default.removeItem(at: file) }
        let got = try GuideFix.look(file: file, for: ch, now: now)
        XCTAssertEqual(got.map(\.guideId), ["sport1.uk"])
        XCTAssertEqual(got[0].now(now)?.title, "Harbour v Riverside")
        XCTAssertEqual(got[0].next(now)?.title, "Studio")
    }

    func testWorthShowing() {
        func o(_ id: String, _ t: String) -> GuideFix.Offer { .init(guideId: id, name: id, programs: [Program(start: now - 1000, stop: now + 1000, title: t)]) }
        let shown = Program(start: now, stop: now + 1, title: "News at Ten")
        let w = GuideFix.worth([o("a", "News at ten!"), o("b", "Film"), o("c", "FILM"), .init(guideId: "d", name: "d", programs: [])], shown: shown, now: now)
        XCTAssertEqual(w.map(\.guideId), ["b"])
    }

    func testHomeRowsOrder() {
        XCTAssertEqual(HomeRows.order([]), HomeRows.all)
        let o = HomeRows.order(["newFilms", "continue", "gone", "newFilms"])
        XCTAssertEqual(Set(o), Set(HomeRows.all))
        XCTAssertEqual(o.count, HomeRows.all.count)
        XCTAssertLessThan(o.firstIndex(of: "newFilms")!, o.firstIndex(of: "continue")!)
        XCTAssertEqual(Set(HomeRows.all.map(HomeRows.name)).count, HomeRows.all.count)
    }

    func testDownloadsFollowANewLogin() {
        let api = XtreamAPI(server: "http://h:8080", user: "u", pass: "new/1")
        XCTAssertEqual(Offline.moved("http://h:8080/movie/u/old/55.mkv", to: api, server: true), "http://h:8080/movie/u/new%2F1/55.mkv")
        XCTAssertEqual(Offline.moved("http://old.example/series/u/new%2F1/9.mp4", to: api, server: true), "http://h:8080/series/u/new%2F1/9.mp4")
        XCTAssertNil(Offline.moved("http://cdn.example/series/u/new%2F1/9.mp4", to: api, server: false))
        XCTAssertNil(Offline.moved("http://h:8080/movie/u/new%2F1/55.mkv", to: api, server: true))
        XCTAssertNil(Offline.moved("http://h/films/heat.mp4", to: api, server: true))
    }
}
