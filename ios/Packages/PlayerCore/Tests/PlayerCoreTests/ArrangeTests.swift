import XCTest
@testable import PlayerCore

final class ArrangeTests: XCTestCase {
    private func ch(_ id: String, _ group: String, _ kind: Kind = .live) -> Channel {
        Channel(id: id, name: "N\(id)", group: group, url: "u", kind: kind)
    }

    private var list: [Channel] {
        [ch("1", "A"), ch("2", "A"), ch("3", "B"), ch("4", "C"), ch("5", "C"), ch("m1", "F", .movie)]
    }

    func testNothingChosenKeepsTheList() {
        XCTAssertEqual(Arrange.apply(list, Arrangement()).map(\.id), list.map(\.id))
    }

    func testGroupsAndChannelsFirst() {
        let a = Arrangement(groups: ["LIVE": ["C", "Gone"]], channels: ["LIVE|A": ["2"], "LIVE|C": ["5"]])
        XCTAssertEqual(Arrange.apply(list, a).map(\.id), ["5", "4", "2", "1", "3", "m1"])
    }

    func testTrimmedKeepsOnlyWhatMoved() {
        let natural = ["A": 0, "B": 1, "C": 2, "D": 3]
        XCTAssertEqual(Arrangement.trimmed(["C", "A", "B", "D"], natural: natural), ["C"])
        XCTAssertEqual(Arrangement.trimmed(["A", "B", "C", "D"], natural: natural), [])
        XCTAssertEqual(Arrangement.trimmed(["B", "A", "C", "D"], natural: natural), ["B"])
        XCTAssertEqual(Arrangement.trimmed(["A", "C", "B", "D"], natural: natural), ["A", "C"])
    }

    func testSettingGroupsBackToNaturalClears() {
        var a = Arrange.settingGroups(Arrangement(), .live, ["C", "A", "B"], natural: ["A", "B", "C"])
        XCTAssertEqual(a.groups["LIVE"], ["C"])
        a = Arrange.settingGroups(a, .live, ["A", "B", "C"], natural: ["A", "B", "C"])
        XCTAssertNil(a.groups["LIVE"])
        XCTAssertTrue(a.isEmpty)
        a = Arrange.settingChannels(a, .live, "C", ["5", "4"], natural: ["4", "5"])
        XCTAssertEqual(a.channels["LIVE|C"], ["5"])
    }

    func testEditKeepsTheGuide() {
        var c = ch("1", "A")
        c.tvgId = "bbc1.uk"
        let e = Arrange.edited(c, ChannelEdit(name: "  My BBC ", logo: ""))
        XCTAssertEqual(e.name, "My BBC")
        XCTAssertEqual(e.logo, c.logo)
        XCTAssertEqual(e.epgKey, "bbc1.uk")
        let byName = Channel(id: "9", name: "Al Jazeera", group: "News", url: "u")
        XCTAssertEqual(Arrange.edited(byName, ChannelEdit(name: "AJ")).epgKey, byName.epgKey)
        XCTAssertEqual(Arrange.edited(c, ChannelEdit(name: " ", logo: "")).name, c.name)
    }

    func testAndroidJsonSettingsAndBackup() throws {
        let json = #"{"arranged":{"p":{"groups":{"LIVE":["News"]},"channels":{"LIVE|News":["live:7"]}}},"channelEdits":{"p":{"live:7":{"name":"Seven"}}}}"#
        var s = try JSONDecoder().decode(AppSettings.self, from: Data(json.utf8))
        XCTAssertEqual(s.arranged["p"]?.groups["LIVE"], ["News"])
        XCTAssertEqual(s.channelEdits["p"]?["live:7"]?.name, "Seven")
        XCTAssertEqual(s.channelEdits["p"]?["live:7"]?.logo, "")
        let p = Playlist(id: "p", name: "Home", type: .xtream, url: "http://h", username: "u", password: "x")
        let data = try Backup.make(playlists: [p], watching: Watching(), settings: s, device: "iPhone", version: "0.1", now: 5)
        let b = try Backup.read(data, password: nil)
        XCTAssertEqual(Backup.arranged(b)["p"]?.channels["LIVE|News"], ["live:7"])
        XCTAssertEqual(Backup.edits(b)["p"]?["live:7"]?.name, "Seven")
        s.forget("p")
        XCTAssertNil(s.arranged["p"])
        XCTAssertNil(s.channelEdits["p"])
    }
}
