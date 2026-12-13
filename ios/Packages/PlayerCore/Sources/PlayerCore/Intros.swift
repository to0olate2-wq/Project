import Foundation

/// Where a show's intro starts and ends (ms), learned when you skip it; as Android keeps it.
public struct Intro: Codable, Equatable, Sendable {
    public var start: Int64
    public var end: Int64
    public init(start: Int64, end: Int64) { self.start = start; self.end = end }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        start = (try? c.decodeIfPresent(Int64.self, forKey: .start)) ?? 0
        end = (try? c.decodeIfPresent(Int64.self, forKey: .end)) ?? 0
    }

    private enum CodingKeys: String, CodingKey { case start, end }
}

/// Skip intro, as on Android: a jump forward early in an episode (one drag, or several in a row),
/// 20 s to 4 min long, is taken as "skip the intro", and the show's next episodes offer the button.
public enum Intros {
    /// A jump that starts this early in an episode can be the intro being skipped.
    public static let window: Int64 = 6 * 60_000
    /// Kept with the intros under the show's key + this: where its credits start (time left).
    public static let outroKey = "|outro"

    private static let episodeMark = try! NSRegularExpression(
        pattern: #"\s*[-–|:·]?\s*(\bS\d{1,2}\s*[ .x-]?\s*E\d{1,3}\b|\bseason\s*\d+|\bepisode\s*\d+|\b\d{1,2}x\d{2,3}\b).*$"#,
        options: [.caseInsensitive])

    /// "Show Name" from "Show Name S01E02", "Show Name - S1 E2 - Title", "Show 1x02"…
    public static func showName(_ name: String) -> String {
        let r = NSRange(name.startIndex..., in: name)
        var s = episodeMark.stringByReplacingMatches(in: name, range: r, withTemplate: "")
        s = s.trimmingCharacters(in: .whitespaces)
        while let last = s.last, "-–|:·".contains(last) { s.removeLast() }
        return s.trimmingCharacters(in: .whitespaces)
    }

    /// The show an episode belongs to, within its playlist: "s:<series id>", else "n:<show name>".
    public static func showKey(seriesId: String, name: String) -> String? {
        if !seriesId.isEmpty { return "s:\(seriesId)" }
        let show = showName(name)
        return show.isEmpty ? nil : "n:" + show.lowercased()
    }

    /// The Skip intro button is up: from just before the intro starts until 6 s before it ends.
    public static func offer(_ intro: Intro?, pos: Int64, dur: Int64) -> Bool {
        guard let intro, dur > 0, intro.end > intro.start else { return false }
        return pos >= intro.start - 2_000 && pos < intro.end - 6_000
    }

    /// A learned intro worth keeping.
    public static func keeps(_ i: Intro) -> Bool {
        (0...window).contains(i.start) && (20_000...240_000).contains(i.end - i.start)
    }
}

/// Collects jumps forward in one episode: several in a row (within 10 s of each other) are one skip,
/// a small step back after going too far still counts, and 4 s after the last one it's ready.
public struct IntroLearner: Sendable {
    private var from: Int64 = -1
    private var to: Int64 = -1
    private var at: Int64 = 0

    public init() {}

    public mutating func jumped(from a: Int64, to b: Int64, now: Int64) {
        if from >= 0 && now - at < 10_000 {
            if b > from { to = b } else { from = -1 }
        } else {
            guard b > a else { return }
            from = a
            to = b
        }
        at = now
    }

    /// The skip, once 4 s have passed since the last jump (and then forgotten); nil otherwise.
    public mutating func take(now: Int64) -> Intro? {
        guard from >= 0, now - at >= 4_000 else { return nil }
        let i = Intro(start: from, end: to)
        from = -1
        return Intros.keeps(i) ? i : nil
    }

    public mutating func reset() { from = -1 }
}
