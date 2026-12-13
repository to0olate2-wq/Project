import Foundation

/// The Kids profile's id, as on Android: its favourites and Continue watching are kept under "<playlist>@kids".
public let KIDS_PROFILE = "kids"

/// Kids screen time, as Android's `KidsTime`: how long the Kids profile may watch each day, and a bedtime
/// until the morning. When time is up, what's on finishes if it ends soon, then playing stops with a
/// friendly page; a grown-up's PIN adds time or lifts bedtime for tonight.
public enum KidsTime {
    public enum Block: String, Sendable { case timeUp, bedtime }

    /// [block]: why nothing may play now (nil: it may); [minutesLeft]: of today's time (nil: no limit).
    public struct State: Equatable, Sendable {
        public let block: Block?
        public let minutesLeft: Int?
    }

    /// What finishes before stopping: up to this long left in it.
    public static let graceMs: Int64 = 20 * 60_000

    /// [minute] (of the day) falls in the night from [bedtime] to [wake] (both minutes of the day; bedtime -1 = off).
    public static func inBedtime(_ minute: Int, bedtime: Int, wake: Int) -> Bool {
        if bedtime < 0 || bedtime == wake { return false }
        return bedtime > wake ? (minute >= bedtime || minute < wake) : (minute >= bedtime && minute < wake)
    }

    public static func state(usedMs: Int64, dailyMinutes: Int, extraMinutes: Int, unlimitedToday: Bool,
                             minute: Int, bedtime: Int, wake: Int, bedtimeLifted: Bool) -> State {
        var left: Int?
        if dailyMinutes > 0 && !unlimitedToday {
            let ms = Int64(dailyMinutes + extraMinutes) * 60_000 - usedMs
            left = max(Int((ms + 59_999) / 60_000), 0)
        }
        let block: Block?
        if !bedtimeLifted && inBedtime(minute, bedtime: bedtime, wake: wake) {
            block = .bedtime
        } else if let l = left, l <= 0 {
            block = .timeUp
        } else {
            block = nil
        }
        return State(block: block, minutesLeft: left)
    }

    /// "1 h 30 min", "45 min"
    public static func duration(_ minutes: Int) -> String {
        if minutes < 60 { return "\(minutes) min" }
        if minutes % 60 == 0 { return "\(minutes / 60) h" }
        return "\(minutes / 60) h \(minutes % 60) min"
    }

    /// "yyyyMMdd" in [timeZone], the key a day's count is kept under (Android's `KidsClock.today`).
    public static func day(_ ms: Int64, timeZone: TimeZone = .current) -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        let c = cal.dateComponents([.year, .month, .day], from: Date(timeIntervalSince1970: Double(ms) / 1000))
        return String(format: "%04d%02d%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    /// Minutes after midnight in [timeZone].
    public static func minuteOfDay(_ ms: Int64, timeZone: TimeZone = .current) -> Int {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        let c = cal.dateComponents([.hour, .minute], from: Date(timeIntervalSince1970: Double(ms) / 1000))
        return (c.hour ?? 0) * 60 + (c.minute ?? 0)
    }

    /// The next [wake] (minutes after midnight) after [now], in ms: when a lifted bedtime ends.
    public static func nextWake(after now: Int64, wake: Int, timeZone: TimeZone = .current) -> Int64 {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZone
        let date = Date(timeIntervalSince1970: Double(now) / 1000)
        var c = cal.dateComponents([.year, .month, .day], from: date)
        c.hour = wake / 60
        c.minute = wake % 60
        var at = cal.date(from: c) ?? date
        if at <= date { at = cal.date(byAdding: .day, value: 1, to: at) ?? at.addingTimeInterval(86_400) }
        return Int64((at.timeIntervalSince1970 * 1000).rounded())
    }
}

/// The parental PIN can't be guessed by trying every number (Android's `PinGuard`, 8.74): after
/// [freeTries] wrong PINs in a row, each further try waits [waitMs]. A right PIN clears the count.
/// One count for every PIN window of the app, kept while it runs.
public final class PinGuard: @unchecked Sendable {
    public static let freeTries = 5
    public static let waitMs: Int64 = 30_000

    private let clock: () -> Int64
    private var wrongInARow = 0
    private var waitUntil: Int64 = 0

    public init(clock: @escaping () -> Int64 = { Int64(ProcessInfo.processInfo.systemUptime * 1000) }) {
        self.clock = clock
    }

    /// Seconds before another try is taken (0 = now).
    public func secondsLeft() -> Int {
        let left = waitUntil - clock()
        return left <= 0 ? 0 : Int((left + 999) / 1000)
    }

    /// Notes a try's result.
    public func noted(right: Bool) {
        if right {
            wrongInARow = 0
            waitUntil = 0
            return
        }
        wrongInARow += 1
        if wrongInARow >= Self.freeTries { waitUntil = clock() + Self.waitMs }
    }

    /// The app's one guard.
    public static let app = PinGuard()
}

private let kidsWords = [
    "kid", "child", "cartoon", "toon", "anime", "animation", "animated", "family", "disney", "pixar",
    "nick", "junior", "jr", "baby", "babies", "enfant", "infantil", "niños", "kinder", "cocuk", "çocuk",
    "spacetoon", "boomerang", "cbeebies", "pbs kids", "majid", "baraem", "jeem",
    "أطفال", "اطفال", "كرتون", "كارتون", "رسوم", "عائل",
]

/// True for a group name that reads like it's for children ("Kids", "Cartoons", "أطفال"…), as on Android.
public func looksForKids(_ name: String) -> Bool {
    let n = name.lowercased()
    if n.contains("adult") || n.contains("xxx") || n.contains("+18") || n.contains("18+") { return false }
    return kidsWords.contains { w in
        guard w.count <= 2 else { return n.contains(w) }
        // Short words count only on their own ("Jr" yes, "Jrny" no).
        var from = n.startIndex
        while let r = n.range(of: w, range: from..<n.endIndex) {
            let before = r.lowerBound == n.startIndex ? nil : n[n.index(before: r.lowerBound)]
            let after = r.upperBound == n.endIndex ? nil : n[r.upperBound]
            if !(before?.isLetter ?? false) && !(after?.isLetter ?? false) { return true }
            from = r.upperBound
        }
        return false
    }
}
