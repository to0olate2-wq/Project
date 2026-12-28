#if canImport(CryptoKit) && canImport(Compression)
import XCTest
@testable import PlayerCore

final class CloudGroupTests: XCTestCase {
    private let a = Playlist(id: "a", name: "Home", type: .xtream, url: "http://x", username: "me", password: "secret")
    private let b = Playlist(id: "b", name: "Work", type: .xtream, url: "http://y", username: "me", password: "p")

    func testTheCode() throws {
        let code = CloudGroup.newCode()
        XCTAssertEqual(code.count, 14)
        XCTAssertEqual(CloudGroup.shown(" k7qm2xrd 9hta "), "K7QM-2XRD-9HTA")
        XCTAssertEqual(CloudGroup.shown("k7qm2"), "K7QM-2")
        let (g, key) = try CloudGroup.make(code, rounds: 1_000)
        let read = try JSONDecoder().decode(CloudGroup.self, from: JSONEncoder().encode(g))
        XCTAssertEqual(read.key(code.lowercased().replacingOccurrences(of: "-", with: " ")), key)
        XCTAssertNil(read.key("AAAA-AAAA-AAAA"))
        XCTAssertNotNil(LinkSeal(key))
    }

    func testAFileIsClosed() throws {
        let seal = try XCTUnwrap(LinkSeal(CloudGroup.make("AAAA-AAAA-AAAA", rounds: 10).key))
        var m = SyncMeta(deviceId: "one")
        let s = SyncState(playlists: [a], watching: Watching(), settings: AppSettings())
        SyncMerge.note(&m, s, now: 5)
        let d = try seal.pack(CloudNote(at: 7, snapshot: SyncMerge.snapshot(m, s, device: "iPhone")))
        XCTAssertNil(d.range(of: Data("secret".utf8)))
        let n = try seal.note(d)
        XCTAssertEqual(n.at, 7); XCTAssertEqual(n.snapshot.playlists.first?.playlist.password, "secret")
        XCTAssertThrowsError(try LinkSeal(CloudGroup.make("BBBB-BBBB-BBBB", rounds: 10).key)!.note(d))
    }
}
#endif
