#if canImport(MobileVLCKit)
import AVFoundation
import Combine
import MediaPlayer
import MobileVLCKit
import PlayerCore
import SwiftUI

/// A sound or subtitle track, as VLC names it.
struct VLCTrack: Identifiable, Equatable {
    let id: Int32
    let name: String
}

/// Where the film is, apart from everything else: it moves four times a second, and the menus and buttons must not
/// be drawn again each time (a list drawn again under the finger lost the tap: Ahmed, Dec 25).
@MainActor
final class VLCClock: ObservableObject {
    @Published var position: Float = 0
    @Published var timeText = ""
    @Published var lengthText = ""
}

/// The second player, VideoLAN's VLC: it opens what Apple's player can't (.ts links, .mkv films, rtmp, udp).
@MainActor
final class VLCModel: NSObject, ObservableObject, VLCMediaPlayerDelegate {
    let player: VLCMediaPlayer

    /// The player's own settings: subtitles as set in Settings (size, colour, box or outline), and night sound
    /// (a compressor: voices clearer, bangs softer) when it's on, or in the evening and at night on "auto".
    static func options() -> [String] {
        let s = Prefs.shared.settings
        // VLC's own tap (made for DVD menus) sat over the picture and took the taps that bring the buttons back.
        var o: [String] = ["--no-mouse-events"]
        #if DEBUG
        if UserDefaults.standard.bool(forKey: "vlcPlain") { return o }
        #endif
        let size = [22, 18, 14, 11][min(max(s.subSize, 0), 3)] // VLC: the bigger the number, the smaller the text
        o.append("--freetype-rel-fontsize=\(size)")
        o.append("--freetype-color=\(s.subColor == "yellow" ? 16776960 : 16777215)")
        if s.subEdge == "box" {
            o.append("--freetype-background-opacity=160")
            o.append("--freetype-background-color=0")
        } else {
            o.append("--freetype-outline-thickness=6")
        }
        let hour = Calendar.current.component(.hour, from: Date())
        if s.nightSound == "on" || (s.nightSound == "auto" && (hour >= 20 || hour < 6)) {
            o.append("--audio-filter=compressor")
        }
        return o
    }

    /// One copy of VLC for each set of options, kept: making one for every channel cost each start.
    private static var libraries: [String: VLCLibrary] = [:]

    private static func library() -> VLCLibrary {
        let o = options()
        let key = o.joined(separator: " ")
        if let l = libraries[key] { return l }
        let l = VLCLibrary(options: o)
        libraries[key] = l
        #if DEBUG
        PlayCheck.log(l)
        #endif
        return l
    }

    /// Made a moment after the app opens, so the first channel doesn't wait for it.
    static func warm() { _ = library() }

    @Published private(set) var playing = false
    @Published private(set) var buffering = true
    @Published private(set) var failed = false
    @Published private(set) var ended = false
    @Published private(set) var seekable = false
    @Published private(set) var audioTracks: [VLCTrack] = []
    @Published private(set) var subtitleTracks: [VLCTrack] = []
    @Published private(set) var audioTrack: Int32 = -1
    @Published private(set) var subtitleTrack: Int32 = -1
    let clock = VLCClock()

    /// A live channel that keeps stopping: asked once for more to be read ahead.
    var needsMore: () -> Void = {}
    /// Picked by hand since this opened: nothing changes it by itself after that.
    private var pickedAudio = false
    private var pickedSubtitle = false
    private var wantsPlay = true
    private var watcher: Task<Void, Never>?

    /// Where it was when it closed, its length (ms) and whether it played to the end.
    var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
    private let prefs = Prefs.shared.settings
    private weak var surface: UIView?
    private var settled = false
    /// What the lock screen and Control Center show while it plays.
    var title = ""
    private let live: Bool
    private var commands: [Any] = []

    /// [caching]: how much is read ahead before it starts, in ms.
    init(channel: Channel, startAt: Int64, caching: Int) {
        live = channel.kind == .live
        player = VLCMediaPlayer(library: Self.library())
        super.init()
        guard let url = URL(string: channel.url.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            failed = true
            return
        }
        let media = VLCMedia(url: url)
        media.addOption(":http-user-agent=\(channel.userAgent.isEmpty ? defaultUserAgent : channel.userAgent)")
        if !channel.referrer.isEmpty { media.addOption(":http-referrer=\(channel.referrer)") }
        media.addOption(":network-caching=\(caching)")
        if startAt > 0 { media.addOption(":start-time=\(Double(startAt) / 1000)") }
        player.media = media
        player.delegate = self
        memoryKey = TrackMemory.key(channel)
    }

    /// Where the tracks picked by hand are remembered (this channel, film or series).
    private var memoryKey = ""

    /// Picked by hand: used now and remembered for next time.
    func pickAudio(_ i: Int32) {
        pickedAudio = true
        setAudio(i)
        TrackMemory.save(memoryKey, audio: name(of: i, in: audioTracks), subtitle: nil)
    }

    func pickSubtitle(_ i: Int32) {
        pickedSubtitle = true
        setSubtitle(i)
        TrackMemory.save(memoryKey, audio: nil, subtitle: i == -1 ? "-" : name(of: i, in: subtitleTracks))
    }

    func start(on view: UIView) {
        surface = view
        player.drawable = view
        player.play()
        watcher = Task { [weak self] in await self?.watch() }
        PlayState.set(self, playing: { [weak self] in self?.player.isPlaying ?? false }, left: { [weak self] in
            guard let p = self?.player, let length = p.media?.length.intValue, length > 0 else { return nil }
            return Int64(max(length - p.time.intValue, 0))
        }, position: { [weak self] in
            guard let p = self?.player, p.isPlaying || p.state == .paused else { return nil }
            return Int64(p.time.intValue)
        }, seek: { [weak self] ms in
            self?.player.time = VLCTime(int: Int32(clamping: ms))
        }, failed: { [weak self] in self?.failed ?? false }, pause: { [weak self] in self?.pause() },
                      resume: { [weak self] in self?.resume() })
        PlayState.info = { [weak self] in self?.streamInfo ?? [] }
        // Play and pause from the lock screen, Control Center and headphones.
        let c = MPRemoteCommandCenter.shared()
        commands = [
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

    private func showNowPlaying() {
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: title,
            MPNowPlayingInfoPropertyIsLiveStream: live,
            MPNowPlayingInfoPropertyPlaybackRate: playing ? 1.0 : 0.0,
        ]
        if !live, let len = player.media?.length.intValue, len > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = Double(len) / 1000
            info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = Double(player.time.intValue) / 1000
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    func pause() { wantsPlay = false; player.pause() }
    func resume() { wantsPlay = true; player.play() }

    /// Twice a second: the tracks (a channel's subtitles can come a while after its picture), and a live channel
    /// that stands still again and again.
    private func watch() async {
        var last: Int32 = -1, still = 0, stops = 0, sinceStop = 0
        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(500))
            if Task.isCancelled { return }
            readTracks()
            if settled, let v = surface { fitSubtitles(in: v.bounds.size) } // the iPhone was turned
            guard live, settled, wantsPlay, UIApplication.shared.applicationState == .active else { still = 0; continue }
            let now = player.time.intValue
            if now == last {
                still += 1
                if still == 3 {
                    stops += 1
                    sinceStop = 0
                    if stops == 2 { needsMore(); needsMore = {} }
                }
            } else {
                still = 0
                sinceStop += 1
                if sinceStop > 180 { stops = 0 } // a minute and a half without one
            }
            last = now
        }
    }

    func stop() {
        watcher?.cancel()
        let pos = Int64(player.time.intValue)
        let dur = Int64(player.media?.length.intValue ?? 0)
        if dur > 0 { stopped(pos, dur, ended) }
        PlayState.clear(self)
        player.delegate = nil
        player.stop()
        player.drawable = nil
        // Letting go of a VLC player waits for its connection to close, which a slow provider can hold for seconds:
        // the last hold on it is dropped away from the screen, once it has stopped.
        let old = player
        DispatchQueue.global(qos: .utility).asyncAfter(deadline: .now() + 6) { _ = old.state }
        let c = MPRemoteCommandCenter.shared()
        for t in commands {
            c.playCommand.removeTarget(t)
            c.pauseCommand.removeTarget(t)
            c.togglePlayPauseCommand.removeTarget(t)
        }
        commands = []
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }

    func toggle() {
        if player.isPlaying { pause() } else { resume() }
    }

    func seek(to fraction: Float) {
        let from = Int64(player.time.intValue)
        player.position = fraction
        if let len = player.media?.length.intValue, len > 0 { PlayState.jumped(from, Int64(Double(len) * Double(fraction))) }
    }

    func jump(_ seconds: Int32) {
        let from = Int64(player.time.intValue)
        if seconds >= 0 { player.jumpForward(seconds) } else { player.jumpBackward(-seconds) }
        PlayState.jumped(from, max(from + Int64(seconds) * 1000, 0))
    }

    /// Audio and subtitle tracks as VLC names them ("off", -1, is the menus' own), with the ones in use.
    private func readTracks() {
        let sound = tracks(player.audioTrackIndexes, player.audioTrackNames)
        let text = tracks(player.videoSubTitlesIndexes, player.videoSubTitlesNames)
        let more = sound != audioTracks || text != subtitleTracks
        if sound != audioTracks { audioTracks = sound }
        if text != subtitleTracks { subtitleTracks = text }
        if settled && more { choose() }
        let a = player.currentAudioTrackIndex, t = player.currentVideoSubTitleIndex
        if a != audioTrack { audioTrack = a }
        if t != subtitleTrack { subtitleTrack = t }
    }

    /// Subtitles at the size picked in Settings, in points, however the iPhone is held. VLC measures them against the
    /// picture's height: with one measure for both, a film held upright had letters too small to read.
    func fitSubtitles(in box: CGSize) {
        let v = player.videoSize
        guard box.width > 0, box.height > 0 else { return }
        let shape = v.width > 0 && v.height > 0 ? v.height / v.width : 9.0 / 16
        let shown = min(box.height, box.width * shape)
        let points: CGFloat = [16, 20, 25, 31][min(max(prefs.subSize, 0), 3)]
        let rel = min(max(Int((shown / points).rounded()), 4), 40)
        guard rel != fitted else { return }
        fitted = rel
        // Not in VLC's Swift interface, though VLC's own iPhone app sets it this way.
        let set = NSSelectorFromString("setTextRendererFontSize:")
        if player.responds(to: set) { player.perform(set, with: NSNumber(value: rel)) }
    }
    private var fitted = 0

    private func setAudio(_ i: Int32) { player.currentAudioTrackIndex = i; audioTrack = i }
    private func setSubtitle(_ i: Int32) { player.currentVideoSubTitleIndex = i; subtitleTrack = i }

    /// Stream info: the picture's size and the kinds of picture and sound, as VLC reads them.
    var streamInfo: [(String, String)] {
        var out: [(String, String)] = [("Player", "VLC")]
        let size = player.videoSize
        if size.width > 0 { out.append(("Picture", "\(Int(size.width)) × \(Int(size.height))")) }
        for t in (player.media?.tracksInformation ?? []).compactMap({ $0 as? [String: Any] }) {
            let type = t[VLCMediaTracksInformationType] as? String
            guard let codec = (t[VLCMediaTracksInformationCodec] as? NSNumber)?.uint32Value, codec != 0 else { continue }
            let name = VLCMedia.codecName(forFourCC: codec, trackType: type ?? "")
            if type == VLCMediaTracksInformationTypeVideo { out.append(("Video", name)) }
            if type == VLCMediaTracksInformationTypeAudio { out.append(("Sound", name)) }
        }
        return out
    }

    /// Playing speed (films and episodes).
    var rate: Float { player.rate }
    func setRate(_ r: Float) { player.rate = r; objectWillChange.send() }

    /// Sound and subtitles earlier or later, in ms (VLC counts microseconds).
    var audioDelayMs: Int { player.currentAudioPlaybackDelay / 1000 }
    func moveAudio(_ ms: Int) { player.currentAudioPlaybackDelay += ms * 1000; objectWillChange.send() }
    var subtitleDelayMs: Int { player.currentVideoSubTitleDelay / 1000 }
    func moveSubtitle(_ ms: Int) { player.currentVideoSubTitleDelay += ms * 1000; objectWillChange.send() }

    private func tracks(_ ids: [Any]?, _ names: [Any]?) -> [VLCTrack] {
        let i = (ids ?? []).compactMap { ($0 as? NSNumber)?.int32Value }
        let n = (names ?? []).map { "\($0)" }
        return zip(i, n).map { VLCTrack(id: $0, name: $1) }.filter { $0.id != -1 }
    }

    nonisolated func mediaPlayerStateChanged(_ aNotification: Notification) {
        Task { @MainActor in self.refresh() }
    }

    nonisolated func mediaPlayerTimeChanged(_ aNotification: Notification) {
        Task { @MainActor in self.refreshTime() }
    }

    private func refresh() {
        let s = player.state
        let plays = player.isPlaying
        if playing != plays { playing = plays }
        let waits = !plays && (s == .buffering || s == .opening)
        if buffering != waits { buffering = waits }
        if failed != (s == .error) { failed = s == .error }
        if ended != (s == .ended) { ended = s == .ended }
        let seeks = player.isSeekable
        if seekable != seeks { seekable = seeks }
        if s != .buffering { showNowPlaying() }
        if playing && !settled {
            settled = true
            settle()
        }
    }

    /// Once it plays: the picture size and the audio and subtitle languages picked in Settings.
    private func settle() {
        if prefs.aspect != 0, let v = surface, v.bounds.width > 0, v.bounds.height > 0 {
            let ratio = "\(Int(v.bounds.width)):\(Int(v.bounds.height))"
            if prefs.aspect == 1 {
                player.videoAspectRatio = strdup(ratio)
            } else {
                player.videoCropGeometry = strdup(ratio)
            }
        }
        readTracks()
        choose()
        if let v = surface { fitSubtitles(in: v.bounds.size) }
        #if DEBUG
        PlayCheck.settled(self)
        #endif
    }

    /// The tracks to use, asked again whenever more of them come in, until one is picked by hand. Tracks picked by
    /// hand last time on this channel, film or series come back first (as Android's), then Settings' languages.
    private func choose() {
        let kept = TrackMemory.get(memoryKey)
        func find(_ kept: String, _ list: [VLCTrack]) -> VLCTrack? {
            if let lang = TrackMemory.language(kept) { return list.first { trackMatches($0.name, language: lang) } }
            return list.first { $0.name == kept }
        }
        if !pickedAudio {
            if let a = kept.audio, let t = find(a, audioTracks) {
                if player.currentAudioTrackIndex != t.id { setAudio(t.id) }
            } else if !prefs.audioLang.isEmpty,
                      !trackMatches(name(of: player.currentAudioTrackIndex, in: audioTracks), language: prefs.audioLang),
                      let t = audioTracks.first(where: { trackMatches($0.name, language: prefs.audioLang) }) {
                setAudio(t.id)
            }
        }
        if !pickedSubtitle {
            if let sub = kept.subtitle {
                if sub == "-" { setSubtitle(-1) } else if let t = find(sub, subtitleTracks) { setSubtitle(t.id) }
            } else if prefs.subtitlesOn {
                if let t = subtitleTracks.first(where: { trackMatches($0.name, language: prefs.subtitleLang) }) { setSubtitle(t.id) }
            } else if player.currentVideoSubTitleIndex != -1 {
                setSubtitle(-1)
            }
        }
    }

    private func name(of id: Int32, in list: [VLCTrack]) -> String {
        list.first { $0.id == id }?.name ?? ""
    }

    private func refreshTime() {
        clock.position = player.position
        clock.timeText = player.time.stringValue
        clock.lengthText = player.media?.length.stringValue ?? ""
        if player.isPlaying {
            if buffering { buffering = false }
            if !playing { playing = true }
        }
        let seeks = player.isSeekable
        if seekable != seeks { seekable = seeks }
        if playing && !settled {
            settled = true
            settle()
        }
    }
}

/// The view VLC draws into.
struct VLCSurface: UIViewRepresentable {
    let model: VLCModel

    func makeUIView(context: Context) -> UIView {
        // VLC draws into the inner view. No touch goes to either: the page over them has the taps.
        let frame = UIView(), v = UIView()
        frame.backgroundColor = .black
        frame.isUserInteractionEnabled = false
        v.backgroundColor = .black
        v.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        v.frame = frame.bounds
        frame.addSubview(v)
        model.start(on: v)
        return frame
    }

    func updateUIView(_ uiView: UIView, context: Context) {}

    static func dismantleUIView(_ uiView: UIView, coordinator: ()) {}
}

struct VLCPlayerView: View {
    let channel: Channel
    let title: String
    let close: () -> Void
    var finished: () -> Void = {}
    @StateObject private var model: VLCModel
    /// The buttons are up; the player's page shows and hides them with its own.
    @Binding var controls: Bool
    /// The sound and subtitles list is open (the buttons stay under it).
    @Binding var options: Bool
    /// Subtitles found online, drawn by the app.
    let subs: SubtitleState
    let findSubtitles: () -> Void
    @State private var wantsOnline = false

    init(channel: Channel, title: String, startAt: Int64 = 0, caching: Int, controls: Binding<Bool>, options: Binding<Bool>,
         subs: SubtitleState, findSubtitles: @escaping () -> Void, needsMore: @escaping () -> Void,
         stopped: @escaping (Int64, Int64, Bool) -> Void = { _, _, _ in }, finished: @escaping () -> Void = {},
         close: @escaping () -> Void) {
        self.channel = channel
        self.finished = finished
        self.title = title
        self.close = close
        self.subs = subs
        self.findSubtitles = findSubtitles
        _controls = controls
        _options = options
        _model = StateObject(wrappedValue: {
            let model = VLCModel(channel: channel, startAt: startAt, caching: caching)
            model.needsMore = needsMore
            model.stopped = stopped
            model.title = title
            return model
        }())
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VLCSurface(model: model).ignoresSafeArea()
            Color.clear.contentShape(Rectangle()).ignoresSafeArea()
                .onTapGesture { withAnimation(.easeOut(duration: 0.2)) { controls.toggle() } }
                .accessibilityLabel(controls ? "Hide the buttons" : "Show the buttons")
                .accessibilityAddTraits(.isButton)
            if model.buffering && !model.failed {
                ProgressView().controlSize(.large).tint(.white)
            }
            if model.failed {
                VStack(spacing: 10) {
                    Image(systemName: "exclamationmark.triangle").font(.largeTitle)
                    Text("This channel isn't playing right now.").font(.headline)
                    Text("The provider didn't send the stream. Try again in a moment, or try another channel.")
                        .font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
                }
                .padding(30)
            }
            if controls { overlay.transition(.opacity) }
        }
        .onDisappear { model.stop() }
        .onChange(of: model.ended) { _, ended in if ended && channel.kind != .live { finished() } }
        .sheet(isPresented: $options, onDismiss: { if wantsOnline { wantsOnline = false; findSubtitles() } }) {
            VLCOptions(model: model, channel: channel, subs: subs) { wantsOnline = true; options = false }
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
    }

    private var overlay: some View {
        VStack {
            HStack(spacing: 14) {
                Button(action: close) {
                    Image(systemName: "xmark").font(.headline).padding(12).background(.ultraThinMaterial, in: Circle())
                }
                .accessibilityLabel("Close")
                Text(title).font(.headline).lineLimit(1)
                Spacer()
                Button { options = true } label: {
                    Image(systemName: model.subtitleTrack != -1 || subs.on || LiveCaptions.shared.on ? "captions.bubble.fill" : "captions.bubble")
                        .font(.headline).padding(12).background(.ultraThinMaterial, in: Circle())
                }
                .accessibilityLabel("Audio and subtitles")
            }
            Spacer()
            HStack(spacing: 40) {
                if model.seekable {
                    Button { model.jump(-10) } label: { Image(systemName: "gobackward.10") }
                        .accessibilityLabel("Back 10 seconds")
                }
                Button { model.toggle() } label: {
                    Image(systemName: model.playing ? "pause.fill" : "play.fill").font(.system(size: 44))
                }
                .accessibilityLabel(model.playing ? "Pause" : "Play")
                if model.seekable {
                    Button { model.jump(10) } label: { Image(systemName: "goforward.10") }
                        .accessibilityLabel("Forward 10 seconds")
                }
            }
            .font(.title)
            Spacer()
            if model.seekable && channel.kind != .live { VLCSeekBar(model: model, clock: model.clock) }
        }
        .foregroundStyle(.white)
        .padding()
        .background(LinearGradient(colors: [.black.opacity(0.6), .clear, .clear, .black.opacity(0.6)],
                                   startPoint: .top, endPoint: .bottom).ignoresSafeArea().allowsHitTesting(false))
    }
}

/// The film's bar: where it is, and a finger to move it.
private struct VLCSeekBar: View {
    let model: VLCModel
    @ObservedObject var clock: VLCClock
    @State private var scrub: Float?

    var body: some View {
        HStack {
            Text(clock.timeText).monospacedDigit()
            Slider(value: Binding(
                get: { Double(scrub ?? clock.position) },
                set: { scrub = Float($0) }
            ), in: 0...1) { editing in
                if !editing, let s = scrub { model.seek(to: s); scrub = nil }
            }
            Text(clock.lengthText).monospacedDigit()
        }
        .font(.caption)
    }
}

/// Subtitles, sound, their timing, speed and what the stream is, in one list that stays open until it's closed:
/// the menu before it went away with the buttons after four seconds, in the middle of choosing (Ahmed, Dec 25).
struct VLCOptions: View {
    @ObservedObject var model: VLCModel
    let channel: Channel
    let subs: SubtitleState
    let findOnline: () -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("Subtitles") {
                    choice("Off", on: model.subtitleTrack == -1 && !subs.on && !LiveCaptions.shared.on) {
                        model.pickSubtitle(-1)
                        subs.off()
                        LiveCaptions.shared.stop()
                    }
                    ForEach(model.subtitleTracks) { t in
                        choice(t.name, on: t.id == model.subtitleTrack && !subs.on) {
                            subs.off()
                            model.pickSubtitle(t.id)
                        }
                    }
                    if model.subtitleTracks.isEmpty {
                        Text(channel.kind == .live ? "This channel sends no subtitles." : "This file has no subtitles inside it.")
                            .font(.subheadline).foregroundStyle(.secondary)
                    }
                    if channel.kind != .live {
                        if subs.on { choice(subs.label, on: true) {} }
                        ForEach(Array((AddonStore.shared.subtitles[channel.id] ?? []).prefix(12).enumerated()), id: \.offset) { _, sub in
                            choice("\(Addons.langName(sub.lang)) · \(sub.addonName)", on: false) {
                                model.pickSubtitle(-1)
                                Task { await AddonSubtitles.use(sub, in: subs) }
                            }
                        }
                        Button(action: findOnline) { Label("Find subtitles online", systemImage: "magnifyingglass") }
                    }
                }
                Section("Live captions, made on this iPhone") {
                    ForEach(LiveCaptions.languages, id: \.0) { code, name in
                        choice(name, on: LiveCaptions.shared.language == code) {
                            if LiveCaptions.shared.language == code { LiveCaptions.shared.stop() } else { Task { await LiveCaptions.shared.start(code) } }
                        }
                    }
                }
                if model.audioTracks.count > 1 {
                    Section("Sound") {
                        ForEach(model.audioTracks) { t in
                            choice(t.name, on: t.id == model.audioTrack) { model.pickAudio(t.id) }
                        }
                    }
                }
                Section("Timing") {
                    timing("Sound", model.audioDelayMs) { model.moveAudio($0) }
                    if subs.on {
                        timing("Subtitles", Int(subs.delayMs)) { subs.delayMs += Int64($0) }
                    } else if model.subtitleTrack != -1 {
                        timing("Subtitles", model.subtitleDelayMs) { model.moveSubtitle($0) }
                    }
                }
                if channel.kind != .live {
                    Section {
                        Picker("Speed", selection: Binding(get: { model.rate }, set: { model.setRate($0) })) {
                            ForEach([Float(0.5), 0.75, 1, 1.25, 1.5, 2], id: \.self) { r in
                                Text(r == 1 ? "Normal" : "\(r.formatted())×").tag(r)
                            }
                        }
                    }
                }
                Section("Stream info") {
                    if let ms = PlayState.startedIn { LabeledContent("Started in", value: String(format: "%.1f s", Double(ms) / 1000)) }
                    ForEach(model.streamInfo, id: \.0) { k, v in LabeledContent(k, value: v) }
                }
            }
            .navigationTitle("Audio & Subtitles")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }

    private func choice(_ title: String, on: Bool, _ pick: @escaping () -> Void) -> some View {
        Button(action: pick) {
            HStack {
                Text(title).foregroundStyle(Color.primary)
                Spacer()
                if on { Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(Theme.accent) }
            }
            .contentShape(Rectangle())
        }
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private func timing(_ title: String, _ ms: Int, _ move: @escaping (Int) -> Void) -> some View {
        Stepper {
            LabeledContent(title, value: ms == 0 ? "As sent" : String(format: "%+.1f s", Double(ms) / 1000))
        } onIncrement: { move(500) } onDecrement: { move(-500) }
    }
}
#endif

/// The audio and subtitle tracks picked by hand, remembered for each channel, film or series (an episode's
/// choice carries to the next ones), the 400 most recent, on this iPhone (Android's TrackMemory).
enum TrackMemory {
    private static let store = "trackMemory"

    static func key(_ ch: Channel) -> String {
        ch.kind == .series && !ch.seriesId.isEmpty ? "s:\(ch.seriesId)" : "c:\(ch.id)"
    }

    static func get(_ key: String) -> (audio: String?, subtitle: String?) {
        let all = UserDefaults.standard.dictionary(forKey: store) as? [String: [String]] ?? [:]
        guard let v = all[key], v.count >= 2 else { return (nil, nil) }
        return (v[0].isEmpty ? nil : v[0], v[1].isEmpty ? nil : v[1])
    }

    /// A language kept from Apple's player ("lang:ar"), as a language code; nil for a VLC track's name.
    static func language(_ kept: String) -> String? {
        kept.hasPrefix("lang:") ? String(kept.dropFirst(5)) : nil
    }

    /// Apple's player: what was picked in its sound and subtitle menu, kept by language for next time.
    @MainActor static func remember(_ item: AVPlayerItem, key: String) async {
        let asset = item.asset
        let selection = item.currentMediaSelection
        var audio: String?, subtitle: String?
        if let g = try? await asset.loadMediaSelectionGroup(for: .audible),
           let o = selection.selectedMediaOption(in: g), let lang = o.extendedLanguageTag ?? o.locale?.identifier {
            audio = "lang:" + lang
        }
        if let g = try? await asset.loadMediaSelectionGroup(for: .legible) {
            if let o = selection.selectedMediaOption(in: g) {
                if let lang = o.extendedLanguageTag ?? o.locale?.identifier { subtitle = "lang:" + lang }
            } else {
                subtitle = "-"
            }
        }
        if audio != nil || subtitle != nil { save(key, audio: audio, subtitle: subtitle) }
    }

    static func save(_ key: String, audio: String?, subtitle: String?) {
        guard !key.isEmpty else { return }
        var all = UserDefaults.standard.dictionary(forKey: store) as? [String: [String]] ?? [:]
        var v = all[key] ?? ["", "", ""]
        if let audio { v[0] = audio }
        if let subtitle { v[1] = subtitle }
        if v.count < 3 { v.append("") }
        v[2] = String(nowMs())
        all[key] = v
        if all.count > 400 {
            let oldest = all.sorted { (Int64($0.value.last ?? "") ?? 0) < (Int64($1.value.last ?? "") ?? 0) }.prefix(all.count - 400)
            for (k, _) in oldest { all[k] = nil }
        }
        UserDefaults.standard.set(all, forKey: store)
    }
}
