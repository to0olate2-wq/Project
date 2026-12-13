import Foundation
@testable import PlayerCore
import XCTest

/// The Kids profile's limits must count as on Android (`KidsTimeTest`, `PinGuard`, `looksForKids`).
final class KidsTests: XCTestCase {
    func testBedtimeOverMidnight() {
        XCTAssertTrue(KidsTime.inBedtime(21 * 60, bedtime: 20 * 60, wake: 7 * 60))
        XCTAssertTrue(KidsTime.inBedtime(3 * 60, bedtime: 20 * 60, wake: 7 * 60))
        XCTAssertFalse(KidsTime.inBedtime(7 * 60, bedtime: 20 * 60, wake: 7 * 60))
        XCTAssertFalse(KidsTime.inBedtime(12 * 60, bedtime: 20 * 60, wake: 7 * 60))
        // Off, or the same both ends.
        XCTAssertFalse(KidsTime.inBedtime(21 * 60, bedtime: -1, wake: 7 * 60))
        XCTAssertFalse(KidsTime.inBedtime(21 * 60, bedtime: 7 * 60, wake: 7 * 60))
        // A nap in the afternoon: from 13:00 until 15:00.
        XCTAssertTrue(KidsTime.inBedtime(14 * 60, bedtime: 13 * 60, wake: 15 * 60))
        XCTAssertFalse(KidsTime.inBedtime(16 * 60, bedtime: 13 * 60, wake: 15 * 60))
    }

    func testDailyLimit() {
        func st(_ used: Int64, daily: Int = 60, extra: Int = 0, unlimited: Bool = false) -> KidsTime.State {
            KidsTime.state(usedMs: used, dailyMinutes: daily, extraMinutes: extra, unlimitedToday: unlimited,
                           minute: 12 * 60, bedtime: 20 * 60, wake: 7 * 60, bedtimeLifted: false)
        }
        XCTAssertEqual(st(0), KidsTime.State(block: nil, minutesLeft: 60))
        // Part of a minute left still counts as a minute.
        XCTAssertEqual(st(59 * 60_000 + 1), KidsTime.State(block: nil, minutesLeft: 1))
        XCTAssertEqual(st(60 * 60_000), KidsTime.State(block: .timeUp, minutesLeft: 0))
        XCTAssertEqual(st(90 * 60_000), KidsTime.State(block: .timeUp, minutesLeft: 0))
        XCTAssertEqual(st(60 * 60_000, extra: 15), KidsTime.State(block: nil, minutesLeft: 15))
        XCTAssertEqual(st(500 * 60_000, unlimited: true), KidsTime.State(block: nil, minutesLeft: nil))
        XCTAssertEqual(st(500 * 60_000, daily: 0), KidsTime.State(block: nil, minutesLeft: nil))
    }

    func testBedtimeComesFirstAndCanBeLifted() {
        let night = KidsTime.state(usedMs: 0, dailyMinutes: 60, extraMinutes: 0, unlimitedToday: false,
                                   minute: 22 * 60, bedtime: 20 * 60, wake: 7 * 60, bedtimeLifted: false)
        XCTAssertEqual(night.block, .bedtime)
        let lifted = KidsTime.state(usedMs: 0, dailyMinutes: 60, extraMinutes: 0, unlimitedToday: false,
                                    minute: 22 * 60, bedtime: 20 * 60, wake: 7 * 60, bedtimeLifted: true)
        XCTAssertNil(lifted.block)
    }

    func testDurationText() {
        XCTAssertEqual(KidsTime.duration(45), "45 min")
        XCTAssertEqual(KidsTime.duration(60), "1 h")
        XCTAssertEqual(KidsTime.duration(90), "1 h 30 min")
    }

    func testDaysAndWakeUp() {
        let utc = TimeZone(identifier: "UTC")!
        // 13 Dec 2025 19:00 UTC.
        let t: Int64 = 1_765_652_400_000
        XCTAssertEqual(KidsTime.day(t, timeZone: utc), "20251213")
        XCTAssertEqual(KidsTime.minuteOfDay(t, timeZone: utc), 19 * 60)
        // The next 07:00 is the next morning.
        XCTAssertEqual(KidsTime.nextWake(after: t, wake: 7 * 60, timeZone: utc), t + 12 * 3_600_000)
        // At 06:00, the same morning.
        let early = t - 13 * 3_600_000
        XCTAssertEqual(KidsTime.nextWake(after: early, wake: 7 * 60, timeZone: utc), early + 3_600_000)
    }

    func testPinGuardWaitsAfterFiveWrong() {
        var now: Int64 = 0
        let g = PinGuard { now }
        for _ in 0..<4 { g.noted(right: false) }
        XCTAssertEqual(g.secondsLeft(), 0)
        g.noted(right: false)
        XCTAssertEqual(g.secondsLeft(), 30)
        now = 29_500
        XCTAssertEqual(g.secondsLeft(), 1)
        now = 30_000
        XCTAssertEqual(g.secondsLeft(), 0)
        // Another wrong one waits again.
        g.noted(right: false)
        XCTAssertEqual(g.secondsLeft(), 30)
        // The right one clears it all.
        now = 70_000
        g.noted(right: true)
        g.noted(right: false)
        XCTAssertEqual(g.secondsLeft(), 0)
    }

    func testGroupsThatLookForKids() {
        XCTAssertTrue(looksForKids("Kids"))
        XCTAssertTrue(looksForKids("AR | Cartoon"))
        XCTAssertTrue(looksForKids("أطفال"))
        XCTAssertTrue(looksForKids("Disney Jr"))
        XCTAssertTrue(looksForKids("Spacetoon"))
        XCTAssertFalse(looksForKids("News"))
        XCTAssertFalse(looksForKids("Kids XXX"))
        // "jr" only as a word of its own.
        XCTAssertFalse(looksForKids("Jrny Sports"))
    }

    func testSettingsKeepKidsGroups() throws {
        var s = AppSettings()
        s.setKidsGroups(["Kids", "Cartoons"], in: "a", true)
        s.setKidsGroups(["Kids"], in: "a", true)
        XCTAssertEqual(s.kidsGroups["a"], ["Kids", "Cartoons"])
        XCTAssertTrue(s.isKidsGroup("Cartoons", in: "a"))
        s.setKidsGroups(["Kids", "Cartoons"], in: "a", false)
        XCTAssertNil(s.kidsGroups["a"])
        // Android's settings file reads, with values out of range put right.
        let json = #"{"kidsMode":true,"kidsGroups":{"a":["Kids"]},"kidsDailyMinutes":90,"kidsBedtime":1260,"kidsWakeUp":9999}"#
        let r = try JSONDecoder().decode(AppSettings.self, from: Data(json.utf8))
        XCTAssertTrue(r.kidsMode)
        XCTAssertEqual(r.kidsGroups["a"], ["Kids"])
        XCTAssertEqual(r.kidsDailyMinutes, 90)
        XCTAssertEqual(r.kidsBedtime, 21 * 60)
        XCTAssertEqual(r.kidsWakeUp, 24 * 60 - 1)
        s.kidsGroups["a"] = ["Kids"]
        s.forget("a")
        XCTAssertNil(s.kidsGroups["a"])
    }

    func testBackupCarriesKids() throws {
        let p = Playlist(id: "a", name: "Home", type: .xtream, url: "http://h", username: "u", password: "pw")
        var s = AppSettings()
        s.kidsGroups["a"] = ["Kids"]
        // Kids mode off: the groups go (as on Android), the limits stay out.
        var b = try Backup.read(Backup.make(playlists: [p], watching: Watching(), settings: s, device: "iPhone",
                                            version: "0.1", now: 1))
        XCTAssertEqual(Backup.ids(b, "kidsg")["a"], ["Kids"])
        XCTAssertNil(Backup.intSetting(b, "kidsDailyMinutes"))
        s.kidsMode = true
        s.kidsDailyMinutes = 60
        s.kidsBedtime = 20 * 60
        b = try Backup.read(Backup.make(playlists: [p], watching: Watching(), settings: s, device: "iPhone",
                                        version: "0.1", now: 1))
        XCTAssertEqual(Backup.intSetting(b, "kidsDailyMinutes"), 60)
        XCTAssertEqual(Backup.intSetting(b, "kidsBedtime"), 20 * 60)
        XCTAssertEqual(Backup.intSetting(b, "kidsWakeUp"), 7 * 60)
    }
}
