import Foundation

/// Everything another device needs to show the same playlists: the same JSON as Android's `SyncBundle`,
/// so The Player on a phone, TV or iPhone can copy to and from each other.
public struct SyncBundle: Codable, Sendable {
    public var format = 1
    public var app = "The Player"
    /// Name of the device it came from.
    public var from = ""
    public var createdAt: Int64 = 0
    public var playlists: [SyncPlaylist] = []
    public var favorites: [String: [String]] = [:]
    public var favLists: [String: [FavList]] = [:]
    public var hiddenGroups: [String: [String]] = [:]
    public var guideOverrides: [String: [String: String]] = [:]

    public init(device: String = "", createdAt: Int64 = 0, playlists: [SyncPlaylist] = [],
                favorites: [String: [String]] = [:], favLists: [String: [FavList]] = [:],
                hiddenGroups: [String: [String]] = [:], guideOverrides: [String: [String: String]] = [:]) {
        self.from = device; self.createdAt = createdAt; self.playlists = playlists; self.favorites = favorites
        self.favLists = favLists; self.hiddenGroups = hiddenGroups; self.guideOverrides = guideOverrides
    }

    private enum CodingKeys: String, CodingKey {
        case format, app, from, createdAt, playlists, favorites, favLists, hiddenGroups, guideOverrides
    }

    /// Missing or odd fields take their defaults, as Android's reader does.
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        func v<T: Decodable>(_ k: CodingKeys, _ d: T) -> T { (try? c.decodeIfPresent(T.self, forKey: k)) ?? d }
        format = v(.format, 1)
        app = v(.app, "The Player")
        from = v(.from, "")
        createdAt = v(.createdAt, 0)
        playlists = try c.decodeIfPresent([SyncPlaylist].self, forKey: .playlists) ?? []
        favorites = v(.favorites, [:])
        favLists = v(.favLists, [:])
        hiddenGroups = v(.hiddenGroups, [:])
        guideOverrides = v(.guideOverrides, [:])
    }

    /// "2 playlists, 14 favourites" for the screen.
    public var summary: String {
        let n = playlists.count
        let favs = favorites.values.reduce(0) { $0 + $1.count }
        var parts = ["\(n) playlist" + (n == 1 ? "" : "s")]
        if favs > 0 { parts.append("\(favs) favourite" + (favs == 1 ? "" : "s")) }
        return parts.joined(separator: ", ")
    }
}

/// A playlist, plus the M3U text when it was loaded from a file on the sending device.
public struct SyncPlaylist: Codable, Sendable {
    public var playlist: Playlist
    public var m3u: String?

    public init(playlist: Playlist, m3u: String? = nil) { self.playlist = playlist; self.m3u = m3u }
}

/// An own list of channels (Android's lists beside Favourites).
public struct FavList: Codable, Hashable, Sendable {
    public var id: String
    public var name: String
    public var ids: [String]

    public init(id: String, name: String, ids: [String] = []) { self.id = id; self.name = name; self.ids = ids }

    private enum CodingKeys: String, CodingKey { case id, name, ids }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decode(String.self, forKey: .name)
        ids = (try? c.decodeIfPresent([String].self, forKey: .ids)) ?? []
    }
}

/// What copying a bundle here changed.
public struct ImportResult: Equatable, Sendable {
    public var added = 0, updated = 0, unchanged = 0

    public var describe: String {
        if added == 0 && updated == 0 { return "Already up to date" }
        var parts: [String] = []
        if added > 0 { parts.append("\(added) playlist" + (added == 1 ? "" : "s") + " added") }
        if updated > 0 { parts.append("\(updated) updated") }
        return parts.joined(separator: ", ")
    }
}

/// How a bundle joins what is already here, the same rules as Android's `importBundle`: a playlist already
/// here (same id, or the same link and login) takes the incoming name and logins; favourites and hidden
/// groups are added to, never removed.
public enum BundleMerge {
    public struct Plan: Sendable {
        /// New and changed playlists, by their ids here, in the bundle's order.
        public var playlists: [Playlist] = []
        /// M3U text to save for file playlists that are new here, by playlist id.
        public var files: [String: String] = [:]
        public var favorites: [String: [String]] = [:]
        public var hiddenGroups: [String: [String]] = [:]
        public var result = ImportResult()
        /// The bundle's playlist ids, by their ids here.
        public var idMap: [String: String] = [:]
    }

    /// [fileURL] is where a new file playlist's text will be saved, given its id.
    public static func plan(
        _ bundle: SyncBundle, into before: [Playlist],
        favorites: [String: [String]], hiddenGroups: [String: [String]], fileURL: (String) -> String
    ) -> Plan {
        var plan = Plan()
        var idMap: [String: String] = [:]
        func same(_ a: String, _ b: String) -> Bool {
            trimSlash(a).caseInsensitiveCompare(trimSlash(b)) == .orderedSame
        }
        for sp in bundle.playlists {
            let inc = sp.playlist
            let match = before.first { $0.id == inc.id } ?? before.first {
                $0.type == inc.type && $0.type != .m3uFile && same($0.url, inc.url) && $0.username == inc.username && $0.mac == inc.mac
            }
            if let match {
                idMap[inc.id] = match.id
                var merged = inc
                merged.id = match.id
                if inc.type == .m3uFile { merged.url = match.url }
                merged.extraEpg = unique(match.extraEpg + inc.extraEpg)
                if merged != match {
                    plan.playlists.append(merged)
                    plan.result.updated += 1
                } else {
                    plan.result.unchanged += 1
                }
                continue
            }
            var p = inc
            if !inc.isCombined && inc.type == .m3uFile {
                guard let text = sp.m3u else { continue } // the file itself didn't come along
                p.url = fileURL(inc.id)
                plan.files[inc.id] = text
            }
            idMap[inc.id] = p.id
            plan.playlists.append(p)
            plan.result.added += 1
        }
        // Combined playlists: the playlists they put together, by their ids here.
        for i in plan.playlists.indices where plan.playlists[i].isCombined {
            let p = plan.playlists[i]
            let mapped = p.sources.compactMap { s in idMap[s] ?? (before.contains { $0.id == s } ? s : nil) }
            plan.playlists[i].sources = mapped.isEmpty ? p.sources : mapped
        }
        plan.idMap = idMap
        plan.favorites = favorites
        for (k, list) in bundle.favorites { if let id = idMap[k] { plan.favorites[id] = unique((plan.favorites[id] ?? []) + list) } }
        plan.hiddenGroups = hiddenGroups
        for (k, list) in bundle.hiddenGroups { if let id = idMap[k] { plan.hiddenGroups[id] = unique((plan.hiddenGroups[id] ?? []) + list) } }
        return plan
    }

    static func trimSlash(_ s: String) -> String {
        var s = Substring(s)
        while s.hasSuffix("/") { s = s.dropLast() }
        return String(s)
    }

    /// Order-keeping union.
    static func unique(_ list: [String]) -> [String] {
        var seen = Set<String>()
        return list.filter { seen.insert($0).inserted }
    }
}

/// Plain reasons a copy between devices failed.
public struct SyncError: LocalizedError, Equatable {
    public let message: String
    public init(_ message: String) { self.message = message }
    public var errorDescription: String? { message }
}

/// What carries the requests; a stand-in plays the other device in tests.
public protocol SyncTransport: Sendable {
    /// The answer's body and HTTP status.
    func send(_ request: URLRequest) async throws -> (Data, Int)
}

public struct URLSessionSyncTransport: SyncTransport {
    public init() {}

    public func send(_ request: URLRequest) async throws -> (Data, Int) {
        let (data, res) = try await URLSession.shared.data(for: request)
        return (data, (res as? HTTPURLResponse)?.statusCode ?? 0)
    }
}

/// Talks to The Player's sharing page on another device (Android 9.0 or later): copy its playlists here,
/// or send ours there. Every step after the code is sealed ([Pairing]); the code itself never travels.
public enum SyncClient {
    /// The port Android's sharing page listens on.
    public static let port = 8765

    public static func base(_ address: String) -> String {
        var a = address.trimmingCharacters(in: .whitespacesAndNewlines)
        if a.lowercased().hasPrefix("http://") { a = String(a.dropFirst(7)) }
        while a.hasSuffix("/") { a = String(a.dropLast()) }
        return "http://" + (a.contains(":") && !a.hasSuffix("]") ? a : "\(a):\(port)")
    }

    /// What a device before 9.0 is told it needs.
    public static func oldDevice(_ name: String) -> String {
        "\(name) has an older The Player. Update The Player there to 9.0 or later, then try again."
    }

    /// One sealed session with another device (good for a few minutes).
    public actor Connection {
        let transport: SyncTransport
        let base: String
        let session: String
        let keys: Pairing.Keys
        /// Name the other device gives itself.
        public nonisolated let device: String
        private var n: Int64 = 0

        init(transport: SyncTransport, base: String, session: String, keys: Pairing.Keys, device: String) {
            self.transport = transport; self.base = base; self.session = session; self.keys = keys; self.device = device
        }

        func call(_ op: String, _ fill: [String: String] = [:]) async throws -> [String: Any] {
            n += 1
            let num = n
            var ask: [String: String] = fill
            ask["op"] = op
            if num == 1 { ask["proof"] = keys.clientProofHex }
            let body = try keys.seal(try JSONSerialization.data(withJSONObject: ask), label: Pairing.requestLabel(session, num))
            var req = URLRequest(url: URL(string: "\(base)/api/sealed")!, timeoutInterval: 60)
            req.httpMethod = "POST"
            req.setValue(session, forHTTPHeaderField: "X-Session")
            req.setValue(String(num), forHTTPHeaderField: "X-N")
            req.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
            req.httpBody = body
            let (data, status) = try await transport.send(req)
            if !(200...299).contains(status) {
                throw SyncError(SyncClient.errorOf(data) ?? "The other device said no (\(status))")
            }
            let plain: Data
            do {
                plain = try keys.open(data, label: Pairing.answerLabel(session, num))
            } catch {
                throw SyncError("The answer was changed on the way. Try again on your home Wi-Fi.")
            }
            guard let o = try? JSONSerialization.jsonObject(with: plain) as? [String: Any] else { throw SyncError("Unexpected answer") }
            if let e = o["error"] as? String { throw SyncError(e) }
            return o
        }
    }

    /// Opens a sealed session with the device at [address] showing [code].
    public static func connect(_ address: String, code: String, transport: SyncTransport = URLSessionSyncTransport()) async throws -> Connection {
        let base = base(address)
        guard let infoURL = URL(string: "\(base)/api/info"), let pairURL = URL(string: "\(base)/api/pair") else {
            throw SyncError("That address doesn't look right. Check it and try again.")
        }
        let (infoData, infoStatus) = try await transport.send(URLRequest(url: infoURL, timeoutInterval: 15))
        guard (200...299).contains(infoStatus) else { throw SyncError("The other device said no (\(infoStatus))") }
        guard let info = try? JSONSerialization.jsonObject(with: infoData) as? [String: Any] else { throw SyncError("Unexpected answer") }
        let given = (info["device"] as? String)?.trimmingCharacters(in: .whitespaces) ?? ""
        let name = given.isEmpty ? "The other device" : given
        let version = (info["pairing"] as? Int) ?? Int(info["pairing"] as? String ?? "") ?? 0
        if version < Pairing.version { throw SyncError(oldDevice(name)) }

        let start = Pairing.start(code)
        var req = URLRequest(url: pairURL, timeoutInterval: 30)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try JSONSerialization.data(withJSONObject: ["t": start.message])
        let (data, status) = try await transport.send(req)
        guard (200...299).contains(status) else { throw SyncError(errorOf(data) ?? "The other device said no (\(status))") }
        guard let o = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { throw SyncError("Unexpected answer") }
        func str(_ k: String) -> String { o[k] as? String ?? "" }
        let keys: Pairing.Keys
        do {
            keys = try start.finish(str("s"), proof: str("proof"))
        } catch let e as Pairing.WrongCode {
            throw e
        } catch {
            throw SyncError("Unexpected answer")
        }
        return Connection(transport: transport, base: base, session: str("session"), keys: keys, device: name)
    }

    /// Everything the other device has.
    public static func fetch(_ c: Connection) async throws -> SyncBundle {
        guard let text = try await c.call("get")["bundle"] as? String else { throw SyncError("Unexpected answer") }
        do {
            return try JSONDecoder().decode(SyncBundle.self, from: Data(text.utf8))
        } catch {
            throw SyncError("The other device sent playlists this iPhone can't read.")
        }
    }

    /// Sends ours; the other device's words for what it did.
    public static func send(_ c: Connection, _ bundle: SyncBundle) async throws -> String {
        let text = String(decoding: try JSONEncoder().encode(bundle), as: UTF8.self)
        return try await c.call("send", ["bundle": text])["message"] as? String ?? "Sent"
    }

    /// Links with the device showing the code: the linked devices' shared key, and its id.
    public static func link(_ c: Connection, id: String, name: String) async throws -> (key: String, device: String) {
        let o = try await c.call("link", ["deviceId": id, "device": name])
        guard let key = o["key"] as? String, !key.isEmpty else { throw SyncError("Unexpected answer") }
        return (key, o["deviceId"] as? String ?? "")
    }

    static func errorOf(_ data: Data) -> String? {
        (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["error"] as? String
    }
}
