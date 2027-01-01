#if canImport(MobileVLCKit)
import AVFoundation
import Combine
import MediaPlayer
@preconcurrency import MobileVLCKit
import PlayerCore
import SwiftUI

/// The second player, VideoLAN's VLC: it opens what Apple's player can't (.ts links, .mkv films, rtmp, udp).
@MainActor
final class VLCModel: PlayerModel, VLCMediaPlayerDelegate {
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

    /// The subtitles that should be showing (their name; "-" none; nil nothing decided). A live channel can take its
    /// tracks away and send them again under other numbers (at a new programme): then they are switched on again.
    private var wantedSubtitle: String?
    private var switchedAgain = 0
    /// Picked by hand since this opened: nothing changes it by itself after that.
    private var pickedAudio = false
    private var pickedSubtitle = false
    private var watcher: Task<Void, Never>?

    /// Where it was when it closed, its length (ms) and whether it played to the end.
    var stopped: (Int64, Int64, Bool) -> Void = { _, _, _ in }
    private var prefs: AppSettings { Prefs.shared.settings }
    private weak var screen: UIView?
    private var settled = false

    /// [caching]: how much is read ahead before it starts, in ms.
    init(channel: Channel, startAt: Int64, caching: Int) {
        player = VLCMediaPlayer(library: Self.library())
        super.init()
        live = channel.kind == .live
        guard let url = URL(string: channel.url.trimmingCharacters(in: .whitespacesAndNewlines)) else {
            failed = true
            return
        }
        let media = VLCMedia(url: url)
        media.addOption(":http-user-agent=\(channel.userAgent.isEmpty ? defaultUserAgent : channel.userAgent)")
        if !channel.referrer.isEmpty { media.addOption(":http-referrer=\(channel.referrer)") }
        var caching = caching
        #if DEBUG
        if live, let n = UserDefaults.standard.object(forKey: "zapCaching") as? String, let n = Int(n) { caching = n }
        if live, let more = UserDefaults.standard.string(forKey: "zapOptions") {
            for o in more.split(separator: " ") { media.addOption(":" + o) }
        }
        #endif
        media.addOption(":network-caching=\(caching)")
        if startAt > 0 { media.addOption(":start-time=\(Double(startAt) / 1000)") }
        player.media = media
        player.delegate = self
        memoryKey = TrackMemory.key(channel)
        if live, let o = ChannelSubtitles(url: channel.url) {
            own = o
            o.time = { [weak self] in self?.subtitleTime ?? 0 }
            o.gaveUp = { [weak self] in
                guard let self, let t = self.ownTrack else { return }
                self.ownTrack = nil
                self.player.currentVideoSubTitleIndex = t
            }
        }
    }

    /// A channel's picture subtitles, drawn by the app and not by VLC; the track in use there.
    private(set) var own: ChannelSubtitles?
    private var ownTrack: Int32?
    /// VLC moves its clock four times a second: what it says, when it said it, and the subtitles' own, which goes on when the
    /// channel's begins anew (its provider opened it again), as `DvbReader`'s does.
    private var said: (ms: Int32, at: Date, own: Int64) = (0, Date(), 0)

    private func hear() {
        let t = player.time.intValue, now = Date()
        guard t != said.ms else {
            // It can stand still from then on, with the picture going: then the minutes go by the iPhone's.
            if heard, now.timeIntervalSince(said.at) > 2.5 {
                let drawn = self.drawn
                stuck = drawn > drawnThen && drawnThen > 0 && player.isPlaying
                said = (t, now, said.own + (stuck ? Int64(now.timeIntervalSince(said.at) * 1000) : 0))
                drawnThen = drawn
            }
            return
        }
        let passed = Int64(now.timeIntervalSince(said.at) * 1000), by = Int64(t) - Int64(said.ms)
        // (It goes through 0 when the channel begins anew: only the first time does it say where this is.)
        let anew = heard && (by < -1_000 || by > passed + 2_500)
        said = (t, now, heard ? said.own + (anew ? min(passed, 1_000) : by) : Int64(t))
        heard = true
        drawnThen = drawn
        stuck = false
    }
    private var drawnThen = 0, stuck = false, heard = false
    /// The pictures shown so far (not in every VLC's Swift interface).
    private var drawn: Int {
        guard let m = player.media, m.responds(to: NSSelectorFromString("numberOfDisplayedPictures")) else { return 0 }
        return (m.value(forKey: "numberOfDisplayedPictures") as? NSNumber)?.intValue ?? 0
    }

    #if DEBUG
    /// For the self test: how long ago the subtitle that is up began, in ms.
    var subtitleAge: Int64? { own?.shownForTest.map { subtitleTime - $0 } }
    #endif

    private var subtitleTime: Int64 {
        hear()
        let since = player.isPlaying ? min(Date().timeIntervalSince(said.at), stuck ? 3 : 0.5) : 0
        return said.own + Int64(since * 1000) - Int64(player.currentVideoSubTitleDelay / 1000)
    }

    /// Picked by hand: used now and remembered for next time.
    override func pickAudio(_ i: Int32) {
        pickedAudio = true
        setAudio(i)
        TrackMemory.save(memoryKey, audio: name(of: i, in: audioTracks), subtitle: nil, live: live)
    }

    override func pickSubtitle(_ i: Int32) {
        pickedSubtitle = true
        setSubtitle(i)
        let name = name(of: i, in: subtitleTracks)
        wantedSubtitle = i == -1 ? "-" : name
        TrackMemory.save(memoryKey, audio: nil, subtitle: i == -1 ? "-" : name, live: live)
        if live { TrackMemory.lately = i == -1 ? nil : trackLanguage(name) ?? "any" }
    }

    override var canMove: Bool { true }

    /// VLC draws into the inner view. No touch goes to either: the page over them has the taps.
    override func surface() -> UIView {
        let frame = UIView(), v = UIView()
        frame.backgroundColor = .black
        frame.isUserInteractionEnabled = false
        v.backgroundColor = .black
        v.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        v.frame = frame.bounds
        frame.addSubview(v)
        if let c = own?.canvas {
            c.frame = frame.bounds
            c.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            frame.addSubview(c)
        }
        start(on: v)
        return frame
    }

    private func start(on view: UIView) {
        screen = view
        player.drawable = view
        ZapTimes.mark("play")
        player.play()
        watcher = Task { [weak self] in await self?.watch() }
    }

    override func takeOver() {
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
        takeCommands()
        showNowPlaying()
    }

    override var positionMs: Int64 { Int64(player.time.intValue) }
    /// VLC moves its clock four times a second; its picture is there up to a quarter of a second before.
    override var hasPicture: Bool {
        guard player.isPlaying else { return false }
        if player.time.intValue > 0 { return true }
        guard player.hasVideoOut else { pictureSince = nil; return false }
        if let t = pictureSince { return Date().timeIntervalSince(t) > 0.08 }
        pictureSince = Date()
        return false
    }
    private var pictureSince: Date?

    /// Without sound (the small picture). VLC keeps it through the start and lets the sound in at once when asked.
    override func setMuted(_ m: Bool) {
        quiet = m
        player.audio?.isMuted = m
    }
    private var quiet = false

    override func pause() { wantsPlay = false; player.pause() }
    override func resume() { wantsPlay = true; player.play() }

    /// Twice a second: the tracks (a channel's subtitles can come a while after its picture), and a live channel
    /// that stands still again and again.
    private func watch() async {
        var last: Int32 = -1, still = 0, stops = 0, sinceStop = 0
        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(500))
            if Task.isCancelled { return }
            readTracks()
            if settled, let v = screen { turned(v) }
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

    override func stop() {
        watcher?.cancel()
        own?.stop()
        let pos = failed || ended ? lastMs : Int64(player.time.intValue)
        let dur = max(Int64(player.media?.length.intValue ?? 0), wholeLength)
        if dur > 0 { stopped(pos, dur, ended) }
        player.delegate = nil
        player.stop()
        player.drawable = nil
        // Letting go of a VLC player waits for its connection to close, which a slow provider can hold for seconds:
        // the last hold on it is dropped away from the screen, once it has stopped.
        let old = player
        DispatchQueue.global(qos: .utility).asyncAfter(deadline: .now() + 6) { _ = old.state }
        letGo()
    }

    override func toggle() {
        if player.isPlaying { pause() } else { resume() }
    }

    override func seek(ms: Int64) {
        let from = Int64(player.time.intValue)
        clock.ms = ms
        lastMs = ms
        player.time = VLCTime(int: Int32(clamping: ms))
        PlayState.jumped(from, ms)
        showNowPlaying()
    }

    /// Audio and subtitle tracks as VLC names them ("off", -1, is the menus' own), with the ones in use.
    private func readTracks() {
        let sound = tracks(player.audioTrackIndexes, player.audioTrackNames)
        let text = tracks(player.videoSubTitlesIndexes, player.videoSubTitlesNames)
        let more = sound != audioTracks || text != subtitleTracks
        if sound != audioTracks { audioTracks = sound }
        if text != subtitleTracks { subtitleTracks = text }
        if settled && more { choose() }
        // (VLC can turn its own on again when a new programme brings new tracks.)
        if ownTrack != nil, player.currentVideoSubTitleIndex != -1 { player.currentVideoSubTitleIndex = -1 }
        let a = player.currentAudioTrackIndex, t = subtitleInUse
        if a != audioTrack { audioTrack = a }
        if t != subtitleTrack { subtitleTrack = t }
        keepSubtitle()
    }

    private func keepSubtitle() {
        guard settled, let want = wantedSubtitle, want != "-", switchedAgain < 40 else { return }
        if name(of: subtitleTrack, in: subtitleTracks) == want { return }
        let names = subtitleTracks.map(\.name)
        guard let i = names.firstIndex(of: want) ?? subtitleToShow(names, kept: want, lately: nil, wanted: "", live: live),
              i >= 0, subtitleTracks[i].id != subtitleTrack else { return }
        switchedAgain += 1
        setSubtitle(subtitleTracks[i].id)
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
    /// The last place it really played.
    private var lastMs: Int64 = 0
    /// Its length while it played (VLC forgets it at the end).
    private var wholeLength: Int64 = 0
    private var fittedBox: CGSize = .zero

    /// The iPhone was turned, or a panel opened beside the picture.
    private func turned(_ v: UIView) {
        fitSubtitles(in: v.bounds.size)
        own?.canvas.fill = aspect
        own?.canvas.picture = player.videoSize
        if aspect != 0, v.bounds.size != fittedBox { fitPicture() }
        let size = player.videoSize
        if size != pictureSize { pictureSize = size }
    }

    override func fitPicture() {
        guard let v = screen, v.bounds.width > 0, v.bounds.height > 0 else { return }
        fittedBox = v.bounds.size
        let ratio = "\(Int(v.bounds.width)):\(Int(v.bounds.height))"
        player.videoAspectRatio = aspect == 1 ? strdup(ratio) : nil
        player.videoCropGeometry = aspect == 2 ? strdup(ratio) : nil
    }

    private func setAudio(_ i: Int32) { player.currentAudioTrackIndex = i; audioTrack = i }
    private var subtitleInUse: Int32 { ownTrack ?? player.currentVideoSubTitleIndex }

    private func setSubtitle(_ i: Int32) {
        let n = name(of: i, in: subtitleTracks)
        // (Everything but teletext's other pages, which aren't subtitles. What can't be read after all goes to VLC.)
        if i >= 0, let own, !own.lost(i), !n.hasPrefix("Teletext") || n.hasPrefix("Teletext subtitles") {
            ownTrack = i
            if player.currentVideoSubTitleIndex != -1 { player.currentVideoSubTitleIndex = -1 }
            own.canvas.fill = aspect
            own.canvas.picture = player.videoSize
            own.show(n, nth: subtitleTracks.prefix { $0.id != i }.filter { $0.name == n }.count, id: i)
        } else {
            ownTrack = nil
            own?.hide()
            player.currentVideoSubTitleIndex = i
        }
        subtitleTrack = i
    }

    /// Stream info: the picture's size and the kinds of picture and sound, as VLC reads them.
    override var streamInfo: [(String, String)] {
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
        // (Who draws them tells why a channel's picture stutters with them on: VLC does it again with every frame.)
        if live, subtitleTrack >= 0 { out.append(("Subtitles", ownTrack != nil ? "Drawn by the app" : "Drawn by VLC (\(whyVLC))")) }
        return out
    }

    private var whyVLC: String {
        let n = name(of: subtitleTrack, in: subtitleTracks)
        if own == nil { return player.media?.url?.pathExtension.lowercased() == "m3u8" ? "HLS" : "no buffer" }
        return own?.lost(subtitleTrack) == true ? "\(own?.why ?? ""): \(n)" : n
    }

    /// Playing speed (films and episodes).
    override var rate: Float { player.rate }
    override func setRate(_ r: Float) { player.rate = r; objectWillChange.send() }

    /// Sound and subtitles earlier or later, in ms (VLC counts microseconds).
    override var audioDelayMs: Int { player.currentAudioPlaybackDelay / 1000 }
    override func moveAudio(_ ms: Int) { player.currentAudioPlaybackDelay += ms * 1000; objectWillChange.send() }
    override var subtitleDelayMs: Int { player.currentVideoSubTitleDelay / 1000 }
    override func moveSubtitle(_ ms: Int) { player.currentVideoSubTitleDelay += ms * 1000; objectWillChange.send() }

    private func tracks(_ ids: [Any]?, _ names: [Any]?) -> [PlayerTrack] {
        let i = (ids ?? []).compactMap { ($0 as? NSNumber)?.int32Value }
        let n = (names ?? []).map { "\($0)" }
        return zip(i, n).map { PlayerTrack(id: $0, name: $1) }.filter { $0.id != -1 }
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
        #if DEBUG
        ZapTimes.mark("state \(s.rawValue)")
        if player.hasVideoOut { ZapTimes.mark("picture") }
        #endif
        if playing != plays { playing = plays }
        let waits = !plays && (s == .buffering || s == .opening)
        if buffering != waits { buffering = waits }
        // VLC says "ended" and right after it "stopped": both mean nothing more comes. (Only "ended" was looked for: a film at
        // its end stood still, and was opened again 20 s later.)
        let done = s == .ended || (s == .stopped && settled)
        // A film whose connection is cut in the middle "ends" too: that isn't its end (it was marked as watched, and the
        // next episode came).
        let cut = done && !live && (lastMs == 0 || Watching.cutShort(at: lastMs, of: max(clock.length, wholeLength)))
        let broke = s == .error || cut
        if failed != broke { failed = broke }
        let over = done && !cut
        if ended != over { ended = over }
        let seeks = player.isSeekable
        if seekable != seeks { seekable = seeks }
        if s != .buffering { showNowPlaying() }
        if playing, let a = player.audio, a.isMuted != quiet { a.isMuted = quiet }
        if playing && !settled {
            settled = true
            settle()
        }
    }

    /// Once it plays: the picture size and the audio and subtitle languages picked in Settings.
    private func settle() {
        if aspect != 0 { fitPicture() }
        readTracks()
        choose()
        if let v = screen { fitSubtitles(in: v.bounds.size) }
        #if DEBUG
        PlayCheck.settled(self)
        #endif
    }

    /// The tracks to use, asked again whenever more of them come in, until one is picked by hand. Tracks picked by
    /// hand last time on this channel, film or series come back first (as Android's), then Settings' languages.
    private func choose() {
        let kept = TrackMemory.wanted(memoryKey, live: live)
        func find(_ kept: String, _ list: [PlayerTrack]) -> PlayerTrack? {
            if let lang = TrackMemory.language(kept) { return list.first { trackMatches($0.name, language: lang) } }
            if let t = list.first(where: { $0.name == kept }) { return t }
            // Picked on another channel or film: the same language there, whatever the track is called.
            guard let lang = trackLanguage(kept) else { return nil }
            return list.first { trackLanguage($0.name) == lang }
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
            let i = subtitleToShow(subtitleTracks.map(\.name), kept: kept.subtitle, lately: live ? TrackMemory.lately : nil,
                                   wanted: prefs.subtitlesOn ? prefs.subtitleLang : "", live: live)
            if let i, i >= 0 {
                wantedSubtitle = subtitleTracks[i].name
                if subtitleInUse != subtitleTracks[i].id { setSubtitle(subtitleTracks[i].id) }
            } else if i == -1 {
                wantedSubtitle = "-"
                if subtitleInUse != -1 { setSubtitle(-1) }
            }
        }
    }

    private func name(of id: Int32, in list: [PlayerTrack]) -> String {
        list.first { $0.id == id }?.name ?? ""
    }

    private func refreshTime() {
        if player.time.intValue > 0 { ZapTimes.mark("moves") }
        if live { hear() }
        clock.ms = Int64(player.time.intValue)
        if clock.ms > 0 && player.isPlaying { lastMs = clock.ms }
        clock.length = Int64(max(player.media?.length.intValue ?? 0, 0))
        if player.isPlaying {
            if buffering { buffering = false }
            if !playing { playing = true }
        }
        if clock.length > 0 { wholeLength = clock.length }
        let seeks = player.isSeekable
        if seekable != seeks { seekable = seeks }
        if playing && !settled {
            settled = true
            settle()
        }
    }
}

#endif

/// The audio and subtitle tracks picked by hand, remembered for each channel, film or series (an episode's
/// choice carries to the next ones), the 400 most recent, on this iPhone (Android's TrackMemory).
enum TrackMemory {
    private static let store = "trackMemory"

    /// The subtitles' language picked by hand last on a live channel: the other channels start with it too, until they
    /// are turned off on one ("any" for a track that names none; nil: not wanted).
    static var lately: String? {
        get { UserDefaults.standard.string(forKey: "liveSubtitles") }
        set { UserDefaults.standard.set(newValue, forKey: "liveSubtitles") }
    }

    static func key(_ ch: Channel) -> String {
        ch.kind == .series && !ch.seriesId.isEmpty ? "s:\(ch.seriesId)" : "c:\(ch.id)"
    }

    static func get(_ key: String) -> (audio: String?, subtitle: String?) {
        let all = UserDefaults.standard.dictionary(forKey: store) as? [String: [String]] ?? [:]
        guard let v = all[key], v.count >= 2 else { return (nil, nil) }
        return (v[0].isEmpty ? nil : v[0], v[1].isEmpty ? nil : v[1])
    }

    /// What is picked on one channel goes for every channel, and on a film or a series for all of them (Ahmed picked it
    /// from a list, Jan 2027; Android's 11.7). Off: each keeps its own.
    static var same: Bool {
        get { UserDefaults.standard.object(forKey: "sameTracks") as? Bool ?? true }
        set { UserDefaults.standard.set(newValue, forKey: "sameTracks") }
    }

    private static func everywhere(_ live: Bool) -> String { live ? "*live" : "*vod" }

    /// The sound and subtitles to begin with: the last pick anywhere, else this one's own from before.
    static func wanted(_ key: String, live: Bool) -> (audio: String?, subtitle: String?) {
        let own = get(key)
        guard same else { return own }
        let all = get(everywhere(live))
        return (all.audio ?? own.audio, all.subtitle ?? own.subtitle)
    }

    /// Settings' own languages were changed: they count again, not what was picked in the player before.
    static func settingsChanged() {
        for live in [true, false] { clear(everywhere(live)) }
        lately = nil
    }

    private static func clear(_ key: String) {
        var all = UserDefaults.standard.dictionary(forKey: store) as? [String: [String]] ?? [:]
        guard all.removeValue(forKey: key) != nil else { return }
        UserDefaults.standard.set(all, forKey: store)
    }

    /// A language kept from Apple's player ("lang:ar"), as a language code; nil for a VLC track's name.
    static func language(_ kept: String) -> String? {
        kept.hasPrefix("lang:") ? String(kept.dropFirst(5)) : nil
    }

    /// Apple's player: the sound and subtitles in use, kept by language for this channel or film only (what is picked by
    /// hand is saved where it's picked; the player also changes them by itself).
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
        if audio != nil || subtitle != nil { put(key, audio: audio, subtitle: subtitle) }
    }

    static func save(_ key: String, audio: String?, subtitle: String?, live: Bool) {
        guard !key.isEmpty else { return }
        put(key, audio: audio, subtitle: subtitle)
        if same { put(everywhere(live), audio: audio, subtitle: subtitle) }
    }

    private static func put(_ key: String, audio: String?, subtitle: String?) {
        var all = UserDefaults.standard.dictionary(forKey: store) as? [String: [String]] ?? [:]
        var v = all[key] ?? ["", "", ""]
        if let audio { v[0] = audio }
        if let subtitle { v[1] = subtitle }
        if v.count < 3 { v.append("") }
        v[2] = String(nowMs())
        all[key] = v
        if all.count > 400 {
            let oldest = all.sorted { (Int64($0.value.last ?? "") ?? 0) < (Int64($1.value.last ?? "") ?? 0) }.prefix(all.count - 400)
            for (k, _) in oldest where !k.hasPrefix("*") { all[k] = nil }
        }
        UserDefaults.standard.set(all, forKey: store)
    }
}
