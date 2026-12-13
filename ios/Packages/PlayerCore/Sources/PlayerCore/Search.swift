import Foundation

/// Search over names and guide titles: case, accents and Arabic letter forms don't matter
/// ("الجزيرة" finds "الجزيره", "cafe" finds "Café"), every word typed has to be there, and the
/// closest matches come first.
public enum Search {
    /// Lower case, no accents, one form of each Arabic letter, no tatweel.
    public static func fold(_ s: String) -> String {
        var t = s.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil)
        if t.unicodeScalars.contains(where: { (0x0600...0x06FF).contains($0.value) }) {
            var out = String.UnicodeScalarView()
            for u in t.unicodeScalars {
                switch u.value {
                case 0x0622, 0x0623, 0x0625, 0x0671: out.append(Unicode.Scalar(0x0627)!) // آ أ إ ٱ → ا
                case 0x0629: out.append(Unicode.Scalar(0x0647)!) // ة → ه
                case 0x0649: out.append(Unicode.Scalar(0x064A)!) // ى → ي
                case 0x0640, 0x064B...0x065F: continue // tatweel, harakat
                default: out.append(u)
                }
            }
            t = String(out)
        }
        return t
    }

    /// The words of a query, folded.
    public static func words(_ query: String) -> [String] {
        fold(query).split { $0.isWhitespace || $0 == "|" || $0 == ":" }.map(String.init)
    }

    /// How well [name] matches the query [words]: nil when a word is missing; lower is better
    /// (0 the name starts with the first word, 1 a word of the name starts with each word, 2 anywhere).
    public static func score(_ name: String, _ words: [String]) -> Int? {
        guard !words.isEmpty else { return nil }
        let n = fold(name)
        var rank = 0
        for w in words {
            guard let r = n.range(of: w) else { return nil }
            if r.lowerBound == n.startIndex { continue }
            let before = n[n.index(before: r.lowerBound)]
            if !(before.isLetter || before.isNumber) { rank = max(rank, 1) } else { rank = 2 }
        }
        if rank == 0 && !n.hasPrefix(words[0]) { rank = 1 }
        return rank
    }

    /// [items] that match, best first, then in their own order.
    public static func rank<T>(_ items: [T], _ query: String, limit: Int = .max, name: (T) -> String) -> [T] {
        let w = words(query)
        guard !w.isEmpty else { return [] }
        var hits: [(Int, Int, T)] = []
        for (i, item) in items.enumerated() {
            if let s = score(name(item), w) { hits.append((s, i, item)) }
        }
        hits.sort { $0.0 != $1.0 ? $0.0 < $1.0 : $0.1 < $1.1 }
        return hits.prefix(limit).map(\.2)
    }
}
