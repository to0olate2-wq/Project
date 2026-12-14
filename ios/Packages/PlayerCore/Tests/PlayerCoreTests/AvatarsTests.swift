import XCTest
@testable import PlayerCore

final class AvatarsTests: XCTestCase {
    func testJavaHashMatchesJava() {
        // Values from Java's "…".hashCode().
        XCTAssertEqual(Avatars.javaHash(""), 0)
        XCTAssertEqual(Avatars.javaHash("a"), 97)
        XCTAssertEqual(Avatars.javaHash("hello"), 99162322)
        XCTAssertEqual(Avatars.javaHash("The quick brown fox"), -1739336029)
    }

    func testSteadyPickIsOneOfTheFirstThirteen() {
        for id in ["", "p1", "p2", "kids", "pabc12345"] {
            let k = Avatars.of(id)
            XCTAssertTrue(Avatars.keys.prefix(13).contains(k), id)
            XCTAssertEqual(Avatars.of(id), k)
        }
        XCTAssertEqual(Avatars.of("p1", chosen: "dino"), "dino")
        XCTAssertEqual(Avatars.of("p1", chosen: "nope"), Avatars.of("p1"))
    }

    func testEveryoneGetsTheirOwn() {
        var s = AppSettings()
        s.profiles = [Profile(id: "p1", name: "A"), Profile(id: "p2", name: "B", avatar: "fox"), Profile(id: "p3", name: "C")]
        s.mainAvatar = "fox"
        let all = Avatars.all(s)
        XCTAssertEqual(all[""], "fox")
        XCTAssertEqual(all["p2"], "fox") // picked twice on purpose: both keep it
        XCTAssertEqual(all[KIDS_PROFILE], "octopus")
        XCTAssertNotEqual(all["p1"], all["p3"])
        XCTAssertNotEqual(all["p1"], "fox")
        XCTAssertNotEqual(all["p1"], "octopus")
    }

    func testRandomAvoidsTaken() {
        let taken = Array(Avatars.keys.dropLast())
        for _ in 0..<20 { XCTAssertEqual(Avatars.random(taken: taken), Avatars.keys.last) }
        XCTAssertTrue(Avatars.keys.contains(Avatars.random(taken: Avatars.keys)))
    }
}
