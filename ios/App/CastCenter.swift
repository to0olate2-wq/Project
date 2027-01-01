import GoogleCast
import PlayerCore
import SwiftUI
import UIKit

/// Chromecast, with Google's own library and its standard receiver (as Android's 8.28): the Chromecast plays the
/// link itself, from the provider; the iPhone's player pauses and shows where it's playing. Links on this iPhone
/// (downloads) can't go. Apple's AirPlay stays in the player as well.
@Observable
@MainActor
final class CastCenter {
    static let shared = CastCenter()

    /// The Chromecast playing now (its name), or nil.
    private(set) var device: String?
    /// The channel or title sent to it last.
    private(set) var sentId: String?
    /// Where it is there (ms), how long it is, and whether it's paused.
    private(set) var ms: Int64 = 0
    private(set) var length: Int64 = 0
    private(set) var paused = false
    /// Stop was tapped: the old session can read as connected for a moment, and mustn't come back.
    private var leaving = false

    private init() {}

    /// Once, as the app starts. Looking for Chromecasts starts at the first tap on the cast button, so iOS asks
    /// about the local network only then.
    static func setUp() {
        guard !GCKCastContext.isSharedInstanceInitialized() else { return }
        let criteria = GCKDiscoveryCriteria(applicationID: kGCKDefaultMediaReceiverApplicationID)
        let options = GCKCastOptions(discoveryCriteria: criteria)
        options.stopReceiverApplicationWhenEndingSession = true
        options.startDiscoveryAfterFirstTapOnCastButton = true
        options.physicalVolumeButtonsWillControlDeviceVolume = true
        GCKCastContext.setSharedInstanceWith(options)
    }

    /// Reads whether a Chromecast is connected (asked about once a second while the player is open).
    func refresh() {
        guard GCKCastContext.isSharedInstanceInitialized() else { return }
        let context = GCKCastContext.sharedInstance()
        if leaving {
            if context.castState == .connected { return }
            leaving = false
        }
        if context.castState == .connected, let session = context.sessionManager.currentCastSession {
            let name = session.device.friendlyName ?? ""
            let shown = name.isEmpty ? "your Chromecast" : name
            if device != shown { device = shown }
            if let c = session.remoteMediaClient, let status = c.mediaStatus {
                let at = Int64(max(c.approximateStreamPosition(), 0) * 1000)
                if at > 0, at != ms { ms = at }
                let whole = status.mediaInformation?.streamDuration ?? 0
                let long = whole.isFinite && whole > 0 ? Int64(whole * 1000) : 0
                if long != length { length = long }
                let still = status.playerState == .paused
                if still != paused { paused = still }
            }
        } else if device != nil {
            device = nil
            sentId = nil
        }
    }

    private var client: GCKRemoteMediaClient? {
        guard GCKCastContext.isSharedInstanceInitialized() else { return nil }
        return GCKCastContext.sharedInstance().sessionManager.currentCastSession?.remoteMediaClient
    }

    func toggle() {
        if paused { client?.play() } else { client?.pause() }
        paused.toggle()
    }

    /// Ten seconds back or ahead on the TV.
    func jump(_ seconds: Int64) {
        guard length > 0 else { return }
        ms = min(max(ms + seconds * 1000, 0), max(length - 1_000, 0))
        let o = GCKMediaSeekOptions()
        o.interval = TimeInterval(ms) / 1000
        client?.seek(with: o)
    }

    /// Whether [ch] has a link a Chromecast can open itself.
    func canSend(_ ch: Channel) -> Bool { client != nil && CastLinks.castable(ch.url) != nil }

    /// Sends [ch] (its own link) to the Chromecast, from [ms] for films and episodes. False when it can't go.
    func send(_ ch: Channel, from ms: Int64) -> Bool {
        guard GCKCastContext.isSharedInstanceInitialized(),
              let client = GCKCastContext.sharedInstance().sessionManager.currentCastSession?.remoteMediaClient,
              let link = CastLinks.castable(ch.url), let url = URL(string: link) else { return false }
        let live = ch.kind == .live && !ch.id.hasPrefix("cu:")
        let info = GCKMediaInformationBuilder(contentURL: url)
        info.streamType = live ? .live : .buffered
        info.contentType = CastLinks.contentType(link)
        let meta = GCKMediaMetadata(metadataType: live ? .generic : .movie)
        meta.setString(ch.shownName, forKey: kGCKMetadataKeyTitle)
        if ch.logo.hasPrefix("http"), let logo = URL(string: ch.logo) {
            meta.addImage(GCKImage(url: logo, width: 480, height: 270))
        }
        info.metadata = meta
        let request = GCKMediaLoadRequestDataBuilder()
        request.mediaInformation = info.build()
        request.autoplay = NSNumber(value: true)
        request.startTime = live ? 0 : TimeInterval(max(ms, 0)) / 1000
        client.loadMedia(with: request.build())
        sentId = ch.id
        self.ms = live ? 0 : max(ms, 0)
        length = 0
        paused = false
        return true
    }

    /// Stops playing on the TV and leaves the Chromecast.
    func stop() {
        guard GCKCastContext.isSharedInstanceInitialized() else { return }
        GCKCastContext.sharedInstance().sessionManager.endSessionAndStopCasting(true)
        leaving = true
        device = nil
        sentId = nil
    }
}

/// Google's cast button: shows the Chromecasts on this Wi-Fi and connects to the one picked.
struct CastButton: UIViewRepresentable {
    func makeUIView(context: Context) -> GCKUICastButton {
        CastCenter.setUp()
        let b = GCKUICastButton(frame: CGRect(x: 0, y: 0, width: 26, height: 26))
        b.tintColor = .white
        b.accessibilityLabel = "Play on a Chromecast"
        return b
    }

    func updateUIView(_ uiView: GCKUICastButton, context: Context) {}
}

/// Over the paused player while a Chromecast plays: where, and a way to stop.
struct CastingCard: View {
    let device: String
    let title: String
    /// Upright there is only the picture's height.
    var tall = false
    let stop: () -> Void
    private var cast: CastCenter { .shared }

    var body: some View {
        VStack(spacing: tall ? 6 : 14) {
            if !tall { Image(systemName: "tv.and.mediabox").font(.system(size: 40)) }
            VStack(spacing: 2) {
                Text("Playing on \(device)").font(.headline).lineLimit(1)
                Text(title).font(.footnote).foregroundStyle(.white.opacity(0.7)).lineLimit(1)
            }
            HStack(spacing: 22) {
                if cast.length > 0 { button("gobackward.10", "Back 10 seconds") { cast.jump(-10) } }
                button(cast.paused ? "play.fill" : "pause.fill", cast.paused ? "Play" : "Pause") { cast.toggle() }
                if cast.length > 0 { button("goforward.10", "Forward 10 seconds") { cast.jump(10) } }
            }
            if cast.length > 0 {
                Text("\(playedText(cast.ms)) of \(playedText(cast.length))").font(.footnote).monospacedDigit().foregroundStyle(.white.opacity(0.7))
            }
            Button("Play here instead", action: stop).buttonStyle(.bordered).tint(.white)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 24)
    }

    private func button(_ symbol: String, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 26, weight: .semibold)).frame(width: 52, height: 48).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}
