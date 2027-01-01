import Foundation

// Ways to show what a playlist has, as Android's Discover.kt (8.34): one poster per title, collections found in
// names, the sports hub and films on now. No network; tested in DiscoverTests.

private extension String {
    /// Kotlin's trim(): whitespace off both ends.
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }

    /// Kotlin's trim(chars): those characters off both ends.
    func trimmed(_ chars: String) -> String { trimmingCharacters(in: CharacterSet(charactersIn: chars)) }

    /// The text before UTF-16 offset [n] (regular expressions count in UTF-16).
    func prefix16(_ n: Int) -> String { (self as NSString).substring(to: n) }
    func suffix16(from n: Int) -> String { (self as NSString).substring(from: n) }
    var length16: Int { (self as NSString).length }
}

/// A space as the patterns' \s may see it (no-break spaces too).
private func spaceLike(_ c: Character) -> Bool { c.isWhitespace }

/// Titles as providers write them: cleaned for comparing ("EN - The Matrix (1999) 4K" → "The Matrix", 1999).
public enum TitleMatch {
    private static let marks = Pattern(#"\p{Mn}+"#)
    private static let notLetters = Pattern(#"[^\p{L}\p{N}]+"#)
    private static let bracketed = Pattern(#"\[[^\]]*\]"#)
    private static let spaces = Pattern(#"\s+"#)
    private static let tags: Set<String> = [
        "4k", "8k", "uhd", "fhd", "hd", "sd", "hevc", "x265", "x264", "h264", "h265", "h.264", "h.265", "2160p", "1080p", "720p", "480p",
        "multi", "multisub", "sub", "subs", "dub", "dubbed", "vf", "vostfr", "vost", "hdr", "hdr10", "dv", "imax", "remastered", "extended",
    ]
    private static let leadBracket = Pattern(#"^\s*(\[[^\]]{1,12}\]|\|[^|]{1,12}\||\{[^}]{1,12}\})\s*"#)
    private static let leadCode = Pattern(#"^\s*(?:[A-Z]{2}\s*[-:|•]|(?:[A-Z]{3}|[48]K|VOD|MULTI)\s*(?:\||\s-))\s*"#)
    private static let trailTag = Pattern(
        #"[\s\-|•]*[\[(]?\b(4k|8k|uhd|fhd|hd|sd|hevc|x265|x264|h\.?26[45]|2160p|1080p|720p|480p|multi|multisub|subs?|dub(bed)?|vf|vostfr|vost|hdr10?|dv|imax|remastered|extended)\b[\])]?\s*$"#,
        caseInsensitive: true)
    // (For what is written on the screen: words a real name can end with go only in brackets.)
    private static let shownTag = Pattern(
        #"(?:[\s\-|•]*[\[(](?:4k|8k|uhd|fhd|hd|sd|hevc|x26[45]|h\.?26[45]|\d{3,4}p|multi|multisub|subs?|dub(?:bed)?|vf|vostfr|vost|hdr(?:10)?|dv|imax|remastered|extended)[\])]|[\s\-|•]+(?:4k|8k|uhd|fhd|hd|sd|hevc|x26[45]|h\.?26[45]|\d{3,4}p|multisub|vostfr|hdr(?:10)?))\s*$"#,
        caseInsensitive: true)
    private static let yearInBrackets = Pattern(#"[(\[]\s*((?:19|20)\d{2})\s*[)\]]"#)
    private static let yearAnywhere = Pattern(#"(?<!\d)((?:19|20)\d{2})(?!\d)"#)

    public static func currentYear() -> Int { Calendar(identifier: .gregorian).component(.year, from: Date()) }

    /// Letters and digits only, lower case, without accents ("Amélie" = "amelie", "&" = "and").
    public static func norm(_ s: String) -> String {
        if s.unicodeScalars.allSatisfy({ $0.value < 128 }) {
            var b = ""
            b.reserveCapacity(s.utf8.count + 4)
            var gap = false
            for c in s.unicodeScalars {
                let v = c.value
                if (v >= 97 && v <= 122) || (v >= 48 && v <= 57) || (v >= 65 && v <= 90) {
                    if gap && !b.isEmpty { b.append(" ") }
                    gap = false
                    b.unicodeScalars.append(v >= 65 && v <= 90 ? Unicode.Scalar(v + 32)! : c)
                } else if c == "&" {
                    if !b.isEmpty { b.append(" ") }
                    b.append("and")
                    gap = true
                } else {
                    gap = true
                }
            }
            return b
        }
        let plain = marks.replace(s.lowercased().decomposedStringWithCanonicalMapping, with: "")
        return notLetters.replace(plain.replacingOccurrences(of: "&", with: " and "), with: " ").trimmed
    }

    /// A year in a title: the last one in brackets, else the last one not in the future.
    public static func yearIn(_ name: String, _ thisYear: Int) -> Int? {
        if !name.contains("20") && !name.contains("19") { return nil }
        let found = yearInBrackets.matches(in: name).last
            ?? yearAnywhere.matches(in: name).last { (Int($0.group(1)) ?? 0) <= thisYear + 1 }
        guard let y = found.flatMap({ Int($0.group(1)) }), y <= thisYear + 1 else { return nil }
        return y
    }

    /// Its last word is a tag like "4K" or "(HDR)".
    private static func endsWithTag(_ s: String) -> Bool {
        let a = Array(s)
        var end = a.count
        while end > 0 && (a[end - 1].isWhitespace || a[end - 1] == ")" || a[end - 1] == "]") { end -= 1 }
        var start = end
        while start > 0 && (a[start - 1].isLetter || a[start - 1].isNumber || a[start - 1] == ".") { start -= 1 }
        if end <= start { return false }
        let word = String(a[start..<end]).lowercased()
        let afterDot = word.split(separator: ".", omittingEmptySubsequences: false).last.map(String.init) ?? word
        return tags.contains(word) || tags.contains(afterDot)
    }

    /// "Dune 4K HDR" → "Dune": the quality words at a name's end, gone.
    static func withoutEndTags(_ name: String) -> String {
        var s = name
        for _ in 0..<4 {
            if !endsWithTag(s) { break }
            let cut = shownTag.replace(s, with: "")
            if cut == s || cut.trimmed.isEmpty { break }
            s = cut
        }
        return s
    }

    /// "|AR| Dune", "[EN] Dune" → "Dune".
    static func withoutBracketLead(_ s: String) -> String { leadMark(s, bracket: true) ? leadBracket.replace(s, with: "") : s }

    /// Whether the lead patterns could match: a bracket first ([bracket]) or two capitals (or 4K / 8K).
    static func leadMark(_ s: String, bracket: Bool) -> Bool {
        let a = Array(s)
        var i = 0
        while i < a.count && spaceLike(a[i]) { i += 1 }
        if i >= a.count { return false }
        let c = a[i]
        if bracket { return c == "[" || c == "|" || c == "{" }
        guard i + 1 < a.count else { return false }
        let d = a[i + 1]
        func cap(_ x: Character) -> Bool { x >= "A" && x <= "Z" }
        return (cap(c) && cap(d)) || ((c == "4" || c == "8") && d == "K")
    }

    /// Spaces other than single plain ones between words.
    static func oddSpaces(_ s: String) -> Bool {
        let a = Array(s)
        for i in a.indices {
            if a[i] == " " {
                if i + 1 < a.count && spaceLike(a[i + 1]) { return true }
            } else if spaceLike(a[i]) {
                return true
            }
        }
        return false
    }

    /// "EN - The Matrix (1999) 4K" → ("The Matrix", 1999); "|AR| Breaking Bad" → ("Breaking Bad", nil).
    public static func clean(_ raw: String, thisYear: Int = currentYear()) -> (String, Int?) {
        var s = raw.trimmed
        for _ in 0..<3 {
            let before = s
            if leadMark(s, bracket: true) { s = leadBracket.replace(s, with: "") }
            if leadMark(s, bracket: false) { s = leadCode.replace(s, with: "") }
            if s == before { break }
        }
        for _ in 0..<4 {
            if !endsWithTag(s) { break }
            s = trailTag.replace(s, with: "")
        }
        let year = yearIn(s, thisYear)
        if let year {
            // The year and its brackets go; a name that is only a year ("1917") stays.
            let inBrackets = Pattern(#"\s*[(\[]\s*\#(year)\s*[)\]]"#)
            let after = Pattern(#"(?<=\S)\s+\#(year)\b"#)
            var without = inBrackets.replace(s, with: "")
            if without == s { without = after.replace(s, with: "") }
            if !norm(without).isEmpty { s = without }
        }
        for _ in 0..<4 {
            if !endsWithTag(s) { break }
            s = trailTag.replace(s, with: "")
        }
        if s.contains("[") { s = bracketed.replace(s, with: " ") }
        if oddSpaces(s) { s = spaces.replace(s, with: " ") }
        s = s.trimmed.trimmed("-|:•·").trimmed
        return (s, year)
    }
}

/// One poster per film or series: providers list the same title several times ("EN - Dune (2021)", "4K - Dune
/// (2021)"). Copies share their cleaned name and year.
public enum Versions {
    private static let lead = Pattern(#"^\s*([A-Za-z0-9][A-Za-z0-9+/_ -]{0,14}?)\s*[|:–—-]\s+"#)
    private static let tagWords: Set<String> = [
        "MULTI", "SUB", "SUBS", "VIP", "4K", "8K", "3D", "UHD", "FHD", "HD", "SD", "HEVC", "DUB", "DUBBED", "VF", "VO", "VOST", "VOSTFR",
        "NF", "AMZ", "LAT", "ENG", "ARA", "ARB", "TUR", "HDR", "IMAX", "CAM", "TS", "WEB", "BLURAY", "NEW",
    ]
    private static let wordSplit = Pattern(#"[^\p{L}\p{N}+]+"#)

    /// "MULTI-SUB | Dune (2021)" → "Dune (2021)": a provider's tags in front, gone.
    public static func withoutTags(_ name: String) -> String {
        guard markThenSpace(name), let m = lead.first(in: name) else { return name }
        let words = m.group(1).split(whereSeparator: { "-+/_ ".contains($0) }).map(String.init)
        let tags = !words.isEmpty && words.allSatisfy { w in
            tagWords.contains(w.uppercased()) || ((words.count > 1 ? 1...3 : 2...3).contains(w.count) && w.allSatisfy { $0.isUppercase })
        }
        let end = m.m.range.location + m.m.range.length
        return tags && end < name.length16 ? name.suffix16(from: end) : name
    }

    /// Languages and countries as providers write them before a name. (For what is shown only these go: "CSI - Miami" stays.)
    private static let codes: Set<String> = [
        "AR", "EN", "FR", "DE", "ES", "IT", "PT", "TR", "NL", "PL", "RU", "GR", "RO", "AL", "SE", "NO", "DK", "FI", "HU", "CZ", "BG", "HR", "RS", "IL",
        "IN", "PK", "IR", "KU", "JP", "KR", "CN", "TH", "PH", "BR", "MX", "US", "UK", "GB", "CA", "AU", "EG", "SA", "AE", "MA", "DZ", "TN", "LB", "SY", "IQ",
        "KSA", "UAE", "USA", "ENG", "ARA", "ARB", "FRA", "GER", "DEU", "ITA", "SPA", "ESP", "POR", "TUR", "HIN", "IND", "PAK", "URD", "PER", "KUR", "LAT", "EX",
    ]
    private static let yearAtEnd = Pattern(#"\s*[(\[]\s*((?:19|20)\d{2})\s*[)\]]\s*$"#)

    private final class Shown: @unchecked Sendable {
        let lock = NSLock()
        var names: [String: String] = [:]
    }
    private static let shownNames = Shown()

    /// A film's or series' name as the pages write it: "AR-IN-S - Ek Villain Returns (2022) 4K" → "Ek Villain Returns
    /// (2022)". Worked out as it is shown (and kept), so a playlist opens no slower for it. Never empty.
    public static func shown(_ raw: String) -> String {
        shownNames.lock.lock()
        let kept = shownNames.names[raw]
        shownNames.lock.unlock()
        if let kept { return kept }
        let name = makeShown(raw)
        shownNames.lock.lock()
        if shownNames.names.count > 6_000 { shownNames.names.removeAll() }
        shownNames.names[raw] = name
        shownNames.lock.unlock()
        return name
    }

    private static func makeShown(_ raw: String) -> String {
        var s = raw.trimmed
        for _ in 0..<3 {
            let before = s
            s = TitleMatch.withoutBracketLead(s)
            if markThenSpace(s), let m = lead.first(in: s) {
                let words = m.group(1).split(whereSeparator: { "-+/_ ".contains($0) }).map(String.init)
                let end = m.m.range.location + m.m.range.length
                let known = words.contains { codes.contains($0) || tagWords.contains($0.uppercased()) }
                let all = words.allSatisfy { codes.contains($0) || tagWords.contains($0.uppercased()) || ($0.count == 1 && words.count > 1 && $0.allSatisfy(\.isUppercase)) }
                let rest = end < s.length16 ? s.suffix16(from: end) : ""
                // ("IT - Chapter Two" is the film's own name.)
                if known, all, !rest.trimmed.isEmpty, !(words == ["IT"] && rest.lowercased().hasPrefix("chapter")) { s = rest }
            }
            if s == before { break }
        }
        s = TitleMatch.withoutEndTags(s)
        if let y = yearAtEnd.first(in: s) {
            let name = TitleMatch.withoutEndTags(String(s[..<y.range.lowerBound])).trimmed
            if !name.isEmpty { s = "\(name) (\(y.group(1)))" }
        }
        if TitleMatch.oddSpaces(s) { s = s.split(whereSeparator: \.isWhitespace).joined(separator: " ") }
        s = s.trimmed.trimmed("-|:•·").trimmed
        return s.isEmpty ? raw.trimmed : s
    }

    /// One of the lead marks followed by a space somewhere in [s].
    static func markThenSpace(_ s: String) -> Bool {
        let a = Array(s)
        guard a.count > 1 else { return false }
        for i in 0..<(a.count - 1) where "|:-–—".contains(a[i]) {
            if a[i + 1].isWhitespace { return true }
        }
        return false
    }

    /// A title's cleaned name and year.
    public static func title(_ name: String, thisYear: Int = TitleMatch.currentYear()) -> (String, Int?) {
        TitleMatch.clean(withoutTags(name), thisYear: thisYear)
    }

    /// What copies of one title share; nil for what can't have copies (live channels, episodes, short names).
    public static func key(_ ch: Channel, thisYear: Int = TitleMatch.currentYear()) -> String? {
        let tag: String
        if ch.kind == .movie && !ch.url.isEmpty {
            tag = "m"
        } else if ch.kind == .series && ch.isSeriesFolder {
            tag = "s"
        } else {
            return nil
        }
        let (name, year) = title(ch.name, thisYear: thisYear)
        let n = TitleMatch.norm(name)
        if n.count < 2 { return nil }
        return "\(tag)|\(n)|\(year.map(String.init) ?? "")"
    }

    /// Each title with copies: id → its key (titles listed once aren't in it).
    public static func keys(_ list: [Channel], thisYear: Int = TitleMatch.currentYear()) -> [String: String] {
        var count: [String: Int] = [:]
        var keyOf: [String?] = []
        keyOf.reserveCapacity(list.count)
        for ch in list {
            let k = key(ch, thisYear: thisYear)
            keyOf.append(k)
            if let k { count[k, default: 0] += 1 }
        }
        var out: [String: String] = [:]
        for (i, ch) in list.enumerated() {
            if let k = keyOf[i], (count[k] ?? 0) >= 2 { out[ch.id] = k }
        }
        return out
    }

    /// [list] with each title once (its first copy), in the same order.
    public static func oneEach(_ list: [Channel], _ keys: [String: String]) -> [Channel] {
        if keys.isEmpty { return list }
        var seen = Set<String>()
        return list.filter { ch in keys[ch.id].map { seen.insert($0).inserted } ?? true }
    }

    /// What tells a copy apart ("EN - Dune (2021) 4K" → "EN · 4K"), else its group; unique among [copies].
    public static func labels(_ copies: [Channel], thisYear: Int = TitleMatch.currentYear()) -> [String] {
        let raw: [String] = copies.map { ch in
            let (name, year) = title(ch.name, thisYear: thisYear)
            let titleWords = Set(TitleMatch.norm(name).split(separator: " ").map(String.init))
            var seen = Set<String>()
            let words = wordSplit.replace(ch.name, with: " ").split(separator: " ").map(String.init).filter { w in
                !w.isEmpty && !titleWords.contains(TitleMatch.norm(w)) && w != year.map(String.init) && seen.insert(w.uppercased()).inserted
            }
            let label = words.joined(separator: " · ")
            return label.isEmpty ? (ch.group.trimmed.isEmpty ? "Version" : ch.group) : label
        }
        let first: [String] = raw.enumerated().map { i, label in
            let g = copies[i].group
            if raw.filter({ $0 == label }).count > 1 && !g.trimmed.isEmpty && label != g { return "\(label) · \(g)" }
            return label
        }
        return first.enumerated().map { i, label in raw.filter { $0 == label }.count > 1 ? "\(label) \(i + 1)" : label }
    }
}

/// Collections of films, found in their names: "Toy Story", "Toy Story 2"; "John Wick: Chapter 4"; "The Godfather
/// Part II". Two films or more, at least one named as a sequel or a part.
public enum Collections {
    private static let mark = Pattern(
        #"[\s:–—-]+(?:(?:part|chapter|episode|vol(?:ume)?\.?|الجزء|جزء)\s*)?"#
            + #"(?:\d{1,2}|[ivx]{1,5}|one|two|three|four|five|six|seven|eight|nine|ten|الأول|الثاني|الثالث|الرابع|الخامس)\s*$"#,
        caseInsensitive: true)
    private static let subtitleDash = Pattern(#"\s[-–—]\s"#)
    private static let markWords = ["one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
                                    "الأول", "الثاني", "الثالث", "الرابع", "الخامس"]
    private static let sequel = Pattern(#"(\d{1,2}|\b[ivx]{1,5})\s*$"#, caseInsensitive: true)
    private static let roman = ["i": 1, "ii": 2, "iii": 3, "iv": 4, "v": 5, "vi": 6, "vii": 7, "viii": 8, "ix": 9, "x": 10]

    /// "John Wick: Chapter 3 - Parabellum" → ("John Wick", true); "Heat" → ("Heat", false).
    public static func stem(_ title: String) -> (String, Bool) {
        var s = title.trimmed
        var marked = false
        if s.contains("-") || s.contains("–") || s.contains("—"), let d = subtitleDash.first(in: s), d.m.range.location >= 3 {
            s = s.prefix16(d.m.range.location).trimmed
            marked = true
        }
        if mayEndWithMark(s), let m = mark.first(in: s) {
            let left = s.prefix16(m.m.range.location).trimmed
            if TitleMatch.norm(left).count >= 3 {
                s = left
                marked = true
            }
        }
        if let colon = s.firstIndex(of: ":"), colon > s.startIndex {
            let left = String(s[..<colon]).trimmed
            if TitleMatch.norm(left).replacingOccurrences(of: " ", with: "").count >= 4 {
                s = left
                marked = true
            }
        }
        return (s.trimmed.trimmingTrailing(":-–—,").trimmed, marked)
    }

    /// Whether [s] can end with a sequel's mark (never false when it does).
    static func mayEndWithMark(_ s: String) -> Bool {
        let a = Array(s)
        var end = a.count
        while end > 0 && a[end - 1].isWhitespace { end -= 1 }
        if end == 0 { return false }
        if a[end - 1].isNumber { return true }
        var start = end
        while start > 0 && a[start - 1].isLetter { start -= 1 }
        if start == end { return false }
        let w = String(a[start..<end]).lowercased()
        guard let last = w.last else { return false }
        return last == "i" || last == "v" || last == "x" || markWords.contains { w.hasSuffix($0) }
    }

    public struct Collection: Sendable {
        public let name: String
        public let films: [Channel]
    }

    /// The collections in [movies] (each title once), the biggest first; their films oldest first.
    public static func find(_ movies: [Channel], thisYear: Int = TitleMatch.currentYear()) -> [Collection] {
        struct Film { let ch: Channel; let title: String; let year: Int?; let marked: Bool; let n: Int }
        var order: [String] = []
        var byStem: [String: [Film]] = [:]
        var n = 0
        for ch in movies where ch.kind == .movie {
            let (title, year) = Versions.title(ch.name, thisYear: thisYear)
            let (st, marked) = stem(title)
            let key = TitleMatch.norm(st)
            if key.replacingOccurrences(of: " ", with: "").count < 3 { continue }
            if byStem[key] == nil { order.append(key) }
            byStem[key, default: []].append(Film(ch: ch, title: title, year: year, marked: marked, n: n))
            n += 1
        }
        var out: [Collection] = []
        for key in order {
            let films = byStem[key] ?? []
            var seen = Set<String>()
            let distinct = films.filter { seen.insert(TitleMatch.norm($0.title) + "|" + ($0.year.map(String.init) ?? "")).inserted }
            if distinct.count < 2 || !distinct.contains(where: \.marked) { continue }
            let sorted = distinct.sorted { a, b in
                let ka = (a.year ?? Int.max, sequelNumber(a.title), a.title.count, a.n)
                let kb = (b.year ?? Int.max, sequelNumber(b.title), b.title.count, b.n)
                return ka < kb
            }
            out.append(Collection(name: commonName(sorted.map(\.title)), films: sorted.map(\.ch)))
        }
        return out.enumerated().sorted { a, b in
            if a.element.films.count != b.element.films.count { return a.element.films.count > b.element.films.count }
            if a.element.name != b.element.name { return a.element.name < b.element.name }
            return a.offset < b.offset
        }.map(\.element)
    }

    /// The words the films' names start with ("Mission: Impossible").
    static func commonName(_ titles: [String]) -> String {
        let split = titles.map { $0.split(separator: " ").map(String.init) }
        guard let first = split.first else { return "" }
        var n = 0
        while n < first.count && split.allSatisfy({ $0.count > n && TitleMatch.norm($0[n]) == TitleMatch.norm(first[n]) }) { n += 1 }
        let name = first.prefix(n).joined(separator: " ").trimmingTrailing(":-–—, ")
        return name.trimmed.isEmpty ? stem(titles[0]).0 : name
    }

    private static func sequelNumber(_ title: String) -> Int {
        guard let m = sequel.first(in: title.trimmed) else { return 1 }
        let v = m.group(0).trimmed.lowercased()
        return Int(v) ?? roman[v] ?? 1
    }
}

private extension String {
    /// Kotlin's trimEnd(chars).
    func trimmingTrailing(_ chars: String) -> String {
        var s = self
        while let last = s.last, chars.contains(last) { s.removeLast() }
        return s
    }
}

/// A match, a race or a film on now: what's on, when, and every channel showing it.
public struct OnNow: Sendable, Identifiable {
    public var id: String { "\(title)|\(start)" }
    public let title: String
    public let start: Int64
    public let stop: Int64
    public let channels: [Channel]
    public var sport: SportKind = .other

    public func live(_ now: Int64) -> Bool { now >= start && now < stop }
}

/// The sports hub: matches and races on now and later today, found in the guide of the sports channels. The same
/// match on several channels is one, with all of them. Only as good as the provider's guide.
public enum Sports {
    private static let sports = Pattern(
        #"(sport|bein|\bssc\b|espn|dazn|eurosport|arena|supersport|setanta|premier|laliga|la liga|bundesliga|serie a|ligue 1|"#
            + #"champions|football|soccer|futbol|fútbol|\bnba\b|\bnfl\b|\bnhl\b|\bmlb\b|\bufc\b|\bwwe\b|boxing|\bf1\b|formula|motogp|"#
            + #"tennis|golf|cricket|rugby|racing|رياض|كورة|كرة|ملاعب|الدوري)"#,
        caseInsensitive: true)
    private static let versus = Pattern(#"\S\s+(?:v|vs\.?|x|×|ضد)\s+\S"#, caseInsensitive: true)
    private static let event = Pattern(
        #"(grand prix|\bgp\b|\bufc\s?\d|fight night|\bfinal\b|derby|cl[aá]sico|qualifying|\brace\b|نهائي|ديربي|كلاسيكو)"#,
        caseInsensitive: true)
    private static let liveMark = Pattern(#"^\s*(?:live|en vivo|en direct|مباشر|\(l\)|\[live\])(?:\s|:|-|$)"#, caseInsensitive: true)
    private static let notLive = Pattern(
        #"(highlight|replay|review|preview|magazine|classic|rewind|best of|\bgoals\b|countdown|build-?up|\btalk|\bnews\b|studio|"#
            + #"documentary|ملخص|إعادة|اعادة|استوديو|تحليل)"#,
        caseInsensitive: true)
    private static let liveWord = Pattern(#"^\s*(?:live|en vivo|en direct|مباشر|\(l\)|\[live\])\s*[:\-–|]?\s*"#, caseInsensitive: true)

    public static func isSportsChannel(_ ch: Channel) -> Bool { sports.contains(ch.group) || sports.contains(ch.name) }

    /// A programme that is a match or a race, not talk about one.
    public static func isMatch(_ title: String) -> Bool {
        let t = title.trimmed
        if t.count < 5 || t.count > 120 || notLive.contains(t) { return false }
        return versus.contains(t) || event.contains(t) || liveMark.contains(t)
    }

    /// The name to show ("LIVE: Arsenal v Chelsea" → "Arsenal v Chelsea").
    public static func display(_ title: String) -> String {
        let d = liveWord.replace(title.trimmed, with: "").trimmed
        return d.isEmpty ? title.trimmed : d
    }

    private static let between = Pattern(#"\s+(?:v|vs\.?|x|×|ضد)\s+"#, caseInsensitive: true)
    private static let clubWord = Pattern(#"^(?:(?:fc|afc|sc|ac|cf|نادي)\s+)|(?:\s+(?:fc|afc|sc|cf|f\.c\.))$"#, caseInsensitive: true)

    /// The two sides of a match, without what stands around them ("Premier League: Arsenal v Chelsea - Week 9" →
    /// Arsenal, Chelsea); nil for a race, a final or anything else that isn't one against another.
    public static func sides(_ title: String) -> (String, String)? {
        let t = display(title)
        guard let r = between.first(in: t)?.range else { return nil }
        var home = String(t[..<r.lowerBound]), away = String(t[r.upperBound...])
        for mark in [": ", " | ", " - ", " – "] {
            if let m = home.range(of: mark, options: .backwards) { home = String(home[m.upperBound...]) }
        }
        for mark in [": ", " | ", " - ", " – ", " (", " [", ", ", "، "] {
            if let m = away.range(of: mark) { away = String(away[..<m.lowerBound]) }
        }
        home = home.trimmed
        away = away.trimmed
        // Longer than a name: a sentence with a "v" in it.
        guard !home.isEmpty, !away.isEmpty, home.count <= 34, away.count <= 34 else { return nil }
        return (home, away)
    }

    static func withoutClub(_ side: String) -> String {
        let n = clubWord.replace(side.trimmed, with: "").trimmed
        return n.count >= 2 ? n : side.trimmed
    }

    /// Two letters for a side's circle: "Harbour City" HC, "Arsenal FC" AR, "الأهلي" أه.
    public static func initials(_ side: String) -> String {
        let name = clubWord.replace(side.trimmed, with: "").trimmed
        var words = name.split(whereSeparator: { !$0.isLetter && !$0.isNumber }).map(String.init)
        words = words.map { $0.hasPrefix("ال") && $0.count > 3 ? String($0.dropFirst(2)) : $0 }
        guard let first = words.first else { return "?" }
        let arabic = first.unicodeScalars.first.map { (0x600...0x6FF).contains($0.value) } ?? false
        if words.count > 1, !arabic, let a = first.first, let b = words[1].first { return "\(a)\(b)".uppercased() }
        return String(first.prefix(2)).uppercased()
    }

    /// On now, then the next [ahead] ms (18 hours), soonest first; [limit] at most.
    public static func find(_ live: [Channel], _ epg: [String: [Program]], now: Int64,
                            ahead: Int64 = 18 * 3_600_000, limit: Int = 60) -> [OnNow] {
        if epg.isEmpty { return [] }
        var order: [String] = []
        var byKey: [String: [(Channel, Program)]] = [:]
        let until = now + ahead
        for ch in live where ch.kind == .live && isSportsChannel(ch) {
            guard let progs = epg[ch.epgKey] else { continue }
            for p in progs {
                if p.start > until { break }
                if p.stop <= now || !isMatch(p.title) { continue }
                let key = TitleMatch.norm(display(p.title)) + "|\(p.start / 900_000)"
                if byKey[key] == nil { order.append(key) }
                byKey[key, default: []].append((ch, p))
            }
        }
        return Self.merge(order.compactMap { byKey[$0] }, title: { display($0.title) },
                          sport: { ch, p in MatchWords.kind(display(p.title), desc: p.desc, channel: ch.name + " " + ch.group) })
            .sorted { a, b in
                let la = a.live(now), lb = b.live(now)
                if la != lb { return la }
                if a.start != b.start { return a.start < b.start }
                return a.title < b.title
            }
            .prefix(limit).map { $0 }
    }

    static func merge(_ groups: [[(Channel, Program)]], title: (Program) -> String,
                      sport: (Channel, Program) -> SportKind = { _, _ in .other }) -> [OnNow] {
        groups.compactMap { l in
            guard let (one, first) = l.first else { return nil }
            var seen = Set<String>()
            let chans = l.map(\.0).filter { seen.insert($0.id).inserted }
            return OnNow(title: title(first), start: l.map(\.1.start).min() ?? first.start,
                         stop: l.map(\.1.stop).max() ?? first.stop, channels: chans, sport: sport(one, first))
        }
    }
}

extension FilmsOnNow {
    private static let notFilm = Pattern(
        #"(trailer|making of|behind the scenes|coming soon|coming up|promo|teleshopping|infomercial|\bclosedown\b|off air|no longer available|not available|unavailable|to be announced|no (programme|program|info|information|guide|epg|data)\b|إعلان|اعلان|برومو)"#,
        caseInsensitive: true)

    /// Less than this left: nearly over, not worth starting.
    public static let minLeftMs: Int64 = 10 * 60_000

    /// Live channels showing a film now, the most left to watch first; the same film on several channels is one.
    public static func find(_ live: [Channel], _ epg: [String: [Program]], now: Int64, limit: Int = 30) -> [OnNow] {
        if epg.isEmpty { return [] }
        var order: [String] = []
        var byTitle: [String: [(Channel, Program)]] = [:]
        for ch in live where ch.kind == .live {
            guard let p = Epg.current(epg[ch.epgKey], now) else { continue }
            if !p.film && !isFilmChannel(ch) { continue }
            let title = p.title.trimmed
            if title.count < 2 || p.stop - now < minLeftMs || notFilm.contains(title) { continue }
            let n = TitleMatch.norm(title)
            let key = n.isEmpty ? title.lowercased() : n
            if byTitle[key] == nil { order.append(key) }
            byTitle[key, default: []].append((ch, p))
        }
        return Sports.merge(order.compactMap { byTitle[$0] }, title: { $0.title.trimmed })
            .sorted { a, b in a.stop != b.stop ? a.stop > b.stop : a.title < b.title }
            .prefix(limit).map { $0 }
    }
}
