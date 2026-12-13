import Foundation

/// A series followed for new episodes, as Android keeps it ("followed|<playlist>").
public struct FollowedSeries: Codable, Equatable, Sendable, Identifiable {
    public var seriesId: String
    public var name: String
    public var logo: String
    /// Episodes it had when last looked at.
    public var episodes: Int
    public var checkedAt: Int64
    public var id: String { seriesId }

    public init(seriesId: String, name: String, logo: String = "", episodes: Int = 0, checkedAt: Int64 = 0) {
        self.seriesId = seriesId; self.name = name; self.logo = logo; self.episodes = episodes; self.checkedAt = checkedAt
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        seriesId = (try? c.decodeIfPresent(String.self, forKey: .seriesId)) ?? ""
        name = (try? c.decodeIfPresent(String.self, forKey: .name)) ?? ""
        logo = (try? c.decodeIfPresent(String.self, forKey: .logo)) ?? ""
        episodes = (try? c.decodeIfPresent(Int.self, forKey: .episodes)) ?? 0
        checkedAt = (try? c.decodeIfPresent(Int64.self, forKey: .checkedAt)) ?? 0
    }

    private enum CodingKeys: String, CodingKey { case seriesId, name, logo, episodes, checkedAt }
}

/// Following series: looked at every few hours, a few at a time, for episodes that weren't there before.
public enum Follow {
    public static let checkEvery: Int64 = 6 * 3_600_000
    /// Most followed series kept per playlist (the oldest go first), as on Android.
    public static let most = 60
    /// Most looked at in one go.
    public static let perCheck = 25

    /// Follows [show] (or updates its name, picture and episode count).
    public static func follow(_ list: [FollowedSeries], _ show: Channel, episodes: Int, now: Int64) -> [FollowedSeries] {
        let entry = FollowedSeries(seriesId: show.seriesId, name: show.name, logo: show.logo, episodes: episodes, checkedAt: now)
        return Array((list.filter { $0.seriesId != show.seriesId } + [entry]).suffix(most))
    }

    public static func unfollow(_ list: [FollowedSeries], _ seriesId: String) -> [FollowedSeries] {
        list.filter { $0.seriesId != seriesId }
    }

    /// The ones due a look.
    public static func due(_ list: [FollowedSeries], now: Int64) -> [FollowedSeries] {
        Array(list.filter { now - $0.checkedAt > checkEvery }.prefix(perCheck))
    }

    /// New episodes since last time (none when the old count wasn't known).
    public static func newEpisodes(was: Int, now: Int) -> Int {
        was > 0 && now > was ? now - was : 0
    }

    /// Two lists put together (a backup or another device's): one entry per series, the one looked at last.
    public static func merged(_ a: [FollowedSeries], _ b: [FollowedSeries]) -> [FollowedSeries] {
        var byId: [String: FollowedSeries] = [:]
        var order: [String] = []
        for f in a + b where !f.seriesId.isEmpty {
            if let old = byId[f.seriesId] {
                if f.checkedAt > old.checkedAt { byId[f.seriesId] = f }
            } else {
                byId[f.seriesId] = f
                order.append(f.seriesId)
            }
        }
        return Array(order.compactMap { byId[$0] }.suffix(most))
    }
}
