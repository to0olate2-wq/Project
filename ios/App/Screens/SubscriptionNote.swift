import PlayerCore
import SwiftUI
import UIKit
import UserNotifications

/// On Home: a note when the provider says the subscription has ended or ends within a week (Android's
/// subscription reminder), and a reminder three days before it ends where notifications are allowed. Asked once
/// a day for each playlist.
struct SubscriptionNote: View {
    @Environment(Library.self) private var library
    @State private var account: Account?

    var body: some View {
        Group {
            if let line = text {
                HStack(spacing: 12) {
                    Image(systemName: ended ? "exclamationmark.triangle.fill" : "calendar.badge.exclamationmark")
                        .font(.title3)
                        .foregroundStyle(ended ? Color.red : Color.orange)
                    Text(line).font(.subheadline).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                }
                .padding(14)
                .background(NewLook.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .padding(.horizontal, 16)
            }
        }
        .task(id: library.currentId) { await check() }
    }

    private var ended: Bool {
        guard let a = account else { return false }
        return !a.isActive || (a.expires.map { $0 < nowMs() } ?? false)
    }

    private var text: String? {
        guard let a = account, let name = library.current?.name else { return nil }
        if !a.isActive {
            return a.status.caseInsensitiveCompare("Login failed") == .orderedSame
                ? "\(name): the provider refused the login. Check the user name and password in Settings."
                : "\(name): the provider says the subscription is \(a.status.lowercased())."
        }
        guard let end = a.expires else { return nil }
        let days = Int((end - nowMs()) / 86_400_000)
        let date = Date(timeIntervalSince1970: Double(end) / 1000).formatted(.dateTime.day().month())
        if end < nowMs() { return "\(name): the subscription ended on \(date)." }
        if days <= 7 { return days < 1 ? "\(name): the subscription ends today." : "\(name): the subscription ends in \(days) \(days == 1 ? "day" : "days"), on \(date)." }
        return nil
    }

    private func check() async {
        guard let p = library.current else { account = nil; return }
        let key = "accountChecked.\(p.id)"
        let saved = UserDefaults.standard.data(forKey: key).flatMap { try? JSONDecoder().decode(Account.self, from: $0) }
        if let saved, nowMs() - saved.checkedAt < 86_400_000 {
            account = saved
        } else if var fresh = await library.account(p) {
            fresh.checkedAt = nowMs()
            account = fresh
            if let data = try? JSONEncoder().encode(fresh) { UserDefaults.standard.set(data, forKey: key) }
        }
        await remind(p)
    }

    /// A reminder three days before the end, at 10 in the morning, where notifications are already allowed.
    private func remind(_ p: Playlist) async {
        guard let end = account?.expires, account?.isActive == true else { return }
        let center = UNUserNotificationCenter.current()
        guard await center.notificationSettings().authorizationStatus == .authorized else { return }
        var day = Calendar.current.dateComponents([.year, .month, .day], from: Date(timeIntervalSince1970: Double(end) / 1000 - 3 * 86_400))
        day.hour = 10
        guard let when = Calendar.current.date(from: day), when > Date() else { return }
        let content = UNMutableNotificationContent()
        content.title = "Subscription ends soon"
        content.body = "\(p.name) ends in 3 days. Renew it with your provider to keep watching."
        let request = UNNotificationRequest(identifier: "subscription:\(p.id)", content: content,
                                            trigger: UNCalendarNotificationTrigger(dateMatching: day, repeats: false))
        try? await center.add(request)
    }
}

/// "Play in another app": hands the film or episode's link to VLC or Infuse when they are on the iPhone
/// (Android's external player). Portal links are left out, since they need the portal to make a link first.
struct OtherAppsMenu: View {
    let channel: Channel

    var body: some View {
        if channel.url.hasPrefix("http"), let enc = channel.url.addingPercentEncoding(withAllowedCharacters: .alphanumerics) {
            Menu {
                Button("VLC") { open("vlc-x-callback://x-callback-url/stream?url=\(enc)") }
                Button("Infuse") { open("infuse://x-callback-url/play?url=\(enc)") }
            } label: {
                Label("Play in another app", systemImage: "arrow.up.forward.app")
            }
        }
    }

    private func open(_ link: String) {
        guard let url = URL(string: link) else { return }
        UIApplication.shared.open(url)
    }
}
