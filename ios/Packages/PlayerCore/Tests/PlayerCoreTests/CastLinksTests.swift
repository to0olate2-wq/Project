import XCTest
@testable import PlayerCore

/// Android's CastLinksTest.
final class CastLinksTests: XCTestCase {
    func testWhatAChromecastCanPlay() {
        // Xtream live: as HLS.
        XCTAssertEqual(CastLinks.castable("http://x.tv:8080/live/u/p/123.ts"), "http://x.tv:8080/live/u/p/123.m3u8")
        XCTAssertEqual(CastLinks.castable("http://x.tv/live/u/p/1.ts?token=a"), "http://x.tv/live/u/p/1.m3u8?token=a")
        // Films and series as they are.
        XCTAssertEqual(CastLinks.castable("http://x.tv/movie/u/p/9.mkv"), "http://x.tv/movie/u/p/9.mkv")
        // The app's own links: the TV can't reach them.
        XCTAssertNil(CastLinks.castable("http://127.0.0.1:41234/video.mkv?t=x"))
        XCTAssertNil(CastLinks.castable("http://localhost:8080/a.m3u8"))
        XCTAssertNil(CastLinks.castable("file:///data/x.mp4"))
        XCTAssertNil(CastLinks.castable("rtmp://x.tv/live"))
        XCTAssertEqual(CastLinks.contentType("http://x.tv/live/u/p/1.m3u8"), "application/x-mpegurl")
        XCTAssertEqual(CastLinks.contentType("http://x.tv/movie/u/p/9.mkv?x=1"), "video/x-matroska")
        XCTAssertEqual(CastLinks.contentType("http://x.tv/movie/u/p/9"), "video/mp4")
    }
}
