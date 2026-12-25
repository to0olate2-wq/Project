import XCTest
@testable import PlayerCore

final class ChannelPackTests: XCTestCase {
    private let list: [Channel] = [
        Channel(id: "l1", name: "UK: SKY CINEMA ACTION FHD", group: "UK| SKY CINEMA", url: "http://h/live/u/p/1.ts", logo: "http://h/1.png",
                tvgId: "SkyAction.uk", userAgent: "TV", referrer: "http://r/", catchupDays: 3, catchupType: "xc"),
        Channel(id: "l2", name: "UK: SKY CINEMA ACTION 4K", group: "UK| SKY CINEMA", url: "http://h/live/u/p/2.ts"),
        Channel(id: "l3", name: "#### مصر ####", group: "AR| مصر", url: "http://h/live/u/p/3.ts", catchupSource: "?a={utc}"),
        Channel(id: "m1", name: "Dune (2021)", group: "Films", url: "http://h/movie/u/p/1.mkv", kind: .movie, info: "x", added: 1_700_000_000, rating: "8.1"),
        Channel(id: "s1", name: "Dark", group: "Series", url: "", kind: .series, seriesId: "9", added: -5),
    ]

    func testAPackReadsBackAsItWasSaved() throws {
        let made = PreparedList.make(list, clean: true, merge: true)
        let pack = ChannelPack(channels: made.raw, epgUrl: "http://h/x.xml", serverTz: "Asia/Dubai", savedAt: 1_766_000_000_000,
                               extra: Data([1, 2, 3]), plan: made.plan, clean: true, merge: true)
        let back = try XCTUnwrap(ChannelPack.decode(pack.encoded()))
        XCTAssertEqual(back.channels, made.raw)
        XCTAssertEqual(back.plan, made.plan)
        XCTAssertEqual(back.extra, Data([1, 2, 3]))
        XCTAssertEqual(back.savedAt, 1_766_000_000_000)
        XCTAssertEqual(back.serverTz, "Asia/Dubai")
        XCTAssertTrue(back.clean && back.merge)
        // The lists made from the saved plan are the ones made afresh.
        let again = PreparedList.make(back.channels, plan: back.plan, clean: true, merge: true)
        XCTAssertEqual(again.shown, made.shown)
        XCTAssertEqual(again.versions, made.versions)
        XCTAssertEqual(again.byGroup, made.byGroup)
    }

    func testTheListsAreAsTidyMakesThem() {
        let made = PreparedList.make(list, clean: true, merge: true)
        XCTAssertEqual(made.shown.map(\.id), ["l2", "l3", "m1", "s1"])
        XCTAssertEqual(made.shown[0].name, "SKY CINEMA ACTION")
        XCTAssertEqual(made.shown[0].tidyQuality, "4K")
        XCTAssertEqual(made.versions["l2"]?.map(\.id), ["l2", "l1"])
        XCTAssertEqual(made.byId["l1"]?.guideKey, "skyaction.uk")
        XCTAssertEqual(made.byGroup["LIVE|UK| SKY CINEMA"]?.map(\.id), ["l2"])
    }

    func testADamagedOrCutFileIsNil() {
        let good = ChannelPack(channels: list, epgUrl: "", serverTz: "", savedAt: 1).encoded()
        XCTAssertNotNil(ChannelPack.decode(good))
        XCTAssertNil(ChannelPack.decode(Data()))
        XCTAssertNil(ChannelPack.decode(Data("{\"channels\":[]}".utf8)))
        for cut in stride(from: 0, to: good.count - 1, by: 3) { XCTAssertNil(ChannelPack.decode(good.prefix(cut)), "cut at \(cut)") }
        // Any one byte wrong never crashes (it may read as another list).
        for i in good.indices { var bad = good; bad[i] ^= 0xFF; _ = ChannelPack.decode(bad) }
    }

    func testACopyChangedLeavesTheFirstAlone() {
        let a = list[0]
        var b = a
        b.name = "Other"
        XCTAssertEqual(a.name, "UK: SKY CINEMA ACTION FHD")
        XCTAssertEqual(b.name, "Other")
        XCTAssertNotEqual(a, b)
        XCTAssertEqual(a, list[0])
    }

    /// Prints how long a provider's size of list takes, the old way (JSON) and now.
    func testABigListIsQuickToOpen() throws {
        var big: [Channel] = []
        for i in 0..<30_000 {
            big.append(Channel(id: "l\(i)", name: "UK: Channel \(i % 9_000) \(["HD", "FHD", "4K", "SD"][i % 4])", group: "UK| Group \(i / 60)",
                               url: "http://host.example:8080/live/user/pass/\(i).ts", logo: "http://host.example/logos/\(i).png"))
        }
        for i in 0..<90_000 {
            big.append(Channel(id: "m\(i)", name: "EN - Film \(i) (20\(10 + i % 15))", group: "Films \(i / 400)",
                               url: "http://host.example:8080/movie/user/pass/\(i).mkv", logo: "http://host.example/posters/\(i).jpg",
                               kind: .movie, added: Int64(1_600_000_000 + i), rating: "7.\(i % 10)"))
        }
        func ms(_ label: String, _ work: () throws -> Void) rethrows -> Int {
            let t0 = Date(); try work()
            let ms = Int(Date().timeIntervalSince(t0) * 1000)
            print("BIG LIST \(label): \(ms) ms")
            return ms
        }
        let json = try JSONEncoder().encode(big)
        _ = try ms("JSON read (as before)") { XCTAssertEqual(try JSONDecoder().decode([Channel].self, from: json).count, big.count) }
        var made: PreparedList?
        _ = ms("lists made afresh, names read") { made = PreparedList.make(big, clean: true, merge: true) }
        let m = try XCTUnwrap(made)
        let data = ChannelPack(channels: m.raw, epgUrl: "", serverTz: "", savedAt: 1, plan: m.plan, clean: true, merge: true).encoded()
        print("BIG LIST size: JSON \(json.count / 1_000_000) MB, now \(data.count / 1_000_000) MB")
        var back: ChannelPack?
        _ = ms("saved copy read") { back = ChannelPack.decode(data) }
        let b = try XCTUnwrap(back)
        _ = ms("lists made from the saved plan") { XCTAssertEqual(PreparedList.make(b.channels, plan: b.plan, clean: true, merge: true).shown.count, m.shown.count) }
    }
}
