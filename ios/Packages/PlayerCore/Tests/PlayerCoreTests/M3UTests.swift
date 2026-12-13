import XCTest
@testable import PlayerCore

final class M3UTests: XCTestCase {
    func testReadsEveryKindOfLine() throws {
        let r = try M3UParser.parse(file: fixture("sample.m3u"))
        XCTAssertEqual(r.epgUrl, "http://guide.example/epg.xml.gz")
        XCTAssertEqual(r.channels.count, 6)
        let c = r.channels

        XCTAssertEqual(c[0].name, "UK: BBC One HD")
        XCTAssertEqual(c[0].group, "UK | General")
        XCTAssertEqual(c[0].tvgId, "bbcone.uk")
        XCTAssertEqual(c[0].logo, "http://logo/bbc.png")
        XCTAssertEqual(c[0].kind, .live)
        XCTAssertEqual(c[0].catchupDays, 3)
        XCTAssertEqual(c[0].catchupType, "default")
        XCTAssertEqual(c[0].id, stableId("UK: BBC One HD|http://example.com/live/1.ts"))

        XCTAssertEqual(c[1].name, "Al Jazeera, English")
        XCTAssertEqual(c[1].group, "News")
        XCTAssertEqual(c[1].userAgent, "MyAgent/1.0")
        XCTAssertEqual(c[1].referrer, "http://ref.example/")

        XCTAssertEqual(c[2].name, "No Group")
        XCTAssertEqual(c[2].group, "Sports")
        XCTAssertEqual(c[2].userAgent, "")

        XCTAssertEqual(c[3].kind, .movie)
        XCTAssertEqual(c[3].catchupDays, 0)
        XCTAssertEqual(c[4].kind, .series)

        XCTAssertEqual(c[5].name, "nameless.ts")
        XCTAssertEqual(c[5].group, "Uncategorized")
    }

    func testByteOrderMarkWindowsLinesAndRepeats() throws {
        let r = try M3UParser.parse(file: fixture("crlf.m3u"))
        XCTAssertEqual(r.channels.map(\.name), ["One", "One"])
        let base = stableId("One|http://a/1")
        XCTAssertEqual(r.channels.map(\.id), [base, base + "_1"])
    }

    func testTextAndFileGiveTheSame() throws {
        let text = String(decoding: try fixtureData("sample.m3u"), as: UTF8.self)
        XCTAssertEqual(M3UParser.parse(text).channels, try M3UParser.parse(file: fixture("sample.m3u")).channels)
    }

    func testSavedChannelsReadAsAndroidWritesThem() throws {
        let json = #"{"id":"l1","name":"A","group":"G","url":"http://x/1.ts","kind":"LIVE","catchupDays":2}"#
        let ch = try JSONDecoder().decode(Channel.self, from: Data(json.utf8))
        XCTAssertEqual(ch.catchupDays, 2)
        XCTAssertEqual(ch.logo, "")
        let p = try JSONDecoder().decode(Playlist.self, from: Data(#"{"id":"p","name":"N","type":"XTREAM","url":"h"}"#.utf8))
        XCTAssertEqual(p.type, .xtream)
        XCTAssertEqual(p.extraEpg, [])
    }
}
