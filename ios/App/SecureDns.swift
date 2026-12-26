import Foundation
import Network
import PlayerCore

/// Providers whose name the internet company blocks. "auto": the iPhone's own name service first; when it finds nothing
/// (or an address that leads nowhere) and Cloudflare or Google do know the name, the whole app asks privately from then
/// on (DNS over HTTPS): lists, guides, pictures, Apple's player and VLC alike. "on": always. "off": never.
@MainActor
enum SecureDns {
    static var mode: String {
        get { UserDefaults.standard.string(forKey: "secureDns") ?? "auto" }
        set {
            UserDefaults.standard.set(newValue, forKey: "secureDns")
            checked = [:]
            if newValue != "auto" { UserDefaults.standard.removeObject(forKey: "secureDnsFor") }
            turn(newValue == "on")
        }
    }
    /// The app asks privately now.
    private(set) static var on = false
    private static var checked: [String: Date] = [:]

    /// As the app opens: on when chosen, or when this provider needed it before.
    static func begin() {
        if mode == "on" || (mode == "auto" && !blocked.isEmpty) { turn(true) }
    }

    private static var blocked: [String] { UserDefaults.standard.stringArray(forKey: "secureDnsFor") ?? [] }

    private static func turn(_ want: Bool) {
        guard want != on else { return }
        on = want
        NWParameters.PrivacyContext.default.requireEncryptedNameResolution(
            want, fallbackResolver: want ? .https(URL(string: "https://cloudflare-dns.com/dns-query")!, serverAddresses: [.hostPort(host: "1.1.1.1", port: 443), .hostPort(host: "1.0.0.1", port: 443)]) : nil)
        NWParameters.PrivacyContext.default.flushCache()
    }

    /// Before a provider is asked for anything: whether its name can be found. True when private asking was just turned on.
    @discardableResult
    static func check(_ url: String) async -> Bool {
        guard mode == "auto", !on, let host = BlockedNames.host(url), BlockedNames.askable(host) else { return false }
        if let at = checked[host], Date().timeIntervalSince(at) < 600 { return false }
        checked[host] = Date()
        let found = await Task.detached(priority: .userInitiated) { system(host) }.value
        guard BlockedNames.looksBlocked(found), Net.shared.online else { return false }
        guard await known(host) else { return false }
        UserDefaults.standard.set(Array(Set(blocked + [host])), forKey: "secureDnsFor")
        turn(true)
        return true
    }

    /// What the iPhone's own name service says.
    private nonisolated static func system(_ host: String) -> [String] {
        var hints = addrinfo()
        hints.ai_socktype = SOCK_STREAM
        var list: UnsafeMutablePointer<addrinfo>?
        guard getaddrinfo(host, nil, &hints, &list) == 0 else { return [] }
        defer { freeaddrinfo(list) }
        var out: [String] = []
        var p = list
        while let a = p {
            var name = [CChar](repeating: 0, count: Int(NI_MAXHOST))
            if getnameinfo(a.pointee.ai_addr, a.pointee.ai_addrlen, &name, socklen_t(name.count), nil, 0, NI_NUMERICHOST) == 0 {
                out.append(String(cString: name))
            }
            p = a.pointee.ai_next
        }
        return out
    }

    /// Cloudflare or Google know the name (asked by their own addresses, so nothing else is looked up).
    private nonisolated static func known(_ host: String) async -> Bool {
        for link in ["https://1.1.1.1/dns-query?type=A&name=", "https://8.8.8.8/resolve?type=A&name="] {
            guard let u = URL(string: link + host) else { continue }
            var r = URLRequest(url: u, timeoutInterval: 5)
            r.setValue("application/dns-json", forHTTPHeaderField: "Accept")
            if let (d, _) = try? await URLSession.shared.data(for: r), !BlockedNames.looksBlocked(BlockedNames.addresses(d)) { return true }
        }
        return false
    }
}
