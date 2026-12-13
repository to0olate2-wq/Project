import Foundation
import Network
import PlayerCore

/// Whether the iPhone has the internet now (a channel failing without it says nothing about the channel).
final class Net: @unchecked Sendable {
    static let shared = Net()
    private let monitor = NWPathMonitor()
    private let lock = NSLock()
    private var up = true

    private init() {
        monitor.pathUpdateHandler = { [weak self] path in
            guard let self else { return }
            self.lock.lock(); self.up = path.status == .satisfied; self.lock.unlock()
        }
        monitor.start(queue: DispatchQueue(label: "app.falak.player.net"))
    }

    var online: Bool { lock.lock(); defer { lock.unlock() }; return up }
}

/// Channels that don't work: hidden from Live TV's lists for a week (see DeadChannels).
extension Library {
    /// The open playlist's channels hidden now (none when the setting is off).
    func deadNow() -> Set<String> {
        let s = Prefs.shared.settings
        guard s.hideDead, let id = currentId else { return [] }
        return DeadChannels.hidden(s.dead[id], now: nowMs())
    }

    /// The player couldn't open a live channel, with everything tried.
    func liveFailed(_ ch: Channel) {
        guard ch.kind == .live, !ch.url.hasPrefix("file:"), Net.shared.online else { return }
        markDead(deadTracker.failed(ch.id, now: nowMs()))
    }

    /// A live channel plays: it isn't dead, and the ones that failed just before it are.
    func livePlayed(_ ch: Channel) {
        guard ch.kind == .live, let id = currentId else { return }
        markDead(deadTracker.played(ch.id, now: nowMs()))
        if Prefs.shared.settings.dead[id]?[ch.id] != nil { Prefs.shared.settings.dead[id]?[ch.id] = nil }
    }

    private func markDead(_ ids: [String]) {
        guard !ids.isEmpty, let id = currentId else { return }
        Prefs.shared.settings.dead[id] = DeadChannels.mark(Prefs.shared.settings.dead[id] ?? [:], ids, now: nowMs())
    }

    /// "Show them all again" in Settings.
    func forgetDead() { Prefs.shared.settings.dead = [:] }
}
