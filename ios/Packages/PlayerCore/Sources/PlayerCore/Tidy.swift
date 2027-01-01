import Foundation

/// Tidy channel list (Settings, off unless chosen), the same rules as Android's Tidy.kt:
/// - clean names: "AR: MBC 1 FHD ᴴᴰ" shows as "MBC 1", its quality as a small mark (live channels only;
///   the guide, favourites and everything else stay as they were: only the name on screen changes);
/// - merge duplicates: a group that lists the same channel in several qualities shows it once; the best
///   one plays, and the others stay ready as a fall-back ([Result.versions]).
/// Channels with different words in brackets ("(English)", "(Arabic)") are never merged; "(Backup)" and
/// quality tags don't count.
public enum Tidy {
    public struct Result: Sendable {
        /// What the lists show, in the playlist's order.
        public var shown: [Channel]
        /// Every channel, tidied (merged-away ones too, for favourites and recents that point at them).
        public var all: [Channel]
        /// A merged channel's versions, best quality first (itself included), by the shown one's id.
        public var versions: [String: [Channel]]
    }

    /// What tidying decided for a list, by places in it: small enough to save beside the list, so opening the app
    /// doesn't read every name again (some dozen patterns a channel: seconds on a provider's list).
    public struct Plan: Sendable, Equatable {
        /// The names shown in place of the provider's, by place.
        public var names: [Int32: Clean] = [:]
        /// What the lists show, in order; nil: everything as it came.
        public var shown: [Int32]?
        /// A merged channel's versions, best first.
        public var versions: [[Int32]] = []
        public init() {}
    }

    public static func apply(_ list: [Channel], clean: Bool, merge: Bool) -> Result {
        result(list, plan(list, clean: clean, merge: merge))
    }

    /// [plan] carried out on the list it was made for.
    public static func result(_ list: [Channel], _ plan: Plan) -> Result {
        var tidied = list
        for (i, c) in plan.names where Int(i) < list.count { tidied[Int(i)] = list[Int(i)].tidied(c.display, quality: c.quality) }
        var versions: [String: [Channel]] = [:]
        for v in plan.versions {
            let all = v.filter { Int($0) < list.count }.map { tidied[Int($0)] }
            if let best = all.first { versions[best.id] = all }
        }
        let shown = plan.shown.map { $0.filter { Int($0) < list.count }.map { tidied[Int($0)] } } ?? tidied
        return Result(shown: shown, all: tidied, versions: versions)
    }

    public static func plan(_ list: [Channel], clean: Bool, merge: Bool) -> Plan {
        var plan = Plan()
        guard clean || merge else { return plan }
        // Each live channel's name and merge key: the slow part, shared among the phone's cores.
        let live = list.indices.filter { list[$0].kind == .live && !isHeading(list[$0].name) }
        let read = inParallel(live) { i -> (Clean?, String?) in
            let ch = list[i]
            return (clean ? Self.clean(ch.name) : nil, merge && !ch.url.isEmpty ? mergeKey(ch) : nil)
        }
        if clean {
            for (n, i) in live.enumerated() { if let c = read[n].0, c.display != list[i].name { plan.names[Int32(i)] = c } }
        }
        guard merge else { return plan }
        var order: [String] = []
        var byKey: [String: [Int]] = [:]
        for (n, i) in live.enumerated() {
            guard let key = read[n].1 else { continue }
            if byKey[key] == nil { order.append(key) }
            byKey[key, default: []].append(i)
        }
        var hidden = Set<Int>()
        var shownAt: [Int: Int] = [:]
        for key in order {
            guard let at = byKey[key], at.count >= 2 else { continue }
            let ranks = Dictionary(uniqueKeysWithValues: at.map { ($0, qualityRank(list[$0])) })
            let best = at.sorted { a, b in ranks[a]! != ranks[b]! ? ranks[a]! > ranks[b]! : a < b }
            // The best version takes the place of the first one the playlist lists.
            shownAt[at[0]] = best[0]
            for i in at.dropFirst() { hidden.insert(i) }
            plan.versions.append(best.map(Int32.init))
        }
        if !plan.versions.isEmpty {
            plan.shown = list.indices.lazy.filter { !hidden.contains($0) }.map { Int32(shownAt[$0] ?? $0) }
        }
        return plan
    }

    private final class Pieces<B>: @unchecked Sendable {
        let lock = NSLock()
        var parts: [[B]]
        init(_ n: Int) { parts = Array(repeating: [], count: n) }
    }

    /// [work] on every item, on all the cores, in the items' order.
    static func inParallel<A: Sendable, B: Sendable>(_ items: [A], _ work: @Sendable @escaping (A) -> B) -> [B] {
        let piece = 1_000
        if items.count <= piece { return items.map(work) }
        let pieces = (items.count + piece - 1) / piece
        let out = Pieces<B>(pieces)
        DispatchQueue.concurrentPerform(iterations: pieces) { k in
            let part = items[(k * piece)..<min((k + 1) * piece, items.count)].map(work)
            out.lock.lock(); out.parts[k] = part; out.lock.unlock()
        }
        return out.parts.flatMap { $0 }
    }

    /// A live channel's name as Tidy shows it, and its quality mark (only when the name changed).
    public struct Clean: Sendable, Equatable {
        public var display: String
        public var quality: String?
        public init(display: String, quality: String?) { self.display = display; self.quality = quality }
    }

    /// Names already cleaned, by the provider's name: cleaning gives the same answer every time.
    private final class Memo: @unchecked Sendable {
        let lock = NSLock()
        var names: [String: Clean] = [:]
    }
    private static let memo = Memo()

    public static func clean(_ raw: String) -> Clean {
        memo.lock.lock()
        let kept = memo.names[raw]
        memo.lock.unlock()
        if let kept { return kept }
        let display = cleanName(raw)
        let c = Clean(display: display, quality: display == raw ? nil : qualityLabel(raw))
        memo.lock.lock()
        if memo.names.count > 200_000 { memo.names.removeAll() }
        memo.names[raw] = c
        memo.lock.unlock()
        return c
    }

    /// A provider's heading listed among the channels ("#### SKY CINEMA HD/4K ####", "======"): three marks or
    /// more at both ends. Kept as it is (its words are the heading) and never merged with another heading.
    public static func isHeading(_ name: String) -> Bool {
        let marks: Set<Character> = ["#", "=", "*", "~", "_", "-", "•", "★", "◆", "|"]
        let t = name.trimmingCharacters(in: .whitespaces)
        guard t.count >= 4 else { return false }
        return t.prefix(3).allSatisfy(marks.contains) && t.suffix(3).allSatisfy(marks.contains)
    }

    /// Same group, same channel (country and name without quality tags), same words in brackets.
    static func mergeKey(_ ch: Channel) -> String? {
        if normName(ch.name).isEmpty { return nil }
        let brackets = BRACKETED.matches(in: ch.name)
            .map { m -> String in
                let inner = m.group(0).trimmingCharacters(in: CharacterSet(charactersIn: "()[] "))
                return nameWords(inner).joined(separator: " ")
            }
            .filter { !$0.isEmpty }
            .sorted()
        return ch.group + "|" + sameChannelKey(ch) + "|" + brackets.joined(separator: ",")
    }

    private static let BRACKETED = Pattern(#"[\[(][^\])]*[\])]"#)
    // Provider labels in front ("AR: ", "|AR| ", "[AE] ", "AR - "): capitals only, so "Up: The Movie" stays.
    private static let PREFIX = Pattern(
        #"^\s*(?:[\[(|]\s*[A-Z]{2,3}(?:[ /-][A-Z]{2,3})?\s*[\])|]|[A-Z]{2,3}(?:[ /-][A-Z]{2,3})?\s*(?:[|:▎┃•]|\s[-–—]))\s*[|:▎┃•\-–—]*\s*"#
    )
    // ...and a language written out ("KANNADA: UDAYA MOVIES"), with a colon or a bar only.
    private static let LANGUAGE = Pattern(
        #"^\s*[\[(|]?\s*(?:KANNADA|HINDI|TAMIL|TELUGU|MALAYALAM|MARATHI|BENGALI|BANGLA|PUNJABI|GUJARATI|URDU|ARABIC|ENGLISH|FRENCH|GERMAN|SPANISH|ITALIAN|PORTUGUESE|TURKISH|PERSIAN|KURDISH|RUSSIAN|POLISH|GREEK|ALBANIAN)\s*[\])]?\s*[|:▎┃]+\s*(?=\S)"#
    )
    private static let QUALITY_WORD = Pattern(
        #"(?i)(?<![\p{L}\p{N}])(fhd|uhd|hd|sd|4k|8k|hevc|h\.?26[45]|1080[pi]?|720p|2160p|50 ?fps|60 ?fps|hq|lq|hdr|full ?hd|ultra ?hd|backup)(?![\p{L}\p{N}])"#
    )
    private static let TAG_BRACKET = Pattern(
        #"(?i)[\[(]\s*(?:(?:fhd|uhd|hd|sd|4k|8k|hevc|h\.?26[45]|1080[pi]?|720p|2160p|50 ?fps|60 ?fps|hq|lq|hdr|backup|multi[ -]?subs?|vip)[\s/,+-]*)+[\])]"#
    )
    private static let SUPERSCRIPT = Pattern(#"[\x{1D00}-\x{1DBF}\x{2070}-\x{209F}\x{24B6}-\x{24E9}]+"#)
    private static let DECOR = Pattern(#"[★☆●◉○◆◇■□▶►▪▫♦✦✪❤|]+"#)
    private static let EMPTY_BRACKETS = Pattern(#"\(\s*\)|\[\s*]"#)
    private static let SPACES = Pattern(#"\s+"#)
    private static let HD_WORD = Pattern(#"(?i)(?<![\p{L}\p{N}])(hd|720p)(?![\p{L}\p{N}])"#)
    private static let EDGES = CharacterSet(charactersIn: "-–—:·|,./")

    /// "AR: MBC 1 FHD ᴴᴰ" → "MBC 1"; "|UK| BBC One (Backup)" → "BBC One". Never empty.
    public static func cleanName(_ raw: String) -> String {
        var t = PREFIX.replace(LANGUAGE.replace(raw, with: ""), with: "")
        t = SUPERSCRIPT.replace(t, with: " ")
        t = TAG_BRACKET.replace(t, with: " ")
        t = QUALITY_WORD.replace(t, with: " ")
        t = DECOR.replace(t, with: " ")
        t = EMPTY_BRACKETS.replace(t, with: " ")
        t = SPACES.replace(t, with: " ")
        t = t.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: EDGES).trimmingCharacters(in: .whitespaces)
        return t.isEmpty ? raw.trimmingCharacters(in: .whitespaces) : t
    }

    /// "4K", "FHD", "HD", "SD" when the provider's name says so.
    public static func qualityLabel(_ raw: String) -> String? {
        var s = raw
        for m in SUPERSCRIPT.matches(in: raw).reversed() {
            if let r = Range(m.m.range, in: s) { s.replaceSubrange(r, with: m.group(0).decomposedStringWithCompatibilityMapping) }
        }
        switch qualityRank(Channel(id: "", name: s, group: "", url: "")) {
        case 4: return "4K"
        case 3: return "FHD"
        case 1: return "SD"
        default: return HD_WORD.contains(s) ? "HD" : nil
        }
    }
}
