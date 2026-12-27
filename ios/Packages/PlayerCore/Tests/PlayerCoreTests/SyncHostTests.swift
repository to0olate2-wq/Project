import XCTest
@testable import PlayerCore

/// The sharing side against this app's own asking side, as two iPhones do it.
final class SyncHostTests: XCTestCase {
    private struct Direct: SyncTransport {
        let host: SyncHost
        func send(_ r: URLRequest) async throws -> (Data, Int) {
            var asked = HTTPAsked()
            var raw = Data("\(r.httpMethod ?? "GET") \(r.url!.path)?x=1 HTTP/1.1\r\n".utf8)
            for (k, v) in r.allHTTPHeaderFields ?? [:] { raw.append(Data("\(k): \(v)\r\n".utf8)) }
            let body = r.httpBody ?? Data()
            raw.append(Data("Content-Length: \(body.count)\r\n\r\n".utf8))
            raw.append(body)
            // In pieces, as a network gives it.
            var state = HTTPAsked.State.more
            var at = 0
            while state == .more && at < raw.count {
                let n = min(700, raw.count - at)
                state = asked.feed(raw.subdata(in: at ..< at + n), max: SyncHost.maxBody)
                at += n
            }
            XCTAssertEqual(state, .whole)
            let a = await host.answer(asked.method, asked.path, headers: asked.headers, body: asked.body)
            return (a.2, a.0)
        }
    }

    private actor Got { var bundle: SyncBundle?; var linked = ""; func set(_ b: SyncBundle) { bundle = b }; func link(_ s: String) { linked = s } }

    private func host(_ got: Got, clock: @escaping @Sendable () -> Int64 = { 1_000 }) -> SyncHost {
        SyncHost(name: "Ahmed's iPhone", code: "123456", clock: clock, doing: .init(
            give: { SyncBundle(device: "Ahmed's iPhone", playlists: [SyncPlaylist(playlist: Playlist(id: "a", name: "Home", type: .xtream, url: "http://x"))],
                               favorites: ["a": ["l1"]]) },
            take: { await got.set($0); return "1 playlist added" },
            link: { await got.link($0 + "/" + $1); return ("KEY", "host-id") }))
    }

    func testCopiesAndLinks() async throws {
        let got = Got(), h = host(got)
        let c = try await SyncClient.connect("10.0.0.2", code: "123456", transport: Direct(host: h))
        XCTAssertEqual(c.device, "Ahmed's iPhone")
        let b = try await SyncClient.fetch(c)
        XCTAssertEqual(b.playlists.map(\.playlist.name), ["Home"])
        XCTAssertEqual(b.favorites, ["a": ["l1"]])
        let words = try await SyncClient.send(c, SyncBundle(device: "Two", hiddenGroups: ["a": ["G"]]))
        XCTAssertEqual(words, "1 playlist added")
        let sent = await got.bundle
        XCTAssertEqual(sent?.hiddenGroups, ["a": ["G"]])
        let l = try await SyncClient.link(c, id: "me", name: "Second iPhone")
        XCTAssertEqual(l.key, "KEY"); XCTAssertEqual(l.device, "host-id")
        let linked = await got.linked
        XCTAssertEqual(linked, "me/Second iPhone")
    }

    func testWrongCodesEndIt() async throws {
        let h = host(Got())
        for _ in 0 ..< SyncHost.maxTries {
            do { _ = try await SyncClient.connect("10.0.0.2", code: "000000", transport: Direct(host: h)); XCTFail("let in") } catch is Pairing.WrongCode {}
        }
        do { _ = try await SyncClient.connect("10.0.0.2", code: "123456", transport: Direct(host: h)); XCTFail("still open") } catch let e as SyncError {
            XCTAssertTrue(e.message.contains("Too many"))
        }
    }

    func testAMessageCountsOnce() async throws {
        let h = host(Got()), t = Direct(host: h)
        let start = Pairing.start("123456")
        let a = await h.answer("POST", "/api/pair", headers: [:], body: try JSONSerialization.data(withJSONObject: ["t": start.message]))
        let o = try XCTUnwrap(JSONSerialization.jsonObject(with: a.2) as? [String: String])
        let keys = try start.finish(o["s"]!, proof: o["proof"]!), id = o["session"]!
        func ask(_ proof: String) throws -> Data {
            try keys.seal(JSONSerialization.data(withJSONObject: ["op": "get", "proof": proof]), label: Pairing.requestLabel(id, 1))
        }
        // Without the proof nothing is given.
        let head = ["x-session": id, "x-n": "1"]
        let none = await h.answer("POST", "/api/sealed", headers: head, body: try ask("00"))
        XCTAssertEqual(none.0, 403)
        let again = await h.answer("POST", "/api/sealed", headers: head, body: try ask(keys.clientProofHex))
        XCTAssertEqual(again.0, 403)
        _ = t
    }

    func testRequestsThatAreWrong() {
        var a = HTTPAsked()
        XCTAssertEqual(a.feed(Data("POST /x HTTP/1.1\r\nContent-Length: 99\r\n\r\n".utf8), max: 10), .tooBig)
        a = HTTPAsked()
        XCTAssertEqual(a.feed(Data("nonsense\r\n\r\n".utf8), max: 10), .bad)
        a = HTTPAsked()
        XCTAssertEqual(a.feed(Data("GET /a?b=1 HTTP/1.1\r\n\r\n".utf8), max: 10), .whole)
        XCTAssertEqual(a.path, "/a")
    }
}
