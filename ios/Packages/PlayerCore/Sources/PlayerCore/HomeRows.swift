import Foundation

/// Home's rows, which the person can put in another order or hide (Ahmed picked it from a list, Jan 2027; Android's
/// HomeRows). A row with nothing in it isn't shown anyway.
public enum HomeRows {
    public static let all = ["continue", "because", "popular", "hour", "sports", "films", "pinned", "favorites", "recent", "newFilms", "newSeries", "favVod"]

    public static func name(_ row: String) -> String {
        switch row {
        case "continue": "Continue watching"
        case "because": "Because you watched"
        case "popular": "Popular now"
        case "hour": "For this hour"
        case "sports": "Sports today"
        case "films": "Films on TV now"
        case "pinned": "Groups you pinned"
        case "favorites": "Favourite channels"
        case "recent": "Recently watched"
        case "newFilms": "New films"
        case "newSeries": "New series"
        default: "Favourite films & series"
        }
    }

    /// Every row once, in the person's order; rows an update brings stand after the one they follow in the app's own order.
    public static func order(_ saved: [String]) -> [String] {
        var out: [String] = []
        for r in saved where all.contains(r) && !out.contains(r) { out.append(r) }
        if out.isEmpty { return all }
        for (i, r) in all.enumerated() where !out.contains(r) {
            let before = all[..<i].last { out.contains($0) }
            out.insert(r, at: before.flatMap { out.firstIndex(of: $0) }.map { $0 + 1 } ?? 0)
        }
        return out
    }
}
