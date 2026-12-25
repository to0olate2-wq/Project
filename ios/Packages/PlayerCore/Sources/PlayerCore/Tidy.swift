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

    public static func apply(_ list: [Channel], clean: Bool, merge: Bool) -> Result {
        let tidied = clean ? cleanAll(list) : list
        if !merge { return Result(shown: tidied, all: tidied, versions: [:]) }
        var order: [String] = []
        var byKey: [String: [Int]] = [:]
        for (i, ch) in list.enumerated() where ch.kind == .live && !ch.url.isEmpty && !isHeading(ch.name) {
            guard let key = mergeKey(ch) else { continue }
            if byKey[key] == nil { order.append(key) }
            byKey[key, default: []].append(i)
        }
        var hidden = Set<Int>()
        var shownAt: [Int: Int] = [:]
        var versions: [String: [Channel]] = [:]
        for key in order {
            guard let at = byKey[key], at.count >= 2 else { continue }
            let ranks = Dictionary(uniqueKeysWithValues: at.map { ($0, qualityRank(list[$0])) })
            let best = at.sorted { a, b in ranks[a]! != ranks[b]! ? ranks[a]! > ranks[b]! : a < b }
            // The best version takes the place of the first one the playlist lists.
            shownAt[at[0]] = best[0]
            for i in at.dropFirst() { hidden.insert(i) }
            versions[tidied[best[0]].id] = best.map { tidied[$0] }
        }
        var shown: [Channel] = []
        shown.reserveCapacity(list.count - hidden.count)
        for i in tidied.indices where !hidden.contains(i) { shown.append(tidied[shownAt[i] ?? i]) }
        return Result(shown: shown, all: tidied, versions: versions)
    }

    /// A live channel's name as Tidy shows it, and its quality mark (only when the name changed).
    public struct Clean: Sendable, Equatable {
        public var display: String
        public var quality: String?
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

    private static func cleanAll(_ list: [Channel]) -> [Channel] {
        list.map { ch in
            guard ch.kind == .live, !isHeading(ch.name) else { return ch }
            let c = clean(ch.name)
            return c.display == ch.name ? ch : ch.tidied(c.display, quality: c.quality)
        }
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
        var t = PREFIX.replace(raw, with: "")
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
