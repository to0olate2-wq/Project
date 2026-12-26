import Foundation

/// What a provider's message holds, pasted whole: an Xtream login written any of the usual ways (one long link, or
/// "Server: … Username: … Password: …", in English or Arabic), a playlist link, or a portal with its MAC address.
public enum FoundLogin: Equatable, Sendable {
    case xtream(server: String, user: String, pass: String)
    case link(String)
    case portal(url: String, mac: String)

    public static func find(in text: String) -> FoundLogin? {
        // Western digits, and none of the invisible marks chat apps add around them.
        var t = ""
        for u in text.unicodeScalars {
            switch u.value {
            case 0x0660...0x0669: t.unicodeScalars.append(UnicodeScalar(u.value - 0x0660 + 48)!)
            case 0x200B...0x200F, 0x202A...0x202E, 0x2066...0x2069, 0xFEFF: continue
            case 0xA0: t.append(" ")
            default: t.unicodeScalars.append(u)
            }
        }
        let links = Self.links(t)
        for l in links { if let x = xtream(l) { return x } }

        let user = value(t, ["username", "user name", "user", "login", "اسم المستخدم", "اليوزر نيم", "اليوزر", "يوزر", "المستخدم"])
        let pass = value(t, ["password", "pass word", "pass", "pwd", "pw", "كلمة المرور", "كلمة السر", "الباسورد", "باسورد", "الباس"])
        var server = value(t, ["server url", "server", "host", "url", "portal", "dns", "السيرفر", "سيرفر", "الهوست", "هوست", "الرابط", "رابط", "البورتال"])
            ?? links.first
        if let port = value(t, ["port", "البورت", "بورت"]), port.allSatisfy(\.isNumber), let s = server, URLComponents(string: withScheme(s))?.port == nil {
            server = s.trimmingCharacters(in: CharacterSet(charactersIn: "/")) + ":" + port
        }
        if let s = server, let user, let pass, looksLikeServer(s) { return .xtream(server: withScheme(s), user: user, pass: pass) }

        if let r = t.range(of: #"(?i)\b[0-9a-f]{2}(?:[:-][0-9a-f]{2}){5}\b"#, options: .regularExpression), let s = server, looksLikeServer(s) {
            return .portal(url: withScheme(s), mac: String(t[r]).uppercased().replacingOccurrences(of: "-", with: ":"))
        }
        // Three lines with no words: a server, a username, a password.
        let lines = t.split(whereSeparator: \.isNewline).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if lines.count == 3, looksLikeServer(lines[0]), lines[1...].allSatisfy({ !$0.contains(" ") && !$0.contains("/") }) {
            return .xtream(server: withScheme(lines[0]), user: lines[1], pass: lines[2])
        }
        return links.first.map { .link($0) }
    }

    private static func xtream(_ link: String) -> FoundLogin? {
        guard let c = URLComponents(string: link), let scheme = c.scheme, let host = c.host,
              let user = c.queryItems?.first(where: { $0.name == "username" })?.value, !user.isEmpty,
              let pass = c.queryItems?.first(where: { $0.name == "password" })?.value, !pass.isEmpty else { return nil }
        return .xtream(server: "\(scheme)://\(host)" + (c.port.map { ":\($0)" } ?? ""), user: user, pass: pass)
    }

    private static func links(_ t: String) -> [String] {
        var out: [String] = [], from = t.startIndex
        while let r = t.range(of: #"(?i)https?://[^\s<>"'،]+"#, options: .regularExpression, range: from ..< t.endIndex) {
            out.append(String(t[r]).trimmingCharacters(in: CharacterSet(charactersIn: ".,;)")))
            from = r.upperBound
        }
        return out
    }

    /// What stands after one of [names] and a mark ("Username : ahmed", "user=ahmed", "Password » 1234", or on the next line).
    private static func value(_ t: String, _ names: [String]) -> String? {
        for n in names {
            let p = "(?im)(?:^|[^\\p{L}\\p{N}])" + NSRegularExpression.escapedPattern(for: n) + "\\s*(?:[:=»>➤→|-]+\\s*)+(\\S+)"
            guard let re = try? NSRegularExpression(pattern: p),
                  let m = re.firstMatch(in: t, range: NSRange(t.startIndex..., in: t)), let r = Range(m.range(at: 1), in: t) else { continue }
            let v = String(t[r]).trimmingCharacters(in: CharacterSet(charactersIn: ",;\"'<>"))
            if !v.isEmpty { return v }
        }
        return nil
    }

    private static func looksLikeServer(_ s: String) -> Bool {
        guard let h = URLComponents(string: withScheme(s))?.host else { return false }
        return h.contains(".") && !h.hasSuffix(".")
    }

    private static func withScheme(_ s: String) -> String { s.lowercased().hasPrefix("http") ? s : "http://" + s }
}
