import XCTest
@testable import PlayerCore

final class ShownNameTests: XCTestCase {
    func testFilmNamesLoseTheProvidersCodes() {
        let want: [(String, String)] = [
            ("AR-IN-S - Ek Villain Returns", "Ek Villain Returns"),
            ("AR-IN-S - Ek Villain Returns (2022) 4K", "Ek Villain Returns (2022)"),
            ("EN - Dune (2021)", "Dune (2021)"),
            ("|AR| Breaking Bad", "Breaking Bad"),
            ("[EN] The Matrix [4K]", "The Matrix"),
            ("4K-AR - Heat (1995)", "Heat (1995)"),
            ("MULTI-SUB | Dune (2021)", "Dune (2021)"),
            ("Dune 4K HDR", "Dune"),
            ("FR - Amélie (MULTI) [FHD]", "Amélie"),
            ("EN - IT (2017)", "IT (2017)"),
        ]
        for (raw, shown) in want { XCTAssertEqual(Versions.shown(raw), shown, raw) }
    }

    func testRealNamesStay() {
        for n in ["CSI - Miami", "IT - Chapter Two", "1917", "300", "Mission: Impossible", "Up: The Movie", "X", "Blade Runner 2049",
                  "S.W.A.T.", "WALL-E", "AC/DC - Live", "الفيل الأزرق 2", "F1 - The Movie", "9-1-1", "Se7en", "EN", "Das Boot Extended", "The Sub"] {
            XCTAssertEqual(Versions.shown(n), n)
        }
    }

    func testNeverEmpty() {
        for n in ["4K", "EN - ", "|AR|", "(2021)", " - "] { XCTAssertFalse(Versions.shown(n).isEmpty, n) }
    }

    func testOnlyTitlesAndOnlyWhenAsked() {
        let film = Channel(id: "1", name: "EN - Dune (2021)", group: "", url: "u", kind: .movie)
        let live = Channel(id: "2", name: "EN - News", group: "", url: "u", kind: .live)
        XCTAssertEqual(film.shownName, "Dune (2021)")
        XCTAssertEqual(film.name, "EN - Dune (2021)")
        XCTAssertEqual(live.shownName, "EN - News")
        Channel.tidiesTitles = false
        defer { Channel.tidiesTitles = true }
        XCTAssertEqual(film.shownName, "EN - Dune (2021)")
    }

    func testLanguagesWrittenOutLeaveChannelNames() {
        XCTAssertEqual(Tidy.cleanName("KANNADA: UDAYA MOVIES HD"), "UDAYA MOVIES")
        XCTAssertEqual(Tidy.cleanName("HINDI | Star Plus"), "Star Plus")
        XCTAssertEqual(Tidy.cleanName("Hindi News"), "Hindi News")
    }
}
