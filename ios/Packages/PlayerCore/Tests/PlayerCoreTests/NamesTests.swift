import XCTest
@testable import PlayerCore

final class NamesTests: XCTestCase {
    func testNamesLoseTheirTags() {
        XCTAssertEqual(normName("AR: MBC 1 HD"), "mbc1")
        XCTAssertEqual(normName("[AE] MBC1 (Backup)"), "mbc1")
        XCTAssertEqual(normName("mbc1"), "mbc1")
        XCTAssertEqual(normName("VIP | UK | BBC One"), "bbcone")
        XCTAssertEqual(normName("Télé Québec FHD"), "telequebec")
        XCTAssertEqual(normName("Sky Sports ᴴᴰ"), "skysports")
        XCTAssertEqual(normName("Tom & Jerry"), "tomandjerry")
        XCTAssertEqual(looseName("Al Jazeera Channel"), "aljazeera")
    }

    func testCountries() {
        XCTAssertEqual(countryOf(name: "FR: beIN Sports 1", group: ""), "fr")
        XCTAssertEqual(countryOf(name: "beIN Sports 1", group: "AR | Sports"), "ar")
        XCTAssertEqual(countryOf(name: "beIN", group: "ARABIC channels"), "ar")
        XCTAssertEqual(countryOf(name: "VIP | UK | BBC One", group: ""), "uk")
        XCTAssertEqual(countryOf(name: "GB: BBC", group: ""), "uk")
        XCTAssertNil(countryOf(name: "BBC One", group: "General"))
        XCTAssertEqual(guideCountry("MBC1.ae"), "ae")
        XCTAssertEqual(guideCountry("bbc.one.uk"), "uk")
        XCTAssertNil(guideCountry("bbcone"))
        XCTAssertNil(guideCountry("x.com.something"))
        XCTAssertEqual(countryAgreement("ae", "sa"), 2)
        XCTAssertEqual(countryAgreement("fr", "ar"), 0)
        XCTAssertEqual(countryAgreement(nil, "ar"), 1)
    }

    func testIdsMatchAndroid() {
        // Worked out with Android's formula (64-bit FNV-1a over UTF-16, base 36).
        XCTAssertEqual(stableId(""), "33niihzj4ux45")
        XCTAssertEqual(stableId("a"), "2o0ongoiv4rrg")
        XCTAssertEqual(stableId("BBC One|http://x/1.ts"), "2c1q1geosu7t1")
        XCTAssertEqual(stableId("قناة|http://x/ar.ts"), "2wzx7myjspyr2")
    }

    func testUniqueIds() {
        let a = Channel(id: "x", name: "A", group: "", url: "1")
        let list = ensureUniqueIds([a, a, a, Channel(id: "x_2", name: "B", group: "", url: "2")])
        XCTAssertEqual(list.map(\.id), ["x", "x_2", "x_3", "x_2_2"])
    }

    func testQualityAndDelays() {
        func ch(_ n: String) -> Channel { Channel(id: n, name: n, group: "", url: "") }
        XCTAssertEqual(qualityRank(ch("BBC 4K")), 4)
        XCTAssertEqual(qualityRank(ch("BBC FHD")), 3)
        XCTAssertEqual(qualityRank(ch("BBC SD")), 1)
        XCTAssertEqual(qualityRank(ch("BBC")), 2)
        XCTAssertEqual(GuideMatcher.delayed("BBC One +1")?.base, "bbcone")
        XCTAssertEqual(GuideMatcher.delayed("BBC One +1")?.hours, 1)
        XCTAssertNil(GuideMatcher.delayed("Fox+"))
        XCTAssertNil(GuideMatcher.delayed("MBC 2"))
    }

    func testMaskHost() {
        XCTAssertEqual(maskHost("http://tv.example.com:8080/x"), "tv•••.com")
        XCTAssertEqual(maskHost("10.0.0.1"), "10•••")
        XCTAssertEqual(maskHost(""), "•••")
    }

    func testGuideKey() {
        XCTAssertEqual(Channel(id: "1", name: "x", group: "", url: "", tvgId: "BBCOne.uk").epgKey, "bbcone.uk")
        XCTAssertEqual(Channel(id: "1", name: "FR: beIN Sports 1 HD", group: "", url: "").epgKey, "name:fr:beinsports1")
    }
}
