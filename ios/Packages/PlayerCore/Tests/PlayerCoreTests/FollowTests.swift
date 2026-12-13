import XCTest
@testable import PlayerCore

final class FollowTests: XCTestCase {
    private func show(_ id: String, _ name: String = "Show") -> Channel {
        var c = Channel(id: "x\(id)", name: name, group: "G", url: "", logo: "l", tvgId: "", kind: .series)
        c.seriesId = id
        return c
    }

    func testFollowReplacesAndKeepsTheNewest60() {
        var list: [FollowedSeries] = []
        for i in 0..<65 { list = Follow.follow(list, show("\(i)"), episodes: i, now: Int64(i)) }
        XCTAssertEqual(list.count, 60)
        XCTAssertEqual(list.first?.seriesId, "5")
        list = Follow.follow(list, show("10", "Renamed"), episodes: 99, now: 100)
        XCTAssertEqual(list.count, 60)
        XCTAssertEqual(list.last?.name, "Renamed")
        XCTAssertEqual(list.last?.episodes, 99)
        XCTAssertEqual(Follow.unfollow(list, "10").count, 59)
    }

    func testDueEverySixHoursAtMost25() {
        let now: Int64 = 100 * 3_600_000
        var list = (0..<30).map { FollowedSeries(seriesId: "\($0)", name: "", episodes: 1, checkedAt: 0) }
        list.append(FollowedSeries(seriesId: "fresh", name: "", episodes: 1, checkedAt: now - 3_600_000))
        let due = Follow.due(list, now: now)
        XCTAssertEqual(due.count, 25)
        XCTAssertFalse(due.contains { $0.seriesId == "fresh" })
    }

    func testNewEpisodes() {
        XCTAssertEqual(Follow.newEpisodes(was: 10, now: 12), 2)
        XCTAssertEqual(Follow.newEpisodes(was: 10, now: 9), 0)
        XCTAssertEqual(Follow.newEpisodes(was: 0, now: 9), 0)
    }

    func testAndroidJsonAndMerge() throws {
        let json = #"[{"seriesId":"7","name":"Dark","logo":"","episodes":26,"checkedAt":5},{"name":"no fields"}]"#
        let list = try JSONDecoder().decode([FollowedSeries].self, from: Data(json.utf8))
        XCTAssertEqual(list.first?.episodes, 26)
        XCTAssertEqual(list.last?.seriesId, "")
        let ours = [FollowedSeries(seriesId: "7", name: "Dark", episodes: 30, checkedAt: 9),
                    FollowedSeries(seriesId: "8", name: "Ozark", episodes: 4, checkedAt: 1)]
        let m = Follow.merged(ours, list)
        XCTAssertEqual(m.map(\.seriesId), ["7", "8"])
        XCTAssertEqual(m.first?.episodes, 30)
    }

    func testSettingsBackupAndForget() throws {
        var s = AppSettings()
        s.followed["p1"] = [FollowedSeries(seriesId: "7", name: "Dark", episodes: 26, checkedAt: 5)]
        let data = try JSONEncoder().encode(s)
        let back = try JSONDecoder().decode(AppSettings.self, from: data)
        XCTAssertEqual(back.followed["p1"]?.first?.name, "Dark")
        s.forget("p1")
        XCTAssertNil(s.followed["p1"])
    }
}
