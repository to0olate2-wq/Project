import XCTest
@testable import PlayerCore

final class IntroTests: XCTestCase {
    func testShowName() {
        XCTAssertEqual(Intros.showName("Dark S01E02"), "Dark")
        XCTAssertEqual(Intros.showName("The Office - S1 E2 - The Dundies"), "The Office")
        XCTAssertEqual(Intros.showName("Friends 1x02"), "Friends")
        XCTAssertEqual(Intros.showName("Lost | Season 3 Episode 4"), "Lost")
        XCTAssertEqual(Intros.showName("Planet Earth"), "Planet Earth")
    }

    func testShowKey() {
        XCTAssertEqual(Intros.showKey(seriesId: "77", name: "Dark S01E02"), "s:77")
        XCTAssertEqual(Intros.showKey(seriesId: "", name: "Dark S01E02"), "n:dark")
        XCTAssertNil(Intros.showKey(seriesId: "", name: "S01E02"))
    }

    func testOffer() {
        let i = Intro(start: 30_000, end: 90_000)
        XCTAssertFalse(Intros.offer(i, pos: 20_000, dur: 2_400_000))
        XCTAssertTrue(Intros.offer(i, pos: 28_500, dur: 2_400_000))
        XCTAssertTrue(Intros.offer(i, pos: 80_000, dur: 2_400_000))
        XCTAssertFalse(Intros.offer(i, pos: 85_000, dur: 2_400_000))
        XCTAssertFalse(Intros.offer(nil, pos: 40_000, dur: 2_400_000))
        XCTAssertFalse(Intros.offer(i, pos: 40_000, dur: 0))
    }

    func testOneDrag() {
        var l = IntroLearner()
        l.jumped(from: 35_000, to: 100_000, now: 1_000)
        XCTAssertNil(l.take(now: 3_000)) // not 4 s yet
        XCTAssertEqual(l.take(now: 5_000), Intro(start: 35_000, end: 100_000))
        XCTAssertNil(l.take(now: 9_000)) // taken once
    }

    func testSeveralPressesAndAStepBack() {
        var l = IntroLearner()
        l.jumped(from: 40_000, to: 50_000, now: 0)
        l.jumped(from: 50_000, to: 60_000, now: 1_000)
        l.jumped(from: 60_000, to: 70_000, now: 2_000)
        l.jumped(from: 70_000, to: 65_000, now: 3_000) // a little too far
        XCTAssertEqual(l.take(now: 7_000), Intro(start: 40_000, end: 65_000))
        // Back to before where it started: not a skip after all.
        l.jumped(from: 40_000, to: 100_000, now: 20_000)
        l.jumped(from: 100_000, to: 30_000, now: 21_000)
        XCTAssertNil(l.take(now: 30_000))
    }

    func testOnlyIntroSizedSkipsEarlyOn() {
        var l = IntroLearner()
        l.jumped(from: 30_000, to: 40_000, now: 0) // 10 s: too short
        XCTAssertNil(l.take(now: 5_000))
        l.jumped(from: 30_000, to: 400_000, now: 10_000) // over 4 min
        XCTAssertNil(l.take(now: 15_000))
        l.jumped(from: 600_000, to: 660_000, now: 20_000) // starts after 6 min
        XCTAssertNil(l.take(now: 25_000))
        l.jumped(from: 90_000, to: 30_000, now: 30_000) // backwards
        XCTAssertNil(l.take(now: 35_000))
    }

    func testSettingsAndBackupKeepIntros() throws {
        // As Android writes them.
        let android = #"{"intros":{"a":{"s:77":{"start":31000,"end":92000},"s:77|outro":{"start":60000,"end":0}}}}"#
        let s = try JSONDecoder().decode(AppSettings.self, from: Data(android.utf8))
        XCTAssertEqual(s.intros["a"]?["s:77"], Intro(start: 31_000, end: 92_000))
        let p = Playlist(id: "a", name: "Home", type: .xtream, url: "http://h", username: "u", password: "pw")
        let b = try Backup.read(Backup.make(playlists: [p], watching: Watching(), settings: s, device: "iPhone",
                                            version: "0.1", now: 1))
        XCTAssertEqual(Backup.intros(b)["a"]?["s:77|outro"], Intro(start: 60_000, end: 0))
        var gone = s
        gone.forget("a")
        XCTAssertNil(gone.intros["a"])
    }
}
