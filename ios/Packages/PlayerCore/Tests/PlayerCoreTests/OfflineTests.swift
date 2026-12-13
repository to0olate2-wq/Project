import XCTest
@testable import PlayerCore

final class OfflineTests: XCTestCase {
    func testExtension() {
        XCTAssertEqual(Offline.extensionFor(url: "http://h/movie/u/p/123.mkv", contentType: ""), "mkv")
        XCTAssertEqual(Offline.extensionFor(url: "http://h/movie/u/p/123.MP4?token=1", contentType: ""), "mp4")
        XCTAssertEqual(Offline.extensionFor(url: "http://h/play/123", contentType: "video/x-matroska"), "mkv")
        XCTAssertEqual(Offline.extensionFor(url: "http://h/play/123.php", contentType: "video/mp2t"), "ts")
        XCTAssertEqual(Offline.extensionFor(url: "http://h/play/123", contentType: ""), "mp4")
    }

    func testNotAFile() {
        XCTAssertTrue(Offline.notAFile(contentType: "application/vnd.apple.mpegurl"))
        XCTAssertTrue(Offline.notAFile(contentType: "text/html; charset=utf-8"))
        XCTAssertTrue(Offline.notAFile(contentType: "application/json"))
        XCTAssertFalse(Offline.notAFile(contentType: "video/mp4"))
        XCTAssertTrue(Offline.isStreamList("http://h/a/index.m3u8?x=1"))
        XCTAssertFalse(Offline.isStreamList("http://h/a/film.mp4"))
    }

    func testSafeName() {
        XCTAssertEqual(Offline.safeName("m123"), "m123")
        XCTAssertEqual(Offline.safeName("s 1/é:2"), "s_1___2")
        XCTAssertEqual(Offline.safeName(String(repeating: "a", count: 100)).count, 80)
    }

    func testTitlesAndNext() {
        let show = Channel(id: "s1", name: "Harbour Lights", group: "", url: "", kind: .series)
        let ep = Channel(id: "e1", name: "The Storm", group: "", url: "http://h/series/1.mkv", kind: .series, info: "S1 · E3 · 45 min")
        var a = OfflineItem(channel: ep, playlistId: "p", userAgent: "UA", show: show, now: 2)
        XCTAssertEqual(a.title, "Harbour Lights · S1 · E3")
        XCTAssertEqual(a.userAgent, "UA")
        let film = Channel(id: "m1", name: "Film", group: "", url: "http://h/movie/1.mp4", kind: .movie)
        var b = OfflineItem(channel: film, playlistId: "p", userAgent: "", now: 1)
        XCTAssertEqual(b.title, "Film")
        XCTAssertEqual(Offline.next([a, b])?.id, "m1")
        b.state = .running
        XCTAssertNil(Offline.next([a, b]))
        b.state = .done
        XCTAssertEqual(Offline.next([a, b])?.id, "e1")
        a.state = .paused
        XCTAssertNil(Offline.next([a, b]))
    }

    func testReadsAndroidList() throws {
        let json = #"[{"id":"m9","playlistId":"p1","name":"Film","kind":"MOVIE","url":"http://h/m9.mp4","size":1000,"done":250,"state":"PAUSED","extra":1}]"#
        let items = try JSONDecoder().decode([OfflineItem].self, from: Data(json.utf8))
        XCTAssertEqual(items.first?.state, .paused)
        XCTAssertEqual(items.first?.fraction ?? 0, 0.25, accuracy: 0.001)
        XCTAssertEqual(items.first?.channel.url, "http://h/m9.mp4")
    }
}
