import XCTest
@testable import PlayerCore

final class LoadStepsTests: XCTestCase {
    func testCountsAcrossPieces() {
        var c = MarkCounter("\"stream_id\"")
        let all = String(repeating: "{\"stream_id\":5,\"name\":\"قناة\"},", count: 300)
        let bytes = Data(all.utf8)
        var i = 0
        while i < bytes.count { let n = min(7, bytes.count - i); c.feed(bytes.subdata(in: i ..< i + n)); i += n }
        XCTAssertEqual(c.count, 300)
    }

    func testTheRowsFollow() {
        var s = LoadStory()
        let start = s.fraction
        s.take(.connected(ends: 5))
        XCTAssertEqual(s.rows[.live]?.state, .now)
        s.take(.coming(.live, 100))
        let a = s.fraction
        s.take(.done(.live, count: 120, groups: 4))
        XCTAssertEqual(s.rows[.live], LoadStory.Row(state: .done, count: 120, groups: 4))
        XCTAssertEqual(s.rows[.movie]?.state, .now)
        let b = s.fraction
        s.take(.coming(.movie, 40_000))
        let c = s.fraction
        s.take(.done(.movie, count: 0, groups: 0))
        s.take(.done(.series, count: 3, groups: 1))
        XCTAssertTrue(s.opening)
        XCTAssertTrue(start < a && a < b && b < c && c < s.fraction && s.fraction < 1)
    }

    func testOneFile() {
        var s = LoadStory()
        s.take(.reading(3_000))
        XCTAssertEqual(s.together, 3_000)
        XCTAssertGreaterThan(s.fraction, 0.1)
    }
}
