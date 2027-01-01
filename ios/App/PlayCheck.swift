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

    static func small(_ s: String) { note(s) }

    /// "-stageURL http://…": Live TV's small picture opens this for whatever channel is at the top.
    static func stream(_ ch: Channel) -> Channel {
        guard let url = UserDefaults.standard.string(forKey: "stageURL") else { return ch }
        var c = ch
        c.url = url
        return c
    }

    static func open(_ library: Library) {
        guard let url = UserDefaults.standard.string(forKey: "playURL") else { return }
        // A channel (or film) of the sample list with the stream's own link, so the lists around the player are there too.
        let kind: Kind = UserDefaults.standard.string(forKey: "playKind") != "film" ? .live : .movie
        var ch = library.items(kind).first { kind == .movie || library.nowPlaying($0) != nil }
            ?? Channel(id: "check1", name: "Test", group: "Checks", url: url, kind: kind)
        ch.url = url
        library.requested = ch
        if UserDefaults.standard.bool(forKey: "remindTest"), let other = library.items(.live).last(where: { $0.id != ch.id && library.nowPlaying($0) != nil }) {
            Task {
                try? await Task.sleep(for: .seconds(8))
                _ = ReminderCard.shared.came(channel: other.id, playlist: nil, title: library.nowPlaying(other)?.title ?? "A match", startsIn: 0)
            }
        }
    }

    static func started(_ ch: Channel, _ with: String, _ holder: PlayerHolder) {
        note("started in \(PlayState.startedIn ?? -1) ms with \(with)")
        guard UserDefaults.standard.string(forKey: "playURL") != nil else { return }
        Task {
            try? await Task.sleep(for: .seconds(3))
            let m = holder.model
            note("the page has \(type(of: m)): playing \(m.playing), \(m.quality), at \(m.clock.ms) of \(m.clock.length) ms")
        }
    }

    /// "-tryRewind YES": a live channel, ten seconds back a while after it started, and then live again.
    static func rewind(_ screen: PlayerScreen) async {
        guard UserDefaults.standard.bool(forKey: "tryRewind") else { return }
        try? await Task.sleep(for: .seconds(16))
        func behind() -> Int64 { screen.shift.map { $0.behind(PlayState.position() ?? 0) } ?? -1 }
        note("before going back: \(behind()) ms behind live")
        screen.jump(-10)
        try? await Task.sleep(for: .seconds(4))
        note("after ten seconds back: \(behind()) ms behind live, playing \(PlayState.playing())")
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
