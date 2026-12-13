import AVKit
import PlayerCore
import SwiftUI

/// Full-screen playback with Apple's own controls: picture in picture, AirPlay, subtitles and audio tracks.
struct PlayerScreen: View {
    let channel: Channel
    @Environment(\.dismiss) private var dismiss
    @Environment(Library.self) private var library

    var body: some View {
        ZStack(alignment: .topLeading) {
            Color.black.ignoresSafeArea()
            SystemPlayer(channel: channel, title: channel.name, subtitle: library.nowPlaying(channel)?.title)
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
        .statusBarHidden()
    }
}

struct SystemPlayer: UIViewControllerRepresentable {
    let channel: Channel
    let title: String
    let subtitle: String?

    func makeUIViewController(context: Context) -> AVPlayerViewController {
        let vc = AVPlayerViewController()
        vc.allowsPictureInPicturePlayback = true
        vc.canStartPictureInPictureAutomaticallyFromInline = true
        vc.updatesNowPlayingInfoCenter = true
        let item = AVPlayerItem(asset: Sources.asset(for: channel))
        var meta: [AVMetadataItem] = [Sources.metadata(.commonIdentifierTitle, title)]
        if let subtitle { meta.append(Sources.metadata(.iTunesMetadataTrackSubTitle, subtitle)) }
        item.externalMetadata = meta
        let player = AVPlayer(playerItem: item)
        player.allowsExternalPlayback = true
        vc.player = player
        player.play()
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {}

    static func dismantleUIViewController(_ vc: AVPlayerViewController, coordinator: ()) {
        vc.player?.pause()
        vc.player = nil
    }
}

enum Sources {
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
