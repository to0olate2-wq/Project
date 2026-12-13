import Foundation

/// Home's "For this hour": the live channels you usually watch around this time of day, learned on this iPhone from
/// what you watch (a channel counts after two minutes), as on Android. Kept on the iPhone, never sent anywhere: the
/// last 600 viewings, the ones from the past two months used.
public enum Habits {
    public struct Seen: Codable, Equatable, Sendable {
        /// The playlist and profile ("<playlist>" or "<playlist>@<profile>").
        public let key: String
        public let id: String
        /// Epoch ms.
        public let at: Int64

        public init(key: String, id: String, at: Int64) {
            self.key = key
            self.id = id
            self.at = at
        }
    }

    public static let most = 600
    public static let keepMs: Int64 = 60 * 86_400_000

    /// `seen` with `id` watched at `now` added; old ones and the oldest past 600 dropped.
    public static func record(_ seen: [Seen], key: String, id: String, now: Int64) -> [Seen] {
        var list = seen.filter { now - $0.at < keepMs }
        list.append(Seen(key: key, id: id, at: now))
        return list.count > most ? Array(list.suffix(most)) : list
    }

    /// Channel ids for around `now`, best first: viewings within 75 minutes of this time of day count, more on the
    /// same weekday and the more recent; a channel needs viewings on 2 different days.
    public static func forNow(_ seen: [Seen], key: String, now: Int64, zone: TimeZone = .current, max: Int = 10) -> [String] {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        func parts(_ ms: Int64) -> (minute: Int, weekday: Int) {
            let d = cal.dateComponents([.hour, .minute, .weekday], from: Date(timeIntervalSince1970: Double(ms) / 1000))
            return ((d.hour ?? 0) * 60 + (d.minute ?? 0), d.weekday ?? 0)
        }
        let n = parts(now)
        var score: [String: Double] = [:]
        var days: [String: Set<Int64>] = [:]
        for s in seen {
            if s.key != key || s.at > now || now - s.at > keepMs { continue }
            let p = parts(s.at)
            var diff = abs(p.minute - n.minute)
            if diff > 720 { diff = 1440 - diff }
            if diff > 75 { continue }
            let near = 1.0 - Double(diff) / 75.0 * 0.6
            let sameDay = p.weekday == n.weekday ? 1.0 : 0.6
            let ageDays = Double(now - s.at) / 86_400_000.0
            let fresh = exp(-ageDays / 21.0)
            score[s.id, default: 0] += near * sameDay * fresh
            let offset = Int64(zone.secondsFromGMT(for: Date(timeIntervalSince1970: Double(s.at) / 1000))) * 1000
            days[s.id, default: []].insert((s.at + offset) / 86_400_000)
        }
        return score
            .filter { (days[$0.key]?.count ?? 0) >= 2 && $0.value >= 0.8 }
            .sorted { $0.value != $1.value ? $0.value > $1.value : $0.key < $1.key }
            .prefix(max)
            .map(\.key)
    }
}
