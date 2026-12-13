import Foundation

/// Where a recording stands (Android's `RecState`).
public enum RecState: String, Codable, Sendable {
    case scheduled = "SCHEDULED", recording = "RECORDING", done = "DONE", failed = "FAILED"
}

/// A recording: planned, being made, or saved on this iPhone. Same fields as Android's `Recording`.
public struct Recording: Codable, Hashable, Identifiable, Sendable {
    public var id: String
    public var playlistId: String
    public var channelId: String
    public var channelName: String
    public var logo: String
    /// The programme's name (or the channel's, recorded without a programme).
    public var title: String
    public var desc: String
    /// When recording starts and stops (with the minutes early and late).
    public var start: Int64
    public var stop: Int64
    /// The programme's own times, to show; 0 when it was recorded without one.
    public var progStart: Int64
    public var progStop: Int64
    /// Android: record from this time when its pause buffer still has it. The iPhone records from now.
    public var from: Int64
    public var url: String
    public var userAgent: String
    public var referrer: String
    /// A replay saved from the provider's archive (not live).
    public var replay: Bool
    public var state: RecState
    /// The file's name in the recordings folder (Android keeps a whole path).
    public var file: String
    public var size: Int64
    /// Why it stopped early or failed, shown under it.
    public var note: String
    /// The series rule that planned it, if any.
    public var ruleId: String
    public var startedAt: Int64
    public var endedAt: Int64
    public var addedAt: Int64

    public init(id: String, playlistId: String, channel ch: Channel, program: Program?, start: Int64, stop: Int64,
                url: String, userAgent: String, ruleId: String = "", replay: Bool = false, now: Int64) {
        self.id = id; self.playlistId = playlistId; channelId = ch.id; channelName = ch.name; logo = ch.logo
        title = (program?.title).flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : $0 } ?? ch.name
        desc = program?.desc ?? ""
        self.start = start; self.stop = stop; progStart = program?.start ?? 0; progStop = program?.stop ?? 0; from = 0
        self.url = url; self.userAgent = userAgent; referrer = ch.referrer; self.replay = replay
        state = .scheduled; file = ""; size = 0; note = ""; self.ruleId = ruleId; startedAt = 0; endedAt = 0; addedAt = now
    }

    /// "this programme", for keeping a series rule from planning it twice.
    public var slot: String { "\(channelId)|\(progStart > 0 ? progStart : start)" }

    private enum CodingKeys: String, CodingKey {
        case id, playlistId, channelId, channelName, logo, title, desc, start, stop, progStart, progStop, from, url
        case userAgent, referrer, replay, state, file, size, note, ruleId, startedAt, endedAt, addedAt
    }

    public init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        func s(_ k: CodingKeys) -> String { (try? c.decodeIfPresent(String.self, forKey: k)) ?? "" }
        func n(_ k: CodingKeys) -> Int64 { (try? c.decodeIfPresent(Int64.self, forKey: k)) ?? 0 }
        id = try c.decode(String.self, forKey: .id)
        playlistId = s(.playlistId); channelId = s(.channelId); channelName = s(.channelName); logo = s(.logo)
        title = s(.title); desc = s(.desc); url = s(.url); userAgent = s(.userAgent); referrer = s(.referrer)
        file = s(.file); note = s(.note); ruleId = s(.ruleId)
        start = n(.start); stop = n(.stop); progStart = n(.progStart); progStop = n(.progStop); from = n(.from)
        size = n(.size); startedAt = n(.startedAt); endedAt = n(.endedAt); addedAt = n(.addedAt)
        replay = (try? c.decodeIfPresent(Bool.self, forKey: .replay)) ?? false
        state = (try? c.decodeIfPresent(RecState.self, forKey: .state)) ?? .scheduled
    }
}

/// "Record series": every programme with this name on this channel.
public struct SeriesRule: Codable, Hashable, Identifiable, Sendable {
    public var id: String
    public var playlistId: String
    public var channelId: String
    public var channelName: String
    public var title: String
    public var logo: String
    public var addedAt: Int64

    public init(id: String, playlistId: String, channelId: String, channelName: String, title: String, logo: String = "", addedAt: Int64) {
        self.id = id; self.playlistId = playlistId; self.channelId = channelId; self.channelName = channelName
        self.title = title; self.logo = logo; self.addedAt = addedAt
    }

    /// Android leaves out fields at their defaults (logo, addedAt), so those may be missing.
    public init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        playlistId = (try? c.decodeIfPresent(String.self, forKey: .playlistId)) ?? ""
        channelId = (try? c.decodeIfPresent(String.self, forKey: .channelId)) ?? ""
        channelName = (try? c.decodeIfPresent(String.self, forKey: .channelName)) ?? ""
        title = (try? c.decodeIfPresent(String.self, forKey: .title)) ?? ""
        logo = (try? c.decodeIfPresent(String.self, forKey: .logo)) ?? ""
        addedAt = (try? c.decodeIfPresent(Int64.self, forKey: .addedAt)) ?? 0
    }

    private enum CodingKeys: String, CodingKey { case id, playlistId, channelId, channelName, title, logo, addedAt }
}

public struct RecordBook: Codable, Equatable, Sendable {
    public var recordings: [Recording] = []
    public var rules: [SeriesRule] = []
    /// Programmes a rule planned that were cancelled by hand (their slot): not planned again.
    public var skipped: [String] = []

    public init() {}

    public init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        recordings = (try? c.decodeIfPresent([Recording].self, forKey: .recordings)) ?? []
        rules = (try? c.decodeIfPresent([SeriesRule].self, forKey: .rules)) ?? []
        skipped = (try? c.decodeIfPresent([String].self, forKey: .skipped)) ?? []
    }

    private enum CodingKeys: String, CodingKey { case recordings, rules, skipped }
}

/// Series rules: which programmes in the guide they mean (Android's `RecordRules`).
public enum RecordRules {
    /// A programme name to compare: small letters and digits, single spaces.
    public static func key(_ title: String) -> String {
        title.lowercased().map { $0.isLetter || $0.isNumber ? String($0) : " " }.joined()
            .split(separator: " ").joined(separator: " ")
    }

    /// The programme is the rule's show: the same name, or its name and then more ("The Show: Part 2").
    public static func matches(_ rule: SeriesRule, _ prog: Program) -> Bool {
        let want = key(rule.title)
        guard !want.isEmpty else { return false }
        let have = key(prog.title)
        return have == want || have.hasPrefix(want + " ")
    }

    /// Recordings the rules ask for that aren't planned yet: programmes coming up in the next
    /// [horizonMs] (or under way) on each rule's channel.
    public static func plan(_ book: RecordBook, playlistId: String, programsOf: (String) -> [Program]?, now: Int64,
                            horizonMs: Int64, make: (SeriesRule, Program) -> Recording?) -> [Recording] {
        var taken = Set(book.recordings.map(\.slot))
        taken.formUnion(book.skipped)
        var out: [Recording] = []
        for rule in book.rules where rule.playlistId == playlistId {
            guard let programs = programsOf(rule.channelId) else { continue }
            for p in programs {
                if p.stop <= now || p.start > now + horizonMs { continue }
                if !matches(rule, p) { continue }
                let slot = "\(rule.channelId)|\(p.start)"
                if taken.contains(slot) { continue }
                guard let r = make(rule, p) else { continue }
                taken.insert(slot)
                out.append(r)
            }
        }
        return out
    }

    /// A file name for a recording: "2026-12-13 21-00 BBC One - The News.ts" (odd characters taken out).
    public static func fileName(_ r: Recording, timeZone: TimeZone = .current) -> String {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = timeZone
        f.dateFormat = "yyyy-MM-dd HH-mm"
        let day = f.string(from: Date(timeIntervalSince1970: Double(r.progStart > 0 ? r.progStart : r.start) / 1000))
        let bad = CharacterSet(charactersIn: "\\/:*?\"<>|").union(.controlCharacters)
        let cleaned = "\(day) \(r.channelName) - \(r.title)".unicodeScalars.map { bad.contains($0) ? " " : String($0) }.joined()
        return String(cleaned.split(separator: " ").joined(separator: " ").prefix(120))
    }
}

/// Just enough of HLS (.m3u8) to save a stream: a master playlist's versions and a media playlist's
/// parts, with their AES-128 keys and fMP4 headers. A port of Android's `Hls`.
public enum Hls {
    public struct Variant: Equatable, Sendable { public var uri: String; public var bandwidth: Int64; public var audioGroup: String? }
    public struct Master: Sendable { public var variants: [Variant]; public var separateAudio: Set<String> }
    public struct Key: Equatable, Sendable { public var method: String; public var uri: String?; public var iv: [UInt8]? }
    public struct Segment: Equatable, Sendable {
        public var uri: String
        public var durationMs: Int64
        public var sequence: Int64
        public var key: Key?
        /// The fMP4 header these parts need (EXT-X-MAP), if any.
        public var map: String?
    }
    public struct Media: Sendable { public var targetMs: Int64; public var segments: [Segment]; public var ended: Bool }

    public static func isPlaylist(_ text: String) -> Bool {
        text.trimmingCharacters(in: CharacterSet(charactersIn: "\u{FEFF} \r\n\t")).hasPrefix("#EXTM3U")
    }

    public static func isMaster(_ text: String) -> Bool {
        lines(text).contains { $0.hasPrefix("#EXT-X-STREAM-INF") }
    }

    public static func parseMaster(_ text: String, base: String) -> Master {
        var variants: [Variant] = []
        var separate = Set<String>()
        var pending: [String: String]?
        for line in lines(text) {
            if line.hasPrefix("#EXT-X-STREAM-INF:") {
                pending = attributes(after(line))
            } else if line.hasPrefix("#EXT-X-MEDIA:") {
                let a = attributes(after(line))
                if a["TYPE"]?.uppercased() == "AUDIO", let uri = a["URI"], !uri.isEmpty, let g = a["GROUP-ID"] { separate.insert(g) }
            } else if line.isEmpty || line.hasPrefix("#") {
                continue
            } else if let a = pending {
                variants.append(Variant(uri: resolve(base, line), bandwidth: Int64(a["BANDWIDTH"] ?? "") ?? 0, audioGroup: a["AUDIO"]))
                pending = nil
            }
        }
        return Master(variants: variants, separateAudio: separate)
    }

    /// The version to save: the best one whose sound is in the same parts as its picture.
    public static func pick(_ m: Master) -> Variant? {
        m.variants.filter { $0.audioGroup == nil || !m.separateAudio.contains($0.audioGroup!) }.max { $0.bandwidth < $1.bandwidth }
    }

    public static func parseMedia(_ text: String, base: String) -> Media {
        var segments: [Segment] = []
        var target: Int64 = 6000
        var sequence: Int64 = 0
        var duration: Int64 = 0
        var key: Key?
        var map: String?
        var ended = false
        for line in lines(text) {
            if line.hasPrefix("#EXT-X-TARGETDURATION:") {
                target = Int64((Double(after(line).trimmingCharacters(in: .whitespaces)) ?? 6) * 1000)
            } else if line.hasPrefix("#EXT-X-MEDIA-SEQUENCE:") {
                sequence = Int64(after(line).trimmingCharacters(in: .whitespaces)) ?? 0
            } else if line.hasPrefix("#EXTINF:") {
                let d = after(line).split(separator: ",", maxSplits: 1, omittingEmptySubsequences: false).first ?? ""
                duration = Int64((Double(d.trimmingCharacters(in: .whitespaces)) ?? 0) * 1000)
            } else if line.hasPrefix("#EXT-X-KEY:") {
                let a = attributes(after(line))
                let method = (a["METHOD"] ?? "").uppercased()
                key = method.isEmpty || method == "NONE" ? nil : Key(method: method, uri: a["URI"].map { resolve(base, $0) }, iv: a["IV"].flatMap(hex))
            } else if line.hasPrefix("#EXT-X-MAP:") {
                map = attributes(after(line))["URI"].map { resolve(base, $0) }
            } else if line.hasPrefix("#EXT-X-ENDLIST") {
                ended = true
            } else if line.isEmpty || line.hasPrefix("#") {
                continue
            } else {
                segments.append(Segment(uri: resolve(base, line), durationMs: duration, sequence: sequence, key: key, map: map))
                sequence += 1
                duration = 0
            }
        }
        return Media(targetMs: target, segments: segments, ended: ended)
    }

    /// `A=1,B="x,y",C=z` → map (quotes taken off, names in capitals).
    public static func attributes(_ s: String) -> [String: String] {
        var out: [String: String] = [:]
        let c = Array(s)
        var i = 0
        while i < c.count {
            guard let eq = c[i...].firstIndex(of: "=") else { break }
            let name = String(c[i ..< eq]).trimmingCharacters(in: .whitespaces)
                .trimmingCharacters(in: CharacterSet(charactersIn: ",")).trimmingCharacters(in: .whitespaces)
            var j = eq + 1
            let value: String
            if j < c.count && c[j] == "\"" {
                let end = c[(j + 1)...].firstIndex(of: "\"") ?? c.count
                value = String(c[(j + 1) ..< end])
                j = end + 1
            } else {
                let end = c[j...].firstIndex(of: ",") ?? c.count
                value = String(c[j ..< end]).trimmingCharacters(in: .whitespaces)
                j = end
            }
            if !name.isEmpty { out[name.uppercased()] = value }
            i = j + 1
        }
        return out
    }

    public static func resolve(_ base: String, _ ref: String) -> String {
        if let b = URL(string: base), let u = URL(string: ref.replacingOccurrences(of: " ", with: "%20"), relativeTo: b) {
            return u.absoluteString
        }
        if ref.hasPrefix("http://") || ref.hasPrefix("https://") { return ref }
        let cut = base.range(of: "/", options: .backwards).map { String(base[..<$0.lowerBound]) } ?? base
        return cut + "/" + ref
    }

    /// An AES-128 IV: the one given (0x…), else the part's number as 16 bytes.
    public static func iv(_ key: Key, sequence: Int64) -> [UInt8] {
        if let iv = key.iv { return iv }
        var b = [UInt8](repeating: 0, count: 16)
        var v = UInt64(bitPattern: sequence)
        for k in stride(from: 15, through: 8, by: -1) {
            b[k] = UInt8(v & 0xFF)
            v >>= 8
        }
        return b
    }

    static func hex(_ s: String) -> [UInt8]? {
        var h = s
        if h.hasPrefix("0x") || h.hasPrefix("0X") { h.removeFirst(2) }
        guard !h.isEmpty, h.count <= 32 else { return nil }
        let padded = Array(String(repeating: "0", count: 32 - h.count) + h)
        var out: [UInt8] = []
        for i in 0 ..< 16 {
            guard let v = UInt8(String(padded[i * 2 ... i * 2 + 1]), radix: 16) else { return nil }
            out.append(v)
        }
        return out
    }

    private static func lines(_ text: String) -> [String] {
        text.split(omittingEmptySubsequences: false, whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }
    }

    private static func after(_ line: String) -> String {
        guard let i = line.firstIndex(of: ":") else { return "" }
        return String(line[line.index(after: i)...])
    }
}
