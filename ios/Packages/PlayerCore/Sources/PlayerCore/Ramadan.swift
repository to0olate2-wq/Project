import Foundation

/// Ramadan mode (Settings → Prayer times; on by itself during Ramadan unless switched off), as on Android: an Iftar
/// countdown, a Suhoor reminder before Imsak, and a shelf of the provider's Ramadan series. The dates come from the
/// Umm al-Qura calendar (Apple's own, no internet); where the month starts or ends a day apart from it (moon
/// sighting), the first and last day can be moved, for that year only.
///
/// Days are kept as yyyymmdd numbers, like the Android app, so moved dates read the same on both.
public enum Ramadan {
    /// One Ramadan: its first and last day (yyyymmdd), Eid the day after.
    public struct Span: Equatable, Sendable {
        public let hijriYear: Int
        public let first: Int
        public let last: Int
        public var moved = false

        public init(hijriYear: Int, first: Int, last: Int, moved: Bool = false) {
            self.hijriYear = hijriYear
            self.first = first
            self.last = last
            self.moved = moved
        }

        public var days: Int { Ramadan.epochDay(last) - Ramadan.epochDay(first) + 1 }
    }

    /// Imsak, when Suhoor ends: this long before Fajr (the usual timetables).
    public static let imsakMinutes = 10

    public enum Phase: Equatable, Sendable {
        /// Ramadan begins in `days` days, on `first` (yyyymmdd).
        case soon(days: Int, first: Int)
        /// Fasting day `day`; Iftar (Maghrib) at `iftar`.
        case fasting(day: Int, iftar: Date)
        /// Before fasting day `day`: Suhoor until Imsak at `imsak`.
        case night(day: Int, imsak: Date)
        /// Eid al-Fitr: from the last day's Maghrib to the end of Eid day.
        case eid

        public var isEid: Bool { self == .eid }
    }

    // MARK: Days

    private static func gregorian(_ zone: TimeZone) -> Calendar {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = zone
        return c
    }

    private static let utc = gregorian(TimeZone(identifier: "UTC")!)

    public static func ymd(_ at: Date, zone: TimeZone) -> Int {
        let d = gregorian(zone).dateComponents([.year, .month, .day], from: at)
        return (d.year ?? 1970) * 10_000 + (d.month ?? 1) * 100 + (d.day ?? 1)
    }

    /// Days from 1970-01-01 for a yyyymmdd date (to count between dates).
    public static func epochDay(_ ymd: Int) -> Int {
        let d = utc.date(from: DateComponents(year: ymd / 10_000, month: ymd / 100 % 100, day: ymd % 100)) ?? Date(timeIntervalSince1970: 0)
        return Int((d.timeIntervalSince1970 / 86_400).rounded(.down))
    }

    public static func fromEpochDay(_ day: Int) -> Int { ymd(Date(timeIntervalSince1970: Double(day) * 86_400), zone: utc.timeZone) }

    public static func plusDays(_ ymd: Int, _ days: Int) -> Int { fromEpochDay(epochDay(ymd) + days) }

    /// Midnight starting `ymd` in `zone`.
    public static func startOf(_ ymd: Int, zone: TimeZone) -> Date {
        gregorian(zone).date(from: DateComponents(year: ymd / 10_000, month: ymd / 100 % 100, day: ymd % 100)) ?? Date(timeIntervalSince1970: 0)
    }

    /// Noon of `ymd` (to show the day, whatever the clock change).
    public static func noonOf(_ ymd: Int, zone: TimeZone) -> Date { startOf(ymd, zone: zone).addingTimeInterval(12 * 3600) }

    // MARK: Moved dates

    /// "2027-02-08|2027-03-08" (a year's moved dates, as Settings keeps them; the same on Android).
    public static func encode(_ first: Int, _ last: Int) -> String { "\(iso(first))|\(iso(last))" }

    static func iso(_ ymd: Int) -> String { String(format: "%04d-%02d-%02d", ymd / 10_000, ymd / 100 % 100, ymd % 100) }

    static func parseIso(_ s: String) -> Int? {
        let p = s.trimmingCharacters(in: .whitespaces).split(separator: "-", omittingEmptySubsequences: false)
        guard p.count == 3, let y = Int(p[0]), let m = Int(p[1]), let d = Int(p[2]) else { return nil }
        return y * 10_000 + m * 100 + d
    }

    /// `calendar` with the year's moved dates from Settings (Hijri year → encoded dates), if any.
    public static func withMoves(_ calendar: Span, _ moved: [String: String]) -> Span {
        guard let v = moved[String(calendar.hijriYear)] else { return calendar }
        let parts = v.split(separator: "|", omittingEmptySubsequences: false)
        guard parts.count == 2, let first = parseIso(String(parts[0])), let last = parseIso(String(parts[1])) else { return calendar }
        guard (25...31).contains(epochDay(last) - epochDay(first)) else { return calendar }
        return Span(hijriYear: calendar.hijriYear, first: first, last: last, moved: true)
    }

    /// How far the first and last day may be moved: up to three days either way from the calendar, 29 or 30 days
    /// in all (as on Android).
    public static func limits(calendar: Span, now span: Span) -> (firstMin: Int, firstMax: Int, lastMin: Int, lastMax: Int) {
        (plusDays(calendar.first, -3),
         min(plusDays(calendar.first, 3), plusDays(span.last, -28)),
         max(plusDays(calendar.last, -3), plusDays(span.first, 28)),
         min(plusDays(calendar.last, 3), plusDays(span.first, 29)))
    }

    /// The new moved dates after the first or last day changed: none when they are back to the calendar's.
    public static func move(_ moved: [String: String], calendar: Span, first: Int, last: Int) -> [String: String] {
        var out = moved
        let key = String(calendar.hijriYear)
        if first == calendar.first && last == calendar.last { out[key] = nil } else { out[key] = encode(first, last) }
        return out
    }

    // MARK: Umm al-Qura

    private static func hijri(_ zone: TimeZone) -> Calendar {
        var c = Calendar(identifier: .islamicUmmAlQura)
        c.timeZone = zone
        return c
    }

    /// Ramadan of Hijri `year`: its first day, and the day before 1 Shawwal.
    public static func span(hijriYear year: Int, zone: TimeZone) -> Span {
        let h = hijri(zone)
        let start = h.date(from: DateComponents(year: year, month: 9, day: 1)) ?? Date()
        let eid = h.date(from: DateComponents(year: year, month: 10, day: 1)) ?? Date()
        let first = ymd(start.addingTimeInterval(12 * 3600), zone: zone)
        let eidDay = ymd(eid.addingTimeInterval(12 * 3600), zone: zone)
        return Span(hijriYear: year, first: first, last: plusDays(eidDay, -1))
    }

    /// The Hijri year of `now`.
    public static func hijriYear(_ now: Date, zone: TimeZone) -> Int { hijri(zone).component(.year, from: now) }

    /// The Ramadan that `now` is in, or the next one; just after it ends, still that one (for Eid). With the dates
    /// moved in Settings for that year.
    public static func current(_ now: Date, moved: [String: String], zone: TimeZone) -> Span {
        let today = ymd(now, zone: zone)
        let year = hijriYear(now, zone: zone)
        let thisYear = withMoves(span(hijriYear: year, zone: zone), moved)
        return today <= plusDays(thisYear.last, 1) ? thisYear : withMoves(span(hijriYear: year + 1, zone: zone), moved)
    }

    // MARK: Where today stands

    /// Where `now` stands: Ramadan soon (3 days or less), a fasting day, a night of Suhoor, Eid, or nil. `prayers`
    /// gives a day's prayer times (Fajr first, Maghrib fourth; see PrayerTimes).
    public static func phase(_ span: Span, now: Date, zone: TimeZone, prayers: (Int) -> [PrayerTimes.Prayer]) -> Phase? {
        let today = ymd(now, zone: zone)
        func at(_ day: Int, _ minute: Int) -> Date { startOf(day, zone: zone).addingTimeInterval(Double(minute) * 60) }
        func fajr(_ day: Int) -> Int? { let p = prayers(day); return p.count > 0 ? p[0].minute : nil }
        func maghrib(_ day: Int) -> Int? { let p = prayers(day); return p.count > 3 ? p[3].minute : nil }
        func imsak(_ day: Int, _ f: Int) -> Date { at(day, f).addingTimeInterval(-Double(imsakMinutes) * 60) }
        let eid = plusDays(span.last, 1)
        let dayNo = epochDay(today) - epochDay(span.first) + 1
        if today < span.first {
            let days = epochDay(span.first) - epochDay(today)
            // The evening before the first fast: Suhoor comes next.
            if days == 1, let m = maghrib(today), now >= at(today, m) {
                if let f = fajr(span.first) { return .night(day: 1, imsak: imsak(span.first, f)) }
                return .soon(days: days, first: span.first)
            }
            return days <= 3 ? .soon(days: days, first: span.first) : nil
        }
        if today <= span.last {
            guard let f = fajr(today), let m = maghrib(today) else { return nil }
            let i = imsak(today, f)
            if now < i { return .night(day: dayNo, imsak: i) }
            if now < at(today, m) { return .fasting(day: dayNo, iftar: at(today, m)) }
            if today < span.last {
                let next = plusDays(today, 1)
                guard let nf = fajr(next) else { return nil }
                return .night(day: dayNo + 1, imsak: imsak(next, nf))
            }
            return .eid
        }
        return today == eid ? .eid : nil
    }

    /// "2 h 13 min", "45 min" until `at`.
    public static func countdown(from now: Date, to at: Date) -> String {
        let min = max(0, Int(((at.timeIntervalSince(now) * 1000) + 59_999) / 60_000))
        if min < 60 { return "\(min) min" }
        if min % 60 == 0 { return "\(min / 60) h" }
        return "\(min / 60) h \(min % 60) min"
    }

    /// The Suhoor reminders to plan: `minutesBefore` Imsak, for each fasting day from `now` on (Imsak still to
    /// come and the reminder too).
    public static func suhoorTimes(_ span: Span, now: Date, zone: TimeZone, minutesBefore: Int,
                                   prayers: (Int) -> [PrayerTimes.Prayer]) -> [(day: Int, remind: Date, imsak: Date)] {
        guard minutesBefore > 0 else { return [] }
        var out: [(Int, Date, Date)] = []
        var d = max(span.first, ymd(now, zone: zone))
        while d <= span.last {
            if let f = prayers(d).first?.minute {
                let imsak = startOf(d, zone: zone).addingTimeInterval(Double(f - imsakMinutes) * 60)
                let remind = imsak.addingTimeInterval(-Double(minutesBefore) * 60)
                if remind > now { out.append((epochDay(d) - epochDay(span.first) + 1, remind, imsak)) }
            }
            d = plusDays(d, 1)
        }
        return out
    }

    // MARK: Ramadan series

    /// Ramadan series (or films) of the playlist: from groups named for Ramadan ("رمضان 2027", "Ramadan Series"),
    /// this year's first when the names say the year; newest first. Also the group to open for all of them.
    public static func titles(series: [Channel], movies: [Channel], span: Span, excluded: Set<String>) -> ([Channel], String?) {
        let years = [String(span.first / 10_000), String(span.hijriYear)]
        func pick(_ items: [Channel]) -> ([Channel], String?) {
            var order: [String] = []
            var groups: [String: [Channel]] = [:]
            for ch in items {
                if groups[ch.group] == nil { order.append(ch.group) }
                groups[ch.group, default: []].append(ch)
            }
            let named = order.filter { g in
                !excluded.contains(g) && (g.contains("رمضان") || g.range(of: "ramadan", options: .caseInsensitive) != nil)
            }
            guard !named.isEmpty else { return ([], nil) }
            let thisYear = named.filter { g in years.contains { g.contains($0) } }
            let chosen = thisYear.isEmpty ? named : thisYear
            let all = chosen.flatMap { groups[$0] ?? [] }
            // Newest first; equal ones keep the playlist's order.
            let sorted = all.enumerated().sorted { a, b in
                a.element.added != b.element.added ? a.element.added > b.element.added : a.offset < b.offset
            }.map(\.element)
            return (Array(sorted.prefix(40)), chosen.first)
        }
        let s = pick(series)
        return s.0.isEmpty ? pick(movies) : s
    }
}
