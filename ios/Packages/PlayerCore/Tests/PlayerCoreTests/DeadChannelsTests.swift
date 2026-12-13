import XCTest
@testable import PlayerCore

final class DeadChannelsTests: XCTestCase {
    let min: Int64 = 60_000

    func testFailureWaitsForAnotherChannelToPlay() {
        let t = DeadChannels.Tracker()
        XCTAssertEqual(t.failed("a", now: 0), [])
        XCTAssertEqual(t.played("b", now: 2 * min), ["a"])
    }

    func testTooLateOrTooManyIsTheNetwork() {
        let t = DeadChannels.Tracker()
        _ = t.failed("a", now: 0)
        XCTAssertEqual(t.played("b", now: 11 * min), [])
        for i in 0..<6 { _ = t.failed("x\(i)", now: 20 * min) }
        XCTAssertEqual(t.played("b", now: 21 * min), [])
    }

    func testRightAfterAnotherPlayedItIsHiddenAtOnce() {
        let t = DeadChannels.Tracker()
        _ = t.played("b", now: 0)
        XCTAssertEqual(t.failed("a", now: 2 * min), ["a"])
        // The one that just played only hiccupped.
        XCTAssertEqual(t.failed("b", now: 3 * min), [])
    }

    func testMarksLastAWeek() {
        var m = DeadChannels.mark([:], ["a"], now: 0)
        m = DeadChannels.mark(m, ["b"], now: DeadChannels.keep - 1)
        XCTAssertEqual(DeadChannels.hidden(m, now: DeadChannels.keep - 1), ["a", "b"])
        XCTAssertEqual(DeadChannels.hidden(m, now: DeadChannels.keep + 5), ["b"])
        XCTAssertEqual(DeadChannels.hidden(nil, now: 0), [])
    }

    func testSettingsKeepHideDeadAndForget() throws {
        var s = try JSONDecoder().decode(AppSettings.self, from: Data("{}".utf8))
        XCTAssertTrue(s.hideDead)
        s.dead["p"] = ["a": 1]
        let back = try JSONDecoder().decode(AppSettings.self, from: JSONEncoder().encode(s))
        XCTAssertEqual(back.dead["p"]?["a"], 1)
        s.forget("p")
        XCTAssertNil(s.dead["p"])
    }
}
