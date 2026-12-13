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

    /// Looks at the followed series that are due, a few at a time (the app was opened or a playlist read).
    static func check(_ library: Library) async {
        guard !checking, let pid = library.currentId, let name = library.current?.name else { return }
        #if DEBUG
        if DemoData.on { return }
        #endif
        let due = Follow.due(list(library), now: nowMs())
        guard !due.isEmpty else { return }
        checking = true
        defer { checking = false }
        let shows = Dictionary(library.items(.series).map { ($0.seriesId, $0) }, uniquingKeysWith: { a, _ in a })
        for f in due {
            guard library.currentId == pid else { return }
            guard let show = shows[f.seriesId] else { continue }
            guard let info = try? await library.seriesInfo(show) else { continue }
            let count = info.seasons.reduce(0) { $0 + $1.episodes.count }
            let fresh = Follow.newEpisodes(was: f.episodes, now: count)
            var all = Prefs.shared.settings.followed[pid] ?? []
            guard let i = all.firstIndex(where: { $0.seriesId == f.seriesId }) else { continue }
            all[i].episodes = count
            all[i].checkedAt = nowMs()
            Prefs.shared.settings.followed[pid] = all
            if fresh > 0 { tell(show, fresh, playlistName: name) }
        }
    }

    private static func tell(_ show: Channel, _ fresh: Int, playlistName: String) {
        let c = UNMutableNotificationContent()
        c.title = show.name
        c.body = fresh == 1 ? "A new episode is out." : "\(fresh) new episodes are out."
        c.sound = .default
        c.threadIdentifier = "followed"
        c.userInfo = ["series": show.seriesId]
        let r = UNNotificationRequest(identifier: "follow-\(show.seriesId)-\(nowMs())", content: c, trigger: nil)
        UNUserNotificationCenter.current().add(r)
    }
}

/// Taps on "new episode" notifications open the series.
final class NotificationTaps: NSObject, UNUserNotificationCenterDelegate {
    static let shared = NotificationTaps()

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        guard let id = response.notification.request.content.userInfo["series"] as? String else { return }
        await MainActor.run {
            Library.shared.wantedSeries = id
            Library.shared.wantedTab = 2
        }
    }

    /// Shown even while the app is open.
    func userNotificationCenter(_ center: UNUserNotificationCenter,
                                willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        [.banner, .sound, .list]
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
