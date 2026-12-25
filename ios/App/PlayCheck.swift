#if DEBUG
import Foundation
import PlayerCore
#if canImport(MobileVLCKit)
import MobileVLCKit
#endif

/// The checks on GitHub play real streams from a small made-up provider on the same machine
/// (scripts/test-provider.py): "-playURL http://127.0.0.1:8090/live/u/p/1.ts", "-playKind live" or "film",
/// "-pickSubtitle 1" picks that subtitle by hand. What happened goes to Documents/play.txt. Not in release builds.
@MainActor
enum PlayCheck {
    private static var lines: [String] = []

    private static func note(_ s: String) {
        lines.append(s)
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("play.txt")
        try? lines.joined(separator: "\n").write(to: url, atomically: true, encoding: .utf8)
    }

    static func open(_ library: Library) {
        guard let url = UserDefaults.standard.string(forKey: "playURL") else { return }
        let live = UserDefaults.standard.string(forKey: "playKind") != "film"
        library.requested = Channel(id: "check1", name: live ? "Test channel" : "Test film", group: "Checks", url: url, kind: live ? .live : .movie)
    }

    static func started(_ ch: Channel, _ with: String) {
        note("started in \(PlayState.startedIn ?? -1) ms with \(with)")
    }

    #if canImport(MobileVLCKit)
    /// VLC's own log, for the checks ("-vlcLog YES": Documents/vlc.log).
    static func log(_ library: VLCLibrary) {
        guard UserDefaults.standard.bool(forKey: "vlcLog") else { return }
        let url = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("vlc.log")
        library.setDebugLoggingToFile(url.path)
        library.debugLoggingLevel = 3
    }

    static func settled(_ model: VLCModel) {
        guard UserDefaults.standard.string(forKey: "playURL") != nil else { return }
        Task {
            try? await Task.sleep(for: .seconds(2))
            note("sound: " + model.audioTracks.map { "\($0.id) \($0.name)" }.joined(separator: ", "))
            note("subtitles: " + model.subtitleTracks.map { "\($0.id) \($0.name)" }.joined(separator: ", "))
            let n = UserDefaults.standard.integer(forKey: "pickSubtitle")
            if n > 0, n <= model.subtitleTracks.count { model.pickSubtitle(model.subtitleTracks[n - 1].id) }
            try? await Task.sleep(for: .seconds(2))
            note("subtitle in use: \(model.player.currentVideoSubTitleIndex)")
        }
    }
    #endif
}
#endif
