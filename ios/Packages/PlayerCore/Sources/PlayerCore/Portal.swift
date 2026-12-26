import CryptoKit
import Foundation

/// What a portal's list doesn't keep for its films and series: their story and details, and what
/// playing or opening them needs. Kept beside the saved copy (same fields as Android's PortalExtra).
public struct PortalExtra: Codable, Hashable, Sendable {
    public var plot = ""
    public var year = ""
    public var director = ""
    public var cast = ""
    public var genre = ""
    public var poster = ""
    public var rating = ""
    public var duration = ""
    /// The portal's play command (a series kept in the films list: the one for all its episodes).
    public var cmd = ""
    /// Episode numbers of a series kept in the films list as one season.
    public var episodes: [Int] = []
    /// "vod" or "series": the part of the portal its seasons are asked from.
    public var module = ""

    public init() {}
}

/// MAC portals (Stalker / Ministra, made for MAG boxes): the pieces that need no network, as in Android's Portal.
public enum Portal {
    /// What a MAG box says it is: some portals answer nothing else.
    public static let magUA = "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"
    static let xUA = "Model: MAG250; Link: WiFi"
    /// At most this many films and series are read.
    static let maxTitles = 60_000
    public static let refusedText = "The portal didn't accept this MAC address. Check it's the one your provider activated for you."

    /// "00:1a:79:12:34:56", "001A79123456", "00-1A-79-…" → "00:1A:79:12:34:56"; nil when it isn't 12 hex digits.
    public static func normalizeMac(_ input: String) -> String? {
        let hex = input.filter { $0.isLetter || $0.isNumber }.uppercased()
        guard hex.count == 12, hex.allSatisfy({ "0123456789ABCDEF".contains($0) }) else { return nil }
        var parts: [String] = []
        var i = hex.startIndex
        while i < hex.endIndex {
            let j = hex.index(i, offsetBy: 2)
            parts.append(String(hex[i..<j]))
            i = j
        }
        return parts.joined(separator: ":")
    }

    /// The portal's address as the provider wrote it → where its API may be, the likeliest first.
    public static func endpoints(_ input: String) -> [String] {
        var s = input.trimmingCharacters(in: .whitespaces)
        if s.isEmpty { return [] }
        if !s.contains("://") { s = "http://" + s }
        guard let u = URLComponents(string: s), let host = u.host, !host.isEmpty,
              let scheme = u.scheme?.lowercased(), scheme == "http" || scheme == "https" else { return [] }
        let root = rootOf(scheme: scheme, host: host, port: u.port)
        let path = u.percentEncodedPath
        var out: [String] = []
        func add(_ x: String) { if !out.contains(x) { out.append(x) } }
        if path.hasSuffix(".php") {
            add(root + path)
        } else {
            var dir = path
            while dir.hasSuffix("/") { dir.removeLast() }
            if dir.hasSuffix("/c") { dir.removeLast(2) }
            while dir.hasSuffix("/") { dir.removeLast() }
            if !dir.isEmpty {
                add("\(root)\(dir)/server/load.php")
                add("\(root)\(dir)/portal.php")
            }
        }
        add("\(root)/portal.php")
        add("\(root)/stalker_portal/server/load.php")
        add("\(root)/server/load.php")
        return out
    }

    static func rootOf(scheme: String, host: String, port: Int?) -> String {
        let def = scheme == "https" ? 443 : 80
        return "\(scheme)://\(host)" + (port.map { $0 != def ? ":\($0)" : "" } ?? "")
    }

    /// "http://host:8080/stalker_portal/server/load.php" → "http://host:8080".
    public static func rootOf(_ endpoint: String) -> String {
        guard let u = URLComponents(string: endpoint), let host = u.host, let scheme = u.scheme?.lowercased() else { return "" }
        return rootOf(scheme: scheme, host: host, port: u.port)
    }

    /// The page a MAG box would be on for [endpoint] (sent as the Referer).
    public static func refererFor(_ endpoint: String) -> String {
        var dir = endpoint
        if let i = dir.lastIndex(of: "/") { dir = String(dir[..<i]) }
        if dir.hasSuffix("/server") { dir.removeLast(7) }
        return dir + "/c/"
    }

    /// A MAG box's serial number and ids, made from the MAC as MAG players do.
    public struct Identity: Equatable, Sendable { public let sn, deviceId, signature, hw2: String }

    public static func identity(_ mac: String) -> Identity {
        func hex<D: Sequence>(_ d: D) -> String where D.Element == UInt8 { d.map { String(format: "%02X", $0) }.joined() }
        let sn = String(hex(Insecure.MD5.hash(data: Data(mac.utf8))).prefix(13))
        return Identity(sn: sn, deviceId: hex(SHA256.hash(data: Data(sn.utf8))),
                        signature: hex(SHA256.hash(data: Data((sn + mac).utf8))), hw2: hex(Insecure.SHA1.hash(data: Data(mac.utf8))))
    }

    static func newToken() -> String { String((0..<32).map { _ in "0123456789ABCDEF".randomElement()! }) }

    /// The portal said no to this box (an answer that isn't JSON).
    static func refused(_ text: String) -> Bool {
        text.range(of: "Authorization failed", options: .caseInsensitive) != nil
            || text.range(of: "Access denied", options: .caseInsensitive) != nil
    }

    /// The "js" part of an answer; nil when the answer isn't one.
    static func js(_ text: String) -> Any? {
        guard let start = text.firstIndex(of: "{"),
              let root = try? JSONSerialization.jsonObject(with: Data(text[start...].utf8), options: [.fragmentsAllowed]) as? [String: Any]
        else { return nil }
        if let v = root["js"], !(v is NSNull) { return v }
        return nil
    }

    /// A field as text, whatever type the portal sent it as ("" when missing or null).
    static func str(_ o: [String: Any], _ key: String) -> String {
        switch o[key] {
        case let s as String: return s
        case let n as NSNumber:
            if CFGetTypeID(n) == CFBooleanGetTypeID() { return n.boolValue ? "true" : "false" }
            return n.stringValue
        default: return ""
        }
    }

    /// The link in a play command: "ffmpeg http://…" → "http://…" ("" when there is none).
    public static func cmdUrl(_ cmd: String) -> String {
        cmd.split(whereSeparator: { $0 == " " || $0 == "\t" || $0 == "\n" }).first { $0.contains("://") }.map(String.init) ?? ""
    }

    /// A play command's link that plays without asking the portal (not "http://localhost/ch/…").
    public static func direct(_ url: String) -> Bool {
        guard let host = URLComponents(string: url)?.host, !host.isEmpty else { return false }
        return host != "localhost" && host != "127.0.0.1"
    }

    /// The file type a play command points at ("ts" when it doesn't say).
    public static func extOf(_ cmd: String) -> String {
        if cmd.lowercased().contains("m3u8") { return "m3u8" }
        let path = cmdUrl(cmd).split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? ""
        let last = path.split(separator: "/", omittingEmptySubsequences: false).last.map(String.init) ?? ""
        guard let dot = last.lastIndex(of: ".") else { return "ts" }
        let tail = String(last[last.index(after: dot)...])
        return (2...4).contains(tail.count) && tail.allSatisfy({ $0.isLetter || $0.isNumber }) ? tail : "ts"
    }

    /// A logo or poster: whole links as they are, paths on the portal's server made whole, others dropped.
    public static func picture(_ raw: String, root: String) -> String {
        let s = raw.trimmingCharacters(in: .whitespaces)
        if s.hasPrefix("http://") || s.hasPrefix("https://") { return s }
        if s.hasPrefix("/") && !root.isEmpty { return root + s }
        return ""
    }

    /// Genres or categories: id → name ("*", the portal's "All", left out), in the portal's order.
    static func categories(_ js: Any?) -> [(String, String)] {
        let list = (js as? [Any]) ?? ((js as? [String: Any])?["data"] as? [Any]) ?? []
        var out: [(String, String)] = []
        for case let o as [String: Any] in list {
            let id = str(o, "id")
            if id.isEmpty || id == "*" || out.contains(where: { $0.0 == id }) { continue }
            out.append((id, str(o, "title").ifBlank(str(o, "name")).ifBlank("Category \(id)")))
        }
        return out
    }

    struct Page {
        let items: [[String: Any]]
        let total: Int
        let perPage: Int
        var pages: Int { perPage <= 0 || total <= 0 ? 1 : (total + perPage - 1) / perPage }
    }

    static func page(_ js: Any?) -> Page {
        let o = js as? [String: Any]
        let data = (o?["data"] as? [Any]) ?? (js as? [Any]) ?? []
        let items = data.compactMap { $0 as? [String: Any] }
        return Page(items: items, total: o.flatMap { Int(str($0, "total_items")) } ?? items.count,
                    perPage: o.flatMap { Int(str($0, "max_page_items")) } ?? items.count)
    }

    /// "2023-05-12 10:22:33" (the portal's "added") → epoch seconds; 0 when it can't be read.
    public static func addedOf(_ s: String) -> Int64 {
        let t = s.trimmingCharacters(in: .whitespaces)
        if t.isEmpty { return 0 }
        if let n = Int64(t) { return n > 100_000_000_000 ? n / 1000 : n }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "UTC")
        f.dateFormat = "yyyy-MM-dd HH:mm:ss"
        return f.date(from: t).map { Int64($0.timeIntervalSince1970) } ?? 0
    }

    static func episodes(_ o: [String: Any]) -> [Int] {
        (o["series"] as? [Any] ?? []).compactMap { v in
            if let n = v as? NSNumber { return n.intValue }
            if let s = v as? String { return Int(s) }
            return nil
        }
    }

    static func isSeries(_ o: [String: Any]) -> Bool { str(o, "is_series") == "1" || !episodes(o).isEmpty }

    /// A season's number from its name ("Season 3", "Сезон 3", "S03"), else [fallback].
    static func seasonNumber(_ o: [String: Any], fallback: Int) -> Int {
        if let n = Int(str(o, "season_number")) { return n }
        let name = str(o, "name").ifBlank(str(o, "title"))
        if let m = digits.first(in: name), let n = Int(m.group(1)) { return n }
        return fallback
    }

    private static let digits = Pattern(#"(\d+)"#)

    /// A channel's archive depth in days: hours when over 31 or a whole number of days in hours.
    public static func archiveDays(_ o: [String: Any]) -> Int {
        let marked = ["tv_archive", "enable_tv_archive", "archive"].contains {
            ["1", "true"].contains(str(o, $0).trimmingCharacters(in: .whitespaces).lowercased())
        }
        if !marked { return 0 }
        let depth = Double(str(o, "tv_archive_duration").trimmingCharacters(in: .whitespaces)) ?? 0
        let days: Int
        if depth.isNaN || depth <= 0 {
            days = 1
        } else if depth > 31 || depth.truncatingRemainder(dividingBy: 24) == 0 {
            days = Int((depth / 24).rounded(.up))
        } else {
            days = Int(depth.rounded(.up))
        }
        return min(max(days, 1), 31)
    }

    /// The programme in a day's archive list that starts at [startSec] (within 90 s; the nearest):
    /// its id, and false when the portal says it wasn't recorded.
    static func archiveEntry(_ items: [[String: Any]], startSec: Int64) -> (String, Bool)? {
        var best: (String, Int64, Bool)?
        for o in items {
            guard let s = Int64(str(o, "start_timestamp")) else { continue }
            let id = str(o, "id").trimmingCharacters(in: .whitespaces)
            let gap = abs(s - startSec)
            if id.isEmpty || gap > 90 { continue }
            if best == nil || gap < best!.1 { best = (id, gap, str(o, "mark_archive").trimmingCharacters(in: .whitespaces) != "0") }
        }
        return best.map { ($0.0, $0.2) }
    }

    /// An end date as portals write it → epoch ms.
    public static func endDate(_ s: String) -> Int64? {
        let t = s.trimmingCharacters(in: .whitespaces)
        if t.isEmpty || t.lowercased() == "unlimited" || t == "0000-00-00 00:00:00" { return nil }
        if let n = Int64(t) { return (1_000_000_000...99_999_999_999).contains(n) ? n * 1000 : nil }
        for fmt in ["yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd", "MMMM d, yyyy, h:mm a", "MMMM d, yyyy h:mm a", "MMMM d, yyyy", "dd.MM.yyyy"] {
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.isLenient = false
            f.dateFormat = fmt
            if let d = f.date(from: t) { return Int64(d.timeIntervalSince1970 * 1000) }
        }
        return nil
    }

    // MARK: Links kept in the channel list

    /// Portal links last a short while, so a channel keeps what asks for one: "portal://module/series/ext/command".
    public static func link(module: String, series: Int, cmd: String, ext: String) -> String {
        let b64 = Data(cmd.utf8).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")
        return "portal://\(module)/\(series)/\(ext)/\(b64)"
    }

    public struct Link: Equatable, Sendable {
        public let module: String
        public let series: Int
        public let ext: String
        public let cmd: String
    }

    public static func parseLink(_ url: String) -> Link? {
        guard url.hasPrefix("portal://") else { return nil }
        let parts = url.dropFirst(9).split(separator: "/", omittingEmptySubsequences: false).map(String.init)
        guard parts.count == 4, let series = Int(parts[1]) else { return nil }
        var b = parts[3].replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while b.count % 4 != 0 { b += "=" }
        guard let data = Data(base64Encoded: b), let cmd = String(data: data, encoding: .utf8) else { return nil }
        return Link(module: parts[0], series: series, ext: parts[2], cmd: cmd)
    }

    /// The link of a portal channel's recording at [startMs]: "channel id@start in seconds".
    public static func archiveLink(channelId: String, startMs: Int64) -> String? {
        var sid = channelId
        if let t = sid.firstIndex(of: "~") { sid = String(sid[..<t]) }
        if sid.hasPrefix("l") { sid.removeFirst() }
        if sid.isEmpty { return nil }
        return link(module: "tv_archive", series: 0, cmd: "\(sid)@\(startMs / 1000)", ext: "ts")
    }
}

/// One MAC portal: a session (handshake, profile), its lists and play links. A session the portal forgot is
/// started again once. The same steps as Android's PortalApi.
public actor PortalAPI {
    public let mac: String
    let candidates: [String]
    let ua: String
    let ident: Portal.Identity
    let http: HTTPClient
    var endpoint: String?
    var token = ""

    public init(portalUrl: String, mac: String, userAgent: String = "", http: HTTPClient = URLSessionHTTP()) throws {
        guard let m = Portal.normalizeMac(mac) else {
            throw LoadError.empty("That MAC address isn't right: it has 12 letters and digits, like 00:1A:79:12:34:56")
        }
        let c = Portal.endpoints(portalUrl)
        if c.isEmpty { throw LoadError.empty("That portal address isn't right") }
        self.mac = m
        candidates = c
        ua = userAgent.trimmingCharacters(in: .whitespaces).isEmpty ? Portal.magUA : userAgent
        ident = Portal.identity(m)
        self.http = http
    }

    /// The portal's server (logos and posters given as paths are on it).
    public var root: String { Portal.rootOf(endpoint ?? candidates[0]) }

    func request(_ ep: String, _ params: [(String, String)]) async throws -> String {
        guard var c = URLComponents(string: ep) else { throw LoadError.empty("That portal address isn't right") }
        c.queryItems = (params + [("JsHttpRequest", "1-xml")]).map { URLQueryItem(name: $0.0, value: $0.1) }
        // "+" means a space to most servers: sent as %2B, as Android's library sends it.
        c.percentEncodedQuery = c.percentEncodedQuery?.replacingOccurrences(of: "+", with: "%2B")
        guard let url = c.url else { throw LoadError.empty("That portal address isn't right") }
        let enc: (String) -> String = { $0.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? $0 }
        let cookie = "mac=\(enc(mac)); stb_lang=en; timezone=\(enc(TimeZone.current.identifier))"
        var headers = [
            "User-Agent": ua, "X-User-Agent": Portal.xUA, "Referer": Portal.refererFor(ep), "Accept": "*/*",
            "Cookie": token.isEmpty ? cookie : "\(cookie); token=\(token)",
        ]
        if !token.isEmpty { headers["Authorization"] = "Bearer \(token)" }
        let data = try await http.get(url, headers: headers)
        return String(decoding: data, as: UTF8.self)
    }

    /// Says hello to the portal (finding where its API is) and gets a session.
    public func connect() async throws {
        var last: Error?
        let order = (endpoint.map { [$0] } ?? []) + candidates.filter { $0 != endpoint }
        for ep in order {
            token = ""
            let mine = Portal.newToken()
            let js: [String: Any]
            do {
                guard let j = Portal.js(try await request(ep, [("type", "stb"), ("action", "handshake"), ("token", mine), ("prehash", "0")])) as? [String: Any]
                else { continue }
                js = j
            } catch let e as LoadError {
                last = e
                continue
            } catch let e as URLError {
                last = e
                // The server isn't there at all: no use trying its other paths.
                if [.cannotFindHost, .cannotConnectToHost, .dnsLookupFailed].contains(e.code) { break }
                continue
            }
            let t = Portal.str(js, "token")
            token = t.isEmpty ? mine : t
            endpoint = ep
            try await profile(ep)
            return
        }
        if let e = last as? LoadError, case .status(let code) = e {
            throw LoadError.empty("No MAC portal answers at that address (HTTP \(code)). Check the link your provider gave.")
        }
        if let last { throw last }
        throw LoadError.empty("No MAC portal answers at that address. Check the link your provider gave.")
    }

    private func profile(_ ep: String) async throws {
        let now = Int64(Date().timeIntervalSince1970)
        let metrics = #"{"mac":"\#(mac)","sn":"\#(ident.sn)","model":"MAG250","type":"STB","uid":"","random":""}"#
        let text = try await request(ep, [
            ("type", "stb"), ("action", "get_profile"), ("hd", "1"),
            ("ver", "ImageDescription: 0.2.18-r23-250; ImageDate: Thu Sep 13 11:31:16 EEST 2018; PORTAL version: 5.6.2; API Version: JS API version: 343; STB API version: 146; Player Engine version: 0x58c"),
            ("num_banks", "2"), ("sn", ident.sn), ("stb_type", "MAG250"), ("client_type", "STB"), ("image_version", "218"),
            ("video_out", "hdmi"), ("device_id", ident.deviceId), ("device_id2", ident.deviceId), ("signature", ident.signature),
            ("auth_second_step", "1"), ("hw_version", "1.7-BD-00"), ("not_valid_token", "0"), ("metrics", metrics),
            ("hw_version_2", ident.hw2), ("timestamp", "\(now)"), ("api_signature", "262"), ("prehash", ""),
        ])
        if Portal.refused(text) { throw LoadError.empty(Portal.refusedText) }
        if let js = Portal.js(text) as? [String: Any] {
            let t = Portal.str(js, "token")
            if !t.isEmpty { token = t }
        }
    }

    /// One call to the portal's API; a forgotten session is started again once.
    public func call(_ params: [(String, String)]) async throws -> Any? {
        for attempt in 0...1 {
            if endpoint == nil || token.isEmpty { try await connect() }
            guard let ep = endpoint else { throw LoadError.empty("No MAC portal answers at that address") }
            let text: String
            do {
                text = try await request(ep, params)
            } catch LoadError.status(let code) where attempt == 0 && (code == 401 || code == 403) {
                token = ""
                continue
            }
            if Portal.refused(text) {
                if attempt == 0 { token = ""; continue }
                throw LoadError.empty(Portal.refusedText)
            }
            return Portal.js(text)
        }
        throw LoadError.empty(Portal.refusedText)
    }

    /// Checks the portal takes this MAC: a session and its live TV genres.
    public func check() async throws {
        try await connect()
        if try await call([("type", "itv"), ("action", "get_genres")]) == nil {
            throw LoadError.empty("The portal answered, but not like a MAC portal. Check the link your provider gave.")
        }
    }

    private func allPages(_ params: [(String, String)], limit: Int) async throws -> [[String: Any]] {
        let first = Portal.page(try await call(params + [("p", "1")]))
        var got = first.items
        if first.items.isEmpty { return got }
        var p = 2
        while p <= first.pages && got.count < limit {
            let page = Portal.page(try await call(params + [("p", "\(p)")]))
            if page.items.isEmpty { break }
            got += page.items
            p += 1
        }
        return got
    }

    /// Live channels, films and series, and what the list leaves out for films and series (by item id).
    /// Films and series are optional: a portal that fails there still gives its live TV.
    public func loadAll(progress: (@Sendable (Int) -> Void)? = nil, step: (@Sendable (LoadStep) -> Void)? = nil) async throws -> ([Channel], [String: PortalExtra]) {
        var out: [Channel] = []
        var ids = Set<String>()
        var extras: [String: PortalExtra] = [:]

        var genres: [String: String] = [:]
        do {
            for (k, v) in Portal.categories(try await call([("type", "itv"), ("action", "get_genres")])) { genres[k] = v }
        } catch {
            if (error as? LoadError) == .empty(Portal.refusedText) { throw error }
        }
        step?(.connected(ends: nil))
        var live = Portal.page(try await call([("type", "itv"), ("action", "get_all_channels")])).items
        if live.isEmpty {
            live = try await allPages([("type", "itv"), ("action", "get_ordered_list"), ("genre", "*"), ("force_ch_link_check", ""),
                                       ("fav", "0"), ("sortby", "number"), ("hd", "0")], limit: 50_000)
        }
        let root = self.root
        for o in live {
            let sid = Portal.str(o, "id")
            let id = "l\(sid)"
            if sid.isEmpty || !ids.insert(id).inserted { continue }
            let cmd = Portal.str(o, "cmd")
            let days = Portal.archiveDays(o)
            out.append(Channel(
                id: id, name: Portal.str(o, "name").ifBlank("Channel \(sid)"),
                group: genres[Portal.str(o, "tv_genre_id")] ?? "Uncategorized",
                url: Portal.link(module: "itv", series: 0, cmd: cmd, ext: Portal.extOf(cmd)),
                logo: Portal.picture(Portal.str(o, "logo"), root: root), tvgId: Portal.str(o, "xmltv_id"), kind: .live,
                catchupDays: days, catchupType: days > 0 ? "stb" : ""))
        }
        progress?(out.count)
        step?(PlaylistLoader.summary(.live, out))
        let lives = out.count

        var budget = Portal.maxTitles
        for module in ["vod", "series"] {
            do {
                let cats = Portal.categories(try await call([("type", module), ("action", "get_categories")]))
                for (catId, catName) in cats where budget > 0 {
                    let items: [[String: Any]]
                    do {
                        items = try await allPages([("type", module), ("action", "get_ordered_list"), ("category", catId), ("genre", catId),
                                                    ("sortby", "added"), ("fav", "0"), ("hd", "0"), ("not_ended", "0"), ("abc", "*"),
                                                    ("years", "*"), ("search", "")], limit: max(budget, 1))
                    } catch {
                        if (error as? LoadError) == .empty(Portal.refusedText) { throw error }
                        continue // one category that fails leaves the others
                    }
                    budget -= items.count
                    for o in items { addTitle(o, group: catName, module: module, root: root, out: &out, ids: &ids, extras: &extras) }
                    progress?(out.count)
                    // (Portals keep films and series in either list: they count together until both are read.)
                    step?(.coming(module == "vod" ? .movie : .series, out.count - lives))
                }
            } catch {
                if (error as? LoadError) == .empty(Portal.refusedText) && out.isEmpty { throw error }
                // films and series are optional
            }
        }
        step?(PlaylistLoader.summary(.movie, out))
        step?(PlaylistLoader.summary(.series, out))
        return (out, extras)
    }

    private func addTitle(_ o: [String: Any], group: String, module: String, root: String,
                          out: inout [Channel], ids: inout Set<String>, extras: inout [String: PortalExtra]) {
        let sid = Portal.str(o, "id").ifBlank(Portal.str(o, "video_id"))
        if sid.isEmpty { return }
        let cmd = Portal.str(o, "cmd")
        var e = PortalExtra()
        e.plot = String(Portal.str(o, "description").prefix(600))
        let year = String(Portal.str(o, "year").prefix(4))
        e.year = year.allSatisfy(\.isNumber) ? year : ""
        e.director = Portal.str(o, "director")
        e.cast = Portal.str(o, "actors")
        e.genre = Portal.str(o, "genres_str")
        e.poster = Portal.picture(Portal.str(o, "screenshot_uri"), root: root)
        let rating = Portal.str(o, "rating_imdb").ifBlank(Portal.str(o, "rating_kinopoisk"))
        e.rating = rating == "0" || rating == "N/A" ? "" : rating
        if let mins = Int(Portal.str(o, "time")), mins > 0 { e.duration = "\(mins) min" }
        e.cmd = cmd
        e.episodes = Portal.episodes(o)
        e.module = module
        let name = Portal.str(o, "name").ifBlank(Portal.str(o, "o_name"))
        let added = Portal.addedOf(Portal.str(o, "added"))
        if module == "series" || Portal.isSeries(o) {
            let key = (module == "series" ? "x" : "v") + sid
            let id = "s\(key)"
            guard ids.insert(id).inserted else { return }
            extras[id] = e
            out.append(Channel(id: id, name: name.ifBlank("Series \(sid)"), group: group, url: "", logo: e.poster,
                               kind: .series, seriesId: key, added: added, rating: e.rating))
        } else {
            let id = "m\(sid)"
            guard ids.insert(id).inserted else { return }
            extras[id] = e
            out.append(Channel(id: id, name: name.ifBlank("Film \(sid)"), group: group,
                               url: Portal.link(module: "vod", series: 0, cmd: cmd, ext: Portal.extOf(cmd)),
                               logo: e.poster, kind: .movie, added: added, rating: e.rating))
        }
    }

    /// A series' seasons and episodes ([seriesId] as listed: "v…" in the films list, "x…" in the series part).
    public func seriesInfo(_ seriesId: String, extra: PortalExtra?) async throws -> SeriesInfo {
        let id = String(seriesId.dropFirst())
        let modules = seriesId.hasPrefix("x") ? ["series", "vod"] : ["vod", "series"]
        var seasons: [Int: [Channel]] = [:]
        let root = self.root

        func episode(_ season: Int, _ n: Int, _ name: String, _ cmd: String, _ logo: String = "") -> Channel {
            Channel(id: "e\(seriesId)_\(season)_\(n)", name: name.ifBlank("Episode \(n)"), group: "Season \(season)",
                    url: Portal.link(module: "vod", series: n, cmd: cmd, ext: Portal.extOf(cmd)), logo: logo,
                    kind: .series, seriesId: seriesId, info: "S\(season) · E\(n)")
        }
        func isRefused(_ e: Error) -> Bool { (e as? LoadError) == .empty(Portal.refusedText) }

        for module in modules {
            var found: [[String: Any]] = []
            do {
                found = try await allPages([("type", module), ("action", "get_ordered_list"), ("movie_id", id),
                                            ("season_id", "0"), ("episode_id", "0")], limit: 2_000)
            } catch {
                if isRefused(error) { throw error }
            }
            var seasonItems = found.filter { ["1", "true"].contains(Portal.str($0, "is_season")) || !Portal.episodes($0).isEmpty }
            if seasonItems.isEmpty { seasonItems = found.filter { Portal.str($0, "id") != id } }
            for (i, s) in seasonItems.enumerated() {
                let number = Portal.seasonNumber(s, fallback: i + 1)
                let eps = Portal.episodes(s)
                var list: [Channel] = []
                if !eps.isEmpty {
                    let cmd = Portal.str(s, "cmd").ifBlank(extra?.cmd ?? "")
                    list = eps.map { episode(number, $0, "Episode \($0)", cmd) }
                } else {
                    let movie = Portal.str(s, "video_id").ifBlank(Portal.str(s, "movie_id")).ifBlank(id)
                    var got: [[String: Any]] = []
                    do {
                        got = try await allPages([("type", module), ("action", "get_ordered_list"), ("movie_id", movie),
                                                  ("season_id", Portal.str(s, "id")), ("episode_id", "0")], limit: 2_000)
                    } catch {
                        if isRefused(error) { throw error }
                    }
                    for (j, e) in got.enumerated() {
                        let n = Int(Portal.str(e, "series_number")) ?? (j + 1)
                        let cmd = Portal.str(e, "cmd")
                        if cmd.isEmpty { continue }
                        list.append(episode(number, n, Portal.str(e, "name").ifBlank("Episode \(n)"), cmd,
                                            Portal.picture(Portal.str(e, "screenshot_uri"), root: root)))
                    }
                }
                if !list.isEmpty {
                    var seen = Set<String>()
                    seasons[number] = list.filter { seen.insert($0.id).inserted }.sorted { epNum($0) < epNum($1) }
                }
            }
            if !seasons.isEmpty { break }
        }
        if seasons.isEmpty, let extra, !extra.episodes.isEmpty, !extra.cmd.isEmpty {
            seasons[1] = extra.episodes.map { episode(1, $0, "Episode \($0)", extra.cmd) }
        }
        if seasons.isEmpty { throw LoadError.empty("The portal sent no episodes for this series") }
        return SeriesInfo(plot: extra?.plot ?? "", cover: extra?.poster ?? "",
                          seasons: seasons.keys.sorted().map { Season(number: $0, episodes: seasons[$0]!) },
                          genre: extra?.genre ?? "", cast: extra?.cast ?? "", year: extra?.year ?? "", rating: extra?.rating ?? "")
    }

    private func epNum(_ c: Channel) -> Int {
        guard let r = c.info.range(of: "E", options: .backwards) else { return 0 }
        return Int(c.info[r.upperBound...]) ?? 0
    }

    /// The link to play now (they last a short while): asked of the portal for each play.
    public func playLink(_ link: Portal.Link) async throws -> String {
        if link.module == "tv_archive" {
            let parts = link.cmd.split(separator: "@", maxSplits: 1).map(String.init)
            return try await archiveLink(chId: parts.first ?? "", startSec: parts.count > 1 ? Int64(parts[1]) ?? 0 : 0)
        }
        let js = try await call([("type", link.module), ("action", "create_link"), ("cmd", link.cmd),
                                 ("series", link.series > 0 ? "\(link.series)" : ""), ("forced_storage", "undefined"),
                                 ("disable_ad", "0"), ("download", "0"), ("force_ch_link_check", "0")]) as? [String: Any]
        let url = Portal.cmdUrl(js.map { Portal.str($0, "url") } ?? "").ifBlank(Portal.cmdUrl(js.map { Portal.str($0, "cmd") } ?? ""))
        if !url.isEmpty { return url }
        let given = Portal.cmdUrl(link.cmd)
        if Portal.direct(given) { return given }
        switch js.map({ Portal.str($0, "error") }) ?? "" {
        case "limit": throw LoadError.empty("Too many devices are watching on this account right now")
        case "nothing_to_play": throw LoadError.empty("The portal has nothing to play for this")
        case "link_fault": throw LoadError.empty("The portal couldn't make a link for this")
        default: throw LoadError.empty("The portal gave no link to play")
        }
    }

    /// A recorded programme: the day's archive list gives its id (the days around are tried too), then a
    /// tv_archive link for "auto /media/<id>.mpg", as set-top boxes ask.
    public func archiveLink(chId: String, startSec: Int64) async throws -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        var days: [String] = []
        for d in [0, -1, 1] as [Int64] {
            let s = f.string(from: Date(timeIntervalSince1970: Double(startSec + d * 86_400)))
            if !days.contains(s) { days.append(s) }
        }
        var found: (String, Bool)?
        outer: for day in days {
            for p in 1...8 {
                let page = Portal.page(try await call([("type", "epg"), ("action", "get_simple_data_table"), ("ch_id", chId),
                                                       ("date", day), ("p", "\(p)")]))
                if let hit = Portal.archiveEntry(page.items, startSec: startSec) { found = hit; break outer }
                if page.items.isEmpty || p >= page.pages { break }
            }
        }
        guard let hit = found else { throw LoadError.empty("The portal has no recording of this programme") }
        let id = hit.0
        if !hit.1 { throw LoadError.empty("The portal didn't record this programme") }
        let js = try await call([("type", "tv_archive"), ("action", "create_link"), ("cmd", "auto /media/\(id).mpg"),
                                 ("series", ""), ("forced_storage", ""), ("disable_ad", "0"), ("download", "0")]) as? [String: Any]
        let url = Portal.cmdUrl(js.map { Portal.str($0, "url") } ?? "").ifBlank(Portal.cmdUrl(js.map { Portal.str($0, "cmd") } ?? ""))
        if url.isEmpty { throw LoadError.empty("The portal gave no link for this recording") }
        return url
    }

    /// "Still here": some portals stop a stream after a few minutes without it.
    public func stillHere() async {
        _ = try? await call([("type", "watchdog"), ("action", "get_events"), ("event_active_id", "0"), ("init", "0"), ("cur_play_type", "1")])
    }

    public func account(now: Int64 = nowMs()) async throws -> Account {
        guard let js = try await call([("type", "account_info"), ("action", "get_main_info")]) as? [String: Any] else {
            return Account(status: "Active", checkedAt: now)
        }
        let end = ["end_date", "expire_billing_date", "subscribed_till", "phone"].lazy.compactMap { Portal.endDate(Portal.str(js, $0)) }.first
        return Account(status: "Active", expires: end, checkedAt: now)
    }

    /// The portal's guide for the next [hours] hours: channel id ("l…") → programmes.
    public func guide(hours: Int) async throws -> [String: [Program]] {
        guard let js = try await call([("type", "itv"), ("action", "get_epg_info"), ("period", "\(hours)")]) as? [String: Any],
              let data = js["data"] as? [String: Any] else { return [:] }
        var out: [String: [Program]] = [:]
        for (chId, list) in data {
            let progs = (list as? [Any] ?? []).compactMap { el -> Program? in
                guard let o = el as? [String: Any], let s = Int64(Portal.str(o, "start_timestamp")),
                      let e = Int64(Portal.str(o, "stop_timestamp")), e > s else { return nil }
                return Program(start: s * 1000, stop: e * 1000, title: Portal.str(o, "name"), desc: Portal.str(o, "descr"))
            }.sorted { $0.start < $1.start }
            if !progs.isEmpty { out["l\(chId)"] = progs }
        }
        return out
    }
}
