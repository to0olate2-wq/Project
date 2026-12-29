import PlayerCore
import UserNotifications

/// Reminders for programmes in the TV guide (as Android's): a notification when it starts; touching it opens
/// the channel.
enum ProgramReminders {
    static func id(_ ch: Channel, _ p: Program) -> String { "remind:\(ch.id):\(p.start)" }

    /// The reminders set, by id (read when the guide opens; iOS keeps them).
    static func pending() async -> Set<String> {
        let all = await UNUserNotificationCenter.current().pendingNotificationRequests()
        return Set(all.map(\.identifier).filter { $0.hasPrefix("remind:") })
    }

    /// [early]: minutes before it starts (a match: five), when there is still that long.
    static func set(_ ch: Channel, _ p: Program, early: Int = 0) async -> Bool {
        let center = UNUserNotificationCenter.current()
        guard (try? await center.requestAuthorization(options: [.alert, .sound])) == true else { return false }
        var seconds = Double(p.start - nowMs()) / 1000
        guard seconds > 5 else { return false }
        let before = early > 0 && seconds > Double(early * 60 + 5)
        if before { seconds -= Double(early * 60) }
        let content = UNMutableNotificationContent()
        content.title = p.title
        content.body = before ? "Starts in \(early) minutes on \(ch.name). Touch to watch." : "Starts now on \(ch.name). Touch to watch."
        content.sound = .default
        content.userInfo = ["channel": ch.id]
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: seconds, repeats: false)
        try? await center.add(UNNotificationRequest(identifier: id(ch, p), content: content, trigger: trigger))
        return true
    }

    /// "Back in…": leave a channel at half-time and get a notification after [minutes] that opens it again.
    static func backIn(_ ch: Channel, minutes: Int) async -> Bool {
        let center = UNUserNotificationCenter.current()
        guard (try? await center.requestAuthorization(options: [.alert, .sound])) == true else { return false }
        let content = UNMutableNotificationContent()
        content.title = "Back to \(ch.name)"
        content.body = "Your \(minutes) minutes are up. Touch to carry on watching."
        content.sound = .default
        content.userInfo = ["channel": ch.id]
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: Double(minutes * 60), repeats: false)
        try? await center.add(UNNotificationRequest(identifier: "backin:\(ch.id)", content: content, trigger: trigger))
        return true
    }

    static func cancel(_ ch: Channel, _ p: Program) {
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: [id(ch, p)])
    }
}
