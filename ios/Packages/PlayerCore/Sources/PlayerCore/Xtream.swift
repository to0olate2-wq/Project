import Foundation

/// Xtream Codes "player_api.php" client: the same requests and the same ids as Android's XtreamApi.
public struct XtreamAPI: Sendable {
    public let base: String
    public let user: String
    public let pass: String
    public let userAgent: String
    let http: HTTPClient

    public init(server: String, user: String, pass: String, userAgent: String = "", http: HTTPClient = URLSessionHTTP()) {
        base = Self.normalize(server)
        self.user = user
        self.pass = pass
        self.userAgent = userAgent
        self.http = http
    }

    /// The provider's guide link.
    public var epgUrl: String {
        base + "/xmltv.php?" + query(["username": user, "password": pass], order: ["username", "password"])
    }

    // MARK: Account

    func root() async throws -> [String: Any] {
        let data = try await http.get(try request(nil), userAgent: userAgent)
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { throw LoadError.notXtream }
        return root
    }

    /// Checks the login; throws with words for the screen when it fails.
    @discardableResult
    public func login() async throws -> Int64? {
        let r = try await root()
        guard let info = r["user_info"] as? [String: Any] else { throw LoadError.notXtream }
        if str(info["auth"]) != "1" { throw LoadError.loginFailed }
        let status = str(info["status"])
        if !status.isEmpty && status.caseInsensitiveCompare("Active") != .orderedSame { throw LoadError.accountStatus(status) }
        return Account.parse({ str(info[$0]) }, now: nowMs()).expires
    }

    /// The account as the provider reports it: status, end date, connections.
    public func account(now: Int64 = nowMs()) async throws -> Account {
        let r = try await root()
        guard let info = r["user_info"] as? [String: Any] else { throw LoadError.notXtream }
        return Account.parse({ str(info[$0]) }, now: now)
    }

    /// IANA time zone of the server (replay times are given in it), or "" if unknown.
    public func serverTimezone() async -> String {
        guard let r = try? await root(), let s = r["server_info"] as? [String: Any] else { return "" }
        return str(s["timezone"])
    }

    // MARK: Lists

    /// Every live channel, film and series. Films and series are optional: some servers time out there.
    public func loadAll(progress: (@Sendable (Int) -> Void)? = nil, step: (@Sendable (LoadStep) -> Void)? = nil) async throws -> [Channel] {
        try await loadEverything(progress: progress, step: step).channels
    }

    /// The same, and which kinds the server didn't answer for (a time-out, an error): what a phone had of those must not
    /// be taken for gone.
    func loadEverything(progress: (@Sendable (Int) -> Void)? = nil, step: (@Sendable (LoadStep) -> Void)? = nil) async throws
        -> (channels: [Channel], missing: Set<Kind>) {
        var out: [Channel] = []
        var missing = Set<Kind>()
        func say(_ k: Kind, from: Int) {
            guard let step else { return }
            let new = out[from...]
            step(.done(k, count: new.count, groups: Set(new.map(\.group)).count))
        }
        var ids = Set<String>()

        let liveCats = await categories("get_live_categories") { missing.insert(.live) }
        let live = try await list("get_live_streams", counting: "\"stream_id\"") { step?(.coming(.live, $0)) }
        out += Self.liveChannels(live, categories: liveCats, prefix: prefix("live"), ids: &ids)
        progress?(out.count)
        say(.live, from: 0)
        var from = out.count

        let vodCats = await categories("get_vod_categories") { missing.insert(.movie) }
        if let vod = try? await list("get_vod_streams", counting: "\"stream_id\"", { step?(.coming(.movie, $0)) }) {
            out += Self.films(vod, categories: vodCats, prefix: prefix("movie"), ids: &ids)
            progress?(out.count)
        } else {
            missing.insert(.movie)
        }
        say(.movie, from: from)
        from = out.count
        let seriesCats = await categories("get_series_categories") { missing.insert(.series) }
        if let series = try? await list("get_series", counting: "\"series_id\"", { step?(.coming(.series, $0)) }) {
            out += Self.series(series, categories: seriesCats, ids: &ids)
            progress?(out.count)
        } else {
            missing.insert(.series)
        }
        say(.series, from: from)
        return (out, missing)
    }

    public func seriesInfo(_ seriesId: String) async throws -> SeriesInfo {
        let data = try await http.get(try request("get_series_info", ["series_id": seriesId]), userAgent: userAgent)
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            throw LoadError.empty("The server returned no episodes")
        }
        return Self.parseSeriesInfo(root, prefix: prefix("series"))
    }

    public func vodInfo(_ streamId: String) async throws -> VodInfo {
        let data = try await http.get(try request("get_vod_info", ["vod_id": streamId]), userAgent: userAgent)
        guard let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else {
            throw LoadError.empty("No details for this movie")
        }
        return Self.parseVodInfo(root)
    }

    // MARK: Reading the lists (kept apart from the network so they can be tested)

    static func liveChannels(_ items: [[String: String]], categories: [String: String], prefix: String, ids: inout Set<String>) -> [Channel] {
        var out: [Channel] = []
        out.reserveCapacity(items.count)
        for o in items {
            let sid = o["stream_id"] ?? ""
            let id = "l\(sid)"
            if sid.isEmpty || !ids.insert(id).inserted { continue }
            let archive = o["tv_archive"] == "1"
            out.append(Channel(
                id: id,
                name: (o["name"] ?? "").ifBlank("Channel \(sid)"),
                group: o["category_id"].flatMap { categories[$0] } ?? "Uncategorized",
                url: "\(prefix)/\(sid).ts",
                logo: o["stream_icon"] ?? "",
                tvgId: o["epg_channel_id"] ?? "",
                kind: .live,
                added: o["added"].flatMap { Int64($0) } ?? 0,
                catchupDays: archive ? max(o["tv_archive_duration"].flatMap { Int($0) } ?? 1, 1) : 0,
                catchupType: archive ? "xc" : ""
            ))
        }
        return out
    }

    static func films(_ items: [[String: String]], categories: [String: String], prefix: String, ids: inout Set<String>) -> [Channel] {
        var out: [Channel] = []
        out.reserveCapacity(items.count)
        for o in items {
            let sid = o["stream_id"] ?? ""
            let id = "m\(sid)"
            if sid.isEmpty || !ids.insert(id).inserted { continue }
            let ext = (o["container_extension"] ?? "").ifBlank("mp4")
            out.append(Channel(
                id: id,
                name: (o["name"] ?? "").ifBlank("Movie \(sid)"),
                group: o["category_id"].flatMap { categories[$0] } ?? "Uncategorized",
                url: "\(prefix)/\(sid).\(ext)",
                logo: o["stream_icon"] ?? "",
                kind: .movie,
                added: o["added"].flatMap { Int64($0) } ?? 0,
                rating: o["rating"].map { $0 == "0" ? "" : $0 } ?? ""
            ))
        }
        return out
    }

    static func series(_ items: [[String: String]], categories: [String: String], ids: inout Set<String>) -> [Channel] {
        var out: [Channel] = []
        out.reserveCapacity(items.count)
        for o in items {
            let sid = o["series_id"] ?? ""
            let id = "s\(sid)"
            if sid.isEmpty || !ids.insert(id).inserted { continue }
            out.append(Channel(
                id: id,
                name: (o["name"] ?? "").ifBlank("Series \(sid)"),
                group: o["category_id"].flatMap { categories[$0] } ?? "Uncategorized",
                url: "",
                logo: o["cover"] ?? "",
                kind: .series,
                seriesId: sid,
                added: o["last_modified"].flatMap { Int64($0) } ?? 0,
                rating: o["rating"].map { $0 == "0" ? "" : $0 } ?? ""
            ))
        }
        return out
    }

    static func parseSeriesInfo(_ root: [String: Any], prefix: String) -> SeriesInfo {
        let info = root["info"] as? [String: Any]
        var seasons: [Int: [(Int, Channel)]] = [:]
        var seen = Set<String>()

        func add(_ seasonKey: String?, _ o: [String: Any]) {
            let id = str(o["id"])
            if id.isEmpty || !seen.insert(id).inserted { return } // some panels list an episode twice
            let season = Int(str(o["season"])) ?? seasonKey.flatMap { Int($0) } ?? 1
            let num = Int(str(o["episode_num"])) ?? 0
            let ext = str(o["container_extension"]).ifBlank("mp4")
            let epInfo = o["info"] as? [String: Any]
            let duration = str(epInfo?["duration"])
            var label = "S\(season) · E\(num)"
            if !duration.trimmingCharacters(in: .whitespaces).isEmpty { label += " · " + duration }
            let ch = Channel(
                id: "e\(id)",
                name: str(o["title"]).ifBlank("Episode \(num)"),
                group: "Season \(season)",
                url: "\(prefix)/\(id).\(ext)",
                logo: str(epInfo?["movie_image"]),
                kind: .series,
                info: label
            )
            seasons[season, default: []].append((num, ch))
        }

        if let eps = root["episodes"] as? [String: Any] {
            for (key, value) in eps {
                for el in (value as? [Any]) ?? [] { if let o = el as? [String: Any] { add(key, o) } }
            }
        } else if let eps = root["episodes"] as? [Any] {
            for el in eps {
                if let list = el as? [Any] {
                    for e in list { if let o = e as? [String: Any] { add(nil, o) } }
                } else if let o = el as? [String: Any] {
                    add(nil, o)
                }
            }
        }
        var year = str(info?["releaseDate"])
        if year.trimmingCharacters(in: .whitespaces).isEmpty { year = str(info?["release_date"]) }
        let rating = str(info?["rating"])
        return SeriesInfo(
            plot: str(info?["plot"]),
            cover: str(info?["cover"]),
            seasons: seasons.keys.sorted().map { n in
                Season(number: n, episodes: seasons[n]!.enumerated()
                    .sorted { ($0.element.0, $0.offset) < ($1.element.0, $1.offset) } // stable, like Kotlin's sortedBy
                    .map { $0.element.1 })
            },
            backdrop: firstImage(info?["backdrop_path"]),
            genre: str(info?["genre"]),
            cast: str(info?["cast"]),
            year: String(year.prefix(4)),
            rating: rating == "0" ? "" : rating
        )
    }

    static func parseVodInfo(_ root: [String: Any]) -> VodInfo {
        let info = (root["info"] as? [String: Any]) ?? [:]
        let rating = str(info["rating"])
        return VodInfo(
            plot: str(info["plot"]).ifBlank(str(info["description"])),
            poster: str(info["movie_image"]).ifBlank(str(info["cover_big"])),
            backdrop: firstImage(info["backdrop_path"]),
            genre: str(info["genre"]),
            cast: str(info["cast"]).ifBlank(str(info["actors"])),
            director: str(info["director"]),
            year: String(str(info["releasedate"]).ifBlank(str(info["release_date"])).prefix(4)),
            duration: str(info["duration"]),
            rating: rating == "0" ? "" : rating,
            trailer: str(info["youtube_trailer"])
        )
    }

    /// backdrop_path is an array on most panels and a string on some.
    static func firstImage(_ v: Any?) -> String {
        if let a = v as? [Any] { return a.first.map { str($0) } ?? "" }
        return str(v)
    }

    // MARK: Requests

    func prefix(_ kind: String) -> String {
        "\(base)/\(kind)/\(pathSegment(user))/\(pathSegment(pass))"
    }

    func categories(_ action: String, failed: () -> Void = {}) async -> [String: String] {
        guard let items = try? await list(action) else { failed(); return [:] } // the channels come without their groups
        var map: [String: String] = [:]
        for o in items {
            guard let id = o["category_id"] else { continue }
            map[id] = (o["category_name"] ?? "").ifBlank("Uncategorized")
        }
        return map
    }

    /// A JSON array of flat objects; nested values are skipped, numbers and booleans become text.
    func list(_ action: String, counting mark: String = "\"stream_id\"", _ heard: @escaping @Sendable (Int) -> Void = { _ in }) async throws -> [[String: String]] {
        try await Downloads.withRetries {
            let data = try await http.get(try request(action), userAgent: userAgent, counting: mark, heard: heard)
            let got = Self.flatObjects(data)
            if got.isEmpty && !Self.saysNone(data) { throw LoadError.empty("The server's answer couldn't be read. Try again later.") }
            return got
        }
    }

    /// An empty answer that means "nothing here" ([], {}, null, false or no text at all), not a page of an error or a
    /// list cut off in the middle.
    static func saysNone(_ data: Data) -> Bool {
        if data.count > 4096 { return false }
        let text = String(decoding: data, as: UTF8.self).filter { !$0.isWhitespace }
        return ["", "[]", "{}", "null", "false"].contains(text)
    }

    static func flatObjects(_ data: Data) -> [[String: String]] {
        guard let arr = (try? JSONSerialization.jsonObject(with: data)) as? [Any] else { return [] } // e.g. {} when empty
        var out: [[String: String]] = []
        out.reserveCapacity(arr.count)
        for el in arr {
            guard let o = el as? [String: Any] else { continue }
            var m: [String: String] = [:]
            for (k, v) in o {
                if v is [Any] || v is [String: Any] || v is NSNull { continue }
                m[k] = str(v)
            }
            out.append(m)
        }
        return out
    }

    func request(_ action: String?, _ extra: [String: String] = [:]) throws -> URL {
        var params: [String: String] = ["username": user, "password": pass]
        var order = ["username", "password"]
        if let action { params["action"] = action; order.append("action") }
        for k in extra.keys.sorted() { params[k] = extra[k]; order.append(k) }
        guard let url = URL(string: base + "/player_api.php?" + query(params, order: order)) else {
            throw LoadError.empty("The server address isn't valid")
        }
        return url
    }

    func query(_ params: [String: String], order: [String]) -> String {
        order.map { "\($0)=\(queryValue(params[$0] ?? ""))" }.joined(separator: "&")
    }

    // MARK: Addresses

    /// Splits http://host:port/get.php?username=U&password=P… into (server, user, pass).
    public static func fromM3uLink(_ link: String) -> (server: String, user: String, pass: String)? {
        guard let c = URLComponents(string: link.trimmingCharacters(in: .whitespaces)),
              let scheme = c.scheme?.lowercased(), scheme == "http" || scheme == "https",
              c.path.hasSuffix("/get.php") else { return nil }
        let items = c.queryItems ?? []
        func value(_ name: String) -> String? {
            items.first { $0.name == name }?.value.flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 }
        }
        guard let user = value("username"), let pass = value("password") else { return nil }
        var s = c
        s.query = nil
        s.fragment = nil
        s.path = String(c.path.dropLast("get.php".count))
        guard var server = s.string else { return nil }
        while server.hasSuffix("/") { server.removeLast() }
        return (server, user, pass)
    }

    public static func normalize(_ server: String) -> String {
        var s = server.trimmingCharacters(in: .whitespacesAndNewlines)
        if !s.startsCI("http://") && !s.startsCI("https://") { s = "http://" + s }
        if let r = s.range(of: "/player_api.php") { s = String(s[..<r.lowerBound]) }
        if let r = s.range(of: "/get.php") { s = String(s[..<r.lowerBound]) }
        while s.hasSuffix("/") { s.removeLast() }
        return s
    }
}

/// Text of a JSON value: strings as they are, numbers as written, booleans as "true"/"false", others "".
func str(_ v: Any?) -> String {
    switch v {
    case let s as String: return s
    case let n as NSNumber:
        if CFGetTypeID(n) == CFBooleanGetTypeID() { return n.boolValue ? "true" : "false" }
        return n.stringValue
    default: return ""
    }
}

extension String {
    /// This text, or [other] when it is empty or only spaces.
    func ifBlank(_ other: @autoclosure () -> String) -> String {
        trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? other() : self
    }
}

private let segmentAllowed: CharacterSet = {
    var c = CharacterSet.urlPathAllowed
    c.remove(charactersIn: "/?#")
    return c
}()

private let queryAllowed: CharacterSet = {
    var c = CharacterSet.urlQueryAllowed
    c.remove(charactersIn: "&=+#?/;:@!$'()*,[]")
    return c
}()

func pathSegment(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: segmentAllowed) ?? s }
func queryValue(_ s: String) -> String { s.addingPercentEncoding(withAllowedCharacters: queryAllowed) ?? s }
