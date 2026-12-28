import XCTest
@testable import PlayerCore

/// A playlist that doesn't follow the person to other devices.
final class WithoutTests: XCTestCase {
    func testNothingIsSaidOfIt() {
        var s = SyncState(playlists: [], watching: Watching(), settings: AppSettings()), m = SyncMeta(deviceId: "one")
        s.playlists = ["a", "b"].map { Playlist(id: $0, name: $0, type: .xtream, url: "http://\($0)") }
        s.watching.favorites = ["a": ["1"], "b": ["2"], "b@kid": ["3"]]
        s.settings.profiles = [Profile(id: "kid", name: "K")]
        s.watching.progress = ["a|1": Watch(pos: 1, dur: 9, at: 5), "b|2": Watch(pos: 1, dur: 9, at: 5)]
        SyncMerge.note(&m, s, now: 10)
        let all = SyncMerge.snapshot(m, s, device: "x"), some = all.without(["b"])
        XCTAssertEqual(some.playlists.map(\.playlist.id), ["a"])
        XCTAssertFalse(some.parts.keys.contains { $0.contains("|b") })
        XCTAssertNotNil(some.parts["fav|a"]); XCTAssertNotNil(some.parts["profiles|*"])
        XCTAssertEqual(Array(some.progress.keys), ["a|1"])
        XCTAssertEqual(all.without([]).parts.count, all.parts.count)
        // Removed here: the others keep it.
        s.playlists.removeLast()
        SyncMerge.note(&m, s, now: 20)
        let after = SyncMerge.snapshot(m, s, device: "x")
        XCTAssertEqual(after.removed, ["b": 20])
        XCTAssertEqual(after.without(["b"]).removed, [:])
    }
}
