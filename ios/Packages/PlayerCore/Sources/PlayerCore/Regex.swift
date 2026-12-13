import Foundation

/// Small helpers over NSRegularExpression (ICU, the same engine Android's regular expressions use).
struct Pattern: @unchecked Sendable {
    let re: NSRegularExpression

    init(_ pattern: String, caseInsensitive: Bool = false) {
        // The patterns are fixed in the code: a bad one is a programming error, caught by the tests.
        re = try! NSRegularExpression(pattern: pattern, options: caseInsensitive ? [.caseInsensitive] : [])
    }

    private func all(_ s: String) -> NSRange { NSRange(s.startIndex..<s.endIndex, in: s) }

    func first(in s: String) -> Match? {
        guard let m = re.firstMatch(in: s, options: [], range: all(s)) else { return nil }
        return Match(m: m, s: s)
    }

    func contains(_ s: String) -> Bool { re.firstMatch(in: s, options: [], range: all(s)) != nil }

    /// Every whole match is replaced by [with] (taken literally).
    func replace(_ s: String, with t: String) -> String {
        re.stringByReplacingMatches(
            in: s, options: [], range: all(s), withTemplate: NSRegularExpression.escapedTemplate(for: t))
    }

    func matches(in s: String) -> [Match] {
        re.matches(in: s, options: [], range: all(s)).map { Match(m: $0, s: s) }
    }

    /// The whole text matches.
    func whole(_ s: String) -> Bool {
        guard let m = re.firstMatch(in: s, options: [.anchored], range: all(s)) else { return false }
        return m.range.length == (s as NSString).length
    }

    struct Match {
        let m: NSTextCheckingResult
        let s: String

        /// Group [i]'s text, or "" when it took no part.
        func group(_ i: Int) -> String {
            let r = m.range(at: i)
            guard r.location != NSNotFound, let range = Range(r, in: s) else { return "" }
            return String(s[range])
        }

        /// Where the match ends in the text.
        var end: String.Index { Range(m.range, in: s)?.upperBound ?? s.endIndex }
    }
}
