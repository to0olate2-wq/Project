import XCTest
@testable import PlayerCore

final class CatchupTests: XCTestCase {
    // 2026-10-20 10:30:00 UTC
    let start: Int64 = 1_792_492_200_000
    var prog: Program { Program(start: start, stop: start + 3_600_000, title: "News") }
    let now: Int64 = 1_792_492_200_000 + 7_200_000

    func ch(_ url: String, type: String = "xc", source: String = "", days: Int = 7) -> Channel {
        Channel(id: "c1", name: "BBC One", group: "UK", url: url, catchupDays: days, catchupType: type, catchupSource: source)
    }

    func testXtreamLongAndShort() {
        XCTAssertEqual(
            Catchup.url(ch("http://h.tv:8080/live/u/p/123.ts"), prog, serverTz: "Europe/London", now: now),
            "http://h.tv:8080/timeshift/u/p/60/2026-10-20:11-30/123.ts")
        XCTAssertEqual(
            Catchup.url(ch("http://h.tv/live/u/p/9.m3u8", type: ""), prog, serverTz: "", now: now),
            "http://h.tv/timeshift/u/p/60/2026-10-20:10-30/9.m3u8")
        XCTAssertEqual(
            Catchup.url(ch("http://h.tv:80/u/p/77"), prog, serverTz: "UTC", now: now),
            "http://h.tv:80/timeshift/u/p/60/2026-10-20:10-30/77.ts")
    }

    func testSourceTemplates() {
        let utc = TimeZone(identifier: "UTC")!
        XCTAssertEqual(
            Catchup.url(ch("http://a.b/ch/1.m3u8", type: "default", source: "http://a.b/ch/1-{utc}-{duration}.m3u8"),
                        prog, serverTz: "", now: now, localZone: utc),
            "http://a.b/ch/1-1792492200-3600.m3u8")
        XCTAssertEqual(
            Catchup.url(ch("http://a.b/ch/1.m3u8?t=x", type: "append", source: "?start=${start}&end=${end}"),
                        prog, serverTz: "", now: now, localZone: utc),
            "http://a.b/ch/1.m3u8?t=x&start=1792492200&end=1792495800")
        XCTAssertEqual(
            Catchup.url(ch("http://a.b/ch/1", type: "default", source: "/{Y}/{m}/{d}/{H}{M}{S}"),
                        prog, serverTz: "", now: now, localZone: utc),
            "http://a.b/ch/1/2026/10/20/103000")
    }

    func testShiftAndFlussonic() {
        XCTAssertEqual(Catchup.url(ch("http://a.b/live.m3u8", type: "shift"), prog, serverTz: "", now: now),
                       "http://a.b/live.m3u8?utc=1792492200&lutc=1792499400")
        XCTAssertEqual(Catchup.url(ch("http://a.b/ch/index.m3u8?token=1", type: "flussonic"), prog, serverTz: "", now: now),
                       "http://a.b/ch/index-1792492200-3600.m3u8?token=1")
        XCTAssertEqual(Catchup.url(ch("http://a.b/ch/mpegts", type: "fs"), prog, serverTz: "", now: now),
                       "http://a.b/ch/timeshift_abs-1792492200.ts")
        XCTAssertNil(Catchup.url(ch("http://a.b/ch/x.mp4", type: "other"), prog, serverTz: "", now: now))
    }

    func testCanReplay() {
        XCTAssertTrue(Catchup.canReplay(ch("x"), prog, now: now))
        XCTAssertFalse(Catchup.canReplay(ch("x", days: 0), prog, now: now))
        XCTAssertFalse(Catchup.canReplay(ch("x"), Program(start: now - 30_000, stop: now + 60_000, title: ""), now: now))
        XCTAssertFalse(Catchup.canReplay(ch("x", days: 1), prog, now: now + 2 * 86_400_000))
    }

    func testItem() {
        let it = Catchup.item(ch("x"), prog, url: "http://r")
        XCTAssertEqual(it.id, "cu:c1:1792492200000")
        XCTAssertEqual(it.name, "BBC One · News")
        XCTAssertEqual(it.kind, .movie)
        XCTAssertEqual(Catchup.item(ch("x"), Program(start: 1, stop: 2, title: ""), url: "u").name, "BBC One")
    }
}
