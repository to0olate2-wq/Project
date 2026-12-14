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
            if device == nil || device != name { device = name.isEmpty ? "your Chromecast" : name }
        } else if device != nil {
            device = nil
            sentId = nil
        }
    }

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
        meta.setString(ch.name, forKey: kGCKMetadataKeyTitle)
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
    let stop: () -> Void

    var body: some View {
        VStack(spacing: 14) {
            Image(systemName: "tv.and.mediabox").font(.system(size: 44))
            Text("Playing on \(device)").font(.headline)
            Text(title).font(.subheadline).foregroundStyle(.secondary).lineLimit(2).multilineTextAlignment(.center)
            Button("Stop casting", role: .destructive, action: stop)
                .buttonStyle(.borderedProminent)
                .tint(.red)
        }
        .foregroundStyle(.white)
        .padding(28)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 22))
        .padding(40)
    }
}
