import Foundation

/// Which links can go to a Chromecast, and as what (Android's CastLinks). The Chromecast plays the link itself,
/// from the provider, so it has to be a web link it can reach.
public enum CastLinks {
    /// The link to send for [url], or nil when a Chromecast can't reach it (a file on this iPhone, the iPhone's
    /// own address). A live ".ts" link goes as its ".m3u8" twin, which Google's receiver plays.
    public static func castable(_ url: String) -> String? {
        let u = url.trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = u.lowercased()
        guard lower.hasPrefix("http://") || lower.hasPrefix("https://") else { return nil }
        let afterScheme = u[u.range(of: "://")!.upperBound...]
        let hostPort = afterScheme.split(separator: "/", maxSplits: 1, omittingEmptySubsequences: false).first ?? ""
        let host = (hostPort.split(separator: ":", maxSplits: 1, omittingEmptySubsequences: false).first ?? "").lowercased()
        if host == "127.0.0.1" || host == "localhost" || host.isEmpty { return nil }
        let parts = u.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false)
        let path = String(parts[0])
        if u.contains("/live/") && path.hasSuffix(".ts") {
            let query = parts.count > 1 ? String(parts[1]) : ""
            return String(path.dropLast(3)) + ".m3u8" + (query.isEmpty ? "" : "?" + query)
        }
        return u
    }

    /// The kind of content, as the receiver wants it.
    public static func contentType(_ url: String) -> String {
        let u = (url.split(separator: "?", maxSplits: 1, omittingEmptySubsequences: false).first.map(String.init) ?? url).lowercased()
        if u.hasSuffix(".m3u8") || u.hasSuffix(".m3u") { return "application/x-mpegurl" }
        if u.hasSuffix(".mpd") { return "application/dash+xml" }
        if u.hasSuffix(".mkv") { return "video/x-matroska" }
        if u.hasSuffix(".webm") { return "video/webm" }
        if u.hasSuffix(".ts") { return "video/mp2t" }
        if u.hasSuffix(".mp3") { return "audio/mpeg" }
        return "video/mp4"
    }
}
