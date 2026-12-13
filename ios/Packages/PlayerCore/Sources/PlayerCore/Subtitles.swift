import Foundation

/// One line of subtitles on screen, from [start] to [end] (ms).
public struct Cue: Equatable, Sendable {
    public var start: Int64
    public var end: Int64
    public var text: String
    public init(start: Int64, end: Int64, text: String) { self.start = start; self.end = end; self.text = text }
}

/// SRT and WebVTT files, read into cues the player draws itself (so they work with Apple's player too).
public enum SubtitleFile {
    private static let timing = try! NSRegularExpression(
        pattern: #"((?:\d{1,2}:)?\d{1,2}:\d{2})[,.](\d{1,3})\s*-->\s*((?:\d{1,2}:)?\d{1,2}:\d{2})[,.](\d{1,3})"#)
    private static let tags = try! NSRegularExpression(pattern: #"<[^>]*>|\{\\[^}]*\}"#)

    /// The cues of an SRT or WebVTT file, in time order.
    public static func parse(_ text: String) -> [Cue] {
        let clean = text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        var out: [Cue] = []
        for block in clean.components(separatedBy: "\n\n") {
            let lines = block.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
            guard let at = lines.firstIndex(where: { $0.contains("-->") }) else { continue }
            let line = lines[at]
            let r = NSRange(line.startIndex..., in: line)
            guard let m = timing.firstMatch(in: line, range: r),
                  let a = Range(m.range(at: 1), in: line), let am = Range(m.range(at: 2), in: line),
                  let b = Range(m.range(at: 3), in: line), let bm = Range(m.range(at: 4), in: line),
                  let start = ms(String(line[a]), String(line[am])), let end = ms(String(line[b]), String(line[bm])) else { continue }
            let body = lines[(at + 1)...].map { strip($0) }.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
            if body.isEmpty || end <= start { continue }
            out.append(Cue(start: start, end: end, text: body.joined(separator: "\n")))
        }
        return out.sorted { $0.start < $1.start }
    }

    /// What shows at [ms] (two cues at once go one under the other).
    public static func text(_ cues: [Cue], at ms: Int64) -> String? {
        // The last cue starting at or before [ms], found by halving.
        var lo = 0, hi = cues.count
        while lo < hi {
            let mid = (lo + hi) / 2
            if cues[mid].start <= ms { lo = mid + 1 } else { hi = mid }
        }
        var shown: [String] = []
        var i = lo - 1
        while i >= 0 && shown.count < 3 {
            if cues[i].end > ms { shown.insert(cues[i].text, at: 0) }
            if ms - cues[i].start > 30_000 { break }
            i -= 1
        }
        return shown.isEmpty ? nil : shown.joined(separator: "\n")
    }

    private static func ms(_ hms: String, _ frac: String) -> Int64? {
        let parts = hms.split(separator: ":").compactMap { Int64($0) }
        guard !parts.isEmpty else { return nil }
        var secs: Int64 = 0
        for p in parts { secs = secs * 60 + p }
        let f = String((frac + "00").prefix(3))
        return secs * 1000 + (Int64(f) ?? 0)
    }

    private static func strip(_ s: String) -> String {
        let r = NSRange(s.startIndex..., in: s)
        return tags.stringByReplacingMatches(in: s, range: r, withTemplate: "")
            .replacingOccurrences(of: "&amp;", with: "&").replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">").replacingOccurrences(of: "&nbsp;", with: " ")
    }

    /// A subtitle file's bytes as text: UTF-8 (or 16) when it is, else the old code page of its
    /// language (Arabic files are often Windows-1256), as Android reads them.
    public static func decode(_ data: Data, language: String) -> String {
        let b = [UInt8](data.prefix(3))
        if b.starts(with: [0xEF, 0xBB, 0xBF]) { return String(decoding: data.dropFirst(3), as: UTF8.self) }
        if b.starts(with: [0xFF, 0xFE]) || b.starts(with: [0xFE, 0xFF]) {
            return (String(data: data, encoding: .utf16) ?? "").replacingOccurrences(of: "\u{FEFF}", with: "")
        }
        if let s = String(data: data, encoding: .utf8) { return s }
        let page: UInt32
        switch String(language.lowercased().prefix(2)) {
        case "ar", "fa", "ur": page = 0x0506 // kCFStringEncodingWindowsArabic
        case "ru", "uk", "bg", "sr", "mk", "be": page = 0x0502 // WindowsCyrillic
        case "el": page = 0x0503 // WindowsGreek
        case "tr": page = 0x0504 // WindowsLatin5
        case "he": page = 0x0505 // WindowsHebrew
        case "pl", "cs", "sk", "hu", "ro", "hr", "sl": page = 0x0501 // WindowsLatin2
        case "lt", "lv", "et": page = 0x0507 // WindowsBalticRim
        case "vi": page = 0x0508 // WindowsVietnamese
        case "th": page = 0x041D // DOSThai (Windows-874)
        default: page = 0x0500 // WindowsLatin1
        }
        let enc = String.Encoding(rawValue: CFStringConvertEncodingToNSStringEncoding(page))
        return String(data: data, encoding: enc) ?? String(data: data, encoding: .isoLatin1) ?? ""
    }
}

/// A subtitle OpenSubtitles.com has for a film or episode.
public struct SubtitleResult: Identifiable, Equatable, Sendable {
    public var fileId: Int64
    public var language: String
    public var release: String
    public var downloads: Int
    public var id: Int64 { fileId }
    public init(fileId: Int64, language: String, release: String, downloads: Int) {
        self.fileId = fileId; self.language = language; self.release = release; self.downloads = downloads
    }
}

/// OpenSubtitles.com (REST API v1), as on Android: for films and episodes whose stream has no
/// subtitles. Needs the person's own free API key; logging in raises the daily download limit.
public struct OpenSubtitles: Sendable {
    public var apiKey: String
    public var user: String
    public var pass: String
    public var agent: String
    let session: URLSession

    static let base = "https://api.opensubtitles.com/api/v1"

    public enum Problem: LocalizedError, Equatable {
        case badKey, loginFailed, needsLogin, limit(String), failed(String)
        public var errorDescription: String? {
            switch self {
            case .badKey: return "OpenSubtitles didn't accept the API key. Check it in Settings, under Online subtitles."
            case .loginFailed: return "OpenSubtitles login failed. Check the username and password."
            case .needsLogin: return "Log in to OpenSubtitles in Settings, under Online subtitles, to download subtitles."
            case .limit(let reset): return "Today's subtitle downloads are used up" + (reset.isEmpty ? "." : " (more in \(reset)).")
            case .failed(let s): return s
            }
        }
    }

    public init(apiKey: String, user: String, pass: String, version: String, session: URLSession = .shared) {
        self.apiKey = apiKey; self.user = user; self.pass = pass; self.session = session
        agent = "ThePlayer v\(version)"
    }

    /// "EN - The Matrix (1999) [4K]" → ("the matrix", "1999"), as Android cleans titles.
    public static func cleanTitle(_ name: String) -> (String, String?) {
        func re(_ p: String, _ o: NSRegularExpression.Options = []) -> NSRegularExpression { try! NSRegularExpression(pattern: p, options: o) }
        func sub(_ s: String, _ r: NSRegularExpression, _ with: String) -> String {
            r.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: with)
        }
        let yearRe = re(#"\b(19|20)\d{2}\b"#)
        var year: String?
        if let m = yearRe.firstMatch(in: name, range: NSRange(name.startIndex..., in: name)), let r = Range(m.range, in: name) {
            year = String(name[r])
        }
        var t = sub(name, re(#"^\s*[\[(]?[A-Za-z]{2,3}[\])]?\s*(?:[|\-–]\s+|:\s*)"#), "")
        t = sub(t, re(#"[\[(][^\])]*[\])]"#), " ")
        t = sub(t, re(#"\b(4k|uhd|fhd|hd|sd|1080p|720p|2160p|multi|vostfr|subbed|dubbed|hevc|x265|x264)\b"#, [.caseInsensitive]), " ")
        if let year { t = t.replacingOccurrences(of: year, with: " ") }
        t = sub(t, re(#"[._]+"#), " ")
        t = sub(t, re(#"\s+"#), " ")
        t = t.trimmingCharacters(in: CharacterSet(charactersIn: " -|:"))
        return (t, year)
    }

    /// The search address: the API wants lower-case parameters in alphabetical order.
    public static func searchURL(title: String, year: String?, season: Int?, episode: Int?, languages: [String]) -> URL? {
        var p: [(String, String)] = []
        if let episode { p.append(("episode_number", "\(episode)")) }
        p.append(("languages", languages.map { $0.lowercased() }.joined(separator: ",")))
        p.append(("order_by", "download_count"))
        p.append(("query", title.lowercased()))
        if let season { p.append(("season_number", "\(season)")) }
        if let year, !year.isEmpty, season == nil { p.append(("year", year)) }
        var c = URLComponents(string: base + "/subtitles")
        c?.queryItems = p.map { URLQueryItem(name: $0.0, value: $0.1) }
        return c?.url
    }

    /// Search results from the API's answer.
    public static func results(_ data: Data) -> [SubtitleResult] {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let items = root["data"] as? [[String: Any]] else { return [] }
        return items.compactMap { item in
            guard let a = item["attributes"] as? [String: Any],
                  let file = (a["files"] as? [[String: Any]])?.first,
                  let id = (file["file_id"] as? NSNumber)?.int64Value ?? Int64(file["file_id"] as? String ?? "") else { return nil }
            let release = (a["release"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? (file["file_name"] as? String ?? "")
            return SubtitleResult(fileId: id, language: a["language"] as? String ?? "", release: release,
                                  downloads: (a["download_count"] as? NSNumber)?.intValue ?? 0)
        }
    }

    private func request(_ url: URL) -> URLRequest {
        var r = URLRequest(url: url, timeoutInterval: 30)
        r.setValue(apiKey, forHTTPHeaderField: "Api-Key")
        r.setValue(agent, forHTTPHeaderField: "User-Agent")
        r.setValue("application/json", forHTTPHeaderField: "Accept")
        return r
    }

    private func status(_ res: URLResponse) -> Int { (res as? HTTPURLResponse)?.statusCode ?? 0 }

    public func search(title: String, year: String?, season: Int?, episode: Int?, languages: [String]) async throws -> [SubtitleResult] {
        guard let url = Self.searchURL(title: title, year: year, season: season, episode: episode, languages: languages) else { return [] }
        let (data, res) = try await session.data(for: request(url))
        let code = status(res)
        if code == 401 || code == 403 { throw Problem.badKey }
        if !(200...299).contains(code) { throw Problem.failed("Subtitle search failed (error \(code)).") }
        return Self.results(data)
    }

    private func token() async throws -> String? {
        if user.isEmpty || pass.isEmpty { return nil }
        var r = request(URL(string: Self.base + "/login")!)
        r.httpMethod = "POST"
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.httpBody = try JSONSerialization.data(withJSONObject: ["username": user, "password": pass])
        let (data, res) = try await session.data(for: r)
        let code = status(res)
        if code == 401 { throw Problem.loginFailed }
        if !(200...299).contains(code) { throw Problem.failed("OpenSubtitles login failed (error \(code)).") }
        let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        return (root?["token"] as? String).flatMap { $0.isEmpty ? nil : $0 }
    }

    /// The subtitle file's text.
    public func download(_ result: SubtitleResult) async throws -> String {
        var r = request(URL(string: Self.base + "/download")!)
        r.httpMethod = "POST"
        r.setValue("application/json", forHTTPHeaderField: "Content-Type")
        r.httpBody = try JSONSerialization.data(withJSONObject: ["file_id": result.fileId])
        if let t = try await token() { r.setValue("Bearer \(t)", forHTTPHeaderField: "Authorization") }
        let (data, res) = try await session.data(for: r)
        let code = status(res)
        let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        if code == 406 || code == 429 { throw Problem.limit(root?["reset_time"] as? String ?? "") }
        if code == 401 { throw Problem.needsLogin }
        if !(200...299).contains(code) { throw Problem.failed("Subtitle download failed (error \(code)).") }
        guard let link = root?["link"] as? String, let url = URL(string: link) else {
            throw Problem.failed("OpenSubtitles sent no file.")
        }
        var get = URLRequest(url: url, timeoutInterval: 30)
        get.setValue(agent, forHTTPHeaderField: "User-Agent")
        let (file, fres) = try await session.data(for: get)
        if !(200...299).contains(status(fres)) { throw Problem.failed("The subtitle file didn't download (error \(status(fres))).") }
        return SubtitleFile.decode(file, language: result.language)
    }
}
