import Foundation

/// Combined playlists, as on Android: one list made of several of your playlists. Their channels, films and series
/// show together (groups with the same name become one; the same stream or the same film twice shows once).
///
/// Each item keeps a mark of the playlist it came from at the end of its id ("123~k3f9a"), so details, episodes,
/// replays and the account are asked of that playlist's provider. The marks are the same as Android's, so
/// favourites and progress line up between the two.
public enum Combined {
    public static let mark: Character = "~"

    /// A short mark for a source playlist that is the same on every linked device: from its login (or link), not
    /// from its id here.
    public static func tag(_ src: Playlist) -> String {
        let user = src.username.trimmingCharacters(in: .whitespaces).isEmpty ? (XtreamAPI.fromM3uLink(src.url)?.user ?? "") : src.username
        let basis: String
        if src.type == .m3uFile {
            basis = "file:" + src.id
        } else if src.isPortal {
            basis = "portal:" + src.mac
        } else if !user.trimmingCharacters(in: .whitespaces).isEmpty {
            basis = src.type.rawValue + ":" + user
        } else {
            var url = src.url.trimmingCharacters(in: .whitespacesAndNewlines)
            while url.hasSuffix("/") { url.removeLast() }
            basis = src.type.rawValue + ":" + url.lowercased()
        }
        return String(stableId(basis).prefix(5))
    }

    /// The mark at the end of an id from a combined playlist, or nil.
    public static func tagOf(_ id: String) -> String? {
        guard let at = id.lastIndex(of: mark) else { return nil }
        let rest = id[id.index(after: at)...]
        // After it can come "_2" (a copy listed twice) or a replay's ":<start>".
        let t = rest.prefix { $0.isLetter || $0.isNumber }
        return t.isEmpty ? nil : String(t)
    }

    /// The id as the source playlist's provider knows it.
    public static func untag(_ id: String) -> String {
        guard let at = id.lastIndex(of: mark) else { return id }
        return String(id[..<at])
    }

    /// The playlists `p` combines, in its order, each with its mark (two that would share a mark get "2", "3"…).
    /// Ones removed since, and other combined playlists, are left out.
    public static func sourcesOf(_ p: Playlist, _ all: [Playlist]) -> [(Playlist, String)] {
        let byId = Dictionary(all.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        var used = Set<String>()
        var seen = Set<String>()
        var out: [(Playlist, String)] = []
        for id in p.sources where seen.insert(id).inserted {
            guard let src = byId[id], !src.isCombined else { continue }
            let base = tag(src)
            var t = base
            var n = 2
            while !used.insert(t).inserted { t = base + String(n); n += 1 }
            out.append((src, t))
        }
        return out
    }

    /// The playlist an item of combined playlist `p` comes from (`id`: the item's, or a series id).
    public static func sourceFor(_ p: Playlist, id: String, _ all: [Playlist]) -> Playlist? {
        guard let t = tagOf(id) else { return nil }
        return sourcesOf(p, all).first { $0.1 == t }?.0
    }

    /// Puts the loaded source playlists together, in order.
    public static func combine(_ parts: [(Playlist, String, LoadedPlaylist)]) -> LoadedPlaylist {
        var out: [Channel] = []
        var streams = Set<String>()
        var titles = Set<String>()
        for (src, t, got) in parts {
            for ch in got.channels {
                // The same stream in two of them: once.
                if !ch.url.trimmingCharacters(in: .whitespaces).isEmpty && !streams.insert(ch.url).inserted { continue }
                // The same film or series in a group of the same name: the first playlist's.
                if ch.kind != .live
                    && !titles.insert(ch.kind.rawValue + "|" + ch.group + "|" + ch.name.trimmingCharacters(in: .whitespaces).lowercased()).inserted {
                    continue
                }
                var c = ch
                c.id = ch.id + String(mark) + t
                c.seriesId = ch.seriesId.isEmpty ? "" : ch.seriesId + String(mark) + t
                if c.userAgent.trimmingCharacters(in: .whitespaces).isEmpty { c.userAgent = src.userAgent }
                out.append(c)
            }
        }
        // Every playlist's guide (each one's own link, else its provider's, and the extra ones).
        var guides: [String] = []
        for (src, _, got) in parts {
            let own = src.epgUrl.trimmingCharacters(in: .whitespaces)
            for g in [own.isEmpty ? got.epgUrl : own] + src.extraEpg {
                let u = g.trimmingCharacters(in: .whitespacesAndNewlines)
                if !u.isEmpty && !guides.contains(u) { guides.append(u) }
            }
        }
        // Replays need each provider's own time zone: "mark=zone" a line each.
        let zones = parts.filter { !$0.2.serverTz.trimmingCharacters(in: .whitespaces).isEmpty }.map { "\($0.1)=\($0.2.serverTz)" }
        return LoadedPlaylist(channels: out, epgUrl: guides.joined(separator: "\n"), serverTz: zones.joined(separator: "\n"),
                              savedAt: parts.map(\.2.savedAt).min() ?? nowMs())
    }

    /// The provider's time zone for item `id` (`serverTz` as `combine` wrote it, or one zone for a plain playlist).
    public static func zoneFor(_ serverTz: String, id: String) -> String {
        guard serverTz.contains("=") else { return serverTz }
        guard let t = tagOf(id) else { return "" }
        for line in serverTz.split(separator: "\n") {
            let parts = line.split(separator: "=", maxSplits: 1, omittingEmptySubsequences: false)
            if parts.count == 2 && String(parts[0]) == t { return String(parts[1]) }
        }
        return ""
    }

    /// A source playlist's episodes, marked as coming from it.
    public static func markEpisodes(_ info: SeriesInfo, _ src: Playlist, _ t: String) -> SeriesInfo {
        var out = info
        out.seasons = info.seasons.map { s in
            Season(number: s.number, episodes: s.episodes.map { ep in
                var e = ep
                e.id = ep.id + String(mark) + t
                if e.userAgent.trimmingCharacters(in: .whitespaces).isEmpty { e.userAgent = src.userAgent }
                return e
            })
        }
        return out
    }

    /// The guide links of a playlist: one a line for a combined one, and its extra guides.
    public static func guideLinks(_ epgUrl: String, extra: [String]) -> [String] {
        var out: [String] = []
        for u in epgUrl.split(separator: "\n").map(String.init) + extra {
            let t = u.trimmingCharacters(in: .whitespacesAndNewlines)
            if !t.isEmpty && !out.contains(t) { out.append(t) }
        }
        return out
    }
}
