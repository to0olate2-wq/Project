import XCTest
@testable import PlayerCore

/// Picture subtitles read from the start of the made-up channel (scripts/make-subs-ts.py: one every two seconds).
final class DvbSubtitlesTests: XCTestCase {
    private func read(_ language: String) throws -> (DvbReader, [DvbPage]) {
        let url = try XCTUnwrap(Bundle.module.url(forResource: "subs.ts", withExtension: nil, subdirectory: "Fixtures"))
        let data = try Data(contentsOf: url)
        var r = DvbReader(), pages: [DvbPage] = [], at = 0
        while at < data.count {
            // Pieces of any size, as they come from the network.
            let n = min(1_000, data.count - at)
            pages += r.feed(data.subdata(in: at ..< at + n))
            at += n
            if r.wanted == nil, let t = r.tracks.first(where: { $0.language == language }) { r.wanted = t; at = 0; pages = [] }
        }
        return (r, pages)
    }

    func testTheListAndThePictures() throws {
        let (r, pages) = try read("eng")
        XCTAssertEqual(r.tracks.map(\.language), ["ara", "eng"])
        XCTAssertGreaterThanOrEqual(pages.count, 2)
        for p in pages {
            XCTAssertEqual(p.width, 1920); XCTAssertEqual(p.height, 1080); XCTAssertEqual(p.timeout, 5)
            let g = try XCTUnwrap(p.regions.first)
            XCTAssertEqual(g.rgba.count, g.width * g.height * 4)
            // In the middle, near the foot, wide and not high; white letters with a black edge.
            XCTAssertLessThan(abs(g.x + g.width / 2 - 960), 20)
            XCTAssertGreaterThan(g.y, 800); XCTAssertLessThan(g.y + g.height, 1080)
            XCTAssertGreaterThan(g.width, 600); XCTAssertLessThan(g.height, 130)
            var white = 0, black = 0, none = 0
            for i in stride(from: 0, to: g.rgba.count, by: 4) {
                switch (g.rgba[i], g.rgba[i + 3]) {
                case (240..., 255): white += 1
                case (0 ... 5, 255): black += 1
                case (_, 0): none += 1
                default: XCTFail("a colour that isn't there"); return
                }
            }
            XCTAssertGreaterThan(white, 5_000); XCTAssertGreaterThan(black, 2_000); XCTAssertGreaterThan(none, 5_000)
        }
        // Two seconds apart, the first a moment after the channel's clock begins.
        XCTAssertEqual(pages[1].pts - pages[0].pts, 180_000)
        let since = try XCTUnwrap(r.since(pages[0].pts))
        XCTAssertGreaterThan(since, 200); XCTAssertLessThan(since, 1_500)
    }

    func testVlcsNames() {
        let t = [DvbReader.Track(pid: 1, language: "eng", hardOfHearing: false, page: 1, more: 1),
                 DvbReader.Track(pid: 2, language: "ara", hardOfHearing: true, page: 1, more: 1),
                 DvbReader.Track(pid: 3, language: "ara", hardOfHearing: false, page: 2, more: 2)]
        XCTAssertEqual(DvbReader.track("DVB subtitles - [Arabic]", nth: 0, in: t)?.pid, 3)
        XCTAssertEqual(DvbReader.track("DVB subtitles: hearing impaired - [Arabic]", nth: 0, in: t)?.pid, 2)
        XCTAssertEqual(DvbReader.track("DVB subtitles - [English]", nth: 1, in: t)?.pid, 1)
        XCTAssertNil(DvbReader.track("DVB subtitles - [French]", nth: 0, in: t))
    }

    func testTheClockGoesRound() {
        var r = DvbReader()
        // A packet with the clock 1 s before it starts again.
        var pat = [UInt8](repeating: 0xFF, count: 188)
        pat.replaceSubrange(0 ..< 17, with: [0x47, 0x40, 0, 0x10, 0, 0, 0xB0, 13, 0, 1, 0xC1, 0, 0, 0, 1, 0xF0, 0x00])
        var pmt = [UInt8](repeating: 0xFF, count: 188)
        pmt.replaceSubrange(0 ..< 22, with: [0x47, 0x50, 0, 0x10, 0, 2, 0xB0, 18, 0, 1, 0xC1, 0, 0, 0xE1, 0, 0xF0, 0, 0x1B, 0xE1, 0, 0xF0, 0])
        var pcr = [UInt8](repeating: 0xFF, count: 188)
        let base = (Int64(1) << 33) - 90_000
        pcr.replaceSubrange(0 ..< 11, with: [0x47, 0x01, 0, 0x20, 183, 0x10, UInt8(base >> 25), UInt8(base >> 17 & 255), UInt8(base >> 9 & 255), UInt8(base >> 1 & 255), UInt8(base & 1) << 7])
        _ = r.feed(Data(pat + pmt + pcr))
        XCTAssertEqual(r.first, base)
        XCTAssertEqual(r.since(90_000), 2_000)
        XCTAssertEqual(r.since(base - 9_000), -100)
    }

    func testBrokenPiecesDoNoHarm() {
        var d = DvbDecoder(page: 1, more: 1)
        for _ in 0 ..< 3_000 {
            var m: [UInt8] = [0x20, 0]
            for kind in [0x10, 0x11, 0x12, 0x13] as [UInt8] {
                let n = Int.random(in: 0 ... 60)
                m += [0x0F, kind, 0, 1, 0, UInt8(n)] + (0 ..< n).map { _ in UInt8.random(in: 0 ... 255) & (kind == 0x11 ? 0x1F : 0xFF) }
            }
            _ = d.take(m, pts: 0)
        }
    }
}
