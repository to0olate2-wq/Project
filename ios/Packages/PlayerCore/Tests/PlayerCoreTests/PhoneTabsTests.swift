import XCTest
@testable import PlayerCore

final class PhoneTabsTests: XCTestCase {
    func testStandardBarWhenNothingSaved() {
        XCTAssertEqual(PhoneTabs.of([]), ["home", "live", "movies", "series", "search"])
        XCTAssertEqual(PhoneTabs.save(PhoneTabs.standard), [])
    }

    func testUnknownAndRepeatedTabsLeaveAndMainOnesStay() {
        XCTAssertEqual(PhoneTabs.of(["live", "live", "guide", "home"]), ["live", "home", "movies", "series", "search"])
    }

    func testExtrasAddAtTheEndAndCome() {
        let added = PhoneTabs.toggle("downloads", in: [])
        XCTAssertEqual(added, ["home", "live", "movies", "series", "search", "downloads"])
        XCTAssertEqual(PhoneTabs.toggle("downloads", in: added), [])
        XCTAssertEqual(PhoneTabs.toggle("home", in: []), [])
    }

    func testMoveAsAListDrag() {
        // Live TV dragged to the top.
        XCTAssertEqual(PhoneTabs.move([], from: IndexSet(integer: 1), to: 0), ["live", "home", "movies", "series", "search"])
        // Home dragged to the end, back to the bar as it comes after moving it back.
        let moved = PhoneTabs.move([], from: IndexSet(integer: 0), to: 5)
        XCTAssertEqual(moved, ["live", "movies", "series", "search", "home"])
        XCTAssertEqual(PhoneTabs.move(moved, from: IndexSet(integer: 4), to: 0), [])
    }

    func testStartTab() {
        XCTAssertEqual(PhoneTabs.start("live"), "live")
        XCTAssertEqual(PhoneTabs.start("home"), "home")
        XCTAssertEqual(PhoneTabs.start(""), "home")
    }
}
