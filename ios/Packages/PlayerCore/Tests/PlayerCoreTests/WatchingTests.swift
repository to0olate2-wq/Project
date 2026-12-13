import XCTest
@testable import PlayerCore

final class WatchingTests: XCTestCase {
    func testFavoritesToggle() {
        var w = Watching()
        w.toggleFavorite("p", "a")
        w.toggleFavorite("p", "b")
        XCTAssertEqual(w.favorites["p"], ["a", "b"])
        w.toggleFavorite("p", "a")
        XCTAssertEqual(w.favorites["p"], ["b"])
        XCTAssertFalse(w.isFavorite("p", "a"))
        XCTAssertTrue(w.isFavorite("p", "b"))
        XCTAssertFalse(w.isFavorite("q", "b"))
    }

    func testRecentsNewestFirstAndCapped() {
        var w = Watching()
        for i in 0..<45 { w.addRecent("p", "c\(i)") }
        w.addRecent("p", "c10")
        let r = w.recents["p"]!
        XCTAssertEqual(r.count, 40)
        XCTAssertEqual(r.first, "c10")
        XCTAssertEqual(r[1], "c44")
        XCTAssertEqual(r.filter { $0 == "c10" }.count, 1)
    }

    func testKeptLikeAndroid() {
        XCTAssertEqual(Watching.kept(pos: 10_000, dur: 600_000, ended: false), 0)
        XCTAssertEqual(Watching.kept(pos: 300_000, dur: 600_000, ended: false), 300_000)
        XCTAssertEqual(Watching.kept(pos: 500_000, dur: 600_000, ended: false), 600_000)
        XCTAssertEqual(Watching.kept(pos: 100_000, dur: 600_000, ended: true), 600_000)
        XCTAssertEqual(Watching.kept(pos: 100_000, dur: 0, ended: false), 0)
    }

    func testProgressAndContinueWatching() {
        var w = Watching()
        let film = Channel(id: "f1", name: "Film", group: "G", url: "http://x/f1.mp4", kind: .movie)
        let ep = Channel(id: "e1", name: "S1 E1", group: "", url: "http://x/e1.mkv", logo: "http://x/i.png", kind: .series)
        w.saveProgress(progressKey("p", "f1"), pos: 60_000, dur: 600_000, item: film, now: 1)
        w.saveProgress(progressKey("p", "e1"), pos: 90_000, dur: 600_000, item: ep, seriesId: "77", now: 2)
        w.saveProgress(progressKey("p", "done"), pos: 600_000, dur: 600_000, item: film, now: 3)
        w.saveProgress(progressKey("q", "f1"), pos: 70_000, dur: 600_000, item: film, now: 4)

        XCTAssertEqual(w.resumeAt("p", "f1"), 60_000)
        XCTAssertEqual(w.resumeAt("p", "done"), 0)
        XCTAssertEqual(w.resumeAt("p", "none"), 0)

        let cw = w.continueWatching("p", byId: ["f1": film])
        XCTAssertEqual(cw.map { $0.0.id }, ["e1", "f1"]) // newest first; the finished one isn't there
        XCTAssertEqual(cw[0].0.url, "http://x/e1.mkv")
        XCTAssertEqual(cw[0].1.seriesId, "77")

        // Watching it again moves it to the front.
        w.saveProgress(progressKey("p", "f1"), pos: 120_000, dur: 600_000, item: film, now: 5)
        XCTAssertEqual(w.continueWatching("p", byId: ["f1": film]).map { $0.0.id }, ["f1", "e1"])

        // 0 forgets it.
        w.saveProgress(progressKey("p", "f1"), pos: 0, dur: 0)
        XCTAssertNil(w.progress[progressKey("p", "f1")])
        XCTAssertFalse(w.progressOrder.contains(progressKey("p", "f1")))

        w.forget("p")
        XCTAssertTrue(w.continueWatching("p", byId: [:]).isEmpty)
        XCTAssertEqual(w.resumeAt("q", "f1"), 70_000)
    }

    func testProgressCappedAt300() {
        var w = Watching()
        for i in 0..<310 { w.saveProgress("p|\(i)", pos: 60_000, dur: 600_000) }
        XCTAssertEqual(w.progress.count, 300)
        XCTAssertNil(w.progress["p|0"])
        XCTAssertNotNil(w.progress["p|309"])
    }

    func testWatchReadsAndroidJson() throws {
        let json = #"{"pos":5000,"dur":10000,"title":"T","kind":"SERIES","seriesId":"9"}"#
        let w = try JSONDecoder().decode(Watch.self, from: Data(json.utf8))
        XCTAssertEqual(w.kind, .series)
        XCTAssertEqual(w.at, 0)
        XCTAssertEqual(w.fraction, 0.5)
        XCTAssertFalse(w.done)
    }
}
