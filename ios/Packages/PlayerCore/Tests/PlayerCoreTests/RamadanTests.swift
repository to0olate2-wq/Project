import XCTest
@testable import PlayerCore

/// Ramadan mode: the Umm al-Qura dates, moved dates, and the day's phase (Iftar, Suhoor, Eid); the same cases as
/// Android's RamadanTest.
final class RamadanTests: XCTestCase {
    private let zone = TimeZone(identifier: "Asia/Dubai")!

    private func at(_ ymd: Int, _ hour: Int, _ minute: Int = 0) -> Date {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = zone
        return c.date(from: DateComponents(year: ymd / 10_000, month: ymd / 100 % 100, day: ymd % 100, hour: hour, minute: minute))!
    }

    /// Fajr 5:20, Maghrib 18:15 every day (enough for the phases).
    private let prayers: (Int) -> [PrayerTimes.Prayer] = { _ in
        [PrayerTimes.Prayer(name: "Fajr", minute: 5 * 60 + 20), PrayerTimes.Prayer(name: "Dhuhr", minute: 12 * 60 + 30),
         PrayerTimes.Prayer(name: "Asr", minute: 15 * 60 + 50), PrayerTimes.Prayer(name: "Maghrib", minute: 18 * 60 + 15),
         PrayerTimes.Prayer(name: "Isha", minute: 19 * 60 + 35)]
    }

    func testUmmAlQuraDates() {
        // 1 Ramadan 1448 = 8 February 2027; 1 Shawwal = 9 March 2027.
        XCTAssertEqual(Ramadan.span(hijriYear: 1448, zone: zone), Ramadan.Span(hijriYear: 1448, first: 20270208, last: 20270308))
        XCTAssertEqual(Ramadan.span(hijriYear: 1447, zone: zone), Ramadan.Span(hijriYear: 1447, first: 20260218, last: 20260319))
        // In October 2026 the next one is 1448's; on Eid day 1447's is still the current one.
        XCTAssertEqual(Ramadan.current(at(20261025, 12), moved: [:], zone: zone).first, 20270208)
        XCTAssertEqual(Ramadan.current(at(20260320, 12), moved: [:], zone: zone).hijriYear, 1447)
        XCTAssertEqual(Ramadan.current(at(20260321, 12), moved: [:], zone: zone).hijriYear, 1448)
    }

    func testDatesMovedByHand() {
        let moved = ["1448": Ramadan.encode(20270207, 20270308)]
        XCTAssertEqual(moved["1448"], "2027-02-07|2027-03-08")
        XCTAssertEqual(Ramadan.current(at(20261025, 12), moved: moved, zone: zone),
                       Ramadan.Span(hijriYear: 1448, first: 20270207, last: 20270308, moved: true))
        // Another year's moves don't apply; nonsense is ignored.
        XCTAssertEqual(Ramadan.current(at(20261025, 12), moved: ["1447": Ramadan.encode(20260217, 20260319)], zone: zone).first, 20270208)
        XCTAssertEqual(Ramadan.withMoves(Ramadan.span(hijriYear: 1448, zone: zone), ["1448": "junk"]).first, 20270208)
        // Moving back to the calendar's dates forgets the move.
        let cal = Ramadan.Span(hijriYear: 1448, first: 20270208, last: 20270308)
        XCTAssertEqual(Ramadan.move(moved, calendar: cal, first: 20270208, last: 20270308), [:])
        XCTAssertEqual(Ramadan.move([:], calendar: cal, first: 20270209, last: 20270308)["1448"], "2027-02-09|2027-03-08")
        let l = Ramadan.limits(calendar: cal, now: cal)
        XCTAssertEqual(l.firstMin, 20270205)
        XCTAssertEqual(l.lastMax, 20270309)
    }

    func testPhasesThroughTheDay() {
        let span = Ramadan.Span(hijriYear: 1448, first: 20270208, last: 20270308)
        func phase(_ ymd: Int, _ h: Int, _ m: Int = 0) -> Ramadan.Phase? { Ramadan.phase(span, now: at(ymd, h, m), zone: zone, prayers: prayers) }

        XCTAssertNil(phase(20270201, 12))
        XCTAssertEqual(phase(20270205, 12), .soon(days: 3, first: 20270208))
        XCTAssertEqual(phase(20270207, 12), .soon(days: 1, first: 20270208))
        // The evening before the first fast: Suhoor until Imsak (Fajr − 10 min).
        XCTAssertEqual(phase(20270207, 20), .night(day: 1, imsak: at(20270208, 5, 10)))
        XCTAssertEqual(phase(20270208, 3), .night(day: 1, imsak: at(20270208, 5, 10)))
        XCTAssertEqual(phase(20270208, 5, 15), .fasting(day: 1, iftar: at(20270208, 18, 15)))
        XCTAssertEqual(phase(20270219, 14), .fasting(day: 12, iftar: at(20270219, 18, 15)))
        XCTAssertEqual(phase(20270219, 21), .night(day: 13, imsak: at(20270220, 5, 10)))
        // The last day's Maghrib starts Eid; Eid day is Eid; after that, nothing.
        XCTAssertEqual(phase(20270308, 12), .fasting(day: 29, iftar: at(20270308, 18, 15)))
        XCTAssertEqual(phase(20270308, 19), .eid)
        XCTAssertEqual(phase(20270309, 10), .eid)
        XCTAssertNil(phase(20270310, 10))
    }

    func testCountdownAndDays() {
        let zero = Date(timeIntervalSince1970: 0)
        XCTAssertEqual(Ramadan.countdown(from: zero, to: zero.addingTimeInterval(Double(2 * 60 + 13) * 60)), "2 h 13 min")
        XCTAssertEqual(Ramadan.countdown(from: zero, to: zero.addingTimeInterval(45 * 60 - 30)), "45 min")
        XCTAssertEqual(Ramadan.countdown(from: zero, to: zero.addingTimeInterval(3600)), "1 h")
        XCTAssertEqual(Ramadan.plusDays(20270228, 1), 20270301)
        XCTAssertEqual(Ramadan.epochDay(20270309) - Ramadan.epochDay(20270208), 29)
        XCTAssertEqual(Ramadan.Span(hijriYear: 1448, first: 20270208, last: 20270308).days, 29)
    }

    func testSuhoorReminders() {
        let span = Ramadan.Span(hijriYear: 1448, first: 20270208, last: 20270308)
        let all = Ramadan.suhoorTimes(span, now: at(20270201, 12), zone: zone, minutesBefore: 30, prayers: prayers)
        XCTAssertEqual(all.count, 29)
        XCTAssertEqual(all.first?.remind, at(20270208, 4, 40))
        XCTAssertEqual(all.first?.imsak, at(20270208, 5, 10))
        // Mid-month, only the days still to come; none when it's off.
        let later = Ramadan.suhoorTimes(span, now: at(20270219, 5, 0), zone: zone, minutesBefore: 30, prayers: prayers)
        XCTAssertEqual(later.first?.day, 13)
        XCTAssertTrue(Ramadan.suhoorTimes(span, now: at(20270201, 12), zone: zone, minutesBefore: 0, prayers: prayers).isEmpty)
    }

    func testRamadanSeriesShelf() {
        let list = [
            Channel(id: "s1", name: "Old show", group: "رمضان 2026", url: "", kind: .series, seriesId: "1", added: 10),
            Channel(id: "s2", name: "New show", group: "مسلسلات رمضان 2027", url: "", kind: .series, seriesId: "2", added: 30),
            Channel(id: "s3", name: "Newer show", group: "Ramadan 2027", url: "", kind: .series, seriesId: "3", added: 40),
            Channel(id: "s4", name: "Drama", group: "Drama", url: "", kind: .series, seriesId: "4", added: 50),
        ]
        let span = Ramadan.Span(hijriYear: 1448, first: 20270208, last: 20270308)
        let (items, group) = Ramadan.titles(series: list, movies: [], span: span, excluded: [])
        // This year's groups only, newest first.
        XCTAssertEqual(items.map(\.id), ["s3", "s2"])
        XCTAssertEqual(group, "مسلسلات رمضان 2027")
        // Hidden groups stay out; with no Ramadan series, the films.
        XCTAssertEqual(Ramadan.titles(series: list, movies: [], span: span, excluded: ["مسلسلات رمضان 2027"]).0.map(\.id), ["s3"])
        let film = Channel(id: "m1", name: "Film", group: "Ramadan films", url: "x", kind: .movie)
        XCTAssertEqual(Ramadan.titles(series: [], movies: [film], span: span, excluded: []).0.map(\.id), ["m1"])
    }
}
