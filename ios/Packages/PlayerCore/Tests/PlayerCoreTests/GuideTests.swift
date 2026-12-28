import XCTest
@testable import PlayerCore

final class GuideTests: XCTestCase {
    let now = Epg.parseTime("20261020123000 +0000")

    let channels = [
        Channel(id: "a", name: "BBC One", group: "UK | General", url: "1", tvgId: "bbcone.uk"),
        Channel(id: "b", name: "MBC 1", group: "AR | Arabic", url: "2"),
        Channel(id: "c", name: "FR: beIN Sports 1", group: "Sports", url: "3"),
        Channel(id: "e", name: "BBC One +1", group: "UK | General", url: "5"),
        Channel(id: "f", name: "Film", group: "Films", url: "6", kind: .movie),
    ]

    func check(_ g: ParsedGuide, file: StaticString = #filePath, line: UInt = #line) {
        let a = g.programs["bbcone.uk"] ?? []
        XCTAssertEqual(a.map(\.title), ["News at Noon", "Afternoon Film"], file: file, line: line)
        XCTAssertEqual(a.first?.tag, "New · S2 E5", file: file, line: line)
        XCTAssertEqual(a.first?.desc, "The news.", file: file, line: line)
        XCTAssertEqual(a.last?.film, true, file: file, line: line)
        XCTAssertEqual(Epg.current(a, now)?.title, "News at Noon", file: file, line: line)

        // The "+1" channel: the main channel's guide, an hour later.
        let e = g.programs["name:uk:bbcone+1"] ?? []
        XCTAssertEqual(e.first?.start, (a.first?.start ?? 0) + 3_600_000, file: file, line: line)
        XCTAssertNil(Epg.current(e, now), file: file, line: line)

        XCTAssertEqual(g.programs["name:ar:mbc1"]?.first?.title, "مسلسل", file: file, line: line)
        XCTAssertEqual(g.fedBy["name:fr:beinsports1"], "beinsports1.fr", file: file, line: line)
        XCTAssertEqual(g.logos["bbcone.uk"], "http://logo/bbc1.png", file: file, line: line)
        XCTAssertFalse(g.programs.values.joined().contains { $0.title == "Skipped" }, file: file, line: line)
    }

    func testPlainFile() throws {
        check(try Epg.parse(file: fixture("guide.xml"), matcher: GuideMatcher(channels: channels), now: now))
    }

    func testGzipFile() throws {
        check(try Epg.parse(file: fixture("guide.xml.gz"), matcher: GuideMatcher(channels: channels), now: now))
    }

    func testGzipInMemory() throws {
        check(try Epg.parse(data: try fixtureData("guide.xml.gz"), matcher: GuideMatcher(channels: channels), now: now))
    }

    func testHandPickedGuideWins() throws {
        // The user pointed MBC 1 at the BBC's guide.
        let m = GuideMatcher(channels: channels, overrides: ["name:ar:mbc1": "bbcone.uk"])
        let g = try Epg.parse(file: fixture("guide.xml"), matcher: m, now: now)
        XCTAssertEqual(g.programs["name:ar:mbc1"]?.first?.title, "News at Noon")
    }

    func testTimeZones() {
        // Android's EpgTimeTest, word for word.
        let utc = Epg.parseTime("20261020143000")
        let fourHours: Int64 = 4 * 3_600_000
        XCTAssertEqual(utc, 1_792_506_600_000)
        XCTAssertEqual(Epg.parseTime("20261020143000 +0400"), utc - fourHours)
        XCTAssertEqual(Epg.parseTime("20261020143000 +04:00"), utc - fourHours)
        XCTAssertEqual(Epg.parseTime("20261020143000+04:00"), utc - fourHours)
        XCTAssertEqual(Epg.parseTime("20261020143000 +04"), utc - fourHours)
        XCTAssertEqual(Epg.parseTime("20261020143000 -0130"), utc + 90 * 60_000)
        XCTAssertEqual(Epg.parseTime("20261020143000 -01:30"), utc + 90 * 60_000)
        XCTAssertEqual(Epg.parseTime("2026102014"), 0)
        XCTAssertEqual(Epg.parseTime("20261020143000 +04:x0"), 0)
        XCTAssertEqual(Epg.parseTime(nil), 0)
    }

    func testEpisodeNumbers() {
        XCTAssertEqual(Epg.episodeLabel(system: "xmltv_ns", "1.4.0/1"), "S2 E5")
        XCTAssertEqual(Epg.episodeLabel(system: "xmltv_ns", ".4."), "E5")
        XCTAssertEqual(Epg.episodeLabel(system: "onscreen", "S02E05"), "S2 E5")
        XCTAssertEqual(Epg.episodeLabel(system: nil, "2x05"), "S2 E5")
        XCTAssertEqual(Epg.episodeLabel(system: nil, "Ep. 5"), "E5")
        XCTAssertEqual(Epg.episodeLabel(system: "dd_progid", "EP123"), "")
        XCTAssertTrue(FilmsOnNow.isFilmCategory("Movie / Drama"))
        XCTAssertTrue(FilmsOnNow.isFilmCategory("أفلام"))
        XCTAssertFalse(FilmsOnNow.isFilmCategory("News"))
    }
}

private extension Epg {
    /// A guide held in memory, as a file.
    static func parse(data: Data, matcher: GuideMatcher, now: Int64) throws -> ParsedGuide {
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("t-\(UUID().uuidString)")
        try data.write(to: file)
        defer { try? FileManager.default.removeItem(at: file) }
        return try parse(file: file, matcher: matcher, now: now)
    }
}
