import Foundation

// Channel names cleaned up for matching: the same rules, word for word, as Android's Models.kt, so a
// channel gets the same guide and the same id on both phones.

/// Country/language tags in front of names: "UK: ", "UK | ", "|UK| ", "[UK] ", "(AR) ", "AR ▎ ", "USA - ".
/// Group 1 = bracketed tag, group 2 = bare tag followed by a separator.
private let PREFIX = Pattern(
    #"^\s*(?:[\[(|]\s*([a-z0-9]{2,3})\s*[\])|]\s*[|:▎┃•\-–—]*\s*|([a-z0-9]{2,3})\s*(?:[|:▎┃•]+\s*|\s[-–—]\s+|[-–—]\s+))"#
)
/// Superscript tags like ᴴᴰ, ᶠᴴᴰ, ⁴ᴷ.
private let SUPERSCRIPT = Pattern(#"[\x{1D00}-\x{1DBF}\x{2070}-\x{209F}]+"#)
private let BRACKETS = Pattern(#"[\[(][^\])]*[\])]"#)
private let QUALITY = Pattern(
    #"\b(fhd|uhd|hd|sd|4k|8k|hevc|h\.?26[45]|1080[pi]?|720p?|2160p?|50fps|60fps|fps|hq|lq|backup|vip|raw|multi|"#
        + #"hdr|dolby|full hd|ultra hd|low|high|alt|bk|orig|original|direct|ᴴᴰ|ᶠᴴᴰ|ᵁᴴᴰ|ᴿᴬᵂ|⁴ᴷ|ˢᴰ)\b"#
)
private let NON_WORD = Pattern(#"[^\p{L}\p{N}+]+"#)
private let COMBINING = Pattern(#"\p{Mn}+"#)

/// Non-country prefixes providers put in front of names.
private let TAGS: Set<String> = [
    "en", "eng", "ara", "arb", "fra", "fre", "ger", "ita", "spa", "esp", "por", "tur", "hin", "urd", "per", "kur",
    "int", "vip", "top", "ott", "4k", "hd", "fhd", "uhd", "sd", "ex", "ext", "pl", "24", "7",
]

/// Words that some guides add and others don't ("Al Jazeera" vs "Al Jazeera Channel").
private let GENERIC: Set<String> = ["tv", "channel", "network", "television", "the", "live", "east", "hd"]

/// Lowercase, accents removed, country prefixes and quality tags dropped, split into words.
public func nameWords(_ s: String) -> [String] {
    var t = s.lowercased().decomposedStringWithCanonicalMapping
    t = COMBINING.replace(t, with: "")
    t = SUPERSCRIPT.replace(t, with: " ")
    t = t.replacingOccurrences(of: "&", with: " and ")
    for _ in 0..<2 { // "VIP | UK | BBC One"
        guard let m = PREFIX.first(in: t) else { break }
        let g1 = m.group(1)
        let tag = g1.isEmpty ? m.group(2) : g1
        if canonCountry(tag) != nil || TAGS.contains(tag) { t = String(t[m.end...]) } else { break }
    }
    if t.contains("[") || t.contains("(") { t = BRACKETS.replace(t, with: " ") }
    t = QUALITY.replace(t, with: " ")
    return NON_WORD.replace(t, with: " ").split(separator: " ").map(String.init)
}

/// "AR: MBC 1 HD", "[AE] MBC1 (Backup)" and "mbc1" all become "mbc1".
public func normName(_ s: String) -> String { nameWords(s).joined() }

/// Like [normName] but also ignores generic words such as "TV" and "Channel".
public func looseName(_ s: String) -> String { nameWords(s).filter { !GENERIC.contains($0) }.joined() }

/// The same channel whatever group or quality it is listed in: its country and its name without quality tags.
public func sameChannelKey(_ ch: Channel) -> String {
    (countryOf(name: ch.name, group: ch.group) ?? "") + ":" + normName(ch.name)
}

private let RANK_4K = Pattern(#"\b(4k|uhd|2160p?|3840p?)\b"#)
private let RANK_FHD = Pattern(#"\b(fhd|1080p?)\b"#)
private let RANK_SD = Pattern(#"\b(sd|480p?|576p?|low)\b"#)

/// 4 = 4K, 3 = FHD, 2 = HD (or not stated), 1 = SD: to try backup streams in a sensible order.
public func qualityRank(_ ch: Channel) -> Int {
    let s = ch.name.lowercased()
    if RANK_4K.contains(s) { return 4 }
    if RANK_FHD.contains(s) { return 3 }
    if RANK_SD.contains(s) { return 1 }
    return 2
}

private let COUNTRY_WORDS: [(String, String)] = [
    ("united kingdom", "uk"), ("england", "uk"), ("british", "uk"), ("scotland", "uk"),
    ("united states", "us"), ("usa", "us"), ("america", "us"),
    ("arabic", "ar"), ("arab", "ar"), ("عربي", "ar"), ("france", "fr"), ("french", "fr"),
    ("germany", "de"), ("deutsch", "de"), ("canada", "ca"), ("india", "in"), ("hindi", "in"),
    ("turkey", "tr"), ("turkish", "tr"), ("türk", "tr"), ("spain", "es"), ("españa", "es"), ("spanish", "es"),
    ("italy", "it"), ("italia", "it"), ("portugal", "pt"), ("brazil", "br"), ("brasil", "br"),
    ("australia", "au"), ("egypt", "eg"), ("netherlands", "nl"), ("dutch", "nl"), ("poland", "pl"),
    ("pakistan", "pk"), ("ireland", "ie"), ("mexico", "mx"), ("latino", "mx"), ("greece", "gr"),
]

/// Real country (or "ar" for Arabic) codes; other prefixes like "EN" or "VIP" say nothing about the guide.
private let COUNTRY_CODES: Set<String> = [
    "uk", "us", "ca", "au", "nz", "ie", "fr", "de", "at", "ch", "it", "es", "pt", "br", "mx", "ar", "tr", "in",
    "pk", "bd", "nl", "be", "se", "no", "dk", "fi", "pl", "ro", "gr", "ru", "ua", "ae", "sa", "eg", "qa", "kw",
    "lb", "ma", "dz", "tn", "iq", "jo", "om", "bh", "sy", "ps", "ly", "sd", "ye", "il", "ir", "af", "za", "ng",
    "ke", "ph", "id", "my", "sg", "th", "vn", "cn", "hk", "tw", "jp", "kr", "al", "rs", "hr", "ba", "mk", "bg",
    "hu", "cz", "sk", "si", "cl", "co", "pe", "ve", "ec", "uy", "cr", "pa", "do", "pr", "cu", "lat",
]

private let ARABIC_REGION: Set<String> = [
    "ar", "ae", "sa", "eg", "qa", "kw", "lb", "ma", "dz", "tn", "iq", "jo", "om", "bh", "sy", "ps", "ly", "sd", "ye",
]

private func canonCountry(_ code: String) -> String? {
    let c = code.lowercased()
    switch c {
    case "gb", "eng": return "uk"
    case "usa": return "us"
    case "lat": return "mx"
    default: return COUNTRY_CODES.contains(c) ? c : nil
    }
}

/// Country of a playlist channel from its name prefix ("UK: …") or its group ("UK | Sports", "ARABIC").
public func countryOf(name: String, group: String) -> String? {
    for s in [name, group] {
        var t = s.lowercased()
        for _ in 0..<2 { // "VIP | UK | …": look past one non-country tag
            guard let m = PREFIX.first(in: t) else { break }
            let g1 = m.group(1)
            let tag = g1.isEmpty ? m.group(2) : g1
            if let c = canonCountry(tag) { return c }
            if !TAGS.contains(tag) { break }
            t = String(t[m.end...])
        }
    }
    let g = group.lowercased()
    return COUNTRY_WORDS.first { g.contains($0.0) }?.1
}

/// Country suffix of an XMLTV id: "BBCOne.uk" → "uk", "MBC1.ae" → "ae".
public func guideCountry(_ guideId: String) -> String? {
    guard let dot = guideId.lastIndex(of: ".") else { return nil }
    let tail = guideId[guideId.index(after: dot)...]
    return (2...3).contains(tail.count) ? canonCountry(String(tail)) : nil
}

/// 2 = same country (or same Arabic region), 1 = unknown on either side, 0 = different countries.
public func countryAgreement(_ channel: String?, _ guide: String?) -> Int {
    guard let channel, let guide else { return 1 }
    if channel == guide { return 2 }
    if ARABIC_REGION.contains(channel) && ARABIC_REGION.contains(guide) { return 2 }
    return 0
}

/// 64-bit FNV-1a over the text's UTF-16 units, written in base 36: the same ids Android gives, so
/// favourites and progress line up between the two phones.
public func stableId(_ s: String) -> String {
    var h: UInt64 = 0xcbf2_9ce4_8422_2325
    for c in s.utf16 {
        h ^= UInt64(c)
        h = h &* 0x0000_0100_0000_01b3
    }
    return String(h, radix: 36)
}

/// Later copies of an id get "_2", "_3"… (the first keeps its id, so favourites stay put).
public func ensureUniqueIds(_ list: [Channel]) -> [Channel] {
    var seen = Set<String>()
    seen.reserveCapacity(list.count * 2)
    var next: [String: Int] = [:]
    var out = list
    for i in out.indices {
        let id = out[i].id
        if seen.insert(id).inserted { continue }
        var n = next[id] ?? 2
        while !seen.insert("\(id)_\(n)").inserted { n += 1 }
        next[id] = n + 1
        out[i].id = "\(id)_\(n)"
    }
    return out
}

/// "tv.example.com" → "tv•••.com": enough to recognise, without showing the server's address.
public func maskHost(_ host: String) -> String {
    var h = host
    if let r = h.range(of: "://") { h = String(h[r.upperBound...]) }
    h = String(h.prefix { $0 != "/" })
    h = String(h.prefix { $0 != ":" }).trimmingCharacters(in: .whitespaces)
    if h.isEmpty { return "•••" }
    let isIp = h.allSatisfy { $0.isNumber || $0 == "." }
    let tld = h.lastIndex(of: ".").map { String(h[h.index(after: $0)...]) } ?? ""
    return (isIp || tld.isEmpty) ? String(h.prefix(2)) + "•••" : String(h.prefix(2)) + "•••." + tld
}

let ADULT_GROUP = Pattern(#"(xxx|adult|18\s*\+|porn)"#, caseInsensitive: true)

/// A group of adult channels (locked behind the PIN when asked).
public func isAdultGroup(_ group: String) -> Bool { ADULT_GROUP.contains(group) }
