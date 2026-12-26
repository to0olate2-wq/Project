import XCTest
@testable import PlayerCore

final class PlayerButtonsTests: XCTestCase {
    func testAsItComes() {
        XCTAssertEqual(PlayerButton.bar(nil, live: true), [.subtitles, .channels, .sound, .picture])
        XCTAssertEqual(PlayerButton.rest(PlayerButton.bar(nil, live: true), live: true), [.record, .multiview, .sleep, .comeBack, .about])
    }

    func testSaved() {
        XCTAssertEqual(PlayerButton.bar(["sound", "gone", "sound", "speed", "record"], live: true), [.sound, .record])
        XCTAssertEqual(PlayerButton.bar([], live: false), [])
        XCTAssertEqual(PlayerButton.bar(PlayerButton.all(live: true).map(\.rawValue), live: true).count, PlayerButton.most)
    }

    func testUpright() {
        let bar = PlayerButton.bar(nil, live: true)
        XCTAssertEqual(PlayerButton.upright(bar, live: true) { _ in true }, [.subtitles, .sound, .picture, .record])
        XCTAssertEqual(PlayerButton.upright(bar, live: true) { $0 != .record }, [.subtitles, .sound, .picture, .multiview])
    }
}
