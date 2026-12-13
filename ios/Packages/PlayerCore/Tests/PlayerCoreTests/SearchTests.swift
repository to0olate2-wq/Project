import XCTest
@testable import PlayerCore

final class SearchTests: XCTestCase {
    func testFoldingIgnoresCaseAccentsAndArabicForms() {
        XCTAssertEqual(Search.fold("Café"), "cafe")
        XCTAssertEqual(Search.fold("الجزيرة"), Search.fold("الجزيره"))
        XCTAssertEqual(Search.fold("أخبار"), Search.fold("اخبار"))
        XCTAssertEqual(Search.fold("مـصـر"), Search.fold("مصر"))
    }

    func testEveryWordMustBeThere() {
        XCTAssertNotNil(Search.score("beIN Sports 1 HD", Search.words("sports bein")))
        XCTAssertNil(Search.score("beIN Sports 1 HD", Search.words("sports max")))
        XCTAssertNil(Search.score("anything", []))
    }

    func testBestMatchesFirst() {
        let names = ["The BBC Show", "Sky News", "BBC One", "CBBC"]
        XCTAssertEqual(Search.rank(names, "bbc") { $0 }, ["BBC One", "The BBC Show", "CBBC"])
        XCTAssertEqual(Search.rank(names, "bbc", limit: 1) { $0 }, ["BBC One"])
        XCTAssertEqual(Search.rank(names, "  ") { $0 }, [])
    }

    func testArabicSearch() {
        let names = ["الجزيرة مباشر", "MBC مصر", "العربية"]
        XCTAssertEqual(Search.rank(names, "الجزيره") { $0 }, ["الجزيرة مباشر"])
        XCTAssertEqual(Search.rank(names, "مصر") { $0 }, ["MBC مصر"])
    }
}
