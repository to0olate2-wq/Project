import XCTest
@testable import PlayerCore

/// Stremio-style add-ons: links people paste, and what add-ons answer. The same cases as Android's AddonsTest
/// (torrent links are counted and left out here: the iPhone has no torrent engine).
final class AddonsTests: XCTestCase {
    private func d(_ s: String) -> Data { Data(s.utf8) }

    func testLinksAsPeoplePasteThem() {
        XCTAssertEqual(Addons.normalize("https://v3-cinemeta.strem.io/manifest.json"), "https://v3-cinemeta.strem.io")
        XCTAssertEqual(Addons.normalize("stremio://addon.example.com/abc123/manifest.json"), "https://addon.example.com/abc123")
        XCTAssertEqual(Addons.normalize(" addon.example.com/ "), "https://addon.example.com")
        XCTAssertEqual(Addons.normalize("http://192.168.1.5:7000/manifest.json"), "http://192.168.1.5:7000")
        XCTAssertNil(Addons.normalize(""))
        XCTAssertNil(Addons.normalize("not a link"))
        XCTAssertNil(Addons.normalize("ftp://x.com/manifest.json"))
        XCTAssertNil(Addons.normalize("nodots"))
    }

    private let manifest = """
    {"id":"org.example.films","version":"1.0.0","name":"Example","description":"Films",
     "types":["movie","series"],"idPrefixes":["tt"],
     "resources":["catalog",{"name":"meta","types":["movie","series"],"idPrefixes":["tt"]},
                  {"name":"stream","types":["movie","series"],"idPrefixes":["tt","kitsu"]}],
     "catalogs":[{"type":"movie","id":"top","name":"Popular","extra":[{"name":"search"},{"name":"skip"}]},
                 {"type":"series","id":"search-only","extra":[{"name":"search","isRequired":true}]}],
     "behaviorHints":{"configurable":true}}
    """

    func testManifest() throws {
        let a = try Addons.parseManifest(base: "https://x.com", d(manifest))
        XCTAssertEqual(a.name, "Example")
        XCTAssertEqual(a.catalogs.count, 2)
        XCTAssertTrue(a.catalogs[0].searchable)
        XCTAssertFalse(a.catalogs[0].needsExtra)
        XCTAssertTrue(a.catalogs[1].needsExtra)
        XCTAssertEqual(a.catalogs[1].name, "search-only")
        XCTAssertTrue(a.supports("stream", type: "series", id: "tt123:1:2"))
        XCTAssertTrue(a.supports("stream", type: "movie", id: "kitsu:5"))
        XCTAssertFalse(a.supports("meta", type: "movie", id: "kitsu:5"))
        XCTAssertFalse(a.supports("subtitles", type: "movie", id: "tt1"))
        XCTAssertTrue(a.supports("meta", type: "series", id: "tt9"))
        XCTAssertFalse(a.configurationRequired)
        XCTAssertThrowsError(try Addons.parseManifest(base: "https://x.com", d("{\"version\":\"1\"}")))
        XCTAssertThrowsError(try Addons.parseManifest(base: "https://x.com", d("<html>")))
    }

    // As Cinemeta describes its lists: "Popular" can be narrowed to a genre, "New" has to be given its year.
    private let lists = """
    {"id":"com.example.lists","name":"Lists","types":["movie","series"],"resources":["catalog","meta"],
     "catalogs":[
       {"type":"movie","id":"top","name":"Popular","extra":[{"name":"genre","isRequired":false,"options":["Action","Comedy","Sci-Fi"],"optionsLimit":1},
                                                            {"name":"search","isRequired":false,"options":[]},{"name":"skip","isRequired":false,"options":[]}]},
       {"type":"movie","id":"year","name":"New","extra":[{"name":"genre","isRequired":true,"options":["2026","2025","2024"]},{"name":"skip"}]},
       {"type":"series","id":"old","name":"Old way","genres":["Drama","Crime"],"extraSupported":["genre","skip"],"extraRequired":[]},
       {"type":"series","id":"last-videos","name":"Last videos","extra":[{"name":"lastVideosIds","isRequired":true}]},
       {"type":"movie","id":"pickless","name":"No picks","extra":[{"name":"genre","isRequired":true}]},
       {"type":"movie","id":"plain","name":"Plain"}]}
    """

    func testListsWithPicksAndPages() throws {
        let c = Dictionary(uniqueKeysWithValues: try Addons.parseManifest(base: "https://x.com", d(lists)).catalogs.map { ($0.id, $0) })
        let top = try XCTUnwrap(c["top"])
        XCTAssertEqual(top.genres, ["Action", "Comedy", "Sci-Fi"])
        XCTAssertFalse(top.genreRequired)
        XCTAssertFalse(top.needsExtra)
        XCTAssertTrue(top.paged)
        XCTAssertTrue(top.searchable)
        // "New" needs its year: shown all the same, with the first one.
        let new = try XCTUnwrap(c["year"])
        XCTAssertTrue(new.genreRequired)
        XCTAssertFalse(new.needsExtra)
        XCTAssertEqual(new.genres.first, "2026")
        // The older way of writing the same.
        let old = try XCTUnwrap(c["old"])
        XCTAssertEqual(old.genres, ["Drama", "Crime"])
        XCTAssertTrue(old.paged)
        XCTAssertFalse(old.needsExtra)
        // Lists that only answer something else, or need a pick they don't offer: not shown.
        XCTAssertTrue(c["last-videos"]!.needsExtra)
        XCTAssertTrue(c["pickless"]!.needsExtra)
        let plain = try XCTUnwrap(c["plain"])
        XCTAssertFalse(plain.needsExtra)
        XCTAssertFalse(plain.paged)
        XCTAssertTrue(plain.genres.isEmpty)

        XCTAssertEqual(Addons.catalogPath(new, genre: "2026"), "catalog/movie/year/genre=2026.json")
        XCTAssertEqual(Addons.catalogPath(top, skip: 100, genre: "Sci-Fi"), "catalog/movie/top/genre=Sci-Fi&skip=100.json")
        XCTAssertEqual(Addons.catalogPath(top, genre: "Science Fiction"), "catalog/movie/top/genre=Science%20Fiction.json")
    }

    func testContinueWatching() {
        let film = AddonWatch(type: "movie", id: "tt1", name: "A Film", videoId: "tt1")
        let ep2 = AddonWatch(type: "series", id: "tt2", name: "A Show", videoId: "tt2:1:2", label: "S1 E2")
        // Started: first in the row. Closed at once: it was only looked at.
        var list = Addons.noteStart([], film, now: 10)
        XCTAssertEqual(list.map(\.videoId), ["tt1"])
        XCTAssertEqual(Addons.noteProgress(list, videoId: "tt1", pos: 5_000, dur: 6_000_000, finished: false, now: 11), [])
        // Watched a while: where it was left is kept, and is still there when it is started again.
        list = Addons.noteProgress(list, videoId: "tt1", pos: 1_200_000, dur: 6_000_000, finished: false, now: 12)!
        XCTAssertEqual(list.first?.pos, 1_200_000)
        list = Addons.noteStart(list, film, now: 13)
        XCTAssertEqual(list.first?.pos, 1_200_000)
        // (Starting again and closing at once doesn't lose the place.)
        XCTAssertNil(Addons.noteProgress(list, videoId: "tt1", pos: 2_000, dur: 6_000_000, finished: false, now: 14))
        // An episode goes first; the series is one card, whichever episode is on.
        list = Addons.noteStart(list, ep2, now: 20)
        list = Addons.noteProgress(list, videoId: "tt2:1:2", pos: 600_000, dur: 2_700_000, finished: false, now: 21)!
        XCTAssertEqual(list.map(\.videoId), ["tt2:1:2", "tt1"])
        XCTAssertEqual(list.first?.season, 1)
        var ep3 = ep2
        ep3.videoId = "tt2:1:3"
        ep3.label = "S1 E3"
        list = Addons.noteStart(list, ep3, now: 22)
        XCTAssertEqual(list.map(\.videoId), ["tt2:1:3", "tt1"])
        XCTAssertEqual(list.first?.pos, 0)
        // Watched to the end: the film leaves the row, the series stays to pick the next episode.
        list = Addons.noteProgress(list, videoId: "tt2:1:3", pos: 2_690_000, dur: 2_700_000, finished: true, now: 23)!
        XCTAssertEqual(list.first?.done, true)
        list = Addons.noteProgress(list, videoId: "tt1", pos: 5_990_000, dur: 6_000_000, finished: true, now: 24)!
        XCTAssertEqual(list.map(\.videoId), ["tt2:1:3"])
        // Something the row doesn't know: nothing changes.
        XCTAssertNil(Addons.noteProgress(list, videoId: "tt9", pos: 1, dur: 2, finished: false, now: 25))
        XCTAssertNil(film.season)
    }

    func testContinueWatchingReadsAndroidsCopy() throws {
        let json = #"[{"type":"series","id":"tt2","name":"A Show","videoId":"tt2:3:4","label":"S3 E4","pos":120000,"dur":2700000,"at":5}]"#
        let list = try JSONDecoder().decode([AddonWatch].self, from: d(json))
        XCTAssertEqual(list.first?.season, 3)
        XCTAssertEqual(list.first?.done, false)
        let saved = try JSONDecoder().decode([AddonItem].self, from: d(#"[{"addonUrl":"https://x.com","id":"tt1","type":"movie","name":"One"}]"#))
        XCTAssertEqual(saved.first?.poster, "")
    }

    private func link(_ addon: String, _ name: String, about: String = "") -> AddonStream {
        AddonStream(addonName: addon, url: "https://x.com/\(name)/\(about)", name: name, description: about)
    }

    func testOneTapPicksTheKindChosenLast() {
        let links = [
            link("Direct", "Direct\n4k"),
            link("Direct", "1080p"),
            link("Other", "1080p", about: "Film.1080p.WEB.mp4"),
            link("Direct", "720p", about: "Film.720p.WEB.mp4"),
            link("Other", "SD"),
        ]
        XCTAssertEqual(links.map(Addons.quality), ["2160p", "1080p", "1080p", "720p", "480p"])
        // Nothing picked before: the first (add-ons put their best first).
        XCTAssertEqual(Addons.pickLink(links, last: ""), links[0])
        // The same quality from the same add-on.
        XCTAssertEqual(Addons.pickLink(links, last: Addons.linkKind(links[2])), links[2])
        XCTAssertEqual(Addons.pickLink(links, last: "Direct|1080p|h"), links[1])
        // That add-on has nothing in that quality here: the quality still counts most.
        XCTAssertEqual(Addons.pickLink(links, last: "Missing|720p|h"), links[3])
        // A quality that isn't offered: the same add-on, its first.
        XCTAssertEqual(Addons.pickLink(links, last: "Other|360p|h"), links[2])
        XCTAssertNil(Addons.pickLink([], last: "Direct|480p|h"))
    }

    func testSubtitlesFromAddOns() {
        let subs = Addons.parseSubtitles(addonName: "Subs", d("""
            {"subtitles":[{"id":"1","url":"https://s.example/1.srt","lang":"eng"},{"id":"2","url":"https://s.example/2.srt","lang":"ara"},
             {"id":"3","url":"stremio://nope","lang":"fre"},{"id":"4","url":"https://s.example/4.vtt","lang":"fre"},{"id":"5","url":"https://s.example/5.srt","lang":"Klingon"}]}
            """))
        XCTAssertEqual(subs.count, 4)
        XCTAssertEqual(Addons.subtitlesPath(type: "series", id: "tt1:1:2"), "subtitles/series/tt1:1:2.json")
        XCTAssertEqual(subs.map { Addons.langCode($0.lang) }, ["en", "ar", "fr", "klingon"])
        XCTAssertEqual(Addons.langName("ara"), "Arabic")
        XCTAssertEqual(Addons.langName("fre"), "French")
        XCTAssertEqual(Addons.langName("Klingon"), "Klingon")
        XCTAssertEqual(Addons.langCode("Arabic"), "ar")
        // Your language first, then English, then the rest.
        XCTAssertEqual(Addons.sortSubs(subs, want: "ar").map(\.lang), ["ara", "eng", "fre", "Klingon"])
        // A link's own subtitles are read with it.
        let st = Addons.parseStreams(addonName: "X", d(#"{"streams":[{"url":"https://v.example/a.mp4","name":"1080p","subtitles":[{"url":"https://s.example/a.srt","lang":"ara"}]}]}"#))
        XCTAssertEqual(st.playable.first?.subs.first?.url, "https://s.example/a.srt")
    }

    func testSubtitleFilesBecomeReadableText() {
        let arabic = "مرحبا"
        XCTAssertEqual(Addons.subtitleText(d(arabic), lang: "ara"), arabic)
        XCTAssertEqual(Addons.subtitleText(Data([0xEF, 0xBB, 0xBF]) + d(arabic), lang: "ara"), arabic)
        // An old Windows file in Arabic, in Russian: read as what its language is written in.
        let cp1256 = String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(CFStringEncoding(CFStringEncodings.windowsArabic.rawValue)))
        XCTAssertEqual(Addons.subtitleText(arabic.data(using: cp1256)!, lang: "ara"), arabic)
        XCTAssertEqual(Addons.subtitleText("Привет".data(using: .windowsCP1251)!, lang: "rus"), "Привет")
        XCTAssertEqual(Addons.subtitleText("café".data(using: .isoLatin1)!, lang: "fre"), "café")
        XCTAssertEqual(Addons.subtitleText(Data([0xFE, 0xFF, 0x00, 0x68, 0x00, 0x69]), lang: "eng"), "hi")
    }

    func testWhichAddonsFindLinks() throws {
        XCTAssertTrue(Addons.hasLinks(try Addons.parseManifest(base: "https://x.com", d(manifest))))
        XCTAssertFalse(Addons.hasLinks(try Addons.parseManifest(base: "https://x.com", d(lists))))
    }

    func testCatalogPaths() {
        let c = AddonCatalog(type: "movie", id: "top", name: "Popular", searchable: true, needsExtra: false)
        XCTAssertEqual(Addons.catalogPath(c), "catalog/movie/top.json")
        XCTAssertEqual(Addons.catalogPath(c, search: "the matrix"), "catalog/movie/top/search=the%20matrix.json")
        XCTAssertEqual(Addons.catalogPath(c, skip: 100), "catalog/movie/top/skip=100.json")
        XCTAssertEqual(Addons.streamPath(type: "series", id: "tt1:1:2"), "stream/series/tt1:1:2.json")
    }

    func testCatalogAndMeta() throws {
        let items = Addons.parseCatalog(addonUrl: "https://x.com", d("""
            {"metas":[{"id":"tt1","type":"movie","name":"One","poster":"https://p/1.jpg","releaseInfo":"2020","imdbRating":"7.1"},
                      {"id":"tt1","type":"movie","name":"One again"},{"type":"movie","name":"No id"}]}
            """))
        XCTAssertEqual(items.count, 1)
        XCTAssertEqual(items[0].year, "2020")
        let meta = try XCTUnwrap(Addons.parseMeta(d("""
            {"meta":{"id":"tt2","type":"series","name":"Show","genres":["Drama"],"releaseInfo":"2019–",
              "videos":[{"id":"tt2:2:1","title":"B","season":2,"episode":1},{"id":"tt2:0:1","name":"Extra","season":0,"number":1},
                        {"id":"tt2:1:2","title":"A2","season":1,"episode":2},{"id":"tt2:1:1","title":"A1","season":1,"episode":1}]}}
            """)))
        XCTAssertEqual(meta.videos.map(\.id), ["tt2:1:1", "tt2:1:2", "tt2:2:1", "tt2:0:1"])
        XCTAssertEqual(meta.genres, ["Drama"])
        XCTAssertNil(Addons.parseMeta(d(#"{"metas":[]}"#)))
        // The actors, from the list or (Cinemeta's newer pages) from its links.
        let listed = try XCTUnwrap(Addons.parseMeta(d(#"{"meta":{"id":"tt3","type":"movie","name":"F","cast":["Keanu Reeves","Carrie-Anne Moss"],"director":"Lana Wachowski, Lilly Wachowski"}}"#)))
        XCTAssertEqual(listed.cast, ["Keanu Reeves", "Carrie-Anne Moss"])
        XCTAssertEqual(listed.director, ["Lana Wachowski", "Lilly Wachowski"])
        let linked = try XCTUnwrap(Addons.parseMeta(d("""
            {"meta":{"id":"tt4","type":"movie","name":"G","links":[{"name":"Drama","category":"Genres","url":"stremio:///discover/x"},
              {"name":"Tom Hanks","category":"Cast","url":"stremio:///search?search=Tom%20Hanks"},{"name":"Robert Zemeckis","category":"Directors","url":"x"}]}}
            """)))
        XCTAssertEqual(linked.cast, ["Tom Hanks"])
        XCTAssertEqual(linked.director, ["Robert Zemeckis"])
    }

    func testOnlyLinksThePlayerCanOpen() {
        let s = Addons.parseStreams(addonName: "Example", d("""
            {"streams":[
              {"name":"1080p","description":"file.mkv\\n2.1 GB","url":"https://cdn.example.com/a.mkv",
               "behaviorHints":{"proxyHeaders":{"request":{"user-agent":"UA/1","Referer":"https://site"}}}},
              {"name":"4K","title":"Film.2160p.mkv","infoHash":"ABCDEF0123456789ABCDEF0123456789ABCDEF01","fileIdx":3},
              {"name":"magnet","url":"magnet:?xt=urn:btih:1234567890123456789012345678901234567890&tr=http%3A%2F%2Ft%2Fa"},
              {"name":"broken","infoHash":"abc"},
              {"ytId":"xyz"},{"externalUrl":"https://site/watch"}]}
            """))
        XCTAssertEqual(s.playable.count, 1)
        XCTAssertEqual(s.playable[0].userAgent, "UA/1")
        XCTAssertEqual(s.playable[0].referrer, "https://site")
        XCTAssertEqual(s.playable[0].description, "file.mkv\n2.1 GB")
        // Torrent links are counted and left out; a broken one counts with the rest.
        XCTAssertEqual(s.torrents, 2)
        XCTAssertEqual(s.others, 3)
    }
}
