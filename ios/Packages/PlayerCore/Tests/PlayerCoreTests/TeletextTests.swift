import XCTest
@testable import PlayerCore

/// Subtitles sent as a teletext page (scripts/teletext_ts.py: page 888, one every two seconds), and a clock that begins anew.
final class TeletextTests: XCTestCase {
    private func bytes(_ name: String) throws -> Data {
        try Data(contentsOf: XCTUnwrap(Bundle.module.url(forResource: name, withExtension: nil, subdirectory: "Fixtures")))
    }

    private func read(_ data: Data, _ r: inout DvbReader) -> [(at: Int64, page: DvbPage)] {
        var out: [(Int64, DvbPage)] = [], at = 0
        while at < data.count {
            let n = min(1_316, data.count - at)
            out += r.feed(data.subdata(in: at ..< at + n)).compactMap { p in r.since(p.pts).map { ($0, p) } }
            at += n
        }
        return out
    }

    func testThePageIsRead() throws {
        let data = try bytes("teletext.ts")
        var r = DvbReader()
        _ = read(data, &r)
        XCTAssertEqual(r.tracks.filter(\.teletext).map(\.page), [0x88]) // the index isn't subtitles
        let track = try XCTUnwrap(DvbReader.track("Teletext subtitles - [English]", nth: 0, id: 1 << 13 | 0x103, in: r.tracks))
        XCTAssertEqual(track.more, 8)
        XCTAssertEqual(DvbReader.track("DVB subtitles - [Arabic]", nth: 0, id: 0x102, in: r.tracks)?.language, "ara")
        r = DvbReader()
        r.wanted = track
        let pages = read(data, &r)
        XCTAssertGreaterThanOrEqual(pages.count, 5)
        for (i, p) in pages.enumerated() {
            XCTAssertEqual(p.page.lines.map(\.text), ["Subtitle for", "second \(i * 2)"])
            XCTAssertEqual(p.page.lines.map(\.colour), [6, 7])
            XCTAssertEqual(p.page.lines.map(\.row), [20, 22])
        }
        XCTAssertEqual(pages[1].at - pages[0].at, 2_000)
    }

    /// The provider opened the channel again and its clock began anew: the subtitles go on from where it was.
    func testAClockThatBeginsAnew() throws {
        let data = try bytes("teletext.ts")
        var r = DvbReader()
        _ = read(data, &r)
        let track = r.tracks.first(where: \.teletext)
        r = DvbReader()
        r.wanted = track
        let one = read(data, &r), two = read(data, &r)
        XCTAssertEqual(one.count, two.count)
        let gap = two[0].at - one[0].at
        XCTAssertGreaterThan(gap, 11_000); XCTAssertLessThan(gap, 13_000)
        for (a, b) in zip(one, two) { XCTAssertEqual(b.at - a.at, gap) }
        // Somewhere else in the buffer: by the clock, or by when it came where the clock can't say.
        r.moved(to: 800)
        XCTAssertEqual(read(data, &r)[0].at, one[0].at)
        r.moved(to: 300_000)
        XCTAssertEqual(read(data, &r)[0].at, one[0].at + 300_000, accuracy: 1)
    }

    private func row(_ n: Int, _ data: [UInt8]) -> [UInt8] {
        let b = [TeletextDecoder.coded(1 | (n & 1) << 3), TeletextDecoder.coded(n >> 1)] + data
        let turned: [UInt8] = b.map { v in
            var r: UInt8 = 0
            for k in 0 ..< 8 where v & (1 << k) != 0 { r |= 1 << (7 - k) }
            return r
        }
        return [0x03, 0x2C, 0xE0, 0xE4] + turned
    }

    private func words(_ s: [UInt8]) -> [UInt8] {
        let all: [UInt8] = [0x0B, 0x0B] + s + [0x0A] + [UInt8](repeating: 0x20, count: 40)
        return all.prefix(40).map { (c: UInt8) -> UInt8 in c.nonzeroBitCount & 1 == 0 ? c | 0x80 : c }
    }

    func testLettersOfOtherLanguages() {
        // Page 150, German letters.
        func head(_ national: Int) -> [UInt8] {
            let c: Int = ((national >> 2) & 1) * 2 + ((national >> 1) & 1) * 4 + (national & 1) * 8
            return [0, 5, 0, 8, 0, 8, 0, c].map(TeletextDecoder.coded) + [UInt8](repeating: 0x20, count: 32)
        }
        for (n, said) in [(1, "schöne Grüße"), (4, "schône Grâà")] {
            var d = TeletextDecoder(magazine: 1, page: 0x50)
            let w: [UInt8] = n == 1 ? Array("sch|ne Gr}~e".utf8) : Array("sch|ne Gr{@".utf8)
            let p = d.take([0x10] + row(0, head(n)) + row(22, words(w)), pts: 9)
            XCTAssertEqual(p?.lines.first?.text, n == 1 ? said : "schône Grâà")
            XCTAssertEqual(p?.pts, 9)
            // The same again changes nothing; emptied, it goes.
            XCTAssertNil(d.take([0x10] + row(22, words(w)), pts: 10))
        }
        var d = TeletextDecoder(magazine: 1, page: 0x50)
        _ = d.take([0x10] + row(0, head(0)) + row(22, words(Array("a".utf8))), pts: 9)
        XCTAssertNil(d.take([0x10] + row(0, head(0)), pts: 20))
        XCTAssertNil(d.take([0x10, 0xFF, 0], pts: 21))
        XCTAssertEqual(d.take([0x10, 0xFF, 0], pts: 22)?.isEmpty, true)
    }

    func testBrokenPiecesDoNoHarm() {
        var d = TeletextDecoder(magazine: 1, page: 0x50)
        for _ in 0 ..< 5_000 {
            let n = Int.random(in: 0 ... 29)
            var b = row(n, (0 ..< 40).map { _ in UInt8.random(in: 0 ... 255) })
            if Bool.random() { b[Int.random(in: 0 ..< b.count)] ^= 0xFF }
            _ = d.take([0x10] + row(0, [0, 5, 0, 8, 0, 8, 0, 0].map(TeletextDecoder.coded) + [UInt8](repeating: 0x20, count: 32)) + b, pts: 0)
        }
    }

    func testWhatNeverComesByItself() {
        let n = ["Teletext - [English]", "Closed captions 1", "Teletext subtitles - [English]"]
        XCTAssertEqual(subtitleToShow(n, kept: nil, lately: nil, wanted: "ar", live: true), 2)
        XCTAssertEqual(subtitleToShow(Array(n.prefix(2)), kept: nil, lately: nil, wanted: "ar", live: true), -1)
        XCTAssertEqual(subtitleToShow(n, kept: "Closed captions 1", lately: nil, wanted: "ar", live: true), 1)
        XCTAssertEqual(subtitleToShow(n, kept: "-", lately: nil, wanted: "ar", live: true), -1)
    }
}
