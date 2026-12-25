#if DEBUG
import Foundation
import PlayerCore

/// Build 87 as it was, timed on the test provider (test only, not for release).
@MainActor
enum PlayCheck {
    static func open(_ library: Library) {
        guard let u = UserDefaults.standard.string(forKey: "playURL") else { return }
        let live = UserDefaults.standard.string(forKey: "playKind") != "film"
        library.requested = Channel(id: "check1", name: live ? "Test channel" : "Test film", group: "Checks", url: u, kind: live ? .live : .movie)
        let t0 = Date()
        Task {
            let out = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("play.txt")
            for _ in 0..<600 {
                try? await Task.sleep(for: .milliseconds(50))
                if PlayState.playing() && (PlayState.position() ?? 0) > 0 {
                    try? "started in \(Int(Date().timeIntervalSince(t0) * 1000)) ms".write(to: out, atomically: true, encoding: .utf8)
                    return
                }
            }
        }
    }
}
#endif
