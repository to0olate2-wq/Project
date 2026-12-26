import XCTest
@testable import PlayerCore

final class BlockedNamesTests: XCTestCase {
    func testWhichNamesAreAsked() {
        for h in ["tv.example.com", "Example.com."] { XCTAssertTrue(BlockedNames.askable(h), h) }
        for h in ["192.168.1.4", "box", "tv.local", "nas.lan", "::1", "localhost", ""] { XCTAssertFalse(BlockedNames.askable(h), h) }
    }

    func testBlockedAnswers() {
        XCTAssertTrue(BlockedNames.looksBlocked([]))
        XCTAssertTrue(BlockedNames.looksBlocked(["0.0.0.0", "::"]))
        XCTAssertFalse(BlockedNames.looksBlocked(["0.0.0.0", "93.184.216.34"]))
    }

    func testReadsAnAnswer() {
        let j = #"{"Status":0,"Answer":[{"name":"a.b","type":5,"TTL":60,"data":"c.d."},{"name":"c.d","type":1,"TTL":60,"data":"93.184.216.34"}]}"#
        XCTAssertEqual(BlockedNames.addresses(Data(j.utf8)), ["93.184.216.34"])
        XCTAssertEqual(BlockedNames.addresses(Data("no".utf8)), [])
    }

    func testHosts() {
        XCTAssertEqual(BlockedNames.host("http://tv.example.com:8080/get.php?a=b"), "tv.example.com")
        XCTAssertEqual(BlockedNames.host("tv.example.com:8080"), "tv.example.com")
    }
}
