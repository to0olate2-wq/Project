import XCTest
@testable import PlayerCore

/// Two devices, each with this side's rules (which are Android's): what one changes the other gets.
final class SyncMergeTests: XCTestCase {
    private struct Device {
        var name: String
        var meta: SyncMeta
        var state: SyncState
        init(_ name: String, _ playlists: [Playlist]) {
            self.name = name
            meta = SyncMeta(deviceId: name)
            state = SyncState(playlists: playlists, watching: Watching(), settings: AppSettings())
        }
        /// Sends its state to [other], which merges it and answers with the result.
        mutating func swap(_ other: inout Device, _ now: Int64) throws {
            SyncMerge.note(&meta, state, now: now)
            SyncMerge.note(&other.meta, other.state, now: now)
            // Over the wire, as JSON.
            let e = JSONEncoder(), d = JSONDecoder()
            let out = try d.decode(SyncSnapshot.self, from: e.encode(SyncMerge.snapshot(meta, state, device: name)))
            other.state = SyncMerge.merge(&other.meta, other.state, out, now: now)
            let back = try d.decode(SyncSnapshot.self, from: e.encode(SyncMerge.snapshot(other.meta, other.state, device: other.name)))
            state = SyncMerge.merge(&meta, state, back, now: now)
        }
    }

    private func playlist(_ id: String, _ url: String = "http://p.example") -> Playlist {
        Playlist(id: id, name: "My TV", type: .xtream, url: url, username: "u", password: "p")
    }

    private func linked() throws -> (Device, Device) {
        var a = Device("a", [playlist("1")]), b = Device("b", [playlist("2")])
        a.state.watching.favorites["1"] = ["x", "y"]
        b.state.watching.favorites["2"] = ["y", "z"]
        b.state.settings.hiddenGroups["2"] = ["XXX"]
        try a.swap(&b, 1_000)
        try a.swap(&b, 2_000)
        return (a, b)
    }

    func testTheFirstTimeNothingIsLost() throws {
        let (a, b) = try linked()
        XCTAssertEqual(a.state.playlists.count, 1)
        XCTAssertEqual(b.state.playlists.count, 1)
        XCTAssertEqual(Set(a.state.watching.favorites["1"] ?? []), ["x", "y", "z"])
        XCTAssertEqual(Set(b.state.watching.favorites["2"] ?? []), ["x", "y", "z"])
        XCTAssertEqual(a.state.settings.hiddenGroups["1"], ["XXX"])
    }

    func testChangesGoBothWaysAndTheNewerWins() throws {
        var (a, b) = try linked()
        a.state.watching.favorites["1"] = ["x"]
        try a.swap(&b, 3_000)
        XCTAssertEqual(b.state.watching.favorites["2"], ["x"])
        b.state.watching.favorites["2"] = ["x", "q"]
        b.state.settings.lockedGroups["2"] = ["Adults"]
        try a.swap(&b, 4_000)
        XCTAssertEqual(a.state.watching.favorites["1"], ["x", "q"])
        XCTAssertEqual(a.state.settings.lockedGroups["1"], ["Adults"])
        // Nothing changed: nothing is dated again.
        let was = a.meta.stamps
        XCTAssertFalse(SyncMerge.note(&a.meta, a.state, now: 5_000))
        XCTAssertEqual(a.meta.stamps, was)
    }

    func testEmptiedFavouritesStayEmpty() throws {
        var (a, b) = try linked()
        a.state.watching.favorites["1"] = []
        try a.swap(&b, 3_000)
        XCTAssertEqual(b.state.watching.favorites["2"], [])
        try b.swap(&a, 4_000)
        XCTAssertEqual(a.state.watching.favorites["1"], [])
    }

    func testContinueWatching() throws {
        var (a, b) = try linked()
        a.state.watching.saveProgress("1|film", pos: 60_000, dur: 600_000, now: 2_500)
        try a.swap(&b, 3_000)
        XCTAssertEqual(b.state.watching.progress["2|film"]?.pos, 60_000)
        b.state.watching.saveProgress("2|film", pos: 90_000, dur: 600_000, now: 3_500)
        try a.swap(&b, 4_000)
        XCTAssertEqual(a.state.watching.progress["1|film"]?.pos, 90_000)
        // Cleared on one: it doesn't come back from the other.
        a.state.watching.saveProgress("1|film", pos: 0, dur: 0, now: 4_500)
        try a.swap(&b, 5_000)
        XCTAssertNil(b.state.watching.progress["2|film"])
        try b.swap(&a, 6_000)
        XCTAssertNil(a.state.watching.progress["1|film"])
        XCTAssertEqual(a.state.watching.progressOrder, [])
    }

    func testPlaylistsAddedAndRemoved() throws {
        var (a, b) = try linked()
        a.state.playlists.append(playlist("3", "http://other.example"))
        a.state.watching.favorites["3"] = ["k"]
        try a.swap(&b, 3_000)
        XCTAssertEqual(b.state.playlists.map(\.url), ["http://p.example", "http://other.example"])
        XCTAssertEqual(b.state.watching.favorites["3"], ["k"])
        b.state.playlists.removeAll { $0.id == "3" }
        b.state.watching.forget("3")
        try a.swap(&b, 4_000)
        XCTAssertEqual(a.state.playlists.map(\.id), ["1"])
        XCTAssertNil(a.state.watching.favorites["3"])
        try a.swap(&b, 5_000)
        XCTAssertEqual(b.state.playlists.count, 1)
    }

    func testProfiles() throws {
        var (a, b) = try linked()
        a.state.settings.profiles = [Profile(id: "p1", name: "Sara", color: 0)]
        a.state.settings.profilesOn = true
        a.state.watching.favorites["1@p1"] = ["s"]
        try a.swap(&b, 3_000)
        XCTAssertEqual(b.state.settings.profiles.map(\.name), ["Sara"])
        XCTAssertTrue(b.state.settings.profilesOn)
        XCTAssertEqual(b.state.watching.favorites["2@p1"], ["s"])
        b.state.settings.profiles = []
        try a.swap(&b, 4_000)
        XCTAssertNil(a.state.watching.favorites["1@p1"])
    }

    func testPartsOfOtherAppsAreReadPast() throws {
        var (a, _) = try linked()
        var r = SyncSnapshot()
        r.parts["lists|1"] = SyncPart(at: 9_000)
        r.parts["set|theme"] = SyncPart(at: 9_000, json: .string("dark"))
        r.parts["guide|1"] = SyncPart(at: 9_000)
        let was = a.state
        XCTAssertEqual(SyncMerge.merge(&a.meta, a.state, r, now: 9_000), was)
    }
}
