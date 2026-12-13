import Foundation

/// The five daily prayer times, worked out on the phone (no internet) from where the user is (the time zone's
/// city) with the usual astronomical method (praytimes.org), as Android's PrayerTimes does.
public enum PrayerTimes {
    /// A calculation method: Fajr angle, and Isha as an angle or minutes after Maghrib.
    public struct Method: Equatable, Sendable, Identifiable {
        public let key: String
        public let label: String
        public let fajr: Double
        public var isha: Double = 0
        public var ishaMinutes = 0
        public var id: String { key }
    }

    public static let methods: [Method] = [
        Method(key: "uae", label: "UAE (Awqaf)", fajr: 18.2, isha: 18.2),
        Method(key: "uqura", label: "Umm al-Qura (Makkah)", fajr: 18.5, ishaMinutes: 90),
        Method(key: "mwl", label: "Muslim World League", fajr: 18.0, isha: 17.0),
        Method(key: "egypt", label: "Egyptian Authority", fajr: 19.5, isha: 17.5),
        Method(key: "karachi", label: "Karachi", fajr: 18.0, isha: 18.0),
        Method(key: "isna", label: "North America (ISNA)", fajr: 15.0, isha: 15.0),
        Method(key: "qatar", label: "Qatar", fajr: 18.0, ishaMinutes: 90),
        Method(key: "kuwait", label: "Kuwait", fajr: 18.0, isha: 17.5),
        Method(key: "turkey", label: "Turkey (Diyanet)", fajr: 18.0, isha: 17.0),
    ]

    public static func method(_ key: String) -> Method? { methods.first { $0.key == key } }

    /// One prayer at [minute] minutes after local midnight.
    public struct Prayer: Equatable, Sendable {
        public let name: String
        public let minute: Int
    }

    public static let names = ["Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"]

    /// The method most used where the time zone is (Settings can change it).
    public static func defaultMethod(zone: String) -> Method {
        let key: String
        switch zone {
        case "Asia/Dubai", "Asia/Muscat": key = "uae"
        case "Asia/Riyadh", "Asia/Aden": key = "uqura"
        case "Asia/Qatar", "Asia/Bahrain": key = "qatar"
        case "Asia/Kuwait": key = "kuwait"
        case "Africa/Cairo": key = "egypt"
        case "Asia/Karachi", "Asia/Kolkata", "Asia/Calcutta", "Asia/Dhaka": key = "karachi"
        case "Europe/Istanbul": key = "turkey"
        default: key = zone.hasPrefix("America/") ? "isna" : "mwl"
        }
        return method(key)!
    }

    /// Hanafi Asr (shadow twice the length) is the custom in South Asia.
    public static func defaultHanafi(zone: String) -> Bool {
        ["Asia/Karachi", "Asia/Kolkata", "Asia/Calcutta", "Asia/Dhaka"].contains(zone)
    }

    /// The chosen method, or the zone's usual one.
    public static func methodFor(_ key: String, zone: TimeZone) -> Method { method(key) ?? defaultMethod(zone: zone.identifier) }

    /// Hanafi Asr from the setting ("hanafi", "std", or "" for the local custom).
    public static func hanafiFor(_ asr: String, zone: TimeZone) -> Bool {
        switch asr {
        case "hanafi": return true
        case "std": return false
        default: return defaultHanafi(zone: zone.identifier)
        }
    }

    /// The five prayers for the local day of [date] in [zone], in order.
    public static func forDay(_ date: Date, zone: TimeZone, lat: Double, lon: Double, method: Method, hanafi: Bool) -> [Prayer] {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        let c = cal.dateComponents([.year, .month, .day], from: date)
        let noon = cal.date(from: DateComponents(year: c.year, month: c.month, day: c.day, hour: 12)) ?? date
        let tz = Double(zone.secondsFromGMT(for: noon)) / 3600
        return forDay(year: c.year ?? 2000, month: c.month ?? 1, day: c.day ?? 1, tzHours: tz,
                      lat: lat, lon: lon, method: method, hanafi: hanafi)
    }

    public static func forDay(year: Int, month: Int, day: Int, tzHours tz: Double, lat: Double, lon: Double,
                              method: Method, hanafi: Bool) -> [Prayer] {
        let jd = julian(year, month, day) - lon / (15 * 24)
        func sun(_ t: Double) -> (Double, Double) { sunPosition(jd + t) }
        func midDay(_ t: Double) -> Double { fixHour(12 - sun(t).1) }
        func angleTime(_ angle: Double, _ t: Double, before: Bool) -> Double {
            let decl = sun(t).0
            let noonT = midDay(t)
            let x = (-dsin(angle) - dsin(decl) * dsin(lat)) / (dcos(decl) * dcos(lat))
            let h = darccos(min(max(x, -1), 1)) / 15
            return before ? noonT - h : noonT + h
        }
        func asrTime(_ t: Double) -> Double {
            let decl = sun(t).0
            let angle = -darccot((hanafi ? 2.0 : 1.0) + dtan(abs(lat - decl)))
            return angleTime(angle, t, before: false)
        }
        let shift = tz - lon / 15
        let fajr = angleTime(method.fajr, 5 / 24.0, before: true) + shift
        let dhuhr = midDay(12 / 24.0) + shift + 1 / 60.0 // a minute after noon, as timetables do
        let asr = asrTime(13 / 24.0) + shift
        let maghrib = angleTime(0.833, 18 / 24.0, before: false) + shift
        let isha = method.ishaMinutes > 0 ? maghrib + Double(method.ishaMinutes) / 60
            : angleTime(method.isha, 18 / 24.0, before: false) + shift
        return [fajr, dhuhr, asr, maghrib, isha].enumerated().map { i, h in
            let m = Int((h * 60).rounded(.toNearestOrAwayFromZero))
            return Prayer(name: names[i], minute: ((m % 1440) + 1440) % 1440)
        }
    }

    // MARK: Astronomy (degrees)

    private static func rad(_ d: Double) -> Double { d * .pi / 180 }
    private static func deg(_ r: Double) -> Double { r * 180 / .pi }
    private static func dsin(_ d: Double) -> Double { sin(rad(d)) }
    private static func dcos(_ d: Double) -> Double { cos(rad(d)) }
    private static func dtan(_ d: Double) -> Double { tan(rad(d)) }
    private static func darcsin(_ x: Double) -> Double { deg(asin(x)) }
    private static func darccos(_ x: Double) -> Double { deg(acos(x)) }
    private static func darctan2(_ y: Double, _ x: Double) -> Double { deg(atan2(y, x)) }
    private static func darccot(_ x: Double) -> Double { deg(atan(1 / x)) }
    private static func fix(_ a: Double, _ b: Double) -> Double {
        let r = a - b * (a / b).rounded(.down)
        return r < 0 ? r + b : r
    }
    private static func fixHour(_ h: Double) -> Double { fix(h, 24) }

    private static func julian(_ year: Int, _ month: Int, _ day: Int) -> Double {
        var y = Double(year), m = Double(month)
        if m <= 2 { y -= 1; m += 12 }
        let a = (y / 100).rounded(.down)
        let b = 2 - a + (a / 4).rounded(.down)
        return (365.25 * (y + 4716)).rounded(.down) + (30.6001 * (m + 1)).rounded(.down) + Double(day) + b - 1524.5
    }

    /// The sun's declination and the equation of time (hours) for a Julian date.
    private static func sunPosition(_ jd: Double) -> (Double, Double) {
        let d = jd - 2451545.0
        let g = fix(357.529 + 0.98560028 * d, 360)
        let q = fix(280.459 + 0.98564736 * d, 360)
        let l = fix(q + 1.915 * dsin(g) + 0.020 * dsin(2 * g), 360)
        let e = 23.439 - 0.00000036 * d
        let ra = darctan2(dcos(e) * dsin(l), dcos(l)) / 15
        let eqt = q / 15 - fixHour(ra)
        let decl = darcsin(dsin(e) * dsin(l))
        return (decl, eqt)
    }
}

/// Where the times are for: the time zone's city and its coordinates (from the same table Android uses).
public struct Place: Equatable, Sendable {
    public let zone: String
    public let city: String
    public let lat: Double
    public let lon: Double
    /// Not in the table: the longitude follows the offset.
    public let guessed: Bool

    /// "Zone lat lon" lines; # starts a comment.
    public static func table(_ text: String) -> [String: (Double, Double)] {
        var out: [String: (Double, Double)] = [:]
        for line in text.split(whereSeparator: \.isNewline) where !line.hasPrefix("#") {
            let p = line.split(separator: " ")
            if p.count >= 3, let lat = Double(p[1]), let lon = Double(p[2]) { out[String(p[0])] = (lat, lon) }
        }
        return out
    }

    public static func of(_ zone: TimeZone, table: [String: (Double, Double)], now: Date = Date()) -> Place {
        let id = zone.identifier
        if let (lat, lon) = table[id] {
            let city = (id.split(separator: "/").last.map(String.init) ?? id).replacingOccurrences(of: "_", with: " ")
            return Place(zone: id, city: city, lat: lat, lon: lon, guessed: false)
        }
        let hours = Double(zone.secondsFromGMT(for: now)) / 3600
        return Place(zone: id, city: zone.abbreviation(for: now) ?? id, lat: 25, lon: hours * 15, guessed: true)
    }
}
