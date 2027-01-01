import AVFoundation
import AVKit
import Combine
import MediaPlayer
import PlayerCore
import SwiftUI

/// A sound or subtitle track, as the player names it.
struct PlayerTrack: Identifiable, Equatable {
    let id: Int32
    let name: String

    /// The name to show: VLC's "Track 2 - [Arabic]" and "English - [English]" are "Arabic" and "English".
    var label: String {
        guard name.hasSuffix("]"), let open = name.range(of: " - [", options: .backwards) else { return name }
        let own = String(name[..<open.lowerBound]), language = String(name[open.upperBound...].dropLast())
        if language.isEmpty || language.caseInsensitiveCompare("und") == .orderedSame { return own }
        if own.hasPrefix("Track ") || own.caseInsensitiveCompare(language) == .orderedSame { return language }
        return "\(language) · \(own)"
    }
}

/// Where the film is, apart from everything else: it moves four times a second, and the menus and buttons must not
/// be drawn again each time (a list drawn again under the finger lost the tap: Ahmed, Dec 25).
@MainActor
final class PlayerClock: ObservableObject {
    @Published var ms: Int64 = 0
    @Published var length: Int64 = 0
}

/// What the app's own buttons need from a player. Two of them do the playing: Apple's (AppleModel) and VideoLAN's VLC
/// (VLCModel); the page around the picture is the same for both. This one plays nothing: it stands in while a channel
/// is being asked for.
@MainActor
class PlayerModel: NSObject, ObservableObject {
    @Published var playing = false
    @Published var buffering = true
    @Published var failed = false
    @Published var ended = false
    @Published var seekable = false
    @Published var audioTracks: [PlayerTrack] = []
    @Published var subtitleTracks: [PlayerTrack] = []
    @Published var audioTrack: Int32 = -1
    @Published var subtitleTrack: Int32 = -1
    /// The picture's size, for "FHD" beside the channel's name.
    @Published var pictureSize: CGSize = .zero
    let clock = PlayerClock()
    /// Where its sound, subtitles and picture size are remembered (this channel, film or series).
    var memoryKey = ""
    /// 0 Fit, 1 Stretch, 2 Zoom.
    var aspect: Int { min(max(PictureSize.of(memoryKey), 0), 2) }
    func setAspect(_ size: Int) {
        PictureSize.set(memoryKey, size)
        fitPicture()
        objectWillChange.send()
    }
    /// What the lock screen and Control Center show while it plays.
    var title = ""
    var live = false
    /// Called once if it can't open the link (Apple's player).
    var gaveUp: () -> Void = {}
    /// A live channel that keeps stopping: asked once for more to be read ahead (VLC).
    var needsMore: () -> Void = {}
    /// Not paused by the person: when it stands still all the same, something is wrong.
    var wantsPlay = true
    var meansToPlay: Bool { wantsPlay }
    /// In the small window over other apps now.
    var isSmall: Bool { false }

    /// The view the picture is drawn in, made once; it starts playing then, and can move from page to page.
    var view: UIView {
        if let made { return made }
        let v = surface()
        made = v
        return v
    }
    private var made: UIView?
    func surface() -> UIView { UIView() }
    func stop() {}
    /// On the full screen: the lock screen, the headphones and the page's clocks follow this one.
    func takeOver() {}
    /// Goes on somewhere small, without them.
    func letGo() {
        PlayState.clear(self)
        dropCommands()
        SoundWatch.shared.forget(self)
    }
    func setMuted(_ m: Bool) {}
    var positionMs: Int64 { 0 }
    /// A picture is on the screen (the clock can say so a moment later).
    var hasPicture: Bool { playing && positionMs > 0 }
    func pause() {}
    func resume() {}
    func seek(ms: Int64) {}
    func pickAudio(_ i: Int32) {}
    func pickSubtitle(_ i: Int32) {}
    /// Fit, stretched or zoomed, as picked in Settings.
    func fitPicture() {}
    func setRate(_ r: Float) {}
    func moveAudio(_ ms: Int) {}
    func moveSubtitle(_ ms: Int) {}
    func smallWindow() {}
    var rate: Float { 1 }
    var audioDelayMs: Int { 0 }
    var subtitleDelayMs: Int { 0 }
    /// Sound and subtitles can be moved earlier or later (VLC).
    var canMove: Bool { false }
    /// Picture in picture and AirPlay (Apple's player).
    var isApple: Bool { false }
    var canSmallWindow: Bool { false }
    var streamInfo: [(String, String)] { [] }

    func toggle() { if playing { pause() } else { resume() } }

    func jump(_ seconds: Int64) {
        let end = clock.length > 0 ? clock.length - 1_000 : Int64.max
        seek(ms: min(max(clock.ms + seconds * 1000, 0), max(end, 0)))
    }

    /// "4K", "FHD", "HD", "SD"; empty before the picture is there.
    var quality: String {
        let short = min(pictureSize.width, pictureSize.height)
        if short <= 0 { return "" }
        return short >= 2000 ? "4K" : short >= 1000 ? "FHD" : short >= 700 ? "HD" : "SD"
    }

    // MARK: The lock screen, Control Center and headphones

    private var commands: [Any] = []
    /// The next (1) or previous (-1) channel, for the headphones and the lock screen.
    var step: ((Int) -> Void)?
    /// The channel's or film's picture there.
    var picture = ""
    private var artwork: MPMediaItemArtwork?

    func takeCommands() {
        dropCommands()
        SoundWatch.shared.follow(self)
        let c = MPRemoteCommandCenter.shared()
        let film = !live
        c.skipForwardCommand.isEnabled = film
        c.skipBackwardCommand.isEnabled = film
        c.changePlaybackPositionCommand.isEnabled = film
        c.nextTrackCommand.isEnabled = live && step != nil
        c.previousTrackCommand.isEnabled = live && step != nil
        c.skipForwardCommand.preferredIntervals = [10]
        c.skipBackwardCommand.preferredIntervals = [10]
        loadArtwork()
        commands = [
            c.skipForwardCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.jump(10) }
                return .success
            },
            c.skipBackwardCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.jump(-10) }
                return .success
            },
            c.changePlaybackPositionCommand.addTarget { [weak self] e in
                guard let at = (e as? MPChangePlaybackPositionCommandEvent)?.positionTime else { return .commandFailed }
                MainActor.assumeIsolated {
                    self?.seek(ms: Int64(at * 1000))
                    self?.showNowPlaying()
                }
                return .success
            },
            c.nextTrackCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.step?(1) }
                return .success
            },
            c.previousTrackCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.step?(-1) }
                return .success
            },
            c.playCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.resume() }
                return .success
            },
            c.pauseCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.pause() }
                return .success
            },
            c.togglePlayPauseCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.toggle() }
                return .success
            },
        ]
    }

    func dropCommands() {
        guard !commands.isEmpty else { return }
        let c = MPRemoteCommandCenter.shared()
        for t in commands {
            c.playCommand.removeTarget(t)
            c.pauseCommand.removeTarget(t)
            c.togglePlayPauseCommand.removeTarget(t)
            c.skipForwardCommand.removeTarget(t)
            c.skipBackwardCommand.removeTarget(t)
            c.changePlaybackPositionCommand.removeTarget(t)
            c.nextTrackCommand.removeTarget(t)
            c.previousTrackCommand.removeTarget(t)
        }
        commands = []
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    private func loadArtwork() {
        let url = picture
        guard artwork == nil, !url.isEmpty else { return }
        Task { [weak self] in
            guard let image = await ImageStore.shared.load(url, 600), let self else { return }
            self.artwork = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            self.showNowPlaying()
        }
    }

    func showNowPlaying() {
        guard !commands.isEmpty else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: title,
            MPNowPlayingInfoPropertyIsLiveStream: live,
            MPNowPlayingInfoPropertyPlaybackRate: playing ? Double(rate) : 0.0,
        ]
        if let artwork { info[MPMediaItemPropertyArtwork] = artwork }
        if !live, clock.length > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = Double(clock.length) / 1000
            info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = Double(clock.ms) / 1000
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }
}

/// The player that is on, for the page around it: channels come and go, the page stays.
@Observable
@MainActor
final class PlayerHolder {
    var model = PlayerModel()
    /// Went back to the small picture while playing: its view here goes away without stopping it.
    @ObservationIgnored weak var handedBack: PlayerModel?

    func drop(_ m: PlayerModel) {
        if model === m { model = PlayerModel() }
    }
}

/// The picture of one player, which lives as long as this view does.
struct EngineView: View {
    let holder: PlayerHolder
    let ended: () -> Void
    let appeared: () -> Void
    @StateObject private var model: PlayerModel

    init(holder: PlayerHolder, ended: @escaping () -> Void, appeared: @escaping () -> Void, make: @escaping () -> PlayerModel) {
        self.holder = holder
        self.ended = ended
        self.appeared = appeared
        _model = StateObject(wrappedValue: make())
    }

    var body: some View {
        PlayerSurface(model: model)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
            .onAppear {
                holder.model = model
                model.takeOver()
                // VLC says so itself only when it starts or stops; this one may be playing already.
                if !model.isApple && model.playing { UIApplication.shared.isIdleTimerDisabled = true }
                appeared()
            }
            .onDisappear {
                if holder.handedBack !== model { model.stop() }
                holder.drop(model)
                UIApplication.shared.isIdleTimerDisabled = false
            }
            .onChange(of: model.ended) { _, e in if e { ended() } }
    }
}

private struct PlayerSurface: UIViewRepresentable {
    let model: PlayerModel
    func makeUIView(context: Context) -> PictureFrame {
        let v = PictureFrame()
        v.show(model.view)
        return v
    }
    func updateUIView(_ uiView: PictureFrame, context: Context) {}
}

/// Draws its content again when the player says something changed.
struct WithPlayer<Content: View>: View {
    @ObservedObject var model: PlayerModel
    @ViewBuilder let content: (PlayerModel) -> Content
    var body: some View { content(model) }
}

// MARK: Apple's player

/// Apple's player, with the app's own buttons over it: small window (picture in picture), AirPlay, and the tracks a
/// web stream or an .mp4 carries.
@MainActor
final class AppleModel: PlayerModel {
    private let player: AVPlayer
    private let item: AVPlayerItem
    private let layerView = PaneVideo.AVSurface()
    private let startAt: Int64
    /// Where it was when it closed, its length (ms) and whether it played to the end.
    var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
    private var watches: [NSKeyValueObservation] = []
    private var observers: [NSObjectProtocol] = []
    private var tick: Any?
    private var pip: AVPictureInPictureController?
    /// Goes to the small window by itself as soon as it can.
    var smallWhenReady = false
    /// The small window closed; true when the person asked for the full screen again.
    var smallEnded: (Bool) -> Void = { _ in }
    private var restoring = false
    private var possible: NSKeyValueObservation?
    private var audible: AVMediaSelectionGroup?
    private var legible: AVMediaSelectionGroup?
    private var asked = false
    private var wantedRate: Float = 1
    /// For Skip intro, which learns from the person's jumps: where it was at the last look.
    private var lastMs: Int64 = -1
    private var lastWall: Int64 = 0
    private var wasPlaying = false
    private var settled = false

    init(channel: Channel, title: String, subtitle: String?, startAt: Int64) {
        let prefs = Prefs.shared.settings
        item = AVPlayerItem(asset: Sources.asset(for: channel))
        if prefs.bigBuffer { item.preferredForwardBufferDuration = channel.kind == .live ? 20 : 40 }
        var meta: [AVMetadataItem] = [Sources.metadata(.commonIdentifierTitle, title)]
        if let subtitle { meta.append(Sources.metadata(.iTunesMetadataTrackSubTitle, subtitle)) }
        item.externalMetadata = meta
        player = AVPlayer(playerItem: item)
        player.allowsExternalPlayback = true
        self.startAt = startAt
        super.init()
        memoryKey = TrackMemory.key(channel)
        self.title = title
        live = channel.kind == .live
        // The sound and subtitles last chosen for this series or channel come first (as with VLC), then Settings.
        let kept = TrackMemory.wanted(memoryKey, live: live)
        // (Kept from VLC's player it is a track's name, which mostly says its language.)
        func lang(_ k: String) -> String? { TrackMemory.language(k) ?? trackLanguage(k) }
        let audioLang = kept.audio.flatMap(lang) ?? prefs.audioLang
        let subtitleLang: String? = kept.subtitle == "-" ? nil
            : (kept.subtitle.flatMap(lang) ?? (live ? TrackMemory.lately.flatMap { $0 == "any" ? nil : $0 } : nil)
                ?? (prefs.subtitlesOn ? prefs.subtitleLang : nil))
        if !audioLang.isEmpty {
            player.setMediaSelectionCriteria(
                AVPlayerMediaSelectionCriteria(preferredLanguages: [audioLang], preferredMediaCharacteristics: nil),
                forMediaCharacteristic: .audible)
        }
        if let subtitleLang, !subtitleLang.isEmpty {
            player.setMediaSelectionCriteria(
                AVPlayerMediaSelectionCriteria(preferredLanguages: subtitleLang == "en" ? ["en"] : [subtitleLang, "en"], preferredMediaCharacteristics: nil),
                forMediaCharacteristic: .legible)
        }
    }

    override var isApple: Bool { true }
    override var canSmallWindow: Bool { pip != nil }

    override func surface() -> UIView {
        layerView.backgroundColor = .black
        layerView.playerLayer.player = player
        fitPicture()
        watches = [
            item.observe(\.status) { [weak self] _, _ in Task { @MainActor in self?.statusChanged() } },
            player.observe(\.timeControlStatus) { [weak self] _, _ in Task { @MainActor in self?.refresh() } },
            item.observe(\.presentationSize) { [weak self] _, _ in Task { @MainActor in self?.refresh() } },
        ]
        let center = NotificationCenter.default
        observers = [
            center.addObserver(forName: AVPlayerItem.mediaSelectionDidChangeNotification, object: item, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated {
                    guard let self, self.settled else { return }
                    self.readPicked()
                    let item = self.item, key = self.memoryKey
                    Task { @MainActor in await TrackMemory.remember(item, key: key) }
                }
            },
            center.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.ended = true }
            },
        ]
        if startAt > 0 {
            player.seek(to: CMTime(value: startAt, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .positiveInfinity) { [weak self] _ in
                Task { @MainActor in self?.settled = true }
            }
        } else {
            settled = true
        }
        tick = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 2), queue: .main) { [weak self] t in
            MainActor.assumeIsolated { self?.ticked(t) }
        }
        player.play()
        return layerView
    }

    override func takeOver() {
        // Only on the full screen: leaving the app must not float Live TV's small picture.
        if AVPictureInPictureController.isPictureInPictureSupported() {
            pip = AVPictureInPictureController(playerLayer: layerView.playerLayer)
            pip?.canStartPictureInPictureAutomaticallyFromInline = true
            pip?.delegate = self
            possible = pip?.observe(\.isPictureInPicturePossible, options: [.initial, .new]) { [weak self] _, _ in
                Task { @MainActor in self?.goSmall() }
            }
        }
        objectWillChange.send()
        takeCommands()
        PlayState.set(self, playing: { [weak self] in self?.player.timeControlStatus == .playing }, left: { [weak self] in
            guard let c = self?.clock, c.length > 0 else { return nil }
            return max(c.length - c.ms, 0)
        }, position: { [weak self] in
            guard let t = self?.player.currentTime().seconds, t.isFinite else { return nil }
            return Int64(t * 1000)
        }, seek: { [weak self] ms in self?.seek(ms: ms) }, pause: { [weak self] in self?.pause() },
                      resume: { [weak self] in self?.resume() })
        showNowPlaying()
    }

    override func letGo() {
        super.letGo()
        if pip?.isPictureInPictureActive != true { possible = nil; pip = nil }
    }

    override func setMuted(_ m: Bool) { player.isMuted = m }
    override var positionMs: Int64 {
        let t = player.currentTime().seconds
        return t.isFinite ? Int64(t * 1000) : 0
    }

    private func statusChanged() {
        switch item.status {
        case .failed:
            guard !failed else { return }
            failed = true
            gaveUp()
        case .readyToPlay:
            if !asked {
                asked = true
                Task { await loadTracks() }
            }
            refresh()
        default: break
        }
    }

    private func goSmall() {
        guard smallWhenReady, let pip, pip.isPictureInPicturePossible, player.timeControlStatus == .playing else { return }
        smallWhenReady = false
        pip.startPictureInPicture()
    }

    override var meansToPlay: Bool { player.timeControlStatus != .paused }
    override var isSmall: Bool { pip?.isPictureInPictureActive == true }

    private func refresh() {
        goSmall()
        let plays = player.timeControlStatus == .playing
        if playing != plays { playing = plays }
        let waits = player.timeControlStatus == .waitingToPlayAtSpecifiedRate
        if buffering != waits { buffering = waits }
        let dur = item.duration.seconds
        let seeks = !live && dur.isFinite && dur > 0
        if seekable != seeks { seekable = seeks }
        if pictureSize != item.presentationSize { pictureSize = item.presentationSize }
        showNowPlaying()
    }

    /// A jump ahead or back by the person: Skip intro learns from it. Seen as the time moving much more than the
    /// clock did since the last look.
    private func ticked(_ t: CMTime) {
        guard t.seconds.isFinite else { return }
        let ms = Int64(t.seconds * 1000)
        let dur = item.duration.seconds
        clock.ms = ms
        clock.length = dur.isFinite && dur > 0 ? Int64(dur * 1000) : 0
        let wall = Int64(ProcessInfo.processInfo.systemUptime * 1000)
        if settled {
            if lastMs >= 0 {
                let expected = lastMs + (wasPlaying ? wall - lastWall : 0)
                if abs(ms - expected) > 3_000 { PlayState.jumped(lastMs, ms) }
            }
            lastMs = ms
        }
        lastWall = wall
        wasPlaying = player.timeControlStatus == .playing
    }

    // MARK: Tracks

    private func loadTracks() async {
        audible = try? await item.asset.loadMediaSelectionGroup(for: .audible)
        legible = try? await item.asset.loadMediaSelectionGroup(for: .legible)
        audioTracks = names(audible)
        subtitleTracks = names(legible)
        readPicked()
    }

    private func names(_ g: AVMediaSelectionGroup?) -> [PlayerTrack] {
        (g?.options ?? []).enumerated().map { PlayerTrack(id: Int32($0.offset), name: $0.element.displayName) }
    }

    private func readPicked() {
        func index(_ g: AVMediaSelectionGroup?) -> Int32 {
            guard let g, let o = item.currentMediaSelection.selectedMediaOption(in: g), let i = g.options.firstIndex(of: o) else { return -1 }
            return Int32(i)
        }
        audioTrack = index(audible)
        subtitleTrack = index(legible)
    }

    override func pickAudio(_ i: Int32) {
        guard let g = audible, let o = g.options[safe: Int(i)] else { return }
        item.select(o, in: g)
        audioTrack = i
        if let lang = o.extendedLanguageTag ?? o.locale?.identifier { TrackMemory.save(memoryKey, audio: "lang:" + lang, subtitle: nil, live: live) }
    }

    override func pickSubtitle(_ i: Int32) {
        guard let g = legible else { return }
        item.select(i < 0 ? nil : g.options[safe: Int(i)], in: g)
        subtitleTrack = i
        let lang = g.options[safe: Int(i)].flatMap { $0.extendedLanguageTag ?? $0.locale?.identifier }
        if i < 0 || lang != nil { TrackMemory.save(memoryKey, audio: nil, subtitle: i < 0 ? "-" : "lang:" + (lang ?? ""), live: live) }
        if live { TrackMemory.lately = i < 0 ? nil : g.options[safe: Int(i)]?.extendedLanguageTag.map { String($0.prefix(2)) } ?? "any" }
    }

    // MARK: What the buttons do

    override func pause() { player.pause() }
    override func resume() {
        player.play()
        if wantedRate != 1 { player.rate = wantedRate }
    }

    override func seek(ms: Int64) {
        clock.ms = ms
        player.seek(to: CMTime(value: ms, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero)
        showNowPlaying()
    }

    override var rate: Float { wantedRate }
    override func setRate(_ r: Float) {
        wantedRate = r
        player.defaultRate = r
        if player.timeControlStatus != .paused { player.rate = r }
        objectWillChange.send()
    }

    override func fitPicture() {
        layerView.playerLayer.videoGravity = [AVLayerVideoGravity.resizeAspect, .resize, .resizeAspectFill][aspect]
    }

    override func smallWindow() {
        guard let pip else { return }
        if pip.isPictureInPictureActive { pip.stopPictureInPicture() } else { pip.startPictureInPicture() }
    }

    override var streamInfo: [(String, String)] {
        var out: [(String, String)] = [("Player", "Apple's player")]
        let size = item.presentationSize
        if size.width > 0 { out.append(("Picture", "\(Int(size.width)) × \(Int(size.height))")) }
        if let e = item.accessLog()?.events.last {
            if e.indicatedBitrate > 0 { out.append(("Stream rate", String(format: "%.1f Mb/s", e.indicatedBitrate / 1_000_000))) }
            if e.observedBitrate > 0 { out.append(("Your connection", String(format: "%.1f Mb/s", e.observedBitrate / 1_000_000))) }
            if e.numberOfDroppedVideoFrames > 0 { out.append(("Dropped frames", "\(e.numberOfDroppedVideoFrames)")) }
        }
        return out
    }

    override func stop() {
        letGo()
        watches = []
        for o in observers { NotificationCenter.default.removeObserver(o) }
        observers = []
        if let tick { player.removeTimeObserver(tick) }
        tick = nil
        let pos = player.currentTime().seconds, dur = item.duration.seconds
        if pos.isFinite, dur.isFinite, dur > 0 { stopped(Int64(pos * 1000), Int64(dur * 1000), ended) }
        if pip?.isPictureInPictureActive == true { pip?.stopPictureInPicture() }
        possible = nil
        pip = nil
        player.pause()
        layerView.playerLayer.player = nil
        player.replaceCurrentItem(with: nil)
    }
}

extension AppleModel: AVPictureInPictureControllerDelegate {
    nonisolated func pictureInPictureController(_ c: AVPictureInPictureController,
                                                restoreUserInterfaceForPictureInPictureStopWithCompletionHandler done: @escaping (Bool) -> Void) {
        MainActor.assumeIsolated { restoring = true }
        done(true)
    }

    nonisolated func pictureInPictureControllerDidStopPictureInPicture(_ c: AVPictureInPictureController) {
        MainActor.assumeIsolated {
            let back = restoring
            restoring = false
            smallEnded(back)
        }
    }
}

/// A small window that goes on after the player's page was closed: you go through the app while it plays. Its buttons
/// bring the page back, or stop it.
@Observable
@MainActor
final class SmallWindow {
    static let shared = SmallWindow()
    private(set) var on = false
    @ObservationIgnored private var model: AppleModel?
    @ObservationIgnored private var shift: Timeshift?

    func keep(_ m: AppleModel, _ s: Timeshift?, _ ch: Channel) {
        end()
        model = m
        shift = s
        on = true
        m.smallEnded = { [weak self] back in
            guard let self, self.model === m else { return }
            self.end()
            if back { Library.shared.request(ch) }
        }
    }

    /// Something else is being opened, or the window was closed.
    func end() {
        let m = model, s = shift
        model = nil
        shift = nil
        on = false
        m?.smallEnded = { _ in }
        m?.stop()
        s?.close()
        if m != nil, LivePreviewGate.shared.playersOpen == 0, !MiniPlayer.shared.on { DownloadCenter.shared.streaming(false) }
    }
}

/// AirPlay's own button, for Apple's player.
struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.tintColor = .white
        v.activeTintColor = UIColor(Theme.accent)
        v.prioritizesVideoDevices = true
        return v
    }

    func updateUIView(_ v: AVRoutePickerView, context: Context) {}
}
