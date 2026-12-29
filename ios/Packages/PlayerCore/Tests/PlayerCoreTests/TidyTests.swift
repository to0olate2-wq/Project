import XCTest
@testable import PlayerCore

final class TidyTests: XCTestCase {
    private func live(_ id: String, _ name: String, group: String = "News", tvgId: String = "") -> Channel {
        Channel(id: id, name: name, group: group, url: "http://x/\(id).ts", tvgId: tvgId)
    }

    func testCleanNamesDropLabelsTagsAndDecoration() {
        XCTAssertEqual(Tidy.cleanName("AR: MBC 1 FHD ᴴᴰ"), "MBC 1")
        XCTAssertEqual(Tidy.cleanName("|UK| BBC One (Backup)"), "BBC One")
        XCTAssertEqual(Tidy.cleanName("beIN SPORTS 1 HD"), "beIN SPORTS 1")
        XCTAssertEqual(Tidy.cleanName("★ MBC Drama ★"), "MBC Drama")
        XCTAssertEqual(Tidy.cleanName("[AE] Al Jazeera 1080p"), "Al Jazeera")
        // Not a provider label: lower-case words stay.
        XCTAssertEqual(Tidy.cleanName("Up: The Movie"), "Up: The Movie")
        // Never empty.
        XCTAssertEqual(Tidy.cleanName("HD"), "HD")
    }

    func testQualityFromTheName() {
        XCTAssertEqual(Tidy.qualityLabel("AR: MBC 1 FHD ᴴᴰ"), "FHD")
        XCTAssertEqual(Tidy.qualityLabel("MBC 1 ᴴᴰ"), "HD")
        XCTAssertEqual(Tidy.qualityLabel("Sky Sports 4K"), "4K")
        XCTAssertEqual(Tidy.qualityLabel("Al Jazeera SD"), "SD")
        XCTAssertNil(Tidy.qualityLabel("Al Jazeera"))
    }

    func testProviderHeadingsStayAsTheyAre() {
        XCTAssertTrue(Tidy.isHeading("#### SKY CINEMA HD/4K ####"))
        XCTAssertTrue(Tidy.isHeading("=========="))
        XCTAssertFalse(Tidy.isHeading("UK: SKY CINEMA ACTION HD"))
        XCTAssertFalse(Tidy.isHeading("★ MBC Drama ★"))
        let list = [live("h1", "#### SKY CINEMA HD/4K ####"), live("a", "UK: SKY CINEMA ACTION HD"),
                    live("h2", "#### SKY CINEMA SD ####"), live("b", "UK: SKY CINEMA ACTION SD")]
        let t = Tidy.apply(list, clean: true, merge: true)
        XCTAssertEqual(t.shown.map(\.name), ["#### SKY CINEMA HD/4K ####", "SKY CINEMA ACTION", "#### SKY CINEMA SD ####"])
    }

    func testOffChangesNothing() {
        let list = [live("a", "AR: MBC 1 FHD"), live("b", "AR: MBC 1 HD")]
        let r = Tidy.apply(list, clean: false, merge: false)
        XCTAssertEqual(r.shown, list)
        XCTAssertTrue(r.versions.isEmpty)
    }

    func testCleanKeepsTheGuideAndLeavesFilmsAlone() {
        let ch = live("a", "AR: MBC 1 FHD")
        let film = Channel(id: "m", name: "AR: Some Film HD", group: "Films", url: "http://x/m.mp4", kind: .movie)
        let r = Tidy.apply([ch, film], clean: true, merge: false)
        XCTAssertEqual(r.shown[0].name, "MBC 1")
        XCTAssertEqual(r.shown[0].tidyQuality, "FHD")
        XCTAssertEqual(r.shown[0].epgKey, ch.epgKey)
        XCTAssertEqual(r.shown[0].id, ch.id)
        XCTAssertEqual(r.shown[1], film)
    }

    func testMergeShowsTheBestVersionOnceInTheFirstPlace() {
        let list = [
            live("hd", "AR: Al Jazeera HD"),
            live("other", "AR: BBC Arabic"),
            live("fhd", "AR: Al Jazeera FHD"),
            live("sd", "AR: Al Jazeera SD"),
            live("backup", "AR: Al Jazeera (Backup)"),
            live("en", "AR: Al Jazeera (English)"),
            live("sport", "AR: Al Jazeera HD", group: "Sports"),
        ]
        let r = Tidy.apply(list, clean: false, merge: true)
        XCTAssertEqual(r.shown.map(\.id), ["fhd", "other", "en", "sport"])
        // Best first, then in the playlist's order within the same quality.
        XCTAssertEqual(r.versions["fhd"]?.map(\.id), ["fhd", "hd", "backup", "sd"])
        XCTAssertEqual(r.all.count, list.count)
        XCTAssertNil(r.versions["en"])
        XCTAssertNil(r.versions["sport"])
    }

    func testCleanAndMergeTogether() {
        let list = [live("hd", "AR: MBC 1 HD"), live("fhd", "AR: MBC 1 FHD ᴴᴰ")]
        let r = Tidy.apply(list, clean: true, merge: true)
        XCTAssertEqual(r.shown.map(\.id), ["fhd"])
        XCTAssertEqual(r.shown[0].name, "MBC 1")
        XCTAssertEqual(r.versions["fhd"]?.map(\.id), ["fhd", "hd"])
        XCTAssertEqual(r.all.first { $0.id == "hd" }?.name, "MBC 1")
    }
}

final class SettingsTests: XCTestCase {
    func testOldOrOddCopiesStillRead() throws {
        let json = #"{"player":"exo","aspect":7,"cleanNames":true,"pin":"1234","themeMode":"sunset","lookFromAndroid":"cinema","bigBuffer":"yes"}"#
        let s = try JSONDecoder().decode(AppSettings.self, from: Data(json.utf8))
        XCTAssertEqual(s.player, "auto")
        XCTAssertEqual(s.aspect, 2)
        XCTAssertTrue(s.cleanNames)
        XCTAssertFalse(s.bigBuffer)
        XCTAssertEqual(s.themeMode, "auto")
        XCTAssertEqual(s.audioLang, "en")
        XCTAssertEqual(try JSONDecoder().decode(AppSettings.self, from: Data("{}".utf8)), AppSettings())
    }

    func testHiddenAndLockedGroups() {
        var s = AppSettings()
        XCTAssertFalse(s.isLocked("Adults", in: "p"))
        s.pin = "1234"
        XCTAssertTrue(s.isLocked("Adults", in: "p") == isAdultGroup("Adults"))
        s.setLocked("UK | Sports", in: "p", true)
        XCTAssertTrue(s.isLocked("UK | Sports", in: "p"))
        XCTAssertFalse(s.isLocked("UK | Sports", in: "q"))
        // Films' "Netflix" goes, the series' stays; gone from every kind that has it, the name is written once, as Android does.
        let all: [(Kind, [String])] = [(.live, ["Radio"]), (.movie, ["Action", "Netflix"]), (.series, ["Netflix"])]
        s.hiddenGroups["p"] = ["Gone for now"]
        s.setHidden([.live: ["Radio"], .movie: ["Netflix"]], all: all, in: "p")
        XCTAssertTrue(s.isHidden("Radio", .live, in: "p"))
        XCTAssertTrue(s.isHidden("Netflix", .movie, in: "p"))
        XCTAssertFalse(s.isHidden("Netflix", .series, in: "p"))
        XCTAssertEqual(s.hidden(.movie, in: "p").intersection(["Action", "Netflix"]), ["Netflix"])
        XCTAssertEqual(s.hiddenGroups["p"]?.last, "Gone for now")
        s.setHidden([.movie: ["Netflix"], .series: ["Netflix"]], all: all, in: "p")
        XCTAssertEqual(s.hiddenGroups["p"], ["Netflix", "Gone for now"])
        s.hiddenGroups["p"] = ["Netflix"]
        s.setHidden([.series: ["Netflix"]], all: all, in: "p")
        XCTAssertFalse(s.isHidden("Netflix", .movie, in: "p"))
        s.setHidden([:], all: all, in: "p")
        XCTAssertNil(s.hiddenGroups["p"])
        s.forget("p")
        XCTAssertNil(s.lockedGroups["p"])
    }

    func testTrackLanguages() {
        XCTAssertTrue(trackMatches("Track 2 - [Arabic]", language: "ar"))
        XCTAssertTrue(trackMatches("ara", language: "ar"))
        XCTAssertTrue(trackMatches("ar-EG", language: "ar"))
        XCTAssertTrue(trackMatches("عربي", language: "ar"))
        XCTAssertTrue(trackMatches("English (AC3)", language: "en"))
        XCTAssertFalse(trackMatches("Track 1 - [English]", language: "ar"))
        XCTAssertFalse(trackMatches("anything", language: ""))
    }
}
