import PlayerCore
import SwiftUI
import UserNotifications

/// Alerts for words (as Android's): a programme in the TV guide whose name has one of the words ("Real Madrid",
/// "الهلال") gets a notification when it starts, the next 2 days, 30 at most (iOS keeps 64 waiting at once).
enum ProgramAlerts {
    static let prefix = "alertword:"

    @MainActor
    static func schedule(_ library: Library, words: [String]) async {
        let center = UNUserNotificationCenter.current()
        let old = await center.pendingNotificationRequests().map(\.identifier).filter { $0.hasPrefix(prefix) }
        center.removePendingNotificationRequests(withIdentifiers: old)
        let wanted = words.map { $0.trimmingCharacters(in: .whitespaces).lowercased() }.filter { $0.count >= 2 }
        guard !wanted.isEmpty, await center.notificationSettings().authorizationStatus == .authorized else { return }
        let guide = library.guide
        var byKey: [String: Channel] = [:]
        for ch in library.items(.live) where byKey[ch.epgKey] == nil { byKey[ch.epgKey] = ch }
        let now = nowMs(), until = now + 2 * 86_400_000
        let hits: [(String, Program)] = await Task.detached(priority: .utility) {
            var out: [(String, Program)] = []
            var seen = Set<String>()
            for (key, progs) in guide {
                for p in progs where p.start > now + 60_000 && p.start < until {
                    let t = p.title.lowercased()
                    if wanted.contains(where: { t.contains($0) }), seen.insert("\(p.title)|\(p.start)").inserted {
                        out.append((key, p))
                    }
                }
            }
            return Array(out.sorted { $0.1.start < $1.1.start }.prefix(30))
        }.value
        for (key, p) in hits {
            guard let ch = byKey[key] else { continue }
            let content = UNMutableNotificationContent()
            content.title = p.title
            content.body = "Starts now on \(ch.name). Touch to watch."
            content.sound = .default
            content.userInfo = ["channel": ch.id]
            let seconds = Double(p.start - nowMs()) / 1000
            guard seconds > 5 else { continue }
            try? await center.add(UNNotificationRequest(identifier: "\(prefix)\(ch.id):\(p.start)", content: content,
                                                        trigger: UNTimeIntervalNotificationTrigger(timeInterval: seconds, repeats: false)))
        }
    }
}

/// Settings → Player → Alerts for words.
struct AlertWordsView: View {
    @Environment(Prefs.self) private var prefs
    @Environment(Library.self) private var library
    @State private var word = ""
    @State private var allowed = true

    var body: some View {
        List {
            Section {
                HStack {
                    TextField("A team, a show, a name", text: $word)
                        .submitLabel(.done)
                        .onSubmit(add)
                    Button("Add", action: add).disabled(word.trimmingCharacters(in: .whitespaces).count < 2)
                }
            } footer: {
                Text("When a programme in the TV guide has one of these words in its name, you get a notification as it starts. Arabic and English both work.")
            }
            if !prefs.settings.alertWords.isEmpty {
                Section("Words") {
                    ForEach(prefs.settings.alertWords, id: \.self) { w in Text(w) }
                        .onDelete { set in prefs.settings.alertWords.remove(atOffsets: set); reschedule() }
                }
            }
            if !allowed {
                Section {
                    Text("Notifications are off for The Player. Turn them on in the \(Device.word)'s Settings to get these alerts.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
        }
        .navigationTitle("Alerts for words")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func add() {
        let w = word.trimmingCharacters(in: .whitespaces)
        guard w.count >= 2, !prefs.settings.alertWords.contains(where: { $0.caseInsensitiveCompare(w) == .orderedSame }) else { return }
        prefs.settings.alertWords.append(w)
        word = ""
        Task {
            let center = UNUserNotificationCenter.current()
            allowed = (try? await center.requestAuthorization(options: [.alert, .sound])) == true
            reschedule()
        }
    }

    private func reschedule() {
        let words = prefs.settings.alertWords
        Task { await ProgramAlerts.schedule(library, words: words) }
    }
}
