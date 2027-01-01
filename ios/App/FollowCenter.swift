import PlayerCore
import SwiftUI
import UserNotifications

/// Following a series: the app looks every few hours for episodes that weren't there and says so.
@MainActor
enum FollowCenter {
    private static var checking = false

    /// The open playlist's followed series.
    static func list(_ library: Library) -> [FollowedSeries] {
        guard let id = library.currentId else { return [] }
        return Prefs.shared.settings.followed[id] ?? []
    }

    static func isFollowed(_ show: Channel, _ library: Library) -> Bool {
        list(library).contains { $0.seriesId == show.seriesId }
    }

    /// Follows [show], counting its episodes now so only later ones are new.
    static func follow(_ show: Channel, episodes: Int, _ library: Library) {
        guard let id = library.currentId, !show.seriesId.isEmpty else { return }
        Prefs.shared.settings.followed[id] = Follow.follow(list(library), show, episodes: episodes, now: nowMs())
        #if DEBUG
        if DemoData.on { return }
        #endif
        // Asked once, the first time something is followed.
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { _, _ in }
    }

    static func unfollow(_ show: Channel, _ library: Library) {
        guard let id = library.currentId else { return }
        Prefs.shared.settings.followed[id] = Follow.unfollow(list(library), show.seriesId)
    }

    /// Looks at the followed series that are due, a few at a time, in every playlist (the app was opened, a
    /// playlist read, or iOS woke the app in the background).
    static func check(_ library: Library) async {
        guard !checking else { return }
        #if DEBUG
        if DemoData.on { return }
        #endif
        checking = true
        defer { checking = false }
        await library.ready()
        for p in library.playlists {
            let due = Follow.due(Prefs.shared.settings.followed[p.id] ?? [], now: nowMs())
            guard !due.isEmpty, let saved = await library.savedSeries(p) else { continue }
            let shows = Dictionary(saved.shows.filter { !$0.seriesId.isEmpty }.map { ($0.seriesId, $0) },
                                   uniquingKeysWith: { a, _ in a })
            for f in due {
                guard library.playlists.contains(where: { $0.id == p.id }) else { break }
                guard let show = shows[f.seriesId],
                      let info = try? await library.seriesInfo(show, of: p, extra: saved.extras[show.id]) else { continue }
                let count = info.seasons.reduce(0) { $0 + $1.episodes.count }
                let fresh = Follow.newEpisodes(was: f.episodes, now: count)
                var all = Prefs.shared.settings.followed[p.id] ?? []
                guard let i = all.firstIndex(where: { $0.seriesId == f.seriesId }) else { continue }
                all[i].episodes = count
                all[i].checkedAt = nowMs()
                Prefs.shared.settings.followed[p.id] = all
                if fresh > 0 { tell(show, fresh, playlist: p) }
            }
        }
    }

    private static func tell(_ show: Channel, _ fresh: Int, playlist p: Playlist) {
        let c = UNMutableNotificationContent()
        c.title = show.name
        c.body = fresh == 1 ? "A new episode is out." : "\(fresh) new episodes are out."
        c.sound = .default
        c.threadIdentifier = "followed"
        if Library.shared.playlists.count > 1 { c.subtitle = p.name }
        c.userInfo = ["series": show.seriesId, "playlist": p.id]
        let r = UNNotificationRequest(identifier: "follow-\(show.seriesId)-\(nowMs())", content: c, trigger: nil)
        UNUserNotificationCenter.current().add(r)
    }
}

/// Taps on "new episode" notifications open the series.
final class NotificationTaps: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationTaps()

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        let info = response.notification.request.content.userInfo
        if let channel = info["channel"] as? String {
            let playlist = info["playlist"] as? String
            await MainActor.run {
                let library = Library.shared
                // A reminder set in another playlist: that one opens first.
                if let playlist, playlist != library.currentId, let p = library.playlists.first(where: { $0.id == playlist }) { library.open(p) }
                library.play(id: channel)
            }
            return
        }
        guard let id = info["series"] as? String else { return }
        let playlist = info["playlist"] as? String
        await MainActor.run {
            let library = Library.shared
            // A series in another playlist: that playlist opens first.
            if let playlist, playlist != library.currentId, let p = library.playlists.first(where: { $0.id == playlist }) {
                library.open(p)
            }
            library.wantedSeries = id
            Library.shared.wantedTab = 2
        }
    }

    /// Shown even while the app is open.
    func userNotificationCenter(_ center: UNUserNotificationCenter,
                                willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        let content = notification.request.content
        // A programme starts on a channel while the app is open: a card of our own, which changes to it by itself.
        if let channel = content.userInfo["channel"] as? String, let start = content.userInfo["start"] as? Int64 {
            let playlist = content.userInfo["playlist"] as? String, title = content.title
            let taken = await MainActor.run { ReminderCard.shared.came(channel: channel, playlist: playlist, title: title, startsIn: start - nowMs()) }
            if taken { return [.sound, .list] }
        }
        return [.banner, .sound, .list]
    }
}

/// The Follow button on a series.
struct FollowButton: View {
    let show: Channel
    let episodes: Int?
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs

    var body: some View {
        let on = prefs.settings.followed[library.currentId ?? ""]?.contains(where: { $0.seriesId == show.seriesId }) ?? false
        Button {
            if on {
                FollowCenter.unfollow(show, library)
            } else {
                FollowCenter.follow(show, episodes: episodes ?? 0, library)
            }
        } label: {
            Label(on ? "Following" : "Follow", systemImage: on ? "bell.fill" : "bell")
                .font(.subheadline.weight(.semibold))
        }
        .buttonStyle(.bordered)
        .tint(on ? Theme.accent : .secondary)
        .disabled(show.seriesId.isEmpty || episodes == nil)
        .accessibilityHint(on ? "Stops telling you about new episodes" : "Tells you when new episodes come out")
    }
}
