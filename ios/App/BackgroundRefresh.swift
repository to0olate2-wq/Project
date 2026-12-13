import BackgroundTasks
import Foundation

/// iOS wakes The Player now and then while it is closed (Background App Refresh): it looks for new episodes of
/// followed series in every playlist, and plans the next prayer and Suhoor reminders, so they keep coming even if
/// the app isn't opened for days. iOS picks the moments, from how often the app is used.
enum BackgroundRefresh {
    static let id = "app.falak.player.refresh"

    /// Asks iOS for the next wake-up, about four hours from now at the earliest.
    static func ask() {
        let r = BGAppRefreshTaskRequest(identifier: id)
        r.earliestBeginDate = Date(timeIntervalSinceNow: 4 * 3600)
        // Fails on the simulator and when the person turned Background App Refresh off; nothing to do then.
        try? BGTaskScheduler.shared.submit(r)
    }

    @MainActor static func run() async {
        ask()
        PrayerCenter.plan()
        RamadanNow.plan()
        await FollowCenter.check(Library.shared)
    }
}
