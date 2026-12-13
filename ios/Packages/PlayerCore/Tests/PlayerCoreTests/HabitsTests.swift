import XCTest
@testable import PlayerCore

final class HabitsTests: XCTestCase {
    private let zone = TimeZone(identifier: "Africa/Cairo")!

    private func at(_ day: Int, _ hour: Int, _ minute: Int = 0) -> Int64 {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = zone
        let d = c.date(from: DateComponents(year: 2026, month: 12, day: day, hour: hour, minute: minute))!
        return Int64(d.timeIntervalSince1970 * 1000)
    }

    func testChannelsWatchedAroundThisHourOnTwoDays() {
        var seen: [Habits.Seen] = []
        // News at 9 pm on three evenings; sport once; a film channel in the morning.
        for d in [7, 9, 11] { seen = Habits.record(seen, key: "p", id: "news", now: at(d, 21, 5)) }
        seen = Habits.record(seen, key: "p", id: "sport", now: at(10, 21, 0))
        for d in [8, 10] { seen = Habits.record(seen, key: "p", id: "films", now: at(d, 9, 0)) }
        // Another profile's viewing doesn't count.
        for d in [8, 9] { seen = Habits.record(seen, key: "p@kid", id: "cartoons", now: at(d, 21, 0)) }

        XCTAssertEqual(Habits.forNow(seen, key: "p", now: at(13, 21, 30), zone: zone), ["news"])
        XCTAssertEqual(Habits.forNow(seen, key: "p", now: at(13, 9, 20), zone: zone), ["films"])
        XCTAssertEqual(Habits.forNow(seen, key: "p", now: at(13, 15, 0), zone: zone), [])
        XCTAssertEqual(Habits.forNow(seen, key: "p@kid", now: at(13, 21, 0), zone: zone), ["cartoons"])
    }

    func testOldViewingsGoAndTheListStaysSmall() {
        var seen: [Habits.Seen] = [Habits.Seen(key: "p", id: "old", at: at(1, 12) - Habits.keepMs - 1)]
        seen = Habits.record(seen, key: "p", id: "new", now: at(1, 12))
        XCTAssertEqual(seen.map(\.id), ["new"])
        for i in 0..<700 { seen = Habits.record(seen, key: "p", id: "c\(i)", now: at(2, 12) + Int64(i)) }
        XCTAssertEqual(seen.count, Habits.most)
        XCTAssertEqual(seen.last?.id, "c699")
    }
}
