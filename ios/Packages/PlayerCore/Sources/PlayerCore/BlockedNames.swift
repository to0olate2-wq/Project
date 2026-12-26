import Foundation

/// Server names an internet company blocks: its own name service answers "no such name", or 0.0.0.0. Android's rules
/// (SecureDns.kt): which names are worth asking elsewhere, and what a blocked answer looks like.
public enum BlockedNames {
    private static let localEnds = [".local", ".lan", ".home", ".internal", ".localhost", ".localdomain", ".arpa"]

    /// Has a dot, isn't an address nor a home network's name.
    public static func askable(_ host: String) -> Bool {
        var h = host.trimmingCharacters(in: .whitespaces).lowercased()
        while h.hasSuffix(".") { h.removeLast() }
        guard h.contains("."), !h.contains(":"), h != "localhost" else { return false }
        if h.allSatisfy({ $0.isNumber || $0 == "." }) { return false }
        return !localEnds.contains { h.hasSuffix($0) }
    }

    /// Nothing, or only 0.0.0.0 / :: / this device itself.
    public static func looksBlocked(_ addresses: [String]) -> Bool {
        addresses.allSatisfy { $0 == "0.0.0.0" || $0 == "::" || $0 == "::1" || $0.hasPrefix("127.") }
    }

    /// The addresses in an answer from Cloudflare or Google (their JSON form).
    public static func addresses(_ json: Data) -> [String] {
        struct Answer: Decodable { let type: Int; let data: String }
        struct Reply: Decodable { let Answer: [Answer]? }
        let a = (try? JSONDecoder().decode(Reply.self, from: json))?.Answer ?? []
        return a.filter { $0.type == 1 || $0.type == 28 }.map(\.data)
    }

    /// The host a provider is reached at, from its address as typed.
    public static func host(_ url: String) -> String? {
        let t = url.trimmingCharacters(in: .whitespacesAndNewlines)
        return URLComponents(string: t.contains("://") ? t : "http://" + t)?.host
    }
}
