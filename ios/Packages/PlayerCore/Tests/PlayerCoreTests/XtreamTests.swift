import XCTest
@testable import PlayerCore

final class XtreamTests: XCTestCase {
    func testAddresses() {
        XCTAssertEqual(XtreamAPI.normalize(" example.com:8080/ "), "http://example.com:8080")
        XCTAssertEqual(XtreamAPI.normalize("https://h/player_api.php?username=x"), "https://h")
        let parts = XtreamAPI.fromM3uLink("http://h:8080/get.php?username=u&password=p&type=m3u_plus")
        XCTAssertEqual(parts?.server, "http://h:8080")
        XCTAssertEqual(parts?.user, "u")
        XCTAssertEqual(parts?.pass, "p")
        XCTAssertEqual(XtreamAPI.fromM3uLink("http://h/sub/get.php?username=u&password=p")?.server, "http://h/sub")
        XCTAssertNil(XtreamAPI.fromM3uLink("http://h/list.m3u"))
        XCTAssertNil(XtreamAPI.fromM3uLink("http://h/get.php?username=u"))
    }

    func testRequestsAreEncoded() throws {
        let api = XtreamAPI(server: "h", user: "a b", pass: "p+q&")
        XCTAssertEqual(try api.request("get_live_streams").absoluteString,
                       "http://h/player_api.php?username=a%20b&password=p%2Bq%26&action=get_live_streams")
        XCTAssertEqual(api.prefix("live"), "http://h/live/a%20b/p+q&")
        XCTAssertEqual(api.epgUrl, "http://h/xmltv.php?username=a%20b&password=p%2Bq%26")
    }

    func testLiveList() throws {
        let items = XtreamAPI.flatObjects(try fixtureData("live_streams.json"))
        XCTAssertEqual(items.count, 4)
        XCTAssertNil(items[0]["nested"])
        var ids = Set<String>()
        let list = XtreamAPI.liveChannels(items, categories: ["5": "Sports"], prefix: "http://h/live/u/p", ids: &ids)
        XCTAssertEqual(list.map(\.id), ["l101", "l102"])
        XCTAssertEqual(list[0].name, "Channel A")
        XCTAssertEqual(list[0].group, "Sports")
        XCTAssertEqual(list[0].url, "http://h/live/u/p/101.ts")
        XCTAssertEqual(list[0].tvgId, "a.uk")
        XCTAssertEqual(list[0].added, 1_700_000_000)
        XCTAssertEqual(list[0].catchupDays, 7)
        XCTAssertEqual(list[0].catchupType, "xc")
        XCTAssertEqual(list[1].name, "Channel 102")
        XCTAssertEqual(list[1].group, "Uncategorized")
        XCTAssertEqual(list[1].catchupDays, 0)
    }

    func testSeriesEpisodes() throws {
        let root = try JSONSerialization.jsonObject(with: try fixtureData("series_info.json")) as! [String: Any]
        let s = XtreamAPI.parseSeriesInfo(root, prefix: "http://h/series/u/p")
        XCTAssertEqual(s.seasons.map(\.number), [1, 2])
        XCTAssertEqual(s.seasons[0].episodes.map(\.id), ["e7", "e8"])
        XCTAssertEqual(s.seasons[0].episodes[0].name, "Episode 1")
        XCTAssertEqual(s.seasons[0].episodes[0].url, "http://h/series/u/p/7.mp4")
        XCTAssertEqual(s.seasons[1].episodes[0].url, "http://h/series/u/p/9.mkv")
        XCTAssertEqual(s.seasons[1].episodes[0].info, "S2 · E1 · 00:45:00")
        XCTAssertEqual(s.year, "2021")
        XCTAssertEqual(s.rating, "")
        XCTAssertEqual(s.backdrop, "http://b/1.jpg")
    }

    func testLoginAndAccount() async throws {
        let ok = #"{"user_info":{"auth":1,"status":"Active","exp_date":"1800000000","max_connections":"2","active_cons":"1","is_trial":"0"},"server_info":{"timezone":"Europe/London"}}"#
        let api = XtreamAPI(server: "h", user: "u", pass: "p", http: FakeHTTP([("player_api.php", Data(ok.utf8))]))
        try await api.login()
        let a = try await api.account(now: 5)
        XCTAssertEqual(a.expires, 1_800_000_000_000)
        XCTAssertEqual(a.max, 2)
        XCTAssertEqual(a.active, 1)
        XCTAssertFalse(a.allInUse)
        let tz = await api.serverTimezone()
        XCTAssertEqual(tz, "Europe/London")

        let refused = #"{"user_info":{"auth":0}}"#
        let bad = XtreamAPI(server: "h", user: "u", pass: "p", http: FakeHTTP([("player_api.php", Data(refused.utf8))]))
        do {
            try await bad.login()
            XCTFail("a refused login must fail")
        } catch {
            XCTAssertEqual(error as? LoadError, .loginFailed)
        }
    }

    func testWholeLoadKeepsLiveWhenFilmsFail() async throws {
        let live = try fixtureData("live_streams.json")
        let cats = Data(#"[{"category_id":"5","category_name":"Sports"}]"#.utf8)
        let http = FakeHTTP([
            ("action=get_live_categories", cats),
            ("action=get_live_streams", live),
            ("action=get_series", Data("[]".utf8)),
        ])
        let list = try await XtreamAPI(server: "h", user: "u", pass: "p", http: http).loadAll()
        XCTAssertEqual(list.map(\.id), ["l101", "l102"])
    }
}
