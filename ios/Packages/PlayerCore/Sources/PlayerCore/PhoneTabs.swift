import Foundation

/// The iPhone's tab bar: the five main tabs in the order chosen, then Downloads and Recordings if added. iOS puts
/// what doesn't fit (more than five) under its own More tab, so every tab is always reachable.
public enum PhoneTabs {
    public static let home = "home", live = "live", movies = "movies", series = "series", search = "search"
    public static let downloads = "downloads", recordings = "recordings"

    /// Always on the bar, in some order.
    public static let main = [home, live, movies, series, search]
    /// Can be added.
    public static let extras = [downloads, recordings]
    /// The bar as it comes.
    public static let standard = main

    /// The bar from what was saved: known tabs once each, every main tab kept (any missing go at the end).
    public static func of(_ saved: [String]) -> [String] {
        var out: [String] = []
        for t in saved where (main.contains(t) || extras.contains(t)) && !out.contains(t) { out.append(t) }
        for t in main where !out.contains(t) { out.append(t) }
        return out
    }

    /// What to save: nothing when it's the bar as it comes.
    public static func save(_ tabs: [String]) -> [String] {
        let bar = of(tabs)
        return bar == standard ? [] : bar
    }

    /// The tab to open on: Live TV when chosen, otherwise Home.
    public static func start(_ startOn: String) -> String { startOn == "live" ? live : home }

    /// Adds or removes Downloads or Recordings (added at the end).
    public static func toggle(_ tab: String, in saved: [String]) -> [String] {
        guard extras.contains(tab) else { return save(saved) }
        var bar = of(saved)
        if let i = bar.firstIndex(of: tab) { bar.remove(at: i) } else { bar.append(tab) }
        return save(bar)
    }

    /// Moves tabs as a list's drag does.
    public static func move(_ saved: [String], from: IndexSet, to: Int) -> [String] {
        var bar = of(saved)
        let moving = from.sorted().map { bar[$0] }
        var dest = to
        for i in from.sorted(by: >) {
            bar.remove(at: i)
            if i < dest { dest -= 1 }
        }
        bar.insert(contentsOf: moving, at: min(max(dest, 0), bar.count))
        return save(bar)
    }

    public static func label(_ tab: String) -> String {
        switch tab {
        case home: return "Home"
        case live: return "Live TV"
        case movies: return "Films"
        case series: return "Series"
        case search: return "Search"
        case downloads: return "Downloads"
        case recordings: return "Recordings"
        default: return tab
        }
    }

    public static func icon(_ tab: String) -> String {
        switch tab {
        case home: return "house"
        case live: return "tv"
        case movies: return "film"
        case series: return "play.rectangle.on.rectangle"
        case search: return "magnifyingglass"
        case downloads: return "arrow.down.circle"
        case recordings: return "record.circle"
        default: return "square"
        }
    }
}
