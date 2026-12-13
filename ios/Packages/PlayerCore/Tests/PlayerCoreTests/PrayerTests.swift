import XCTest
@testable import PlayerCore

final class PrayerTests: XCTestCase {
    // Expected minutes come from the same formulas as Android's PrayerTimes.kt.
    func testCairoInDecember() {
        let p = PrayerTimes.forDay(year: 2026, month: 12, day: 13, tzHours: 2, lat: 30.05, lon: 31.25,
                                   method: PrayerTimes.method("egypt")!, hanafi: false)
        XCTAssertEqual(p.map(\.minute), [309, 710, 878, 1016, 1099])
        XCTAssertEqual(p.map(\.name), PrayerTimes.names)
    }

    func testOtherMethods() {
        XCTAssertEqual(PrayerTimes.forDay(year: 2026, month: 6, day: 21, tzHours: 4, lat: 25.22, lon: 55.28,
                                          method: PrayerTimes.method("uae")!, hanafi: false).map(\.minute),
                       [239, 742, 943, 1152, 1243])
        XCTAssertEqual(PrayerTimes.forDay(year: 2026, month: 3, day: 1, tzHours: 3, lat: 24.63, lon: 46.72,
                                          method: PrayerTimes.method("uqura")!, hanafi: false).map(\.minute),
                       [298, 726, 926, 1075, 1165])
        XCTAssertEqual(PrayerTimes.forDay(year: 2026, month: 1, day: 15, tzHours: 5, lat: 24.86, lon: 67.01,
                                          method: PrayerTimes.method("karachi")!, hanafi: true).map(\.minute),
                       [358, 762, 988, 1084, 1164])
    }

    func testDefaultsByZone() {
        XCTAssertEqual(PrayerTimes.defaultMethod(zone: "Africa/Cairo").key, "egypt")
        XCTAssertEqual(PrayerTimes.defaultMethod(zone: "America/Chicago").key, "isna")
        XCTAssertEqual(PrayerTimes.defaultMethod(zone: "Europe/London").key, "mwl")
        XCTAssertTrue(PrayerTimes.hanafiFor("", zone: TimeZone(identifier: "Asia/Karachi")!))
        XCTAssertFalse(PrayerTimes.hanafiFor("std", zone: TimeZone(identifier: "Asia/Karachi")!))
    }

    func testDateInZoneAndPlace() {
        let cairo = TimeZone(identifier: "Africa/Cairo")!
        let t = Place.table("# comment\nAfrica/Cairo 30.05 31.25\nbad line\n")
        let place = Place.of(cairo, table: t)
        XCTAssertEqual(place.city, "Cairo")
        XCTAssertFalse(place.guessed)
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = cairo
        let date = cal.date(from: DateComponents(year: 2026, month: 12, day: 13, hour: 23, minute: 30))!
        let p = PrayerTimes.forDay(date, zone: cairo, lat: place.lat, lon: place.lon,
                                   method: PrayerTimes.methodFor("", zone: cairo), hanafi: false)
        XCTAssertEqual(p.map(\.minute), [309, 710, 878, 1016, 1099])
        XCTAssertTrue(Place.of(TimeZone(identifier: "Asia/Dubai")!, table: t).guessed)
    }
}

final class PrayerSettingsTests: XCTestCase {
    func testAndroidValuesAndBadOnes() throws {
        let s = try JSONDecoder().decode(AppSettings.self, from: Data(#"{"prayerMode":"pause","prayerMethod":"egypt","prayerAsr":"hanafi"}"#.utf8))
        XCTAssertEqual([s.prayerMode, s.prayerMethod, s.prayerAsr], ["pause", "egypt", "hanafi"])
        let bad = try JSONDecoder().decode(AppSettings.self, from: Data(#"{"prayerMode":"loud","prayerMethod":"x","prayerAsr":"y"}"#.utf8))
        XCTAssertEqual([bad.prayerMode, bad.prayerMethod, bad.prayerAsr], ["off", "", ""])
    }
}
