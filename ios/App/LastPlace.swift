import Foundation
import PlayerCore

/// Where the person was when the app was left, so that it opens there again when iOS closed it meanwhile to make room
/// (Ahmed picked it from a list, Jan 2027). Written as the app goes to the background, read once at the next start, and
/// forgotten after half an hour or as soon as the app is back by itself.
@MainActor
enum LastPlace {
    struct Place: Codable {
        var at: Int64
        var playlist: String
        var profile: String
        var tab: Int
        /// The film or series whose page was open.
        var page: Channel?
        /// What was on the full screen.
        var playing: Channel?
    }

    static var tab = 5
    /// What plays on the full screen now.
    static var playing: Channel?
    /// The last film's or series' page opened in each tab, while it's open.
    private static var pages: [Int: Channel] = [:]

    static func opened(_ ch: Channel) { pages[tab] = ch }
    static func closed(_ ch: Channel) { for (t, p) in pages where p.id == ch.id { pages[t] = nil } }

    /// Read (and gone) at the app's start.
    static let start: Place? = read()

    private static var file: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("ThePlayer/place.json")
    }

    static func save(_ library: Library) {
        #if DEBUG
        if DemoData.on { return }
        #endif
        guard let id = library.currentId else { return }
        let p = Place(at: nowMs(), playlist: id, profile: Prefs.shared.activeProfile, tab: tab, page: pages[tab], playing: playing)
        // (A film's address has the login in it: as protected as the playlists are.)
        if let data = try? JSONEncoder().encode(p) { try? data.write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
    }

    /// The app is back by itself: nothing to go back to.
    static func forget() {
        _ = start
        try? FileManager.default.removeItem(at: file)
    }

    static func read() -> Place? {
        defer { try? FileManager.default.removeItem(at: file) }
        guard let data = try? Data(contentsOf: file), let p = try? JSONDecoder().decode(Place.self, from: data),
              nowMs() - p.at >= 0, nowMs() - p.at < 30 * 60_000 else { return nil }
        return p
    }

    /// Opens the page and the player again, once the lists are in. (The tab is the one the app starts on.)
    static func restore(_ p: Place, _ library: Library) async {
        guard p.playlist == library.currentId, p.profile == Prefs.shared.activeProfile else { return }
        if p.page != nil || p.playing != nil { Prefs.shared.askWho = false } // the same profile goes on
        await library.ready()
        guard p.playlist == library.currentId, library.requested == nil else { return }
        if let page = p.page, let now = library.channel(id: page.id), library.isShown(now) { library.wantedPage = .init(tab: p.tab, title: now) }
        guard let was = p.playing else { return }
        // An episode isn't in the lists; its series is.
        if let now = library.channel(id: was.id) {
            guard library.isShown(now) else { return }
            library.request(DownloadCenter.shared.playable(now))
        } else if was.kind == .series, library.items(.series).contains(where: { $0.seriesId == was.seriesId && library.isShown($0) }) {
            library.request(DownloadCenter.shared.playable(was))
        }
    }
}

/// A film's or series' page to open in a tab.
struct WantedPage: Equatable {
    let tab: Int
    let title: Channel
}
