import Foundation
@testable import PlayerCore
import XCTest

/// Plays an Android device's sharing page: the same answers SyncServer.kt gives.
final class FakeDevice: SyncTransport, @unchecked Sendable {
    let code: String
    let bundleJSON: String
    let lock = NSLock()
    var keys: Pairing.Keys?
    var received: SyncBundle?
    var pairing = 2

    init(code: String, bundleJSON: String) { self.code = code; self.bundleJSON = bundleJSON }

    func send(_ request: URLRequest) async throws -> (Data, Int) { try handle(request) }

    func handle(_ request: URLRequest) throws -> (Data, Int) {
        lock.lock(); defer { lock.unlock() }
        let path = request.url!.path
        func json(_ o: [String: Any], _ status: Int = 200) -> (Data, Int) { ((try? JSONSerialization.data(withJSONObject: o)) ?? Data(), status) }
        switch path {
        case "/api/info":
            return json(["device": "Living room TV", "pairing": pairing])
        case "/api/pair":
            let o = try JSONSerialization.jsonObject(with: request.httpBody!) as! [String: Any]
            let a = try Pairing.answer(code, o["t"] as! String)
            keys = a.keys
            return json(["session": "s1", "s": a.message, "proof": a.proof])
        case "/api/sealed":
            guard let keys, request.value(forHTTPHeaderField: "X-Session") == "s1",
                  let n = Int64(request.value(forHTTPHeaderField: "X-N") ?? "") else { return json(["error": "No session"], 403) }
            let plain = try keys.open(request.httpBody!, label: Pairing.requestLabel("s1", n))
            let ask = try JSONSerialization.jsonObject(with: plain) as! [String: String]
            if n == 1 && !Pairing.clientProofOk(keys, ask["proof"] ?? "") { return json(["error": "Wrong code"], 403) }
            var answer: [String: Any] = [:]
            switch ask["op"] {
            case "get": answer["bundle"] = bundleJSON
            case "send":
                received = try JSONDecoder().decode(SyncBundle.self, from: Data(ask["bundle"]!.utf8))
                answer["message"] = "1 playlist added"
            default: answer["error"] = "Unknown"
            }
            let out = try keys.seal(try JSONSerialization.data(withJSONObject: answer), label: Pairing.answerLabel("s1", n))
            return (out, 200)
        default:
            return json(["error": "Not found"], 404)
        }
    }
}

final class SyncTests: XCTestCase {
    /// What Android 9.x sends (kotlinx JSON with defaults written out, plus a field this app doesn't know).
    let androidBundle = """
    {"format":1,"app":"The Player","from":"Living room TV","createdAt":1765600000000,"playlists":[
     {"playlist":{"id":"p1","name":"My IPTV","type":"XTREAM","url":"http://line.example.com:8080","username":"ahmed","password":"pw",
      "epgUrl":"","userAgent":"","extraEpg":[],"epgShiftMinutes":0,"epgSourceShift":{},"sources":[],"mac":""},"m3u":null},
     {"playlist":{"id":"p2","name":"From a file","type":"M3U_FILE","url":"/data/user/0/app.falak.player/files/a.m3u"},"m3u":"#EXTM3U\\n#EXTINF:-1,One\\nhttp://x/1\\n"},
     {"playlist":{"id":"p3","name":"Lost file","type":"M3U_FILE","url":"/x.m3u"}}],
     "favorites":{"p1":["live:1","live:2"]},"favLists":{"p1":[{"id":"l1","name":"Kids","ids":["live:9"]}]},
     "hiddenGroups":{"p1":["Adults"]},"guideOverrides":{},"newerField":true}
    """

    func testAddresses() {
        XCTAssertEqual(SyncClient.base("192.168.1.20"), "http://192.168.1.20:8765")
        XCTAssertEqual(SyncClient.base(" http://192.168.1.20:9000/ "), "http://192.168.1.20:9000")
        XCTAssertEqual(SyncClient.base("[fe80::1]"), "http://[fe80::1]:8765")
    }

    func testCopyFromAndroid() async throws {
        let device = FakeDevice(code: "123456", bundleJSON: androidBundle)
        let c = try await SyncClient.connect("10.0.0.5", code: "123456", transport: device)
        XCTAssertEqual(c.device, "Living room TV")
        let bundle = try await SyncClient.fetch(c)
        XCTAssertEqual(bundle.playlists.count, 3)
        XCTAssertEqual(bundle.playlists[0].playlist.username, "ahmed")
        XCTAssertEqual(bundle.favLists["p1"]?.first?.name, "Kids")
        XCTAssertEqual(bundle.summary, "3 playlists, 2 favourites")

        // A second sealed call in the same session.
        let ours = SyncBundle(device: "iPhone", playlists: [SyncPlaylist(playlist: Playlist(id: "q", name: "Q", type: .m3uURL, url: "http://q/list.m3u"))])
        let said = try await SyncClient.send(c, ours)
        XCTAssertEqual(said, "1 playlist added")
        XCTAssertEqual(device.received?.playlists.first?.playlist.url, "http://q/list.m3u")
        XCTAssertEqual(device.received?.from, "iPhone")
    }

    func testWrongCode() async {
        let device = FakeDevice(code: "123456", bundleJSON: androidBundle)
        do {
            _ = try await SyncClient.connect("10.0.0.5", code: "654321", transport: device)
            XCTFail("connected with the wrong code")
        } catch {
            XCTAssertTrue(error is Pairing.WrongCode)
        }
    }

    func testOlderAndroidIsAskedToUpdate() async {
        let device = FakeDevice(code: "123456", bundleJSON: androidBundle)
        device.pairing = 1
        do {
            _ = try await SyncClient.connect("10.0.0.5", code: "123456", transport: device)
            XCTFail("connected to an old device")
        } catch {
            XCTAssertEqual(error.localizedDescription, SyncClient.oldDevice("Living room TV"))
        }
    }

    func testMergeFollowsAndroidRules() throws {
        let bundle = try JSONDecoder().decode(SyncBundle.self, from: Data(androidBundle.utf8))
        // Already here under another id: same server and login.
        let mine = Playlist(id: "mine", name: "Old name", type: .xtream, url: "http://LINE.example.com:8080/", username: "ahmed", password: "old")
        let plan = BundleMerge.plan(bundle, into: [mine], favorites: ["mine": ["live:2", "live:3"]],
                                    hiddenGroups: [:], fileURL: { "imports/\($0).m3u" })
        XCTAssertEqual(plan.result, ImportResult(added: 1, updated: 1, unchanged: 0))
        XCTAssertEqual(plan.result.describe, "1 playlist added, 1 updated")
        XCTAssertEqual(plan.playlists.map(\.id), ["mine", "p2"])
        XCTAssertEqual(plan.playlists[0].password, "pw")
        XCTAssertEqual(plan.playlists[0].name, "My IPTV")
        XCTAssertEqual(plan.playlists[1].url, "imports/p2.m3u")
        XCTAssertEqual(plan.files["p2"], "#EXTM3U\n#EXTINF:-1,One\nhttp://x/1\n")
        XCTAssertEqual(plan.favorites["mine"], ["live:2", "live:3", "live:1"])
        XCTAssertEqual(plan.hiddenGroups["mine"], ["Adults"])

        // The same again changes nothing.
        let again = BundleMerge.plan(bundle, into: [plan.playlists[0], plan.playlists[1]], favorites: plan.favorites,
                                     hiddenGroups: plan.hiddenGroups, fileURL: { "imports/\($0).m3u" })
        XCTAssertEqual(again.result.describe, "Already up to date")
    }
}
