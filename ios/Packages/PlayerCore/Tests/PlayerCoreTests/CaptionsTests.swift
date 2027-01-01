import XCTest
@testable import PlayerCore

/// Closed captions hidden in the picture (scripts/captions_ts.py: one every two seconds, in a picture with B-frames), and a
/// channel whose tables change or say little.
final class CaptionsTests: XCTestCase {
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

    func testTheyAreFoundInThePicture() throws {
        let data = try bytes("captions.ts")
        var r = DvbReader()
        _ = read(data, &r)
        XCTAssertNil(r.track("Closed captions 5", nth: 0, id: 9_000))
        let track = try XCTUnwrap(r.track("Closed captions 1", nth: 0, id: 9_000))
        r = DvbReader()
        r.wanted = track
        let pages = read(data, &r)
        XCTAssertEqual(pages.map(\.page.lines).map { $0.map(\.text) }, [2, 4, 6, 8, 10].map { ["SUBTITLE FOR", "SECOND \($0)"] })
        XCTAssertEqual(pages.first?.page.lines.map(\.row), [22, 24])
        for (a, b) in zip(pages, pages.dropFirst()) { XCTAssertEqual(b.at - a.at, 2_000) }
        // The others say nothing.
        r = DvbReader()
        r.wanted = DvbReader.Track(pid: track.pid, language: "", hardOfHearing: false, page: 3, more: 0, captions: .h264)
        XCTAssertEqual(read(data, &r).count, 0)
    }

    private func feed(_ d: inout CaptionDecoder, field: Int = 1, _ b: [UInt8]) -> [String]? {
        var last: [String]?
        for i in stride(from: 0, to: b.count, by: 2) {
            if let p = d.take([.init(field: field, a: b[i], b: i + 1 < b.count ? b[i + 1] : 0)], pts: 0) { last = p.lines.map(\.text) }
        }
        return last
    }

    func testLinesThatRollUp() {
        var d = CaptionDecoder(number: 1)
        // Two lines at the foot, as news and sport are written.
        XCTAssertEqual(feed(&d, [0x14, 0x25, 0x14, 0x25, 0x14, 0x2D, 0x14, 0x2D, 0x14, 0x70, 0x14, 0x70] + Array("FIRST ".utf8)), ["FIRST"])
        XCTAssertEqual(feed(&d, [0x14, 0x2D, 0x14, 0x2D] + Array("SECOND".utf8)), ["FIRST", "SECOND"])
        XCTAssertEqual(feed(&d, [0x14, 0x2D, 0x14, 0x2D] + Array("THIRD ".utf8)), ["SECOND", "THIRD"])
        // Letters for the other channel in between are not ours.
        XCTAssertNil(feed(&d, [0x1C, 0x25, 0x1C, 0x25, 0x1C, 0x70, 0x1C, 0x70] + Array("OTHER ".utf8)))
        XCTAssertEqual(feed(&d, [0x14, 0x2D, 0x11, 0x2A] + Array("65".utf8)), ["THIRD", "65"])
        XCTAssertEqual(feed(&d, [0x14, 0x2C, 0x14, 0x2C]), [])
    }

    func testLettersWithMarksAndTheSecondField() {
        var d = CaptionDecoder(number: 3)
        // Painted on as it comes: é by its own number, ♪, and À put over the A sent for old televisions.
        XCTAssertEqual(feed(&d, field: 2, [0x15, 0x29, 0x15, 0x29, 0x14, 0x40, 0x14, 0x40, 0x5C, 0x41, 0x11, 0x37, 0x11, 0x37, 0x41, 0, 0x12, 0x30, 0x12, 0x30]), ["éA♪À"])
        // Programme notes come in the same field.
        XCTAssertNil(feed(&d, field: 2, [0x01, 0x03] + Array("NEWS".utf8) + [0x0F, 0x1D]))
        XCTAssertNil(feed(&d, field: 1, [0x14, 0x29, 0x14, 0x29] + Array("FIELD 1 ".utf8)))
    }

    func testAnythingAtAllIsRead() {
        var g = SystemRandomNumberGenerator()
        for _ in 0 ..< 20 {
            var d = CaptionDecoder(number: Int.random(in: 1 ... 4, using: &g))
            for k in 0 ..< 4_000 {
                let a = UInt8.random(in: k % 3 == 0 ? 0x10 ... 0x1F : 0 ... 255, using: &g)
                _ = d.take([.init(field: 1 + k % 2, a: a, b: .random(in: 0 ... 255, using: &g))], pts: Int64(k))
            }
            let b = (0 ..< 3_000).map { _ in UInt8.random(in: 0 ... 255, using: &g) % (Bool.random(using: &g) ? 255 : 6) }
            for kind in [CaptionDecoder.Kind.mpeg2, .h264, .h265] { _ = CaptionDecoder.pairs(in: b, from: 5, kind) }
        }
    }

    /// A kind of subtitle VLC has no word for is "Track 3 - [Arabic]": found by its number. One whose stream isn't in the
    /// tables yet isn't mistaken for another.
    func testFoundByItsNumber() {
        let t = [DvbReader.Track(pid: 0x102, language: "ara", hardOfHearing: false, page: 1, more: 1),
                 DvbReader.Track(pid: 0x103, language: "eng", hardOfHearing: false, page: 1, more: 1)]
        XCTAssertEqual(DvbReader.track("Track 3 - [Arabic]", nth: 0, id: 0x102, in: t)?.pid, 0x102)
        XCTAssertEqual(DvbReader.track("Track 4", nth: 0, id: 0x103, in: t)?.pid, 0x103)
        XCTAssertNil(DvbReader.track("DVB subtitles - [Arabic]", nth: 0, id: 0x140, in: t))
        // Two languages in one stream: VLC gives the second a number that says nothing.
        let one = [DvbReader.Track(pid: 0x102, language: "ara", hardOfHearing: false, page: 1, more: 1),
                   DvbReader.Track(pid: 0x102, language: "eng", hardOfHearing: false, page: 2, more: 2)]
        XCTAssertEqual(DvbReader.track("DVB subtitles - [Arabic]", nth: 0, id: 0x102, in: one)?.page, 1)
        XCTAssertEqual(DvbReader.track("DVB subtitles - [English]", nth: 0, id: 5, in: one)?.page, 2)
        XCTAssertEqual(DvbReader.track("Track 4 - [English]", nth: 0, id: 5, in: one)?.page, 2)
        XCTAssertNil(DvbReader.track("DVB subtitles - [French]", nth: 0, id: 5, in: one))
    }

    /// The provider goes on with the channel from elsewhere, its tables under another number; and tables that name a stream
    /// without a clock.
    func testTablesThatMove() throws {
        var data = [UInt8](try bytes("captions.ts"))
        var clock = 0
        let half = data.count / 188 / 2
        for i in stride(from: 0, to: data.count, by: 188) {
            let pid = Int(data[i + 1] & 0x1F) << 8 | Int(data[i + 2])
            if pid == 0x1000 {
                // The clock is said to be on 0x1F0, where there is none.
                let s = i + 5 + Int(data[i + 4])
                data[s + 8] = data[s + 8] & 0xE0 | 0x01; data[s + 9] = 0xF0
                clock += 1
                if i / 188 > half { data[i + 1] = data[i + 1] & 0xE0 | 0x11 }
            } else if pid == 0, i / 188 > half {
                let s = i + 5 + Int(data[i + 4])
                data[s + 10] = data[s + 10] & 0xE0 | 0x11
            }
        }
        XCTAssertGreaterThan(clock, 2)
        var r = DvbReader()
        _ = read(Data(data), &r)
        XCTAssertNotNil(r.track("Closed captions 1", nth: 0, id: 1))
        XCTAssertNil(r.first)
        for _ in 0 ..< 4 { _ = read(Data(data), &r) }
        XCTAssertNotNil(r.first) // the one it has after all
    }
}
