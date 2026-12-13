import AVKit
import PlayerCore
import SwiftUI

/// Full-screen playback. Apple's player (picture in picture, AirPlay, its own controls) for what it can open;
/// VLC for the rest (.ts links, .mkv films, rtmp/udp), and also when Apple's player gives up on a link.
/// Live channels switch up and down within their group, or from the channel list.
struct PlayerScreen: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(Library.self) private var library
    @State private var current: Channel
    /// [current] as the player opens it (a MAC portal's link is asked for first).
    @State private var resolved: Channel?
    @State private var problem: String?
    @State private var useVLC: Bool
    @State private var showList = false
    @State private var sleep = SleepTimer()
    @State private var still = StillWatching()
    /// Series: the episode that starts by itself in a few seconds.
    @State private var coming: Channel?
    /// Kids profile: a short note ("10 minutes of watching left today") for a few seconds.
    @State private var kidsNote: String?

    init(channel: Channel) {
        _current = State(initialValue: channel)
        _resolved = State(initialValue: Portal.parseLink(channel.url) == nil ? channel : nil)
        _useVLC = State(initialValue: Sources.vlcAvailable && Sources.prefersVLC(channel))
    }

    /// The channels to switch through: the live channel's group.
    private var siblings: [Channel] {
        guard current.kind == .live else { return [] }
        return library.items(.live).filter { $0.group == current.group }
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let resolved {
                Group {
                    if useVLC {
                        vlc(resolved)
                    } else {
                        system(resolved)
                    }
                }
                .id(current.id + (useVLC ? "~vlc" : ""))
            } else {
                VStack(spacing: 12) {
                    if let problem {
                        Image(systemName: "exclamationmark.triangle").font(.largeTitle)
                        Text(problem).multilineTextAlignment(.center)
                    } else {
                        ProgressView().controlSize(.large).tint(.white)
                        Text("Asking the portal for the stream…").foregroundStyle(.secondary)
                    }
                }
                .foregroundStyle(.white)
                .padding(30)
                closeButton.frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            }
            if current.kind == .live && (siblings.count > 1 || RecordCenter.canRecord(current)) { zapper }
            if let coming { nextUp(coming) }
            if let kidsNote {
                Text(kidsNote)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.ultraThinMaterial, in: Capsule())
                    .padding(.top, 50)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                    .allowsHitTesting(false)
                    .transition(.opacity)
            }
            TouchWatcher { still.touched() }.frame(width: 0, height: 0)
        }
        .statusBarHidden()
        .onAppear { still.start(hours: Prefs.shared.settings.stillWatchingHours) }
        .onChange(of: still.gaveUp) { _, gave in if gave { dismiss() } }
        .alert("Still watching?", isPresented: Binding(get: { still.asking }, set: { if !$0 { still.touched() } })) {
            Button("Keep watching") { still.touched() }
            Button("Stop", role: .cancel) { dismiss() }
        } message: {
            Text("It stops in a minute if nobody answers.")
        }
        .onAppear { library.started(current) }
        // Downloads wait while the provider streams (many allow one stream at once).
        .onChange(of: current.url, initial: true) { _, url in DownloadCenter.shared.streaming(!url.hasPrefix("file:")) }
        .onDisappear { DownloadCenter.shared.streaming(false) }
        .task(id: current.id) { await resolve() }
        .sheet(isPresented: $showList) {
            PlayerChannelList(channels: siblings, current: current) { switchTo($0) }
                .presentationDetents([.medium, .large])
        }
        .onChange(of: sleep.fired) { _, fired in if fired { dismiss() } }
        .task { await kidsClock() }
    }

    /// Once a second in the Kids profile: time watched, "10 minutes left", and time up or bedtime. What's
    /// on finishes first when it ends within 20 minutes, then playing stops with the friendly page.
    private func kidsClock() async {
        guard Prefs.shared.kidsActive else { return }
        let clock = KidsClock.shared
        // Nothing new starts once time is up or at bedtime.
        if let block = clock.state(Prefs.shared.settings).block { stopForKids(block); return }
        var warned = false
        var finishing: KidsTime.Block?
        var finishAt: Int64 = 0
        while !Task.isCancelled {
            if PlayState.playing() { clock.watched(1_000) }
            let st = clock.state(Prefs.shared.settings)
            if let left = st.minutesLeft, (1...10).contains(left), !warned, st.block == nil {
                warned = true
                show(left == 1 ? "1 minute of watching left today" : "\(left) minutes of watching left today")
            }
            if let block = st.block {
                let now = Int64(Date().timeIntervalSince1970 * 1000)
                if let waiting = finishing {
                    if finishAt > 0 && now >= finishAt { stopForKids(waiting); return }
                } else if current.kind != .live, let rest = PlayState.left(), (0...KidsTime.graceMs).contains(rest) {
                    // A film or episode that ends soon finishes first (its end closes the player).
                    finishing = block
                    finishAt = now + rest + 5_000
                    show("That's all after this one")
                } else if current.kind == .live, let prog = library.nowPlaying(current),
                          (0...KidsTime.graceMs).contains(prog.stop - now) {
                    finishing = block
                    finishAt = prog.stop
                    show("That's all after \u{201C}\(prog.title)\u{201D}")
                } else {
                    stopForKids(block)
                    return
                }
            }
            try? await Task.sleep(nanoseconds: 1_000_000_000)
        }
    }

    private func show(_ note: String) {
        withAnimation { kidsNote = note }
        Task {
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            withAnimation { if kidsNote == note { kidsNote = nil } }
        }
    }

    private func stopForKids(_ block: KidsTime.Block) {
        coming = nil
        KidsClock.shared.stop(block)
        dismiss()
    }

    private func switchTo(_ wanted: Channel) {
        guard wanted.id != current.id else { return }
        let ch = DownloadCenter.shared.playable(wanted)
        coming = nil
        current = ch
        problem = nil
        if Portal.parseLink(ch.url) == nil {
            resolved = ch
            useVLC = Sources.vlcAvailable && Sources.prefersVLC(ch)
        } else {
            resolved = nil
        }
        library.started(ch)
    }

    private func resolve() async {
        guard resolved == nil else { return }
        do {
            let r = try await library.playable(current)
            useVLC = Sources.vlcAvailable && Sources.prefersVLC(r)
            resolved = r
        } catch {
            problem = error.localizedDescription
        }
    }

    private var closeButton: some View {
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

    private func step(_ by: Int) {
        let list = siblings
        guard let i = list.firstIndex(where: { $0.id == current.id }), !list.isEmpty else { return }
        switchTo(list[(i + by + list.count) % list.count])
    }

    /// Up, list and down, on the right edge.
    private var zapper: some View {
        HStack {
            Spacer()
            VStack(spacing: 18) {
                if siblings.count > 1 {
                    Button { step(-1) } label: { Image(systemName: "chevron.up") }
                        .accessibilityLabel("Previous channel")
                    Button { showList = true } label: { Image(systemName: "list.bullet") }
                        .accessibilityLabel("Channels")
                }
                if RecordCenter.canRecord(current) {
                    Menu {
                        RecordMenu(channel: current)
                    } label: {
                        Image(systemName: RecordCenter.shared.busyNow(current.id) == nil ? "record.circle" : "record.circle.fill")
                            .foregroundStyle(RecordCenter.shared.busyNow(current.id) == nil ? Color.white : Color.red)
                    }
                    .accessibilityLabel(RecordCenter.shared.busyNow(current.id) == nil ? "Record" : "Recording")
                }
                Menu {
                    SleepMenu(sleep: sleep)
                } label: {
                    Image(systemName: sleep.endsAt == nil ? "moon.zzz" : "moon.zzz.fill")
                }
                .accessibilityLabel("Sleep timer")
                if siblings.count > 1 {
                    Button { step(1) } label: { Image(systemName: "chevron.down") }
                        .accessibilityLabel("Next channel")
                }
            }
            .font(.title3)
            .foregroundStyle(.white)
            .padding(.vertical, 16)
            .padding(.horizontal, 12)
            .background(.ultraThinMaterial, in: Capsule())
            .padding(.trailing, 12)
        }
    }

    /// Saves where [item] was left; made when its player opens, so a switch to the next episode keeps them apart.
    private func stopped(for item: Channel) -> (Int64, Int64, Bool) -> Void {
        let library = self.library
        return { pos, dur, ended in library.stopped(item, at: pos, of: dur, ended: ended) }
    }

    /// A film or episode played to the end: the next episode comes after a short countdown.
    private func finished() {
        guard Prefs.shared.settings.autoNextEpisode, let next = library.nextEpisode(after: current) else { return }
        // Kids' time is up: the episode that just ended was the last one.
        if Prefs.shared.kidsActive, KidsClock.shared.state(Prefs.shared.settings).block != nil { return }
        coming = next
    }

    private func nextUp(_ next: Channel) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Next episode").font(.caption).foregroundStyle(.secondary)
            Text(next.name).font(.headline).lineLimit(2)
            HStack {
                Button("Play now") { switchTo(next) }.buttonStyle(.borderedProminent)
                Button("Cancel") { coming = nil }.buttonStyle(.bordered)
            }
        }
        .foregroundStyle(.white)
        .padding(16)
        .frame(maxWidth: 320, alignment: .leading)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        .task(id: next.id) {
            try? await Task.sleep(nanoseconds: 8_000_000_000)
            if !Task.isCancelled, coming?.id == next.id { switchTo(next) }
        }
    }

    @ViewBuilder private func vlc(_ ch: Channel) -> some View {
        #if canImport(MobileVLCKit)
        VLCPlayerView(channel: ch, title: title, startAt: library.resumeAt(current),
                      stopped: stopped(for: current), finished: finished) { dismiss() }
        #else
        EmptyView()
        #endif
    }

    private var title: String {
        if current.kind == .live, let now = library.nowPlaying(current) { return "\(current.name) · \(now.title)" }
        return current.name
    }

    private func system(_ ch: Channel) -> some View {
        ZStack(alignment: .topLeading) {
            SystemPlayer(channel: ch, title: current.name, subtitle: library.nowPlaying(current)?.title,
                         startAt: library.resumeAt(current), stopped: stopped(for: current), finished: finished) {
                if Sources.vlcAvailable { useVLC = true }
            }
            .ignoresSafeArea()
            closeButton
        }
    }
}

/// The live channels of the group, with what's on, to jump to one.
struct PlayerChannelList: View {
    let channels: [Channel]
    let current: Channel
    let pick: (Channel) -> Void
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollViewReader { reader in
                List(channels) { ch in
                    Button {
                        pick(ch)
                        dismiss()
                    } label: {
                        HStack(spacing: 12) {
                            Logo(url: ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo, name: ch.name)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(ch.name).lineLimit(1)
                                if let now = library.nowPlaying(ch) {
                                    Text(now.title).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                                }
                            }
                            Spacer()
                            if ch.id == current.id {
                                Image(systemName: "speaker.wave.2.fill").foregroundStyle(Theme.accent)
                                    .accessibilityLabel("Playing")
                            }
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .id(ch.id)
                }
                .listStyle(.plain)
                .onAppear { reader.scrollTo(current.id, anchor: .center) }
            }
            .navigationTitle(current.group)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }
}

/// Stops playback after a while, for falling asleep to the TV.
@Observable
@MainActor
final class SleepTimer {
    private(set) var endsAt: Date?
    private(set) var fired = false
    @ObservationIgnored private var task: Task<Void, Never>?

    func set(minutes: Int?) {
        task?.cancel()
        guard let minutes else { endsAt = nil; return }
        let end = Date().addingTimeInterval(Double(minutes) * 60)
        endsAt = end
        task = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(minutes) * 60 * 1_000_000_000)
            guard !Task.isCancelled else { return }
            self?.fired = true
        }
    }
}

struct SleepMenu: View {
    let sleep: SleepTimer

    private func label(_ m: Int) -> String {
        switch m {
        case ..<60: "\(m) minutes"
        case 60: "1 hour"
        case 90: "1 hour 30 minutes"
        default: "\(m / 60) hours"
        }
    }

    var body: some View {
        if let end = sleep.endsAt {
            Text("Stops at \(end.formatted(date: .omitted, time: .shortened))")
            Button("Turn off the sleep timer", role: .destructive) { sleep.set(minutes: nil) }
        }
        ForEach([15, 30, 45, 60, 90, 120], id: \.self) { m in
            Button(label(m)) {
                sleep.set(minutes: m)
            }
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
    /// Played to the end.
    var finished: () -> Void = {}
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
        let prefs = Prefs.shared.settings
        vc.videoGravity = [AVLayerVideoGravity.resizeAspect, .resize, .resizeAspectFill][prefs.aspect]
        let item = AVPlayerItem(asset: Sources.asset(for: channel))
        if prefs.bigBuffer { item.preferredForwardBufferDuration = channel.kind == .live ? 20 : 40 }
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
        if !prefs.audioLang.isEmpty {
            player.setMediaSelectionCriteria(
                AVPlayerMediaSelectionCriteria(preferredLanguages: [prefs.audioLang], preferredMediaCharacteristics: nil),
                forMediaCharacteristic: .audible)
        }
        if prefs.subtitlesOn {
            player.setMediaSelectionCriteria(
                AVPlayerMediaSelectionCriteria(preferredLanguages: [prefs.subtitleLang], preferredMediaCharacteristics: nil),
                forMediaCharacteristic: .legible)
        }
        vc.player = player
        let c = context.coordinator
        c.stopped = stopped
        let finished = self.finished
        c.endWatch = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { _ in
            c.ended = true
            finished()
        }
        if startAt > 0 {
            player.seek(to: CMTime(value: startAt, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .positiveInfinity)
        }
        player.play()
        PlayState.set(c, playing: { [weak player] in player?.timeControlStatus == .playing }, left: { [weak player] in
            guard let p = player, let item = p.currentItem else { return nil }
            let dur = item.duration.seconds, pos = p.currentTime().seconds
            guard dur.isFinite, pos.isFinite, dur > 0 else { return nil }
            return Int64(max(dur - pos, 0) * 1000)
        })
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {}

    static func dismantleUIViewController(_ vc: AVPlayerViewController, coordinator: Coordinator) {
        PlayState.clear(coordinator)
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
    /// The player picked in Settings decides first: "vlc" always, "apple" unless Apple's can't open the link at all.
    @MainActor static func prefersVLC(_ ch: Channel) -> Bool {
        let choice = Prefs.shared.settings.player
        if choice == "vlc" { return true }
        let raw = ch.url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let u = URL(string: raw), let scheme = u.scheme?.lowercased() else { return true }
        if scheme != "http" && scheme != "https" { return scheme != "file" }
        if choice == "apple" { return false }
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

/// "Still watching?": asks after the hours set in Settings without a touch, and gives up a minute later.
@Observable
@MainActor
final class StillWatching {
    private(set) var asking = false
    private(set) var gaveUp = false
    @ObservationIgnored private var hours = 0
    @ObservationIgnored private var task: Task<Void, Never>?

    func start(hours: Int) {
        self.hours = hours
        touched()
    }

    func touched() {
        task?.cancel()
        asking = false
        guard hours > 0 else { return }
        let wait = UInt64(hours) * 3_600 * 1_000_000_000
        task = Task { [weak self] in
            try? await Task.sleep(nanoseconds: wait)
            guard !Task.isCancelled else { return }
            self?.asking = true
            try? await Task.sleep(nanoseconds: 60 * 1_000_000_000)
            guard !Task.isCancelled else { return }
            self?.gaveUp = true
        }
    }
}

/// Tells of every touch on the screen (the players' own controls included), without taking any.
struct TouchWatcher: UIViewRepresentable {
    let touched: () -> Void

    final class Spy: UIView, UIGestureRecognizerDelegate {
        var touched: () -> Void = {}
        private var recognizer: UILongPressGestureRecognizer?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if let r = recognizer { r.view?.removeGestureRecognizer(r); recognizer = nil }
            guard let window else { return }
            let r = UILongPressGestureRecognizer(target: self, action: #selector(seen(_:)))
            r.minimumPressDuration = 0
            r.cancelsTouchesInView = false
            r.delaysTouchesBegan = false
            r.delaysTouchesEnded = false
            r.delegate = self
            window.addGestureRecognizer(r)
            recognizer = r
        }

        @objc private func seen(_ r: UIGestureRecognizer) {
            if r.state == .began { touched() }
        }

        func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }
        func gestureRecognizer(_ g: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool { false }
        func gestureRecognizer(_ g: UIGestureRecognizer, shouldRequireFailureOf other: UIGestureRecognizer) -> Bool { false }
    }

    func makeUIView(context: Context) -> Spy {
        let v = Spy()
        v.isUserInteractionEnabled = false
        v.touched = touched
        return v
    }

    func updateUIView(_ v: Spy, context: Context) { v.touched = touched }

    static func dismantleUIView(_ v: Spy, coordinator: ()) { v.removeFromSuperview() }
}
