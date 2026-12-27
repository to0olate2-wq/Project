import Foundation

/// Where a film or episode was left, as Android keeps it (same fields, same JSON names).
public struct Watch: Codable, Equatable, Sendable {
    public var pos: Int64
    public var dur: Int64
    public var title: String
    public var image: String
    public var url: String
    public var kind: Kind
    public var seriesId: String
    /// When it was last watched.
    public var at: Int64

    public init(pos: Int64, dur: Int64, title: String = "", image: String = "", url: String = "",
                kind: Kind = .movie, seriesId: String = "", at: Int64 = 0) {
        self.pos = pos; self.dur = dur; self.title = title; self.image = image
        self.url = url; self.kind = kind; self.seriesId = seriesId; self.at = at
    }

    /// Watched to the end: kept so a series knows what was seen, but not in Continue watching.
    public var done: Bool { dur > 0 && pos >= dur }

    public var fraction: Double { dur > 0 ? min(1, max(0, Double(pos) / Double(dur))) : 0 }

    enum CodingKeys: String, CodingKey { case pos, dur, title, image, url, kind, seriesId, at }

    public init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        pos = try c.decodeIfPresent(Int64.self, forKey: .pos) ?? 0
        dur = try c.decodeIfPresent(Int64.self, forKey: .dur) ?? 0
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? ""
        image = try c.decodeIfPresent(String.self, forKey: .image) ?? ""
        url = try c.decodeIfPresent(String.self, forKey: .url) ?? ""
        kind = try c.decodeIfPresent(Kind.self, forKey: .kind) ?? .movie
        seriesId = try c.decodeIfPresent(String.self, forKey: .seriesId) ?? ""
        at = try c.decodeIfPresent(Int64.self, forKey: .at) ?? 0
    }
}

public func progressKey(_ playlistId: String, _ channelId: String) -> String { "\(playlistId)|\(channelId)" }

/// Favourites, recently watched and where films were left: what a person keeps, per playlist.
/// The rules are Android's, so the two apps agree when they sync.
public struct Watching: Codable, Equatable, Sendable {
    /// playlistId -> channel ids, in the order they were added.
    public var favorites: [String: [String]] = [:]
    /// playlistId -> channel ids, newest first, 40 at most.
    public var recents: [String: [String]] = [:]
    /// "playlistId|channelId" -> where it was left; the newest last, 300 at most.
    public var progress: [String: Watch] = [:]
    /// Keys of [progress] from oldest to newest (JSON objects have no order).
    public var progressOrder: [String] = []

    public init() {}

    public func isFavorite(_ playlistId: String, _ channelId: String) -> Bool {
        favorites[playlistId]?.contains(channelId) ?? false
    }

    public mutating func toggleFavorite(_ playlistId: String, _ channelId: String) {
        var cur = favorites[playlistId] ?? []
        if let i = cur.firstIndex(of: channelId) { cur.remove(at: i) } else { cur.append(channelId) }
        favorites[playlistId] = cur
    }

    public mutating func addRecent(_ playlistId: String, _ channelId: String) {
        let cur = (recents[playlistId] ?? []).filter { $0 != channelId }
        recents[playlistId] = Array(([channelId] + cur).prefix(40))
    }

    /// It stopped long before its end: the connection was cut, it wasn't watched to the end.
    public static func cutShort(at pos: Int64, of dur: Int64) -> Bool {
        dur > 0 && pos > 0 && pos < dur - max(min(90_000, dur / 4), dur / 20)
    }

    /// What to keep when a film stops at [pos] of [dur] (ms): to the end (or within 2 minutes of it) counts
    /// as watched; under 30 seconds is forgotten.
    public static func kept(pos: Int64, dur: Int64, ended: Bool) -> Int64 {
        if dur <= 0 { return 0 }
        if ended || pos > dur - 120_000 { return dur }
        if pos < 30_000 { return 0 }
        return pos
    }

    /// pos 0 forgets the entry. Keeps the newest 300.
    public mutating func saveProgress(_ key: String, pos: Int64, dur: Int64, item: Channel? = nil,
                                      seriesId: String = "", now: Int64 = nowMs()) {
        let old = progress[key]
        progressOrder.removeAll { $0 == key }
        progress[key] = nil
        // An episode opened from Continue watching doesn't always say its series: what was known stays.
        let seriesId = seriesId.isEmpty ? old?.seriesId ?? "" : seriesId
        if pos > 0 {
            progress[key] = Watch(pos: pos, dur: dur, title: item?.name ?? "", image: item?.logo ?? "",
                                  url: item?.url ?? "", kind: item?.kind ?? .movie, seriesId: seriesId, at: now)
            progressOrder.append(key)
        }
        while progressOrder.count > 300 { progress[progressOrder.removeFirst()] = nil }
    }

    /// Where to start [channelId] again, in ms (0 = the start; a watched film starts over).
    public func resumeAt(_ playlistId: String, _ channelId: String) -> Int64 {
        guard let w = progress[progressKey(playlistId, channelId)], !w.done else { return 0 }
        return w.pos
    }

    /// Films and episodes stopped part-way, newest first. Items no longer in the playlist (episodes, mostly)
    /// come back from what was saved with them.
    public func continueWatching(_ playlistId: String, byId: [String: Channel], limit: Int = 20) -> [(Channel, Watch)] {
        var out: [(Channel, Watch)] = []
        for key in progressOrder.reversed() {
            guard key.hasPrefix(playlistId + "|"), let w = progress[key], !w.done else { continue }
            let id = String(key.dropFirst(playlistId.count + 1))
            if let ch = byId[id] {
                out.append((ch, w))
            } else if !w.url.trimmingCharacters(in: .whitespaces).isEmpty {
                out.append((Channel(id: id, name: w.title, group: "", url: w.url, logo: w.image, kind: w.kind, seriesId: w.seriesId), w))
            }
            if out.count >= limit { break }
        }
        return out
    }

    /// Finished by hand ([watched]), or not seen at all: out of Continue watching either way.
    public mutating func setWatched(_ key: String, _ watched: Bool, item: Channel, now: Int64 = nowMs()) {
        let dur = max(progress[key]?.dur ?? 0, 1)
        saveProgress(key, pos: watched ? dur : 0, dur: dur, item: item, seriesId: item.seriesId, now: now)
    }

    /// Forgets everything kept for a playlist that was removed.
    /// A playlist's lists, every profile's ("<id>", "<id>@<profile>"); or one profile's when given its scope.
    public mutating func forget(_ playlistId: String) {
        func mine(_ scope: Substring) -> Bool { scope == playlistId || (!playlistId.contains("@") && scope.hasPrefix(playlistId + "@")) }
        for k in favorites.keys where mine(Substring(k)) { favorites[k] = nil }
        for k in recents.keys where mine(Substring(k)) { recents[k] = nil }
        func gone(_ key: String) -> Bool { mine(key.split(separator: "|", maxSplits: 1).first ?? "") }
        for key in progressOrder where gone(key) { progress[key] = nil }
        progressOrder.removeAll(where: gone)
    }

    /// Forgets everything a profile kept, on every playlist (Android's deleteProfile).
    public mutating func forgetProfile(_ profileId: String) {
        guard !profileId.isEmpty else { return }
        let tag = "@" + profileId
        for k in favorites.keys where k.hasSuffix(tag) { favorites[k] = nil }
        for k in recents.keys where k.hasSuffix(tag) { recents[k] = nil }
        func gone(_ key: String) -> Bool { (key.split(separator: "|", maxSplits: 1).first ?? "").hasSuffix(tag) }
        for key in progressOrder where gone(key) { progress[key] = nil }
        progressOrder.removeAll(where: gone)
    }
}
