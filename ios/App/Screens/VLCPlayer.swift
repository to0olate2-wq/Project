#if canImport(MobileVLCKit)
import AVFoundation
import Combine
import MediaPlayer
import MobileVLCKit
import PlayerCore
import SwiftUI

/// The second player, VideoLAN's VLC: it opens what Apple's player can't (.ts links, .mkv films, rtmp, udp).
@MainActor
final class VLCModel: NSObject, ObservableObject, VLCMediaPlayerDelegate {
    let player: VLCMediaPlayer

    /// The player's own settings: subtitles as set in Settings (size, colour, box or outline), and night sound
    /// (a compressor: voices clearer, bangs softer) when it's on, or in the evening and at night on "auto".
    static func options() -> [String] {
        let s = Prefs.shared.settings
        var o: [String] = []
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
    @Published var playing = false
    @Published var buffering = true
    @Published var failed = false
    @Published var ended = false
    @Published var position: Float = 0
    @Published var timeText = ""
    @Published var lengthText = ""
    @Published var seekable = false

    /// Where it was when it closed, its length (ms) and whether it played to the end.
    var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
    private let prefs = Prefs.shared.settings
    private weak var surface: UIView?
    private var settled = false
    /// What the lock screen and Control Center show while it plays.
    var title = ""
    private let live: Bool
    private var commands: [Any] = []

    init(channel: Channel, startAt: Int64) {
        live = channel.kind == .live
        player = VLCMediaPlayer(options: Self.options())
        super.init()
        guard let url = URL(string: channel.url.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            failed = true
            return
        }
        let media = VLCMedia(url: url)
        media.addOption(":http-user-agent=\(channel.userAgent.isEmpty ? defaultUserAgent : channel.userAgent)")
        if !channel.referrer.isEmpty { media.addOption(":http-referrer=\(channel.referrer)") }
        let caching = channel.kind == .live ? (prefs.bigBuffer ? 8000 : 3000) : (prefs.bigBuffer ? 5000 : 1500)
        media.addOption(":network-caching=\(caching)")
        if startAt > 0 { media.addOption(":start-time=\(Double(startAt) / 1000)") }
        player.media = media
        player.delegate = self
        memoryKey = TrackMemory.key(channel)
    }

    /// Where the tracks picked by hand are remembered (this channel, film or series).
    private var memoryKey = ""

    /// Picked by hand in the menu: used now and remembered for next time.
    func pickAudio(_ i: Int32) {
        setAudio(i)
        TrackMemory.save(memoryKey, audio: name(of: i, in: audioTracks), subtitle: nil)
    }

    func pickSubtitle(_ i: Int32) {
        setSubtitle(i)
        TrackMemory.save(memoryKey, audio: nil, subtitle: i == -1 ? "-" : name(of: i, in: subtitleTracks))
    }

    func start(on view: UIView) {
        surface = view
        player.drawable = view
        player.play()
        PlayState.set(self, playing: { [weak self] in self?.player.isPlaying ?? false }, left: { [weak self] in
            guard let p = self?.player, let length = p.media?.length.intValue, length > 0 else { return nil }
            return Int64(max(length - p.time.intValue, 0))
        }, position: { [weak self] in
            guard let p = self?.player, p.isPlaying || p.state == .paused else { return nil }
            return Int64(p.time.intValue)
        }, seek: { [weak self] ms in
            self?.player.time = VLCTime(int: Int32(clamping: ms))
        }, failed: { [weak self] in self?.failed ?? false }, pause: { [weak self] in self?.player.pause() },
                      resume: { [weak self] in self?.player.play() })
        PlayState.info = { [weak self] in self?.streamInfo ?? [] }
        // Play and pause from the lock screen, Control Center and headphones.
        let c = MPRemoteCommandCenter.shared()
        commands = [
            c.playCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.player.play() }
                return .success
            },
            c.pauseCommand.addTarget { [weak self] _ in
                MainActor.assumeIsolated { self?.player.pause() }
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

    func stop() {
        let pos = Int64(player.time.intValue)
        let dur = Int64(player.media?.length.intValue ?? 0)
        if dur > 0 { stopped(pos, dur, ended) }
        PlayState.clear(self)
        player.stop()
        player.drawable = nil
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
        if player.isPlaying { player.pause() } else { player.play() }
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

    /// Audio and subtitle tracks as VLC names them, with the one in use.
    var audioTracks: [(Int32, String)] { tracks(player.audioTrackIndexes, player.audioTrackNames) }
    var subtitleTracks: [(Int32, String)] { tracks(player.videoSubTitlesIndexes, player.videoSubTitlesNames) }
    var audioTrack: Int32 { player.currentAudioTrackIndex }
    var subtitleTrack: Int32 { player.currentVideoSubTitleIndex }
    func setAudio(_ i: Int32) { player.currentAudioTrackIndex = i; objectWillChange.send() }
    func setSubtitle(_ i: Int32) { player.currentVideoSubTitleIndex = i; objectWillChange.send() }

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

    private func tracks(_ ids: [Any]?, _ names: [Any]?) -> [(Int32, String)] {
        let i = (ids ?? []).compactMap { ($0 as? NSNumber)?.int32Value }
        let n = (names ?? []).map { "\($0)" }
        return zip(i, n).map { ($0, $1) }
    }

    nonisolated func mediaPlayerStateChanged(_ aNotification: Notification) {
        Task { @MainActor in self.refresh() }
    }

    nonisolated func mediaPlayerTimeChanged(_ aNotification: Notification) {
        Task { @MainActor in self.refreshTime() }
    }

    private func refresh() {
        let s = player.state
        playing = player.isPlaying
        buffering = s == .buffering || s == .opening
        failed = s == .error
        ended = s == .ended
        seekable = player.isSeekable
        if playing { buffering = false }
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
        // Tracks picked by hand last time on this channel, film or series come back first (as Android's).
        let kept = TrackMemory.get(memoryKey)
        if let a = kept.audio, let t = audioTracks.first(where: { $0.1 == a }) {
            setAudio(t.0)
        } else if !prefs.audioLang.isEmpty, !trackMatches(name(of: audioTrack, in: audioTracks), language: prefs.audioLang),
           let t = audioTracks.first(where: { trackMatches($0.1, language: prefs.audioLang) }) {
            setAudio(t.0)
        }
        if let sub = kept.subtitle {
            if sub == "-" { setSubtitle(-1) } else if let t = subtitleTracks.first(where: { $0.1 == sub }) { setSubtitle(t.0) }
        } else if prefs.subtitlesOn {
            if let t = subtitleTracks.first(where: { trackMatches($0.1, language: prefs.subtitleLang) }) { setSubtitle(t.0) }
        } else if subtitleTrack != -1 {
            setSubtitle(-1)
        }
    }

    private func name(of id: Int32, in list: [(Int32, String)]) -> String {
        list.first { $0.0 == id }?.1 ?? ""
    }

    private func refreshTime() {
        position = player.position
        timeText = player.time.stringValue
        lengthText = player.media?.length.stringValue ?? ""
        if player.isPlaying { buffering = false; playing = true }
        seekable = player.isSeekable
    }
}

/// The view VLC draws into.
struct VLCSurface: UIViewRepresentable {
    let model: VLCModel

    func makeUIView(context: Context) -> UIView {
        let v = UIView()
        v.backgroundColor = .black
        model.start(on: v)
        return v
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
    @State private var controls = true
    @State private var scrub: Float?

    init(channel: Channel, title: String, startAt: Int64 = 0,
         stopped: @escaping (Int64, Int64, Bool) -> Void = { _, _, _ in }, finished: @escaping () -> Void = {},
         close: @escaping () -> Void) {
        self.channel = channel
        self.finished = finished
        self.title = title
        self.close = close
        _model = StateObject(wrappedValue: {
            let model = VLCModel(channel: channel, startAt: startAt)
            model.stopped = stopped
            model.title = title
            return model
        }())
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            VLCSurface(model: model).ignoresSafeArea()
                .onTapGesture { withAnimation(.easeOut(duration: 0.2)) { controls.toggle() } }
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
        .task {
            // Controls fade after a few seconds, as in Apple's player.
            try? await Task.sleep(nanoseconds: 4_000_000_000)
            withAnimation { controls = false }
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
                tracksMenu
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
            if model.seekable && channel.kind != .live {
                HStack {
                    Text(model.timeText).monospacedDigit()
                    Slider(value: Binding(
                        get: { Double(scrub ?? model.position) },
                        set: { scrub = Float($0) }
                    ), in: 0...1) { editing in
                        if !editing, let s = scrub { model.seek(to: s); scrub = nil }
                    }
                    Text(model.lengthText).monospacedDigit()
                }
                .font(.caption)
            }
        }
        .foregroundStyle(.white)
        .padding()
        .background(LinearGradient(colors: [.black.opacity(0.6), .clear, .clear, .black.opacity(0.6)],
                                   startPoint: .top, endPoint: .bottom).ignoresSafeArea().allowsHitTesting(false))
    }

    private var tracksMenu: some View {
        Menu {
            let audio = model.audioTracks
            if audio.count > 1 {
                Section("Audio") {
                    ForEach(audio, id: \.0) { t in
                        Button { model.pickAudio(t.0) } label: {
                            if t.0 == model.audioTrack { Label(t.1, systemImage: "checkmark") } else { Text(t.1) }
                        }
                    }
                }
            }
            let subs = model.subtitleTracks
            if !subs.isEmpty {
                Section("Subtitles") {
                    ForEach(subs, id: \.0) { t in
                        Button { model.pickSubtitle(t.0) } label: {
                            if t.0 == model.subtitleTrack { Label(t.1, systemImage: "checkmark") } else { Text(t.1) }
                        }
                    }
                }
            }
            if channel.kind == .live {
                Section("Live captions, made on this iPhone") {
                    ForEach(LiveCaptions.languages, id: \.0) { code, name in
                        Button { Task { await LiveCaptions.shared.start(code) } } label: {
                            if LiveCaptions.shared.language == code { Label(name, systemImage: "checkmark") } else { Text(name) }
                        }
                    }
                    if LiveCaptions.shared.on {
                        Button(role: .destructive) { LiveCaptions.shared.stop() } label: { Label("Turn live captions off", systemImage: "xmark") }
                    }
                }
            }
            Section("Stream info") {
                ForEach(model.streamInfo, id: \.0) { k, v in Text("\(k): \(v)") }
            }
            Section("Timing") {
                Menu("Sound \(delayText(model.audioDelayMs))") {
                    Button("Half a second earlier") { model.moveAudio(-500) }
                    Button("Half a second later") { model.moveAudio(500) }
                    if model.audioDelayMs != 0 { Button("As sent") { model.moveAudio(-model.audioDelayMs) } }
                }
                if !subs.isEmpty {
                    Menu("Subtitles \(delayText(model.subtitleDelayMs))") {
                        Button("Half a second earlier") { model.moveSubtitle(-500) }
                        Button("Half a second later") { model.moveSubtitle(500) }
                        if model.subtitleDelayMs != 0 { Button("As sent") { model.moveSubtitle(-model.subtitleDelayMs) } }
                    }
                }
            }
            if channel.kind != .live {
                Picker("Speed", selection: Binding(get: { model.rate }, set: { model.setRate($0) })) {
                    ForEach([Float(0.5), 0.75, 1, 1.25, 1.5, 2], id: \.self) { r in
                        Text(r == 1 ? "Normal speed" : "\(r.formatted())×").tag(r)
                    }
                }
                .pickerStyle(.menu)
            }
        } label: {
            Image(systemName: "captions.bubble").font(.headline).padding(12).background(.ultraThinMaterial, in: Circle())
        }
        .accessibilityLabel("Audio and subtitles")
    }

    private func delayText(_ ms: Int) -> String {
        ms == 0 ? "" : String(format: "(%+.1f s)", Double(ms) / 1000)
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
