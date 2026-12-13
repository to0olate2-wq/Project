import XCTest
@testable import PlayerCore

/// Combined playlists: the same cases as Android's CombinedTest.
final class CombinedTests: XCTestCase {
    private let a = Playlist(id: "pa", name: "Provider A", type: .xtream, url: "http://a.example:8080", username: "alice", password: "pw1", userAgent: "UA-A")
    private let b = Playlist(id: "pb", name: "Provider B", type: .xtream, url: "http://b.example", username: "bob", password: "pw2")
    private let both = Playlist(id: "pc", name: "Both", type: .m3uFile, url: "", sources: ["pa", "pb"])
    private var all: [Playlist] { [a, b, both] }

    private func ch(_ id: String, _ name: String, _ group: String, _ kind: Kind = .live, url: String? = nil, seriesId: String = "") -> Channel {
        Channel(id: id, name: name, group: group, url: url ?? "http://x/\(id)", kind: kind, seriesId: seriesId)
    }

    private var cacheA: LoadedPlaylist {
        LoadedPlaylist(channels: [ch("l1", "MBC 1", "Arabic"), ch("m7", "The Film", "Films", .movie),
                                  ch("s9", "The Show", "Series", .series, url: "", seriesId: "9")],
                       epgUrl: "http://a.example/xmltv.php", serverTz: "Asia/Dubai", savedAt: 200)
    }

    private var cacheB: LoadedPlaylist {
        LoadedPlaylist(channels: [
            // The same number as A's channel, another channel.
            ch("l1", "MBC 2", "Arabic", url: "http://b/l1"),
            // The same film in the same group: A's shows.
            ch("m8", "The Film", "Films", .movie),
            // The very same stream as A's: once.
            ch("l5", "MBC 1 copy", "Arabic", url: "http://x/l1"),
        ], epgUrl: "http://b.example/xmltv.php", serverTz: "Europe/London", savedAt: 100)
    }

    func testPutsThemTogetherEachMarkedWithItsPlaylist() {
        let sources = Combined.sourcesOf(both, all)
        XCTAssertEqual(sources.map(\.0.id), ["pa", "pb"])
        let ta = sources[0].1, tb = sources[1].1
        // The same marks Android gives these logins.
        XCTAssertEqual(ta, "3nfb5")
        XCTAssertEqual(tb, "8f83m")
        let out = Combined.combine([(a, ta, cacheA), (b, tb, cacheB)])
        XCTAssertEqual(out.channels.map(\.id), ["l1~\(ta)", "m7~\(ta)", "s9~\(ta)", "l1~\(tb)"])
        XCTAssertEqual(out.channels[0].userAgent, "UA-A")
        XCTAssertEqual(out.channels[2].seriesId, "9~\(ta)")
        XCTAssertEqual(out.epgUrl, "http://a.example/xmltv.php\nhttp://b.example/xmltv.php")
        XCTAssertEqual(out.savedAt, 100)
        XCTAssertEqual(Combined.zoneFor(out.serverTz, id: "l1~\(ta)"), "Asia/Dubai")
        XCTAssertEqual(Combined.zoneFor(out.serverTz, id: "l1~\(tb)"), "Europe/London")
        XCTAssertEqual(Combined.zoneFor("Asia/Dubai", id: "l1"), "Asia/Dubai")
    }

    func testFindsWhereAnItemCameFrom() {
        let s = Combined.sourcesOf(both, all)
        let ta = s[0].1, tb = s[1].1
        XCTAssertEqual(Combined.sourceFor(both, id: "m7~\(ta)", all)?.id, "pa")
        XCTAssertEqual(Combined.sourceFor(both, id: "9~\(tb)", all)?.id, "pb")
        // A copy listed twice, and a replay of a channel.
        XCTAssertEqual(Combined.sourceFor(both, id: "l1~\(tb)_2", all)?.id, "pb")
        XCTAssertEqual(Combined.sourceFor(both, id: "cu:l1~\(ta):1700000000000", all)?.id, "pa")
        XCTAssertEqual(Combined.untag("m7~\(ta)"), "m7")
        XCTAssertEqual(Combined.untag("123~\(ta)_2"), "123")
        XCTAssertNil(Combined.tagOf("m7"))
    }

    func testTheMarkIsTheSameOnEveryDevice() {
        var moved = a
        moved.id = "other-id"
        moved.url = "http://new-domain.example"
        XCTAssertEqual(Combined.tag(a), Combined.tag(moved))
        XCTAssertNotEqual(Combined.tag(a), Combined.tag(b))
    }

    func testRemovedPlaylistsAndCombinedOnesAreLeftOut() {
        var withGone = both
        withGone.sources = ["pa", "gone", "pc", "pb"]
        XCTAssertEqual(Combined.sourcesOf(withGone, all).map(\.0.id), ["pa", "pb"])
        var gone = both
        gone.sources = ["gone"]
        XCTAssertTrue(Combined.sourcesOf(gone, all).isEmpty)
    }

    func testEpisodesCarryTheMarkToo() {
        let info = SeriesInfo(plot: "", cover: "", seasons: [Season(number: 1, episodes: [ch("e1", "Ep 1", "Season 1", .series)])])
        let marked = Combined.markEpisodes(info, a, "k1")
        XCTAssertEqual(marked.seasons[0].episodes[0].id, "e1~k1")
        XCTAssertEqual(marked.seasons[0].episodes[0].userAgent, "UA-A")
    }

    func testGuideLinks() {
        XCTAssertEqual(Combined.guideLinks("http://a/x\n http://b/x \n", extra: ["http://a/x", "http://c/x"]),
                       ["http://a/x", "http://b/x", "http://c/x"])
        XCTAssertEqual(Combined.guideLinks("", extra: []), [])
    }
}
