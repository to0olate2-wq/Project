import XCTest
@testable import PlayerCore

final class MatchWordsTests: XCTestCase {
    func testKinds() {
        let want: [(String, String, String, SportKind)] = [
            ("Premier League: Harbour v Riverside", "", "", .football), ("Lakers v Celtics", "", "", .basketball), ("Spurs v Arsenal", "", "", .football),
            ("Coastal Grand Prix: Qualifying", "", "", .motor), ("World Cup Qualifying: A-land v B-land", "", "", .football),
            ("Wimbledon: Smith v Jones", "", "", .tennis), ("UFC 300", "", "", .fighting), ("Boxing Day: Harbour v Riverside", "", "", .football),
            ("American Football: Bears v Lions", "", "", .other), ("الأهلي ضد الزمالك", "", "", .football),
            ("Smith v Jones", "ATP quarter-final.", "", .tennis), ("Harbour v Riverside", "", "NBA TV | Sports", .basketball), ("The Final", "", "", .other),
        ]
        for (t, d, c, k) in want { XCTAssertEqual(MatchWords.kind(t, desc: d, channel: c), k, t) }
    }

    func testTeams() {
        XCTAssertEqual(MatchWords.team("Arsenal FC"), "Arsenal")
        XCTAssertTrue(MatchWords.follows("Premier League: Arsenal v Chelsea", ["arsenal "]))
        XCTAssertFalse(MatchWords.follows("Harbour v Riverside", ["Arsenal", "x", ""]))
        XCTAssertEqual(MatchWords.without("Arsenal FC", ["Arsenal", "News"]), ["News"])
    }

    func testAMatchKnowsItsSport() {
        let now: Int64 = 1_800_000_000_000
        let ch = Channel(id: "1", name: "Arena 1", group: "Sports", url: "u", kind: .live)
        let m = Sports.find([ch], [ch.epgKey: [Program(start: now - 1000, stop: now + 9_000_000, title: "LIVE: Lakers v Celtics")]], now: now)
        XCTAssertEqual(m.first?.sport, .basketball)
    }
}
