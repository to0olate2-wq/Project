import XCTest
@testable import PlayerCore

final class RecordingTests: XCTestCase {
    func testKeyAndMatches() {
        XCTAssertEqual(RecordRules.key("  The News: at 10!! "), "the news at 10")
        let rule = SeriesRule(id: "r", playlistId: "p", channelId: "c", channelName: "BBC", title: "The Show", addedAt: 0)
        XCTAssertTrue(RecordRules.matches(rule, Program(start: 0, stop: 1, title: "the show")))
        XCTAssertTrue(RecordRules.matches(rule, Program(start: 0, stop: 1, title: "The Show: Part 2")))
        XCTAssertFalse(RecordRules.matches(rule, Program(start: 0, stop: 1, title: "The Showdown")))
    }

    func testPlanSkipsTakenAndOld() {
        let ch = Channel(id: "c", name: "BBC", group: "", url: "http://h/live/1.ts")
        var book = RecordBook()
        book.rules = [SeriesRule(id: "r", playlistId: "p", channelId: "c", channelName: "BBC", title: "News", addedAt: 0)]
        let progs = [
            Program(start: 0, stop: 50, title: "News"), // over
            Program(start: 100, stop: 200, title: "News"), // planned already
            Program(start: 300, stop: 400, title: "News at Six"),
            Program(start: 500, stop: 600, title: "Weather"),
            Program(start: 10_000, stop: 10_100, title: "News"), // too far ahead
        ]
        var taken = Recording(id: "x", playlistId: "p", channel: ch, program: progs[1], start: 100, stop: 200, url: "", userAgent: "", now: 0)
        taken.state = .scheduled
        book.recordings = [taken]
        let out = RecordRules.plan(book, playlistId: "p", programsOf: { $0 == "c" ? progs : nil }, now: 60, horizonMs: 1000) { rule, p in
            Recording(id: "n\(p.start)", playlistId: "p", channel: ch, program: p, start: p.start, stop: p.stop, url: ch.url, userAgent: "", ruleId: rule.id, now: 0)
        }
        XCTAssertEqual(out.map(\.progStart), [300])
        XCTAssertEqual(out.first?.title, "News at Six")
        book.skipped = ["c|300"]
        XCTAssertTrue(RecordRules.plan(book, playlistId: "p", programsOf: { _ in progs }, now: 60, horizonMs: 1000) { _, _ in nil }.isEmpty)
    }

    func testFileName() {
        let ch = Channel(id: "c", name: "BBC: One", group: "", url: "")
        let r = Recording(id: "x", playlistId: "p", channel: ch, program: Program(start: 1_765_652_400_000, stop: 0, title: "A/B?  News"),
                          start: 0, stop: 0, url: "", userAgent: "", now: 0)
        XCTAssertEqual(RecordRules.fileName(r, timeZone: TimeZone(identifier: "UTC")!), "2025-12-13 19-00 BBC One - A B News")
    }

    func testReadsAndroidBook() throws {
        let json = #"{"recordings":[{"id":"a","playlistId":"p","channelId":"c","channelName":"BBC","title":"News","start":1,"stop":2,"url":"u","state":"DONE","file":"/sdcard/x.ts","size":10,"new":true}],"rules":[{"id":"r","playlistId":"p","channelId":"c","channelName":"BBC","title":"News"}]}"#
        let b = try JSONDecoder().decode(RecordBook.self, from: Data(json.utf8))
        XCTAssertEqual(b.recordings.first?.state, .done)
        XCTAssertEqual(b.rules.first?.title, "News")
        XCTAssertEqual(b.recordings.first?.slot, "c|1")
    }

    func testHlsMaster() {
        let text = """
        #EXTM3U
        #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="en",URI="audio/en.m3u8"
        #EXT-X-STREAM-INF:BANDWIDTH=5000000,AUDIO="aud"
        hi/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=2000000,CODECS="avc1,mp4a"
        mid/index.m3u8
        #EXT-X-STREAM-INF:BANDWIDTH=800000
        low/index.m3u8
        """
        XCTAssertTrue(Hls.isPlaylist("\u{FEFF}" + text))
        XCTAssertTrue(Hls.isMaster(text))
        let m = Hls.parseMaster(text, base: "http://h/live/ch/master.m3u8")
        XCTAssertEqual(m.variants.count, 3)
        XCTAssertEqual(m.separateAudio, ["aud"])
        XCTAssertEqual(Hls.pick(m)?.uri, "http://h/live/ch/mid/index.m3u8")
    }

    func testHlsMedia() {
        let text = """
        #EXTM3U
        #EXT-X-TARGETDURATION:6
        #EXT-X-MEDIA-SEQUENCE:120
        #EXTINF:6.006,
        seg120.ts
        #EXT-X-KEY:METHOD=AES-128,URI="../key.bin",IV=0x0000000000000000000000000000ABCD
        #EXTINF:5.5,title
        http://cdn/seg121.ts
        #EXT-X-KEY:METHOD=NONE
        #EXT-X-MAP:URI="init.mp4"
        #EXTINF:4,
        seg122.m4s
        #EXT-X-ENDLIST
        """
        let m = Hls.parseMedia(text, base: "http://h/a/b/index.m3u8")
        XCTAssertEqual(m.targetMs, 6000)
        XCTAssertTrue(m.ended)
        XCTAssertEqual(m.segments.map(\.sequence), [120, 121, 122])
        XCTAssertEqual(m.segments[0].uri, "http://h/a/b/seg120.ts")
        XCTAssertEqual(m.segments[0].durationMs, 6006)
        XCTAssertNil(m.segments[0].key)
        XCTAssertEqual(m.segments[1].uri, "http://cdn/seg121.ts")
        XCTAssertEqual(m.segments[1].key?.uri, "http://h/a/key.bin")
        XCTAssertEqual(m.segments[1].key?.iv?.suffix(2), [0xAB, 0xCD])
        XCTAssertNil(m.segments[2].key)
        XCTAssertEqual(m.segments[2].map, "http://h/a/b/init.mp4")
    }

    func testIvFromSequence() {
        let k = Hls.Key(method: "AES-128", uri: nil, iv: nil)
        let iv = Hls.iv(k, sequence: 0x0102)
        XCTAssertEqual(iv.count, 16)
        XCTAssertEqual(Array(iv.suffix(2)), [0x01, 0x02])
        XCTAssertEqual(Array(iv.prefix(14)), [UInt8](repeating: 0, count: 14))
    }

    func testAttributes() {
        let a = Hls.attributes(#"BANDWIDTH=1,CODECS="a,b",resolution=1280x720"#)
        XCTAssertEqual(a["BANDWIDTH"], "1")
        XCTAssertEqual(a["CODECS"], "a,b")
        XCTAssertEqual(a["RESOLUTION"], "1280x720")
    }
}
