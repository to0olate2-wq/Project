@testable import PlayerCore
import XCTest

final class GuidePackTests: XCTestCase {
    func testComesBackTheSame() {
        var programs: [String: [Program]] = [:]
        for c in 0..<40 {
            var list: [Program] = []
            for i in 0..<50 {
                let start = Int64(1_700_000_000_000) + Int64(i) * 1_800_000
                let title: String = i % 3 == 0 ? "الأخبار" : "Show \(i % 7)"
                let desc: String = i % 2 == 0 ? "About \(c) \(i)" : ""
                list.append(Program(start: start, stop: start + 1_800_000, title: title, desc: desc, film: i % 5 == 0,
                                    tag: i % 9 == 0 ? "New · S2 E5" : ""))
            }
            programs["ch\(c)"] = list
        }
        programs["empty"] = []
        let g = GuidePack(programs: programs, logos: ["ch1": "http://x/1.png"], savedAt: 123, from: "http://a|0")
        XCTAssertEqual(GuidePack.decode(g.encoded()), g)
    }

    func testDamagedReadsAsNothing() {
        let g = GuidePack(programs: ["a": [Program(start: 1, stop: 2, title: "T")]], logos: [:], savedAt: 1, from: "")
        let d = g.encoded()
        XCTAssertNil(GuidePack.decode(d.prefix(d.count - 2)))
        XCTAssertNil(GuidePack.decode(Data("nonsense".utf8)))
        XCTAssertNil(GuidePack.decode(Data()))
    }

    func testWatchedByHand() {
        var w = Watching()
        let ch = Channel(id: "m1", name: "Film", group: "", url: "http://x/1.mkv", kind: .movie)
        w.saveProgress("p|m1", pos: 60_000, dur: 600_000, item: ch)
        XCTAssertEqual(w.continueWatching("p", byId: ["m1": ch]).count, 1)
        w.setWatched("p|m1", true, item: ch)
        XCTAssertTrue(w.progress["p|m1"]!.done)
        XCTAssertTrue(w.continueWatching("p", byId: ["m1": ch]).isEmpty)
        w.setWatched("p|m1", false, item: ch)
        XCTAssertNil(w.progress["p|m1"])
    }
}

final class TsProbeTests: XCTestCase {
    /// The checks' own live channel (ios/scripts/testmedia/live.ts).
    private func stream() throws -> Data {
        let here = URL(fileURLWithPath: #filePath)
        var dir = here
        for _ in 0..<5 { dir.deleteLastPathComponent() }
        let url = dir.appendingPathComponent("scripts/testmedia/live.ts")
        guard let d = try? Data(contentsOf: url) else { throw XCTSkip("no test stream here") }
        return d
    }

    func testTablesAndPictures() throws {
        let d = try stream()
        let t = try XCTUnwrap(TsProbe.tables(d.prefix(188 * 200)))
        XCTAssertEqual(t.packets.count, 376)
        XCTAssertEqual(t.videoType, 0x1B)
        XCTAssertTrue(t.forApple)
        var window = HlsWindow()
        var at = 0
        while at + 188 <= d.count {
            if let p = TsProbe.picture(d[at..<(at + 188)]), p.key { window.add(offset: Int64(at), pts: p.pts) }
            at += 188
        }
        // Two minutes long.
        let total = window.parts.reduce(0) { $0 + $1.seconds } + Double(window.dropped) * 2
        XCTAssertGreaterThan(total, 50)
        XCTAssertTrue(window.parts.allSatisfy { $0.seconds >= 2 && $0.seconds < 12 })
        for (a, b) in zip(window.parts, window.parts.dropFirst()) { XCTAssertEqual(a.to, b.from) }
        XCTAssertTrue(window.playlist { "p\($0.from)" }.contains("#EXT-X-MEDIA-SEQUENCE:\(window.dropped)"))
    }

    func testClockJump() {
        var w = HlsWindow()
        w.add(offset: 0, pts: 900_000)
        w.add(offset: 1000, pts: 1_080_000)
        w.add(offset: 2000, pts: 90_000) // opened again
        w.add(offset: 3000, pts: 360_000)
        XCTAssertEqual(w.parts.map(\.broken), [false, true])
        XCTAssertEqual(w.parts.map(\.seconds), [2, 3])
    }
}
