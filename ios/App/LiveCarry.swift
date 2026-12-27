import PlayerCore
import SwiftUI
import UIKit

/// A live channel that is open: its player, and the buffer it is read into. The small picture on Live TV and the
/// full-screen player pass it between them, so making the picture bigger or smaller never opens the channel again
/// (Ahmed, Dec 26: closing the small one to open the same channel large was "silly").
@MainActor
final class LiveCarry {
    /// How it was opened: through the buffer, VLC straight from the provider, or Apple's player.
    enum Way { case buffer, vlc, apple }

    let channel: Channel
    /// [channel] as the player opens it (a MAC portal's own link).
    let resolved: Channel
    let way: Way
    let model: PlayerModel
    let shift: Timeshift?
    let shiftURL: String?
    let askedAt: Date

    init(channel: Channel, resolved: Channel, way: Way, model: PlayerModel, shift: Timeshift?, shiftURL: String?, askedAt: Date = Date()) {
        self.channel = channel
        self.resolved = resolved
        self.way = way
        self.model = model
        self.shift = shift
        self.shiftURL = shiftURL
        self.askedAt = askedAt
    }

    /// From the small picture, for the player that is opening.
    static var toPlayer: LiveCarry?
    /// From the player that is closing, for the small picture.
    static var toStage: LiveCarry?
    /// Live TV's page opened the player and shows its picture small again when it closes.
    static var stageWaits = false

    static func forPlayer(_ ch: Channel) -> LiveCarry? { toPlayer?.channel.id == ch.id ? toPlayer : nil }

    /// The picture is moving.
    var shows: Bool { model.hasPicture }
    var failed: Bool { model.failed || shift?.failed == true }

    func close() {
        model.stop()
        shift?.close()
    }

    /// Opens [ch] this [way]; nil when it can't be (no VLC, the buffer switched off).
    static func open(_ ch: Channel, resolved r: Channel, way: Way) -> LiveCarry? {
        switch way {
        case .apple:
            let title = ch.name
            return LiveCarry(channel: ch, resolved: r, way: way,
                             model: AppleModel(channel: r, title: title, subtitle: Library.shared.nowPlaying(ch)?.title, startAt: 0),
                             shift: nil, shiftURL: nil)
        case .buffer, .vlc:
            #if canImport(MobileVLCKit)
            var source = r
            var shift: Timeshift?
            if way == .buffer {
                guard let ts = Timeshift.open(r), let u = ts.live() else { return nil }
                shift = ts
                source.url = u
            }
            let m = VLCModel(channel: source, startAt: 0, caching: Prefs.shared.settings.bigBuffer ? 6000 : 600)
            return LiveCarry(channel: ch, resolved: r, way: way, model: m, shift: shift, shiftURL: shift == nil ? nil : source.url)
            #else
            return nil
            #endif
        }
    }
}

/// Where a player's picture is drawn. The picture itself (the player's own view) moves to whichever of these showed it
/// last: the small one on Live TV, or the full screen.
final class PictureFrame: UIView {
    /// Covers the frame, cutting the edges (the small picture); otherwise the player fits it by itself.
    var covers = false
    private weak var picture: UIView?
    private var shape: CGFloat = 16.0 / 9

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .clear
        clipsToBounds = true
        isUserInteractionEnabled = false
    }

    required init?(coder: NSCoder) { nil }

    func show(_ v: UIView?, size: CGSize = .zero) {
        if size.width > 0 && size.height > 0 { shape = size.width / size.height }
        if let old = picture, old !== v, old.superview === self { old.removeFromSuperview() }
        picture = v
        if let v, v.superview !== self {
            v.autoresizingMask = []
            addSubview(v)
        }
        setNeedsLayout()
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        guard let v = picture, v.superview === self else { return }
        var f = bounds
        if covers && bounds.width > 0 && bounds.height > 0 {
            let w = max(bounds.width, bounds.height * shape)
            let h = w / shape
            f = CGRect(x: (bounds.width - w) / 2, y: (bounds.height - h) / 2, width: w, height: h)
        }
        if v.frame != f { v.frame = f }
    }
}

/// The small picture on Live TV: the real player without sound, one channel at a time, opened when you stop on a
/// channel and closed the moment you leave. Tapped, it goes to the full screen as it is.
@MainActor @Observable
final class LivePreview {
    /// What is open now.
    private(set) var carry: LiveCarry?
    /// The picture is moving (the still card fades out under it).
    private(set) var live = false
    /// Asked for and not there yet.
    var opening: Bool { carry != nil && !live }
    /// It starts without sound; the sound button turns it on for as long as the page is open.
    private(set) var muted = true
    /// As the person left the sound button; what comes back from the full screen keeps its sound all the same.
    @ObservationIgnored private var mutedByHand = true
    @ObservationIgnored private var current: String?
    @ObservationIgnored private var focusedAt = Date.distantPast
    @ObservationIgnored private var work: Task<Void, Never>?

    /// The one on the screen.
    static weak var now: LivePreview?

    /// Its sound off (the headphones were pulled out).
    func hush() { if carry != nil, !muted { toggleMute() } }

    func toggleMute() {
        muted.toggle()
        mutedByHand = muted
        carry?.model.setMuted(muted)
        holdLine()
    }

    /// Watched with its sound, it keeps the provider's connection: downloads wait. (Without, they go first.)
    private func holdLine() { DownloadCenter.shared.streaming(carry != nil && !muted, by: .preview) }

    /// The channel stopped on (nil: none).
    func focus(_ ch: Channel?) {
        guard ch?.id != current else { return }
        let quick = Date().timeIntervalSince(focusedAt) < 0.45
        focusedAt = Date()
        Self.now = self
        stop()
        current = ch?.id
        muted = mutedByHand
        guard let ch, ch.kind == .live, !ch.url.isEmpty else { return }
        work = Task { [weak self] in
            // A channel tapped opens at once; several tapped in a row open only the last.
            var wait = quick ? 220 : 0
            #if DEBUG
            if UserDefaults.standard.bool(forKey: "zapSlow") { wait = 300 }
            #endif
            if wait > 0 { try? await Task.sleep(for: .milliseconds(wait)) }
            // A player that is just closing lets go of the channel first.
            // While a download or a small window has the subscription's connection, it waits its turn.
            var waited = 0
            while !LivePreviewGate.shared.allowed {
                if Task.isCancelled || !LivePreviewGate.shared.wanted { return }
                waited += 1
                try? await Task.sleep(for: .milliseconds(waited < 20 ? 150 : 1000))
            }
            guard !Task.isCancelled, LivePreviewGate.shared.allowed else { return }
            await self?.open(ch)
        }
    }

    private func open(_ ch: Channel) async {
        let asked = Date()
        #if DEBUG
        let ch = PlayCheck.stream(ch)
        #endif
        // (Asking a portal for a link can end the one a recording is on.)
        if Portal.parseLink(ch.url) != nil, RecordCenter.shared.busyWith(portalOther: ch) { return }
        guard let r = try? await Library.shared.playable(ch), !Task.isCancelled, !LiveShare.busyBeside(r.url) else { return }
        let ways: [LiveCarry.Way] = Sources.vlcAvailable && Sources.prefersVLC(r) ? [.buffer, .vlc, .apple] : [.apple]
        for way in ways {
            guard let c = LiveCarry.open(ch, resolved: r, way: way) else { continue }
            c.model.setMuted(muted)
            carry = c
            var left = 250
            while left > 0 {
                left -= 1
                try? await Task.sleep(for: .milliseconds(40))
                // Taken by the player, or another channel: not this one's to close any more.
                if Task.isCancelled || carry !== c { return }
                if c.shows {
                    live = true
                    #if DEBUG
                    PlayCheck.small("the small picture moves after \(Int(Date().timeIntervalSince(asked) * 1000)) ms (\(way))")
                    #endif
                    await letSleep(c)
                    return
                }
                if c.failed { break }
            }
            carry = nil
            c.close()
            try? await Task.sleep(for: .milliseconds(1200))
            if Task.isCancelled { return }
        }
    }

    /// VLC keeps the iPhone awake while anything plays; the small picture shouldn't.
    private func letSleep(_ c: LiveCarry) async {
        while !Task.isCancelled && carry === c {
            if UIApplication.shared.isIdleTimerDisabled { UIApplication.shared.isIdleTimerDisabled = false }
            try? await Task.sleep(for: .seconds(2))
        }
    }

    /// The channel at the top was tapped: what is open goes to the full-screen player.
    func hand(_ ch: Channel) -> LiveCarry? {
        guard let c = carry, c.channel.id == ch.id else { return nil }
        work?.cancel()
        carry = nil
        live = false
        current = nil
        c.model.setMuted(false)
        holdLine()
        return c
    }

    /// The page is left: with its sound on, the channel goes on in the bar or the small window.
    func leave() {
        if live, !muted, let c = carry, MiniPlayer.look != .off, !Prefs.shared.kidsActive {
            work?.cancel()
            work = nil
            carry = nil
            live = false
            current = nil
            MiniPlayer.shared.keep(c)
            holdLine()
        } else {
            stop()
        }
    }

    /// Back from the full screen, still playing.
    func adopt(_ c: LiveCarry) {
        Self.now = self
        stop()
        current = c.channel.id
        carry = c
        // The page that listened to these is gone.
        c.model.needsMore = {}
        c.model.gaveUp = {}
        if MiniPlayer.look != .off { muted = false }
        c.model.setMuted(muted)
        c.model.resume()
        live = true
        holdLine()
        work = Task { [weak self] in await self?.letSleep(c) }
    }

    /// Stops and forgets the channel.
    func stop() {
        work?.cancel()
        work = nil
        carry?.close()
        carry = nil
        live = false
        current = nil
        holdLine()
    }
}

/// Shows the small picture, covering its frame.
struct PreviewSurface: UIViewRepresentable {
    let carry: LiveCarry?
    /// Fills its frame, cutting the edges; otherwise the whole picture shows.
    var covers = true

    func makeUIView(context: Context) -> PictureFrame {
        let v = PictureFrame()
        v.covers = covers
        v.show(carry?.model.view, size: carry?.model.pictureSize ?? .zero)
        return v
    }

    func updateUIView(_ v: PictureFrame, context: Context) {
        v.show(carry?.model.view, size: carry?.model.pictureSize ?? .zero)
    }
}
