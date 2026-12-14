import Foundation
@testable import PlayerCore
import XCTest

/// Backups must open on both apps: the locked file here was made by Android's Backup.kt code (run in Java).
final class BackupTests: XCTestCase {
    let androidLocked = #"""
{"app":"The Player","kind":"backup","v":2,"made":1765600000000,"version":"9.2","device":"Pixel 8","snapshot":{"v":1,"deviceId":"","device":"","playlists":[],"removed":{},"parts":{},"progress":{},"progressGone":{}},"lock":{"kdf":"pbkdf2-sha256","rounds":1000,"salt":"AAECAwQFBgcICQoLDA0ODw==","data":"AAECAwQFBgcICQoL7Unv0YH36YTOfLL8Epw5J/Pj/W3omT44gK55cpJ62ftLCXC4Ba4wqXL5B0QargdDCUpoXxwysWeNTc+A+C+rcH63u1qAelTZW9mV9Fy3ZU5Xflh5efMBWaVMq0FgoQsijJaWv0wFgNKtG1/pGsYFh/eDAU9lB+hN5Ry6fHQWuFD/QWvKMad5Nd6GS8CpTE8dATvRE4FxgAJcFxHlG340DBGpTZLsTML4iaGsRJKS79lSWRsDdWkKmY5IA0oWQA5ldTU5UdJh6nohrC7+czybjQCU3aYpz1MP2R+syvmU3meYQadyZfy2/tKWSK2ejha68kz4Ld0LOEMiSQNgMZj5U16638DCHti8cW33FoxrDvJZqQp5Xecr/iruwYDgHzaOurxd6Fu/GkPCh2o6eEU8hE4d/f49Q5K2ujJLZdkoDcruHpBusvDypmLYPz4ppXSVmQ9pRC0pyoxnjoXg7g4aLiGZUBnTh3hTuTIovwvsOiWvzZLjrrzufxS8vX+SCzeFBG7nvuXES6qHojDc4+fGy+Pc7RCQHsqikRnhu2RJwQNasLi2FovP58YRdHhwBzI6bTkLWp22+x4NzqI4j7uALw=="}}
"""#

    func testKeyMatchesAndroid() {
        let salt = Data(0..<16)
        XCTAssertEqual(Pairing.hex(Backup.pbkdf2("secret1", salt: salt, rounds: 1000)),
                       "6f8926ce4ca5c25a52786dd2e12bc46e17bd289c4e073a8f6d047e7efc748c88")
    }

    func testOpensAndroidsLockedBackup() throws {
        let data = Data(androidLocked.utf8)
        let outside = try Backup.outside(data)
        XCTAssertTrue(Backup.isLocked(outside))
        XCTAssertEqual(outside.device, "Pixel 8")
        XCTAssertThrowsError(try Backup.read(data)) { XCTAssertEqual($0 as? Backup.Problem, .needsPassword) }
        XCTAssertThrowsError(try Backup.read(data, password: "secret2")) { XCTAssertEqual($0 as? Backup.Problem, .wrongPassword) }
        let b = try Backup.read(data, password: "secret1")
        XCTAssertEqual(b.snapshot.playlists.first?.playlist.name, "My IPTV")
        XCTAssertEqual(Backup.summary(b), "1 playlist, 1 favourite")
        let bundle = Backup.bundle(b)
        XCTAssertEqual(bundle.favorites["p1"], ["live:1"])
    }

    func testIPhoneBackupRoundTrip() throws {
        let p = Playlist(id: "a", name: "Home", type: .xtream, url: "http://h", username: "u", password: "Qz7-secret-word")
        let f = Playlist(id: "f", name: "File", type: .m3uFile, url: "imports/f.m3u")
        var w = Watching()
        w.favorites["a"] = ["live:1", "live:2"]
        w.recents["a"] = ["live:2"]
        w.saveProgress("a|movie:9", pos: 60_000, dur: 600_000, now: 1000)
        var s = AppSettings()
        s.hiddenGroups["a"] = ["Adults"]
        let data = try Backup.make(playlists: [p, f], watching: w, settings: s, device: "iPhone", version: "0.1",
                                   now: 2000, password: "longpass", rounds: 1000)
        // Locked: the password can't be read in it (a long, unlikely word, so random bytes never match it).
        XCTAssertFalse(String(decoding: data, as: UTF8.self).contains("Qz7-secret-word"))
        let b = try Backup.read(data, password: "longpass")
        XCTAssertEqual(b.snapshot.playlists.map(\.playlist.url), ["http://h", ""])
        XCTAssertEqual(Backup.bundle(b).favorites["a"], ["live:1", "live:2"])
        XCTAssertEqual(Backup.bundle(b).hiddenGroups["a"], ["Adults"])
        XCTAssertEqual(Backup.ids(b, "recents")["a"], ["live:2"])
        XCTAssertEqual(b.snapshot.progress["a|movie:9"]?.pos, 60_000)

        // Not locked: readable as it is, with the parts Android expects.
        let open = try Backup.make(playlists: [p], watching: w, settings: s, device: "iPhone", version: "0.1", now: 2000)
        let o = try JSONSerialization.jsonObject(with: open) as! [String: Any]
        XCTAssertEqual(o["app"] as? String, "The Player")
        XCTAssertEqual(o["kind"] as? String, "backup")
        let parts = (o["snapshot"] as! [String: Any])["parts"] as! [String: Any]
        XCTAssertNotNil(parts["fav|a"])
    }

    func testAddonLinksTravel() throws {
        let p = Playlist(id: "a", name: "Home", type: .xtream, url: "http://h", username: "u", password: "pw")
        var s = AppSettings()
        s.addons = ["https://v3-cinemeta.strem.io", "https://addon.example.com/abc"]
        let b = try Backup.read(try Backup.make(playlists: [p], watching: Watching(), settings: s, device: "iPhone", version: "0.1", now: 5))
        XCTAssertEqual(Backup.addons(b), s.addons)
        // As Android may write them: pasted links, once each.
        var android = b
        android.snapshot.parts["set|addons"] = SyncPart(at: 5, json: .array([.string("stremio://x.example.com/manifest.json"), .string("https://x.example.com/"), .int(3)]))
        XCTAssertEqual(Backup.addons(android), ["https://x.example.com"])
        // None added: no part at all.
        let none = try Backup.read(try Backup.make(playlists: [p], watching: Watching(), settings: AppSettings(), device: "iPhone", version: "0.1", now: 5))
        XCTAssertNil(none.snapshot.parts["set|addons"])
    }

    func testProfilesTravel() throws {
        let p = Playlist(id: "a", name: "Home", type: .xtream, url: "http://h", username: "u", password: "pw")
        var w = Watching()
        w.favorites["a@k1"] = ["live:5"]
        w.saveProgress("a@k1|movie:3", pos: 90_000, dur: 600_000, now: 1000)
        w.favorites["zzz@k1"] = ["live:9"] // a playlist that's gone
        var s = AppSettings()
        s.profilesOn = true
        s.mainProfileName = "Ahmed"
        s.profiles = [Profile(id: "k1", name: "Sara", color: -16_711_936)]
        let b = try Backup.read(try Backup.make(playlists: [p], watching: w, settings: s, device: "iPhone", version: "0.1", now: 5))
        XCTAssertEqual(Backup.profiles(b), s.profiles)
        XCTAssertEqual(Backup.ids(b, "fav")["a@k1"], ["live:5"])
        XCTAssertNil(Backup.ids(b, "fav")["zzz@k1"])
        XCTAssertEqual(b.snapshot.progress["a@k1|movie:3"]?.pos, 90_000)
        XCTAssertEqual(Backup.setting(b, "mainProfileName"), .string("Ahmed"))
        // Whole numbers stay whole in the file (Android reads the colour as a number with no point).
        let text = String(decoding: try Backup.make(playlists: [p], watching: w, settings: s, device: "iPhone", version: "0.1", now: 5), as: UTF8.self)
        XCTAssertTrue(text.contains("-16711936"))
        XCTAssertFalse(text.contains("-16711936.0"))
    }

    func testForgetKeepsOtherPlaylists() {
        var w = Watching()
        w.favorites["a"] = ["1"]; w.favorites["a@k"] = ["2"]; w.favorites["ab"] = ["3"]
        w.saveProgress("a@k|m", pos: 5000, dur: 100_000)
        w.forget("a@k")
        XCTAssertEqual(w.favorites.keys.sorted(), ["a", "ab"])
        XCTAssertNil(w.progress["a@k|m"])
        w.forget("a")
        XCTAssertEqual(w.favorites.keys.sorted(), ["ab"])
    }

    func testNotABackup() {
        XCTAssertThrowsError(try Backup.read(Data("{}".utf8))) { XCTAssertEqual($0 as? Backup.Problem, .notABackup) }
        XCTAssertThrowsError(try Backup.read(Data(#"{"app":"The Player","kind":"backup","v":3}"#.utf8))) { XCTAssertEqual($0 as? Backup.Problem, .newer) }
    }

    func testProgressMergeKeepsTheNewer() {
        var w = Watching()
        w.saveProgress("a|m1", pos: 10_000, dur: 100_000, now: 500)
        w.mergeProgress([
            "a|m1": Watch(pos: 50_000, dur: 100_000, at: 400),
            "a|m2": Watch(pos: 20_000, dur: 100_000, at: 450),
        ])
        XCTAssertEqual(w.progress["a|m1"]?.pos, 10_000)
        XCTAssertEqual(w.progress["a|m2"]?.pos, 20_000)
        w.mergeRecents("a", ["x", "y"])
        w.mergeRecents("a", ["y", "z"])
        XCTAssertEqual(w.recents["a"], ["x", "y", "z"])
    }

    func testFileName() {
        XCTAssertTrue(Backup.fileName(1_765_600_000_000).hasPrefix("ThePlayer-backup-2025-12-1"))
    }

    func testForgetProfileKeepsOthers() {
        var w = Watching()
        w.favorites = ["a": ["1"], "a@p1": ["2"], "b@p1": ["3"], "a@p2": ["4"]]
        w.recents = ["a@p1": ["2"], "a": ["1"]]
        w.forgetProfile("p1")
        XCTAssertEqual(Set(w.favorites.keys), ["a", "a@p2"])
        XCTAssertEqual(Set(w.recents.keys), ["a"])
        w.forgetProfile("")
        XCTAssertEqual(Set(w.favorites.keys), ["a", "a@p2"])
    }
}
