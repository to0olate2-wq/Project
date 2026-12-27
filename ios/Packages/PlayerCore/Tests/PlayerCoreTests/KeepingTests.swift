import XCTest
@testable import PlayerCore

/// What must never be lost: a kind the server didn't answer for, an episode's series, a film cut off in the middle.
final class KeepingTests: XCTestCase {
    private func json(_ s: String) -> Data { Data(s.utf8) }

    func testFilmsStayWhenTheServerDoesNotAnswerForThem() async throws {
        let http = FakeHTTP([
            ("action=get_live_categories", json(#"[{"category_id":"1","category_name":"UK"}]"#)),
            ("action=get_live_streams", json(#"[{"stream_id":1,"name":"One","category_id":"1"}]"#)),
            ("action=get_vod_categories", json(#"[{"category_id":"2","category_name":"New"}]"#)),
            ("action=get_vod_streams", json("<html>504 Gateway</html>")),
            ("action=get_series_categories", json("[]")),
            ("action=get_series", json("[]")),
        ])
        let got = try await XtreamAPI(server: "h", user: "u", pass: "p", http: http).loadEverything()
        XCTAssertEqual(got.missing, [.movie])
        var p = LoadedPlaylist(channels: got.channels, epgUrl: "", serverTz: "", savedAt: 0)
        p.missing = got.missing
        let old = [Channel(id: "l9", name: "Old", group: "UK", url: "x"),
                   Channel(id: "m1", name: "Film", group: "New", url: "y", kind: .movie),
                   Channel(id: "s1", name: "Show", group: "S", url: "", kind: .series, seriesId: "1")]
        let kept = p.keeping(old)
        // The films stay; a channel and a series the provider really took away go.
        XCTAssertEqual(kept.channels.map(\.id), ["l1", "m1"])
        XCTAssertTrue(kept.missing.isEmpty)
    }

    func testNothingHereIsAnAnswer() {
        XCTAssertTrue(XtreamAPI.saysNone(json(" [ ] ")))
        XCTAssertTrue(XtreamAPI.saysNone(json("{}")))
        XCTAssertFalse(XtreamAPI.saysNone(json(#"[{"stream_id":1,"#)))
        XCTAssertFalse(XtreamAPI.saysNone(json(#"{"user_info":{"auth":0}}"#)))
    }

    func testAnEpisodeKeepsItsSeries() {
        var w = Watching()
        let ep = Channel(id: "e1", name: "Pilot", group: "Season 1", url: "http://h/1.mkv", kind: .series, seriesId: "77")
        w.saveProgress("p|e1", pos: 60_000, dur: 600_000, item: ep, seriesId: "77", now: 1)
        let again = w.continueWatching("p", byId: [:])[0].0
        XCTAssertEqual(again.seriesId, "77")
        w.saveProgress("p|e1", pos: 90_000, dur: 600_000, item: again, seriesId: "", now: 2)
        XCTAssertEqual(w.progress["p|e1"]?.seriesId, "77")
    }

    func testCutShort() {
        XCTAssertTrue(Watching.cutShort(at: 30 * 60_000, of: 90 * 60_000))
        XCTAssertFalse(Watching.cutShort(at: 88 * 60_000, of: 90 * 60_000))
        XCTAssertTrue(Watching.cutShort(at: 39_647, of: 120_000))
        XCTAssertFalse(Watching.cutShort(at: 119_000, of: 120_000))
        XCTAssertFalse(Watching.cutShort(at: 0, of: 90 * 60_000))
        XCTAssertFalse(Watching.cutShort(at: 5_000, of: 0))
    }
}
