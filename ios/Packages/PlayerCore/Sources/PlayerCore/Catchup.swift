import Foundation

/// Replay ("catch-up") links for past programmes, built the way the Android app builds them.
///
/// - Xtream: /timeshift/{user}/{pass}/{minutes}/{YYYY-MM-DD:HH-MM in server time}/{id}.{ext}
/// - M3U catchup="default|append" with catchup-source placeholders ({utc}, {utcend}, {lutc}, {duration},
///   {offset}, ${start}, ${end}, ${duration}, ${timestamp}, {Y}{m}{d}{H}{M}{S})
/// - M3U catchup="shift" (adds utc= and lutc=) and catchup="flussonic"
public enum Catchup {
    private static let xcLong = Pattern(#"^(https?://[^/]+(?:/[^/]+)*?)/live/([^/]+)/([^/]+)/(\d+)\.(\w+)$"#)
    private static let xcShort = Pattern(#"^(https?://[^/]+)/([^/]+)/([^/]+)/(\d+)$"#)

    /// True if [prog] on [ch] can be replayed now: it has started and is still inside the archive.
    public static func canReplay(_ ch: Channel, _ prog: Program, now: Int64) -> Bool {
        ch.hasCatchup && prog.start < now - 60_000 && prog.start > now - Int64(ch.catchupDays) * 86_400_000
    }

    /// [localZone] is the phone's own zone, used for {Y}{m}{d}{H}{M}{S} as Android does.
    public static func url(_ ch: Channel, _ prog: Program, serverTz: String, now: Int64,
                           localZone: TimeZone = .current) -> String? {
        let start = prog.start
        let stop = min(prog.stop, now)
        let durSec = max((prog.stop - prog.start) / 1000, 60)
        let type = ch.catchupType

        // A MAC portal: the portal is asked for the recording at play time.
        if type == "stb" { return Portal.archiveLink(channelId: ch.id, startMs: start) }
        if type == "xc" || type.hasPrefix("xtream") || type.hasPrefix("xstream") || type.isEmpty {
            if let u = xtream(ch.url, start: start, durSec: durSec, serverTz: serverTz) { return u }
        }
        if !ch.catchupSource.trimmingCharacters(in: .whitespaces).isEmpty {
            let filled = fill(ch.catchupSource, start: start, stop: stop, now: now, durSec: durSec, zone: localZone)
            if filled.hasPrefix("http://") || filled.hasPrefix("https://") { return filled }
            if type == "append" || filled.hasPrefix("?") || filled.hasPrefix("&") {
                return joinQuery(ch.url, String(filled.drop { $0 == "?" || $0 == "&" }))
            }
            return ch.url + filled
        }
        if type == "shift" || type == "timeshift" {
            return joinQuery(ch.url, "utc=\(start / 1000)&lutc=\(now / 1000)")
        }
        if type.hasPrefix("fs") || type.hasPrefix("flussonic") { return flussonic(ch.url, start: start, durSec: durSec) }
        return nil
    }

    /// A playable item for the replay: it can be wound, and it isn't a live channel.
    public static func item(_ ch: Channel, _ prog: Program, url: String) -> Channel {
        var name = "\(ch.name) · \(prog.title)"
        while name.hasSuffix(" ") || name.hasSuffix("·") { name.removeLast() }
        return Channel(id: "cu:\(ch.id):\(prog.start)", name: name, group: ch.group, url: url, logo: ch.logo,
                       kind: .movie, userAgent: ch.userAgent, referrer: ch.referrer)
    }

    static func xtream(_ liveUrl: String, start: Int64, durSec: Int64, serverTz: String) -> String? {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd:HH-mm"
        f.timeZone = TimeZone(identifier: serverTz.trimmingCharacters(in: .whitespaces).isEmpty ? "UTC" : serverTz)
            ?? TimeZone(identifier: "UTC")
        let minutes = max(durSec / 60, 1)
        let time = f.string(from: Date(timeIntervalSince1970: Double(start) / 1000))
        if let m = xcLong.first(in: liveUrl) {
            return "\(m.group(1))/timeshift/\(m.group(2))/\(m.group(3))/\(minutes)/\(time)/\(m.group(4)).\(m.group(5))"
        }
        if let m = xcShort.first(in: liveUrl) {
            return "\(m.group(1))/timeshift/\(m.group(2))/\(m.group(3))/\(minutes)/\(time)/\(m.group(4)).ts"
        }
        return nil
    }

    static func flussonic(_ url: String, start: Int64, durSec: Int64) -> String? {
        let s = start / 1000
        let parts = url.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)
        let path = String(parts[0])
        let query = parts.count > 1 ? String(parts[1]) : ""
        guard let slash = path.lastIndex(of: "/") else { return nil }
        let base = String(path[..<slash])
        let last = String(path[path.index(after: slash)...])
        let replaced: String
        if last.hasSuffix(".m3u8") {
            replaced = "\(base)/\(last.dropLast(5))-\(s)-\(durSec).m3u8"
        } else if last == "mpegts" || last.hasSuffix(".ts") {
            replaced = "\(base)/timeshift_abs-\(s).ts"
        } else {
            return nil
        }
        return query.isEmpty ? replaced : "\(replaced)?\(query)"
    }

    static func joinQuery(_ url: String, _ q: String) -> String { url + (url.contains("?") ? "&" : "?") + q }

    static func fill(_ template: String, start: Int64, stop: Int64, now: Int64, durSec: Int64, zone: TimeZone) -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = zone
        let d = cal.dateComponents([.year, .month, .day, .hour, .minute, .second],
                                   from: Date(timeIntervalSince1970: Double(start) / 1000))
        func two(_ v: Int?) -> String { String(format: "%02d", v ?? 0) }
        let s = start / 1000, e = stop / 1000, n = now / 1000
        let pairs: [(String, String)] = [
            ("${start}", "\(s)"), ("{start}", "\(s)"), ("{utc}", "\(s)"),
            ("${end}", "\(e)"), ("{end}", "\(e)"), ("{utcend}", "\(e)"),
            ("${now}", "\(n)"), ("{now}", "\(n)"), ("{lutc}", "\(n)"), ("${timestamp}", "\(n)"),
            ("${duration}", "\(durSec)"), ("{duration}", "\(durSec)"),
            ("${offset}", "\(n - s)"), ("{offset}", "\(n - s)"),
            ("{Y}", String(format: "%04d", d.year ?? 0)), ("{m}", two(d.month)), ("{d}", two(d.day)),
            ("{H}", two(d.hour)), ("{M}", two(d.minute)), ("{S}", two(d.second)),
        ]
        var out = template
        for (k, v) in pairs { out = out.replacingOccurrences(of: k, with: v) }
        return out
    }
}
