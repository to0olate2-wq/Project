import Foundation

/// The side that shows the 6-digit code: this iPhone's playlists for another device, as Android's sharing page gives
/// them (`SyncServer`: /api/info, /api/pair, /api/sealed; not its web page). The code never travels; twenty tries that
/// don't prove it end the sharing.
public actor SyncHost {
    /// What a proven device asked for, done by the app.
    public struct Doing: Sendable {
        /// Everything here.
        public var give: @Sendable () async -> SyncBundle
        /// Takes in what was sent; the words for what it did.
        public var take: @Sendable (SyncBundle) async -> String
        /// (id, name) wants to be kept in step: the linked devices' key and this one's id.
        public var link: @Sendable (String, String) async -> (key: String, id: String)

        public init(give: @escaping @Sendable () async -> SyncBundle, take: @escaping @Sendable (SyncBundle) async -> String,
                    link: @escaping @Sendable (String, String) async -> (key: String, id: String)) {
            self.give = give; self.take = take; self.link = link
        }
    }

    private struct Session {
        let keys: Pairing.Keys
        let at: Int64
        var proven = false
        var last: Int64 = 0
    }

    public nonisolated let code: String
    public nonisolated let name: String
    private let doing: Doing
    private var sessions: [String: Session] = [:]
    private var tries = 0
    private let clock: @Sendable () -> Int64

    static let maxTries = 20, maxSessions = 32, sessionMs: Int64 = 5 * 60_000
    /// The longest message taken (a playlist file can come along).
    public static let maxBody = 40 << 20
    private static let tooMany = "Too many wrong codes. Stop sharing there and start it again for a new code."

    public init(name: String, code: String = SyncHost.newCode(), clock: @escaping @Sendable () -> Int64 = { nowMs() }, doing: Doing) {
        self.name = name; self.code = code; self.clock = clock; self.doing = doing
    }

    public static func newCode() -> String { String(format: "%06d", Int.random(in: 0 ..< 1_000_000)) }

    /// One request's answer: its status, kind and body.
    public func answer(_ method: String, _ path: String, headers: [String: String], body: Data) async -> (Int, String, Data) {
        switch (method, path) {
        case ("GET", "/api/info"):
            return json(200, ["app": "The Player", "device": name, "pairing": Pairing.version])
        case ("POST", "/api/pair"): return pair(body)
        case ("POST", "/api/sealed"): return await sealed(headers, body)
        case ("GET", "/"), ("GET", "/index.html"):
            return (200, "text/plain; charset=utf-8", Data("The Player on this iPhone is sharing. Use The Player on your other device: Your devices.".utf8))
        default: return no(404, "Not found")
        }
    }

    private func json(_ status: Int, _ o: [String: Any]) -> (Int, String, Data) {
        (status, "application/json; charset=utf-8", (try? JSONSerialization.data(withJSONObject: o)) ?? Data("{}".utf8))
    }

    private func no(_ status: Int, _ words: String) -> (Int, String, Data) { json(status, ["error": words]) }

    private func pair(_ body: Data) -> (Int, String, Data) {
        guard tries < Self.maxTries else { return no(429, Self.tooMany) }
        guard let o = try? JSONSerialization.jsonObject(with: body) as? [String: Any], let theirs = o["t"] as? String,
              let a = try? Pairing.answer(code, theirs) else { return no(400, "Bad request") }
        // Every try counts until it proves the code.
        tries += 1
        let now = clock()
        sessions = sessions.filter { now - $0.value.at <= Self.sessionMs }
        guard sessions.count < Self.maxSessions else { return no(429, Self.tooMany) }
        let id = Pairing.hex(Data((0 ..< 16).map { _ in UInt8.random(in: 0 ... 255) }))
        sessions[id] = Session(keys: a.keys, at: now)
        return json(200, ["session": id, "s": a.message, "proof": a.proof])
    }

    private func sealed(_ headers: [String: String], _ body: Data) async -> (Int, String, Data) {
        let id = headers["x-session"] ?? ""
        guard var s = sessions[id], clock() - s.at <= Self.sessionMs else { return no(403, "That took too long. Try again.") }
        guard let n = Int64(headers["x-n"] ?? "") else { return no(400, "Bad request") }
        guard let plain = try? s.keys.open(body, label: Pairing.requestLabel(id, n)),
              let o = try? JSONSerialization.jsonObject(with: plain) as? [String: Any] else { return no(403, "Wrong code") }
        // Each message once, in order: one seen on the way can't be sent again.
        guard n > s.last else { return no(403, "Wrong code") }
        s.last = n
        if !s.proven {
            guard Pairing.clientProofOk(s.keys, o["proof"] as? String ?? "") else { sessions[id] = s; return no(403, "Wrong code") }
            s.proven = true
            tries -= 1
        }
        sessions[id] = s
        let out: [String: Any]
        switch o["op"] as? String {
        case "link":
            let given = (o["device"] as? String ?? "").trimmingCharacters(in: .whitespaces)
            let l = await doing.link(o["deviceId"] as? String ?? "", given.isEmpty ? "Another device" : given)
            out = ["key": l.key, "deviceId": l.id, "device": name]
        case "get":
            let b = await doing.give()
            guard let d = try? JSONEncoder().encode(b) else { return no(500, "Something went wrong here") }
            out = ["bundle": String(decoding: d, as: UTF8.self)]
        case "send":
            if let t = o["bundle"] as? String, let b = try? JSONDecoder().decode(SyncBundle.self, from: Data(t.utf8)) {
                out = ["message": await doing.take(b)]
            } else {
                out = ["error": "That isn't a backup from The Player"]
            }
        default: out = ["error": "Update The Player on this device"]
        }
        guard let d = try? JSONSerialization.data(withJSONObject: out),
              let closed = try? s.keys.seal(d, label: Pairing.answerLabel(id, n)) else { return no(500, "Something went wrong here") }
        return (200, "application/octet-stream", closed)
    }
}

/// One HTTP request as it comes in, piece by piece.
public struct HTTPAsked: Sendable {
    public private(set) var method = "", path = ""
    public private(set) var headers: [String: String] = [:]
    public private(set) var body = Data()
    private var raw = Data()
    private var length = -1

    public enum State: Equatable, Sendable { case more, whole, bad, tooBig }

    public init() {}

    /// Takes the next piece.
    public mutating func feed(_ d: Data, max: Int) -> State {
        if length >= 0 {
            body.append(d)
        } else {
            raw.append(d)
            guard let end = raw.range(of: Data("\r\n\r\n".utf8)) else { return raw.count > 32_768 ? .bad : .more }
            let lines = String(decoding: raw[raw.startIndex ..< end.lowerBound], as: UTF8.self).components(separatedBy: "\r\n")
            let first = (lines.first ?? "").split(separator: " ").map(String.init)
            guard first.count >= 2 else { return .bad }
            method = first[0].uppercased()
            path = String(first[1].split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)[0])
            for l in lines.dropFirst() {
                guard let i = l.firstIndex(of: ":") else { continue }
                headers[l[..<i].trimmingCharacters(in: .whitespaces).lowercased()] = l[l.index(after: i)...].trimmingCharacters(in: .whitespaces)
            }
            let said = headers["content-length"].map { Int($0) ?? -1 } ?? 0
            guard said >= 0 else { return .bad }
            guard said <= max else { return .tooBig }
            length = said
            body = Data(raw[end.upperBound...])
            raw = Data()
        }
        if body.count > length { body = body.prefix(length) }
        return body.count == length ? .whole : .more
    }

    /// The answer as it goes back.
    public static func reply(_ status: Int, _ type: String, _ body: Data) -> Data {
        var out = Data("HTTP/1.1 \(status) \(status == 200 ? "OK" : "Error")\r\nContent-Type: \(type)\r\nContent-Length: \(body.count)\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".utf8)
        out.append(body)
        return out
    }
}
