import AVKit
import PlayerCore
import SwiftUI

/// Full-screen playback. Apple's player (picture in picture, AirPlay, its own controls) for what it can open;
/// VLC for the rest (.ts links, .mkv films, rtmp/udp), and also when Apple's player gives up on a link.
struct PlayerScreen: View {
    let channel: Channel
    @Environment(\.dismiss) private var dismiss
    @Environment(Library.self) private var library
    @State private var useVLC: Bool

    init(channel: Channel) {
        self.channel = channel
        _useVLC = State(initialValue: Sources.vlcAvailable && Sources.prefersVLC(channel))
    }

    var body: some View {
        Group {
            if useVLC {
                vlc
            } else {
                system
            }
        }
        .statusBarHidden()
        .onAppear { library.started(channel) }
    }

    private func stopped(_ pos: Int64, _ dur: Int64, _ ended: Bool) {
        library.stopped(channel, at: pos, of: dur, ended: ended)
    }

    @ViewBuilder private var vlc: some View {
        #if canImport(MobileVLCKit)
        VLCPlayerView(channel: channel, title: channel.name, startAt: library.resumeAt(channel),
                      stopped: stopped) { dismiss() }
        #else
        EmptyView()
        #endif
    }

    private var system: some View {
        ZStack(alignment: .topLeading) {
            Color.black.ignoresSafeArea()
            SystemPlayer(channel: channel, title: channel.name, subtitle: library.nowPlaying(channel)?.title,
                         startAt: library.resumeAt(channel), stopped: stopped) {
                if Sources.vlcAvailable { useVLC = true }
            }
            .ignoresSafeArea()
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.headline)
                    .padding(12)
                    .background(.ultraThinMaterial, in: Circle())
            }
            .accessibilityLabel("Close")
            .padding()
        }
    }
}

struct SystemPlayer: UIViewControllerRepresentable {
    let channel: Channel
    let title: String
    let subtitle: String?
    /// Where to start, in ms (a film stopped part-way).
    var startAt: Int64 = 0
    /// Where it was when it closed, its length (ms) and whether it played to the end.
    var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
    /// Called once if Apple's player can't open the link.
    var failed: () -> Void = {}

    final class Coordinator {
        var watch: NSKeyValueObservation?
        var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
        var ended = false
        var endWatch: NSObjectProtocol?
    }

    func makeCoordinator() -> Coordinator { Coordinator() }

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        vc.allowsPictureInPicturePlayback = true
        vc.canStartPictureInPictureAutomaticallyFromInline = true
        vc.updatesNowPlayingInfoCenter = true
        let item = AVPlayerItem(asset: Sources.asset(for: channel))
        var meta: [AVMetadataItem] = [Sources.metadata(.commonIdentifierTitle, title)]
        if let subtitle { meta.append(Sources.metadata(.iTunesMetadataTrackSubTitle, subtitle)) }
        item.externalMetadata = meta
        let failed = self.failed
        context.coordinator.watch = item.observe(\.status) { item, _ in
            if item.status == .failed {
                DispatchQueue.main.async { failed() }
            }
        }
        let player = AVPlayer(playerItem: item)
        player.allowsExternalPlayback = true
        vc.player = player
        let c = context.coordinator
        c.stopped = stopped
        c.endWatch = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { _ in
            c.ended = true
        }
        if startAt > 0 {
            player.seek(to: CMTime(value: startAt, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .positiveInfinity)
        }
        player.play()
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {}

    static func dismantleUIViewController(_ vc: AVPlayerViewController, coordinator: Coordinator) {
        coordinator.watch = nil
        if let o = coordinator.endWatch { NotificationCenter.default.removeObserver(o) }
        if let p = vc.player, let item = p.currentItem {
            let pos = p.currentTime().seconds
            let dur = item.duration.seconds
            if pos.isFinite, dur.isFinite, dur > 0 {
                coordinator.stopped(Int64(pos * 1000), Int64(dur * 1000), coordinator.ended)
            }
        }
        vc.player?.pause()
        vc.player = nil
    }
}

enum Sources {
    #if canImport(MobileVLCKit)
    static let vlcAvailable = true
    #else
    static let vlcAvailable = false
    #endif

    /// Links Apple's player can't open go straight to VLC: raw MPEG-TS, Matroska and the like, stream
    /// protocols other than http, and provider links with no file ending (nearly always MPEG-TS).
    static func prefersVLC(_ ch: Channel) -> Bool {
        let raw = ch.url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: raw), let scheme = u.scheme?.lowercased() else { return true }
        if scheme != "http" && scheme != "https" { return scheme != "file" }
        let ext = u.pathExtension.lowercased()
        if ch.kind == .live, ext == "ts", u.path.contains("/live/") { return false } // asked for as .m3u8
        if ["m3u8", "m3u", "mp4", "m4v", "mov", "mp3", "aac", "m4a", "wav"].contains(ext) { return false }
        return true
    }

    /// What Apple's player is asked to open. Xtream live channels are asked for as HLS (".m3u8"), which
    /// Apple's player reads; the ".ts" form Android uses needs the second player (coming with VLC).
    static func url(for ch: Channel) -> URL? {
        var s = ch.url.trimmingCharacters(in: .whitespacesAndNewlines)
        if ch.kind == .live, s.hasSuffix(".ts"), s.contains("/live/") {
            s = String(s.dropLast(3)) + ".m3u8"
        }
        return URL(string: s)
    }

    static func asset(for ch: Channel) -> AVURLAsset {
        var headers: [String: String] = [:]
        if !ch.referrer.isEmpty { headers["Referer"] = ch.referrer }
        var options: [String: Any] = [
            AVURLAssetHTTPUserAgentKey: ch.userAgent.isEmpty ? defaultUserAgent : ch.userAgent,
        ]
        if !headers.isEmpty { options["AVURLAssetHTTPHeaderFieldsKey"] = headers }
        return AVURLAsset(url: url(for: ch) ?? URL(string: "about:blank")!, options: options)
    }

    static func metadata(_ id: AVMetadataIdentifier, _ value: String) -> AVMetadataItem {
        let m = AVMutableMetadataItem()
        m.identifier = id
        m.value = value as NSString
        m.extendedLanguageTag = "und"
        return m.copy() as! AVMetadataItem
    }
}
