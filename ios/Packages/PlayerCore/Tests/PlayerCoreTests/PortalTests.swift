import XCTest
@testable import PlayerCore

final class PortalTests: XCTestCase {
    func testMacAddresses() {
        XCTAssertEqual(Portal.normalizeMac("00:1a:79:12:34:56"), "00:1A:79:12:34:56")
        XCTAssertEqual(Portal.normalizeMac("001A79123456"), "00:1A:79:12:34:56")
        XCTAssertEqual(Portal.normalizeMac(" 00-1A-79-12-34-56 "), "00:1A:79:12:34:56")
        XCTAssertNil(Portal.normalizeMac("00:1A:79:12:34"))
        XCTAssertNil(Portal.normalizeMac("00:1A:79:12:34:5G"))
    }

    // The same cases as Android's PortalTest.
    func testWhereTheApiIs() {
        let a = Portal.endpoints("http://host.tv:8080/c/")
        XCTAssertEqual(a.first, "http://host.tv:8080/portal.php")
        XCTAssertTrue(a.contains("http://host.tv:8080/stalker_portal/server/load.php"))
        let b = Portal.endpoints("host.tv/stalker_portal/c/")
        XCTAssertEqual(b.first, "http://host.tv/stalker_portal/server/load.php")
        XCTAssertEqual(Portal.endpoints("http://h:1/portal.php").first, "http://h:1/portal.php")
        XCTAssertEqual(Portal.refererFor("http://host.tv/stalker_portal/server/load.php"), "http://host.tv/stalker_portal/c/")
        XCTAssertEqual(Portal.refererFor("http://host.tv:8080/portal.php"), "http://host.tv:8080/c/")
        XCTAssertTrue(Portal.endpoints("").isEmpty)
        XCTAssertEqual(Portal.rootOf("http://host:8080/stalker_portal/server/load.php"), "http://host:8080")
        XCTAssertEqual(Portal.rootOf("http://host:80/portal.php"), "http://host")
    }

    func testPlayCommandsAndDates() {
        XCTAssertEqual(Portal.cmdUrl("ffmpeg http://localhost/ch/123_"), "http://localhost/ch/123_")
        XCTAssertEqual(Portal.cmdUrl("auto  http://a.b/x.m3u8?t=1"), "http://a.b/x.m3u8?t=1")
        XCTAssertEqual(Portal.cmdUrl("ffmpeg "), "")
        XCTAssertEqual(Portal.extOf("ffmpeg http://a.b/live/x.m3u8"), "m3u8")
        XCTAssertEqual(Portal.extOf("ffmpeg http://a.b/media/film.mkv"), "mkv")
        XCTAssertEqual(Portal.extOf("ffmpeg http://localhost/ch/123_"), "ts")
        XCTAssertFalse(Portal.direct("http://localhost/ch/1"))
        XCTAssertTrue(Portal.direct("http://real.host/ch/1"))
        XCTAssertEqual(Portal.picture("/logo.png", root: "http://p:8"), "http://p:8/logo.png")
        XCTAssertEqual(Portal.picture("logo.png", root: "http://p:8"), "")
        XCTAssertEqual(Portal.addedOf("2023-11-14 22:13:20"), 1_700_000_000)
        XCTAssertNil(Portal.endDate("Unlimited"))
        XCTAssertNotNil(Portal.endDate("2026-12-31 23:59:59"))
        XCTAssertNotNil(Portal.endDate("December 31, 2026, 11:59 pm"))
    }

    func testIdentityIsStable() {
        let a = Portal.identity("00:1A:79:12:34:56")
        XCTAssertEqual(a.sn.count, 13)
        XCTAssertEqual(a.deviceId.count, 64)
        XCTAssertEqual(a.hw2.count, 40)
        XCTAssertEqual(a, Portal.identity("00:1A:79:12:34:56"))
        XCTAssertEqual(a.sn, "2213785DC6113") // MD5 of the MAC, as MAG boxes make it
    }

    func testArchiveDays() {
        XCTAssertEqual(Portal.archiveDays(["tv_archive": "0"]), 0)
        XCTAssertEqual(Portal.archiveDays(["tv_archive": "1", "tv_archive_duration": "168"]), 7)
        XCTAssertEqual(Portal.archiveDays(["tv_archive": 1, "tv_archive_duration": 3]), 3)
        XCTAssertEqual(Portal.archiveDays(["archive": "true", "tv_archive_duration": "48"]), 2)
        XCTAssertEqual(Portal.archiveDays(["enable_tv_archive": "1"]), 1)
        XCTAssertEqual(Portal.archiveDays(["tv_archive": "1", "tv_archive_duration": "9999"]), 31)
    }

    func testArchiveEntry() {
        let items: [[String: Any]] = [
            ["id": "5", "start_timestamp": "1000", "mark_archive": "1"],
            ["id": "6", "start_timestamp": "1050", "mark_archive": "0"],
            ["id": "7", "start_timestamp": 5000],
        ]
        XCTAssertEqual(Portal.archiveEntry(items, startSec: 1040).map { "\($0.0) \($0.1)" }, "6 false")
        XCTAssertEqual(Portal.archiveEntry(items, startSec: 990).map { "\($0.0) \($0.1)" }, "5 true")
        XCTAssertNil(Portal.archiveEntry(items, startSec: 3000))
    }

    func testLinksKeepTheCommand() {
        let cmd = "ffmpeg http://localhost/ch/123_?a=b&c=d+e"
        let link = Portal.link(module: "itv", series: 0, cmd: cmd, ext: "ts")
        XCTAssertTrue(link.hasPrefix("portal://itv/0/ts/"))
        XCTAssertFalse(link.dropFirst(9).contains("+"))
        XCTAssertEqual(Portal.parseLink(link), Portal.Link(module: "itv", series: 0, ext: "ts", cmd: cmd))
        XCTAssertNil(Portal.parseLink("http://x/1.ts"))
        let arch = Portal.archiveLink(channelId: "l42", startMs: 1_700_000_000_500)!
        XCTAssertEqual(Portal.parseLink(arch)?.cmd, "42@1700000000")
        XCTAssertEqual(Portal.parseLink(arch)?.module, "tv_archive")
        let ch = Channel(id: "l42", name: "X", group: "", url: "portal://itv/0/ts/eA", catchupDays: 2, catchupType: "stb")
        XCTAssertEqual(Catchup.url(ch, Program(start: 1_700_000_000_000, stop: 1_700_000_600_000, title: ""), serverTz: "", now: 1_700_001_000_000), Portal.archiveLink(channelId: "l42", startMs: 1_700_000_000_000))
    }

    func testCategoriesAndPages() {
        let cats = Portal.categories(Portal.js(#"{"js":[{"id":"*","title":"All"},{"id":"3","title":"Sport"},{"id":"4","name":"News"},{"id":"5"}]}"#))
        XCTAssertEqual(cats.map { $0.0 }, ["3", "4", "5"])
        XCTAssertEqual(cats.map { $0.1 }, ["Sport", "News", "Category 5"])
        let page = Portal.page(Portal.js(#"{"js":{"total_items":"45","max_page_items":14,"data":[{"id":"1"},{"id":"2"}]}}"#))
        XCTAssertEqual(page.items.count, 2)
        XCTAssertEqual(page.pages, 4)
        XCTAssertNil(Portal.js("Authorization failed."))
        XCTAssertTrue(Portal.refused("Authorization failed."))
    }

    /// A whole portal answered by the test stand-in: handshake, profile, lists, and a play link.
    func testLoadsAPortal() async throws {
        let http = FakeHTTP([
            ("action=handshake", Data(#"{"js":{"token":"TOK"}}"#.utf8)),
            ("action=get_profile", Data(#"{"js":{"id":"1"}}"#.utf8)),
            ("type=itv&action=get_genres", Data(#"{"js":[{"id":"*","title":"All"},{"id":"9","title":"Sports"}]}"#.utf8)),
            ("action=get_all_channels", Data(#"{"js":{"data":[{"id":"7","name":"Sport 1","tv_genre_id":"9","cmd":"ffmpeg http://localhost/ch/7_","logo":"/l/7.png","tv_archive":"1","tv_archive_duration":"72"}]}}"#.utf8)),
            ("type=vod&action=get_categories", Data(#"{"js":[{"id":"2","title":"Films"}]}"#.utf8)),
            ("type=vod&action=get_ordered_list", Data(#"{"js":{"total_items":1,"max_page_items":14,"data":[{"id":"30","name":"A Film","cmd":"ffmpeg http://h/m/30.mkv","screenshot_uri":"http://h/p.jpg","year":"2021-01","rating_imdb":"7.1"}]}}"#.utf8)),
            ("type=series&action=get_categories", Data(#"{"js":[]}"#.utf8)),
            ("action=create_link", Data(#"{"js":{"cmd":"ffmpeg http://real.host/play/7.ts?token=abc"}}"#.utf8)),
        ])
        let api = try PortalAPI(portalUrl: "http://portal.test/c/", mac: "001a79123456", http: http)
        let (channels, extras) = try await api.loadAll()
        XCTAssertEqual(channels.map(\.id), ["l7", "m30"])
        XCTAssertEqual(channels[0].group, "Sports")
        XCTAssertEqual(channels[0].catchupDays, 3)
        XCTAssertEqual(channels[0].logo, "http://portal.test/l/7.png")
        XCTAssertEqual(channels[1].kind, .movie)
        XCTAssertEqual(extras["m30"]?.year, "2021")
        XCTAssertEqual(extras["m30"]?.rating, "7.1")
        let link = try XCTUnwrap(Portal.parseLink(channels[0].url))
        let url = try await api.playLink(link)
        XCTAssertEqual(url, "http://real.host/play/7.ts?token=abc")
        // The first address tried is the likeliest one.
        XCTAssertTrue(http.asked.first!.absoluteString.hasPrefix("http://portal.test/portal.php?"))
    }

    /// The MAC and the session go out with every call: a portal refuses a box that doesn't say who it is.
    func testSaysWhoItIs() async throws {
        let http = HeaderHTTP()
        let api = try PortalAPI(portalUrl: "http://portal.test/c/", mac: "00:1a:79:12:34:56", http: http)
        let account = try await api.account(now: 0)
        XCTAssertNotNil(account.expires)
        XCTAssertTrue(http.sent.count >= 3)
        XCTAssertTrue(http.sent.allSatisfy { ($0["Cookie"] ?? "").contains("mac=00%3A1A%3A79%3A12%3A34%3A56") })
        XCTAssertEqual(http.sent.last?["Authorization"], "Bearer TOK")
    }
}

/// A portal that keeps the headers it was sent.
private final class HeaderHTTP: HTTPClient, @unchecked Sendable {
    private(set) var sent: [[String: String]] = []

    func get(_ url: URL, userAgent: String) async throws -> Data { sent.append([:]); return Data() }

    func get(_ url: URL, headers: [String: String]) async throws -> Data {
        sent.append(headers)
        let q = url.absoluteString
        if q.contains("action=handshake") { return Data(#"{"js":{"token":"TOK"}}"#.utf8) }
        if q.contains("action=get_main_info") { return Data(#"{"js":{"phone":"December 31, 2030, 11:59 pm"}}"#.utf8) }
        return Data(#"{"js":{"id":"1"}}"#.utf8)
    }
}
