import AVKit
import PlayerCore
import SwiftUI
import TipKit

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
    /// Both players were tried and neither started it.
    @State private var gaveUp = false
    /// The players already tried on this channel ("vlc", "apple", "buffer"), so each is tried once.
    @State private var tried: Set<String> = []
    /// Pause and rewind live TV: the channel read into a buffer on this iPhone, and the address VLC plays it from.
    @State private var shift: Timeshift?
    @State private var shiftURL: String?
    @State private var shiftEpoch = 0
    /// What VLC may open now: through the buffer or straight, decided before VLC is made. (It used to open the channel
    /// itself first and again through the buffer: two connections for every channel, which a subscription of one
    /// refuses, and twice the wait: Ahmed's "very slow", Dec 25.)
    @State private var routed = ""
    /// The connection is weak: live channels read more ahead before they start, for as long as the player is open.
    @State private var steady = false
    /// The sound and subtitles list is open.
    @State private var options = false
    /// When what's on was asked for, to know how long it took; nil once it has started.
    @State private var askedAt: Date? = Date()
    @State private var showList = false
    @State private var sleep = SleepTimer()
    @State private var still = StillWatching()
    /// Series: the episode that starts by itself in a few seconds.
    @State private var coming: Channel?
    /// Kids profile: a short note ("10 minutes of watching left today") for a few seconds.
    @State private var kidsNote: String?
    /// Two to four channels at once, while on.
    @State private var multi: [Channel]?
    @State private var pickingSecond = false
    /// Skip intro: what the show learned, and the button while it's up.
    @State private var intro = IntroWatch()
    /// Subtitles found online, drawn over the picture; their button shows for a few seconds after a touch.
    @State private var subs = SubtitleState()
    @State private var findingSubs = false
    @State private var touches = 0
    @State private var chrome = true
    /// Paused for five seconds with no touch: a page about what's paused (Android 8.71, NuvioTV).
    @State private var pausePage = false
    /// A swipe setting the brightness or the sound, and its level.
    @State private var swipeLevel: (PlayerSwipes.Kind, Double)?
    /// Chromecast: connected, and what was sent to it.
    @State private var cast = CastCenter.shared

    init(channel: Channel) {
        #if DEBUG
        _options = State(initialValue: UserDefaults.standard.bool(forKey: "openOptions"))
        #endif
        _current = State(initialValue: channel)
        _resolved = State(initialValue: Portal.parseLink(channel.url) == nil ? channel : nil)
        _useVLC = State(initialValue: Sources.vlcAvailable && Sources.prefersVLC(channel))
        let demo = UserDefaults.standard.integer(forKey: "demoMulti")
        if demo > 1, UserDefaults.standard.bool(forKey: "demo") {
            let group = Library.shared.groupItems(.live, channel.group)
            _multi = State(initialValue: Array(group.prefix(min(demo, MultiView.maxScreens))))
        }
    }

    /// The channels to switch through: the live channel's group.
    private var siblings: [Channel] {
        guard current.kind == .live else { return [] }
        return library.groupItems(.live, current.group)
    }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if multi != nil {
                MultiView(channels: Binding(get: { multi ?? [] }, set: { multi = $0 })) { keep in
                    multi = nil
                    if keep.id != current.id { switchTo(keep) }
                }
            } else if let resolved {
                Group {
                    if useVLC && routed != route(resolved) {
                        ProgressView().controlSize(.large).tint(.white)
                    } else if useVLC {
                        vlc(resolved)
                    } else {
                        system(resolved)
                    }
                }
                .id(current.id + (useVLC ? "~vlc\(shiftEpoch)" : ""))
                .task(id: current.id + (useVLC ? "~vlc\(shiftEpoch)" : "~apple")) { await watchStart(resolved) }
                if gaveUp { notPlaying }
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
            if multi == nil && current.kind != .live && resolved != nil {
                if subs.on { SubtitleOverlay(subs: subs) }
                if chrome {
                    VStack(alignment: .trailing, spacing: 14) {
                        // With VLC there is one button for all of it, at the top.
                        if !useVLC {
                            SubtitleMenu(subs: subs, addonSubs: AddonStore.shared.subtitles[current.id] ?? []) { findingSubs = true }
                        }
                        CastButton()
                            .frame(width: 26, height: 26)
                            .padding(9)
                            .background(.ultraThinMaterial, in: Circle())
                    }
                    .padding(.trailing, 16).padding(.top, 70)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .transition(.opacity)
                }
            }
            if multi == nil && resolved != nil { LiveCaptionOverlay() }
            // With VLC, live captions are in its audio and subtitles menu at the top.
            if multi == nil && current.kind == .live && resolved != nil && chrome && !useVLC {
                LiveCaptionsMenu()
                    .padding(.trailing, 16).padding(.top, 70)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .transition(.opacity)
            }
            if multi == nil, let device = cast.device, resolved != nil, cast.sentId == resolved?.id {
                CastingCard(device: device, title: title) { cast.stop() }
            }
            if multi == nil && current.kind == .live { zapper }
            if NewLook.on && multi == nil && current.kind == .live && (chrome || UserDefaults.standard.bool(forKey: "playLive")) {
                liveCard
            }
            if let coming { nextUp(coming) }
            if multi == nil, coming == nil, let target = intro.offer {
                Button {
                    intro.skip(current, to: target)
                } label: {
                    Label("Skip intro", systemImage: "forward.end.fill")
                        .font(.headline)
                        .foregroundStyle(.black)
                        .padding(.horizontal, 18).padding(.vertical, 12)
                        .background(.white, in: Capsule())
                }
                .padding(.trailing, 24).padding(.bottom, 96)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                .transition(.opacity)
            }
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
            TouchWatcher {
                still.touched()
                touches += 1
            }
            .frame(width: 0, height: 0)
            if multi == nil {
                PlayerSwipes { kind, level in
                    withAnimation(.easeOut(duration: 0.15)) { swipeLevel = level.map { (kind, $0) } }
                }
                .frame(width: 0, height: 0)
            }
            if pausePage {
                PausePage(channel: current) {
                    PlayState.resume()
                    touches += 1
                }
                .transition(.opacity)
            }
            if let swipe = swipeLevel {
                SwipeLevelBadge(kind: swipe.0, level: swipe.1)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                    .padding(.top, 60)
                    .allowsHitTesting(false)
                    .transition(.opacity)
            }
        }
        .statusBarHidden()
        // Swipe in from the left edge to close the player, as a page goes back.
        .modifier(EdgeSwipeToClose { dismiss() })
        .onAppear { still.start(hours: Prefs.shared.settings.stillWatchingHours) }
        .onChange(of: still.gaveUp) { _, gave in if gave { dismiss() } }
        .alert("Still watching?", isPresented: Binding(get: { still.asking }, set: { if !$0 { still.touched() } })) {
            Button("Keep watching") { still.touched() }
            Button("Stop", role: .cancel) { dismiss() }
        } message: {
            Text("It stops in a minute if nobody answers.")
        }
        .onAppear { library.started(current); LivePreviewGate.shared.playersOpen += 1 }
        .onDisappear { LiveCaptions.shared.stop(); LivePreviewGate.shared.playersOpen = max(0, LivePreviewGate.shared.playersOpen - 1) }
        .onChange(of: current.id, initial: true) { ShortGuide.shared.want(current) }
        // Downloads wait while the provider streams (many allow one stream at once).
        .onChange(of: current.url, initial: true) { _, url in DownloadCenter.shared.streaming(!url.hasPrefix("file:")) }
        .onDisappear { DownloadCenter.shared.streaming(false) }
        .onDisappear { stopShift() }
        .onChange(of: (resolved?.id ?? "") + (useVLC ? "~vlc" : ""), initial: true) { _, _ in
            if let r = resolved, useVLC, multi == nil, shift?.capture.url != r.url.trimmingCharacters(in: .whitespacesAndNewlines) {
                startShift(r)
            } else if !useVLC || resolved == nil {
                stopShift()
            }
            if let r = resolved { routed = route(r) }
        }
        .onChange(of: multi == nil) { _, single in if !single { stopShift() } }
        .task(id: current.id) { await resolve() }
        .task(id: current.id) { await intro.watch(current, in: library.currentId) }
        .task(id: current.id) { await watchHealth(current) }
        .task(id: current.id) { await AddonSubtitles.auto(for: current, in: subs) }
        .task { await watchPrayers() }
        .task(id: touches) {
            if pausePage { withAnimation(.easeOut(duration: 0.2)) { pausePage = false } }
            // Screenshots: "-pausePage YES" shows the page at once.
            if UserDefaults.standard.bool(forKey: "pausePage") {
                withAnimation { pausePage = true; chrome = false }
                return
            }
            try? await Task.sleep(for: .seconds(5))
            while !Task.isCancelled {
                let paused = multi == nil && !PlayState.playing() && PlayState.position() != nil && !findingSubs && !showList && !options
                if paused != pausePage {
                    withAnimation(.easeInOut(duration: 0.35)) {
                        pausePage = paused
                        if paused { chrome = false }
                    }
                }
                try? await Task.sleep(for: .seconds(1))
            }
        }
        .task(id: touches) {
            // Over Apple's player every touch brings the buttons; over VLC a tap on the picture shows or hides them.
            if !useVLC { withAnimation { chrome = true } }
            try? await Task.sleep(nanoseconds: 4_500_000_000)
            // Never while something is being chosen, nor before the picture is there.
            while !Task.isCancelled && (options || showList || MenuWatch.open || (useVLC && !started && !gaveUp)) {
                try? await Task.sleep(for: .milliseconds(700))
            }
            if !Task.isCancelled { withAnimation { chrome = false } }
        }
        .onChange(of: current.id) { subs.off() }
        .sheet(isPresented: $findingSubs) {
            SubtitleSearchView(channel: current, subs: subs)
                .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $pickingSecond) {
            MultiPicker(startGroup: current.group, taken: [current.id]) { ch in
                library.started(ch)
                multi = [current, ch]
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showList) {
            PlayerChannelList(channels: siblings, current: current) { switchTo($0) }
                .presentationDetents([.medium, .large])
        }
        .onChange(of: sleep.fired) { _, fired in if fired { dismiss() } }
        .task { await kidsClock() }
        .task {
            while !Task.isCancelled {
                cast.refresh()
                try? await Task.sleep(nanoseconds: 1_000_000_000)
            }
        }
        .onChange(of: cast.device) { old, new in if old == nil && new != nil { castNow() } }
        .onChange(of: resolved?.id) { _, _ in if cast.device != nil { castNow() } }
    }

    /// A Chromecast is connected: what's open goes to it (its own link) and this player pauses. A download or
    /// a link only this iPhone can reach plays here as before.
    private func castNow() {
        guard multi == nil, let r = resolved, cast.sentId != r.id else { return }
        let from = r.kind == .live ? 0 : (PlayState.position() ?? library.resumeAt(current))
        if cast.send(r, from: from) {
            PlayState.pause()
        } else {
            show("This one can't go to a Chromecast, so it plays here (downloads stay on this iPhone).")
        }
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
        tried = []
        gaveUp = false
        askedAt = Date()
        chrome = true
        touches += 1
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

    @State private var streamInfo: [(String, String)]?

    /// Stream info, as Android's Player → Stream info: the picture's size, the rate, the player in use.
    private var infoButton: some View {
        Button { streamInfo = PlayState.info() } label: {
            Image(systemName: "info.circle")
                .font(.headline)
                .foregroundStyle(.white)
                .padding(12)
                .background(.ultraThinMaterial, in: Circle())
        }
        .accessibilityLabel("Stream info")
        .padding(.top, 8)
        .alert("Stream info", isPresented: Binding(get: { streamInfo != nil }, set: { if !$0 { streamInfo = nil } })) {
            Button("OK") {}
        } message: {
            Text((streamInfo ?? []).isEmpty ? "Nothing yet: the stream hasn't started." :
                    (streamInfo ?? []).map { "\($0.0): \($0.1)" }.joined(separator: "\n"))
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

    /// Two to four live channels at once; not in the Kids profile.
    private var canMulti: Bool { current.kind == .live && !Prefs.shared.kidsActive && !library.items(.live).isEmpty }

    /// Up, list and down, on the right edge.
    /// Live TV's buttons in one glass bar along the bottom, as the iPhone's own player keeps its controls: previous and
    /// next channel at the ends, the channel list, two at once, record, Chromecast and the sleep timer between. They
    /// fade with the other controls and come back with a touch.
    /// The new look: what's on, on a card above the buttons — the channel's logo on its colour, its name, the
    /// programme, how far in and what's next (iMPlayer's live screen).
    private var liveCard: some View {
        let now = library.nowPlaying(current)
        return HStack(spacing: 12) {
            Logo(url: current.logo.isEmpty ? (library.guideLogos[current.epgKey] ?? "") : current.logo, name: current.name)
            VStack(alignment: .leading, spacing: 3) {
                Text(current.name).font(.caption.weight(.semibold)).foregroundStyle(.white.opacity(0.75)).lineLimit(1)
                Text(now?.title ?? current.name).font(.headline).foregroundStyle(.white).lineLimit(1)
                if let now {
                    let len = Double(now.stop - now.start)
                    ProgressView(value: len > 0 ? min(max(Double(nowMs() - now.start) / len, 0), 1) : 0).tint(Theme.accent)
                    if let next = library.schedule(current).first(where: { $0.start >= now.stop }) {
                        Text("Next  \(next.title)").font(.caption).foregroundStyle(.white.opacity(0.6)).lineLimit(1)
                    }
                }
            }
        }
        .padding(12)
        .frame(maxWidth: 420)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .environment(\.colorScheme, .dark)
        .padding(.horizontal, 16)
        .padding(.bottom, 176)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        .allowsHitTesting(false)
        .transition(.opacity)
    }

    @ViewBuilder private var zapper: some View {
        if chrome || UserDefaults.standard.bool(forKey: "playLive") {
            HStack(spacing: 22) {
                if siblings.count > 1 {
                    Button { step(-1) } label: { Image(systemName: "chevron.backward") }
                        .accessibilityLabel("Previous channel")
                    Button { showList = true } label: { Image(systemName: "list.bullet") }
                        .accessibilityLabel("Channels")
                        .popoverTip(ChannelsTip(), arrowEdge: .bottom)
                }
                if shift != nil {
                    Button { rewind(30) } label: { Image(systemName: "gobackward.30") }
                        .accessibilityLabel("Back 30 seconds")
                    TimelineView(.periodic(from: .now, by: 1)) { _ in
                        let behind = shift?.behind(PlayState.position() ?? 0) ?? 0
                        if behind > 8_000 {
                            Button { goLive() } label: {
                                Text("Live · -\(Self.clock(behind))").font(.caption.weight(.semibold))
                            }
                            .accessibilityLabel("Back to live")
                        }
                    }
                }
                if canMulti {
                    Button { pickingSecond = true } label: { Image(systemName: "rectangle.split.2x1") }
                        .accessibilityLabel("Watch two at once")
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
                CastButton()
                    .frame(width: 24, height: 24)
                Menu {
                    SleepMenu(sleep: sleep)
                    Section("Back in…") {
                        ForEach([10, 15, 20, 30], id: \.self) { m in
                            Button("\(m) minutes") {
                                let ch = current
                                Task {
                                    if await ProgramReminders.backIn(ch, minutes: m) { dismiss() }
                                }
                            }
                        }
                    }
                } label: {
                    Image(systemName: sleep.endsAt == nil ? "moon.zzz" : "moon.zzz.fill")
                }
                .accessibilityLabel("Sleep timer and Back in")
                if siblings.count > 1 {
                    Button { step(1) } label: { Image(systemName: "chevron.forward") }
                        .accessibilityLabel("Next channel")
                }
            }
            .font(.title3)
            .foregroundStyle(.white)
            .padding(.vertical, 12)
            .padding(.horizontal, 20)
            .background(.ultraThinMaterial, in: Capsule())
            .padding(.bottom, 110)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
            .transition(.opacity)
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

    private func route(_ ch: Channel) -> String { "\(ch.id)|\(ch.url)|\(useVLC)" }

    /// How much VLC reads ahead: a live channel starts after a second's worth (VLC's own measure); more when it keeps
    /// stopping, or with the big buffer picked in Settings.
    private func caching(_ ch: Channel) -> Int {
        let big = Prefs.shared.settings.bigBuffer
        if ch.kind != .live { return big ? 5000 : 1500 }
        return big ? 6000 : (steady ? 3000 : 1000)
    }

    /// The channel stood still twice: opened again a few seconds back in the buffer, with more read ahead.
    private func steadier() {
        guard !steady else { return }
        steady = true
        if let shift { shiftURL = shift.at(max(nowMs() - 4_000, shift.oldest() ?? 0)) }
        shiftEpoch += 1
    }

    private func startShift(_ ch: Channel) {
        stopShift()
        guard Sources.vlcAvailable, !tried.contains("buffer"), let ts = Timeshift.open(ch) else { return }
        shift = ts
        shiftURL = ts.live()
        shiftEpoch += 1
    }

    private func stopShift() {
        shift?.close()
        shift = nil
        shiftURL = nil
    }

    /// Back [seconds] in the buffer (as far as it keeps).
    private func rewind(_ seconds: Int64) {
        guard let shift else { return }
        let showing = shift.openedAt + max(PlayState.position() ?? 0, 0)
        shiftURL = shift.at(max(showing - seconds * 1000, shift.oldest() ?? 0))
        shiftEpoch += 1
    }

    /// Back to live from the buffer.
    private func goLive() {
        guard let shift else { return }
        shiftURL = shift.live()
        shiftEpoch += 1
    }

    @ViewBuilder private func vlc(_ ch: Channel) -> some View {
        #if canImport(MobileVLCKit)
        let source: Channel = {
            guard let u = shiftURL, shift?.capture.url == ch.url.trimmingCharacters(in: .whitespacesAndNewlines) else { return ch }
            var c = ch
            c.url = u
            return c
        }()
        VLCPlayerView(channel: source, title: title, startAt: library.resumeAt(current), caching: caching(ch),
                      controls: $chrome, options: $options, subs: subs, findSubtitles: { findingSubs = true }, needsMore: { steadier() },
                      stopped: stopped(for: current), finished: finished) { dismiss() }
        #else
        EmptyView()
        #endif
    }

    private var title: String {
        if current.kind == .live, let now = library.nowPlaying(current) { return "\(current.name) · \(now.title)" }
        return current.name
    }

    /// Prayer times (Settings): a note at each prayer, and with "pause", what's playing pauses.
    private func watchPrayers() async {
        while !Task.isCancelled {
            guard Prefs.shared.settings.prayerMode != "off", let coming = PrayerCenter.next() else {
                try? await Task.sleep(for: .seconds(60))
                continue
            }
            let (p, when) = coming
            let wait = when.timeIntervalSinceNow
            if wait > 60 {
                // Look again in a while: the settings or the clock may change.
                try? await Task.sleep(for: .seconds(min(wait - 30, 600)))
                continue
            }
            try? await Task.sleep(for: .seconds(max(wait, 0)))
            if Task.isCancelled { return }
            let mode = Prefs.shared.settings.prayerMode
            guard mode != "off" else { continue }
            if mode == "pause" { PlayState.pause() }
            show("\(p.name) · \(PrayerCenter.label(p.minute))")
            try? await Task.sleep(for: .seconds(90))
        }
    }

    /// Channels that don't work: a live channel that plays, or one nothing could open (see DeadChannels).
    private func watchHealth(_ ch: Channel) async {
        guard ch.kind == .live, !ch.id.hasPrefix("cu:") else { return }
        gaveUp = false
        for _ in 0..<120 {
            try? await Task.sleep(for: .seconds(1))
            if Task.isCancelled || multi != nil || current.id != ch.id { return }
            if PlayState.playing() {
                library.livePlayed(ch)
                // Watched for two minutes: Home's "For this hour" learns it.
                try? await Task.sleep(for: .seconds(120))
                if !Task.isCancelled, multi == nil, current.id == ch.id, let scope = library.scope { HabitBook.record(ch, scope: scope) }
                return
            }
            if gaveUp { library.liveFailed(ch); return }
        }
    }

    /// Waits for what was opened to start. A player that reports it can't open the link, or that hasn't
    /// started after a while (a live channel 12 s, a film 25 s), hands over to the other player, once each.
    private func watchStart(_ ch: Channel) async {
        if askedAt != nil { PlayState.startedIn = nil }
        var left = ch.kind == .live ? 120 : 250
        var waitedMore = false
        while left > 0 {
            left -= 1
            // The channel is coming in and only VLC is slow to begin: more time, not a second connection.
            if left == 0, !waitedMore, useVLC, shift?.receiving == true { left = 100; waitedMore = true }
            try? await Task.sleep(for: .milliseconds(100))
            if Task.isCancelled || multi != nil || resolved?.id != ch.id { return }
            if started {
                if let asked = askedAt {
                    PlayState.startedIn = Int(Date().timeIntervalSince(asked) * 1000)
                    askedAt = nil
                }
                #if DEBUG
                PlayCheck.started(ch, useVLC ? (shift == nil ? "VLC" : "VLC through the buffer") : "Apple's player")
                #endif
                return
            }
            if useVLC && (PlayState.failed() || shift?.failed == true) { break }
        }
        if Task.isCancelled || started || resolved?.id != ch.id { return }
        otherPlayer()
    }

    /// The picture is moving: Apple's player says it's playing; VLC also has its clock past zero (it can say
    /// "playing" while still waiting for the stream).
    private var started: Bool {
        guard PlayState.playing() else { return false }
        return !useVLC || (PlayState.position() ?? 0) > 0
    }

    /// The player in use couldn't start it: the other one tries (VLC with the original link, Apple's with
    /// the HLS form), and when both have tried, a note says so.
    private func otherPlayer() {
        // Through the buffer first; when that didn't start, VLC plays the channel directly.
        if useVLC, shift != nil {
            tried.insert("buffer")
            stopShift()
            // A moment for the provider to count the buffer's connection as closed.
            routed = ""
            let ch = current.id
            Task {
                try? await Task.sleep(for: .milliseconds(1200))
                guard current.id == ch, let r = resolved, useVLC else { return }
                routed = route(r)
                shiftEpoch += 1
            }
            return
        }
        tried.insert(useVLC ? "vlc" : "apple")
        if useVLC, !tried.contains("apple") {
            useVLC = false
        } else if !useVLC, Sources.vlcAvailable, !tried.contains("vlc") {
            useVLC = true
        } else {
            gaveUp = true
        }
    }

    static func clock(_ ms: Int64) -> String {
        let s = Int(ms / 1000)
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }

    private var notPlaying: some View {
        // With no internet the channel isn't at fault: say so, and try again by itself once it's back.
        let offline = !Net.shared.online
        return VStack(spacing: 12) {
            Image(systemName: offline ? "wifi.slash" : "antenna.radiowaves.left.and.right.slash").font(.largeTitle)
            Text(offline ? "No internet connection" : "This channel isn't playing right now").font(.headline)
            Text(offline ? "It plays again by itself as soon as the iPhone is back online."
                         : "Both players tried it. The provider may be down, or the channel may be off for now.")
                .font(.subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
            Button("Try Again") { retryChannel() }
                .buttonStyle(.borderedProminent)
        }
        .foregroundStyle(.white)
        .padding(30)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.black)
        .task {
            guard offline else { return }
            while !Task.isCancelled && !Net.shared.online { try? await Task.sleep(for: .seconds(2)) }
            if !Task.isCancelled { retryChannel() }
        }
    }

    /// Both players start again on the same channel.
    private func retryChannel() {
        guard let ch = resolved else { return }
        tried = []
        gaveUp = false
        askedAt = Date()
        resolved = nil
        Task { @MainActor in
            useVLC = Sources.vlcAvailable && Sources.prefersVLC(ch)
            resolved = ch
        }
    }

    private func system(_ ch: Channel) -> some View {
        ZStack(alignment: .topLeading) {
            SystemPlayer(channel: ch, title: current.name, subtitle: library.nowPlaying(current)?.title,
                         startAt: library.resumeAt(current), stopped: stopped(for: current), finished: finished) {
                otherPlayer()
            }
            .ignoresSafeArea()
            HStack(spacing: 10) {
                closeButton
                if chrome { infoButton }
            }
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

/// Skip intro, as on Android: jumping ahead early in an episode (one drag, or several presses) teaches the
/// show's intro, and its next episodes offer "Skip intro" while it plays.
@Observable
@MainActor
final class IntroWatch {
    /// Where the button jumps to, while it's up.
    private(set) var offer: Int64?
    private var learner = IntroLearner()
    /// The episode whose intro was skipped (no button again in it).
    private var skippedFor: String?
    /// Our own Skip intro: nothing new to learn from that jump.
    private var skipping = false
    /// Which episode's watch set the jump hook (the one before may finish after the next one starts).
    private var turn = 0

    func skip(_ ch: Channel, to ms: Int64) {
        skippedFor = ch.id
        skipping = true
        offer = nil
        PlayState.seek(ms)
    }

    /// Once a second while [ch] plays: the button, and a skip to keep for the show.
    func watch(_ ch: Channel, in playlist: String?) async {
        learner.reset()
        offer = nil
        guard ch.kind == .series, let playlist, let key = Intros.showKey(seriesId: ch.seriesId, name: ch.name) else { return }
        turn += 1
        let mine = turn
        PlayState.jumped = { [weak self] from, to in
            guard let self else { return }
            if self.skipping {
                self.skipping = false
                return
            }
            self.learner.jumped(from: from, to: to, now: KidsClock.nowMs())
        }
        defer { if turn == mine { PlayState.jumped = { _, _ in } } }
        while !Task.isCancelled {
            try? await Task.sleep(nanoseconds: 1_000_000_000)
            if Task.isCancelled { break }
            if let learned = learner.take(now: KidsClock.nowMs()) {
                Prefs.shared.settings.intros[playlist, default: [:]][key] = learned
                skippedFor = ch.id // it was just skipped by hand
            }
            let known = Prefs.shared.settings.intros[playlist]?[key]
            if skippedFor != ch.id, PlayState.playing(), let pos = PlayState.position(), let left = PlayState.left(),
               Intros.offer(known, pos: pos, dur: pos + left), let known {
                if offer != known.end { offer = known.end }
            } else if offer != nil {
                offer = nil
            }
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
        var selectionWatch: NSObjectProtocol?
        var tick: Any?
        var lastWall: Int64 = 0
        var wasPlaying = false
        weak var player: AVPlayer?
        /// Where it was at the last tick, to know where a jump started.
        var lastMs: Int64 = -1
        /// Jumps count only once it has started where it should (not the jump to where it was left).
        var settled = false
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
        // The sound and subtitles last chosen for this series or channel come first (as with VLC), then Settings.
        let memoryKey = TrackMemory.key(channel)
        let kept = TrackMemory.get(memoryKey)
        let audioLang = kept.audio.flatMap(TrackMemory.language) ?? prefs.audioLang
        let subtitleLang: String? = kept.subtitle == "-" ? nil
            : (kept.subtitle.flatMap(TrackMemory.language) ?? (prefs.subtitlesOn ? prefs.subtitleLang : nil))
        if !audioLang.isEmpty {
            player.setMediaSelectionCriteria(
                AVPlayerMediaSelectionCriteria(preferredLanguages: [audioLang], preferredMediaCharacteristics: nil),
                forMediaCharacteristic: .audible)
        }
        if let subtitleLang, !subtitleLang.isEmpty {
            player.setMediaSelectionCriteria(
                AVPlayerMediaSelectionCriteria(preferredLanguages: [subtitleLang], preferredMediaCharacteristics: nil),
                forMediaCharacteristic: .legible)
        }
        vc.player = player
        let c = context.coordinator
        c.stopped = stopped
        let finished = self.finished
        c.selectionWatch = NotificationCenter.default.addObserver(forName: AVPlayerItem.mediaSelectionDidChangeNotification,
                                                                  object: item, queue: .main) { [weak item] _ in
            guard let item, c.settled else { return }
            Task { @MainActor in await TrackMemory.remember(item, key: memoryKey) }
        }
        c.endWatch = NotificationCenter.default.addObserver(forName: .AVPlayerItemDidPlayToEndTime, object: item, queue: .main) { _ in
            c.ended = true
            finished()
        }
        c.player = player
        if startAt > 0 {
            player.seek(to: CMTime(value: startAt, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .positiveInfinity) { _ in
                DispatchQueue.main.async { c.settled = true }
            }
        } else {
            c.settled = true
        }
        // A jump ahead or back by the person (the bar, or Apple's 10-second buttons): Skip intro learns
        // from it. Seen as the time moving much more than the clock did since the last look.
        c.tick = player.addPeriodicTimeObserver(forInterval: CMTime(value: 1, timescale: 2), queue: .main) { [weak c] t in
            guard let c, c.settled, t.seconds.isFinite, let p = c.player else { return }
            let ms = Int64(t.seconds * 1000)
            let wall = Int64(ProcessInfo.processInfo.systemUptime * 1000)
            if c.lastMs >= 0 {
                let expected = c.lastMs + (c.wasPlaying ? wall - c.lastWall : 0)
                if abs(ms - expected) > 3_000 {
                    let from = c.lastMs
                    MainActor.assumeIsolated { PlayState.jumped(from, ms) }
                }
            }
            c.lastMs = ms
            c.lastWall = wall
            c.wasPlaying = p.timeControlStatus == .playing
        }
        player.play()
        PlayState.set(c, playing: { [weak player] in player?.timeControlStatus == .playing }, left: { [weak player] in
            guard let p = player, let item = p.currentItem else { return nil }
            let dur = item.duration.seconds, pos = p.currentTime().seconds
            guard dur.isFinite, pos.isFinite, dur > 0 else { return nil }
            return Int64(max(dur - pos, 0) * 1000)
        }, position: { [weak player] in
            guard let t = player?.currentTime().seconds, t.isFinite else { return nil }
            return Int64(t * 1000)
        }, seek: { [weak player] ms in
            player?.seek(to: CMTime(value: ms, timescale: 1000), toleranceBefore: .zero, toleranceAfter: .zero)
        }, pause: { [weak player] in player?.pause() }, resume: { [weak player] in player?.play() })
        PlayState.info = { [weak player] in
            guard let item = player?.currentItem else { return [] }
            var out: [(String, String)] = [("Player", "Apple's player")]
            if let ms = PlayState.startedIn { out.append(("Started in", String(format: "%.1f s", Double(ms) / 1000))) }
            let size = item.presentationSize
            if size.width > 0 { out.append(("Picture", "\(Int(size.width)) × \(Int(size.height))")) }
            if let e = item.accessLog()?.events.last {
                if e.indicatedBitrate > 0 { out.append(("Stream rate", String(format: "%.1f Mb/s", e.indicatedBitrate / 1_000_000))) }
                if e.observedBitrate > 0 { out.append(("Your connection", String(format: "%.1f Mb/s", e.observedBitrate / 1_000_000))) }
                if e.numberOfDroppedVideoFrames > 0 { out.append(("Dropped frames", "\(e.numberOfDroppedVideoFrames)")) }
            }
            return out
        }
        return vc
    }

    func updateUIViewController(_ vc: AVPlayerViewController, context: Context) {}

    static func dismantleUIViewController(_ vc: AVPlayerViewController, coordinator: Coordinator) {
        PlayState.clear(coordinator)
        coordinator.watch = nil
        if let o = coordinator.endWatch { NotificationCenter.default.removeObserver(o) }
        if let o = coordinator.selectionWatch { NotificationCenter.default.removeObserver(o) }
        if let t = coordinator.tick { vc.player?.removeTimeObserver(t) }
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
        if ["m3u8", "m3u", "mp4", "m4v", "mov", "mp3", "aac", "m4a", "wav"].contains(ext) { return false }
        return true
    }

    /// What Apple's player is asked to open. Live channels go to VLC with their own ".ts" link first, as on
    /// Android; when Apple's player takes over, an Xtream channel is asked for in the HLS form (".m3u8").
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

/// A menu from one of the player's buttons is open: its button must stay, or the menu goes with it.
@MainActor
enum MenuWatch {
    static var open: Bool {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows).contains { w in
            w.subviews.contains { String(describing: type(of: $0)).contains("ContextMenu") }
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


/// The page shown while paused: what it is (its picture, name, story), and when it would end if it carried on now.
private struct PausePage: View {
    let channel: Channel
    let resume: () -> Void
    @Environment(Library.self) private var library
    @State private var info: VodInfo?

    var body: some View {
        let now = channel.kind == .live ? library.nowPlaying(channel) : nil
        let picture = info.map { !$0.backdrop.isEmpty ? $0.backdrop : $0.poster } ?? channel.logo
        let story = info?.plot.isEmpty == false ? info!.plot : (now?.desc ?? "")
        let left = PlayState.left()
        ZStack(alignment: .bottomLeading) {
            Color.black.opacity(0.88)
            if !picture.isEmpty {
                RemoteImage(url: picture, points: 600) { EmptyView() }
                    .blur(radius: 18).opacity(0.45).clipped()
            }
            LinearGradient(colors: [.clear, .black.opacity(0.85)], startPoint: .top, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 8) {
                Text("Paused").font(.subheadline.weight(.semibold)).foregroundStyle(.white.opacity(0.75))
                Text(now?.title ?? channel.name).font(.largeTitle.bold()).lineLimit(2).minimumScaleFactor(0.6)
                let meta = [info?.year ?? "", info?.genre ?? "", info.map { $0.rating.isEmpty ? "" : "★ \($0.rating)" } ?? ""]
                    .filter { !$0.isEmpty }.joined(separator: "  ·  ")
                if !meta.isEmpty { Text(meta).font(.subheadline).foregroundStyle(.white.opacity(0.8)) }
                if !story.isEmpty {
                    Text(story).font(.body).foregroundStyle(.white.opacity(0.85)).lineLimit(3).frame(maxWidth: 560, alignment: .leading)
                }
                if let left, left > 0 {
                    let end = Date().addingTimeInterval(Double(left) / 1000)
                    Text("Ends at \(end.formatted(date: .omitted, time: .shortened)) if you carry on now")
                        .font(.footnote.weight(.medium)).foregroundStyle(.white.opacity(0.75))
                }
                Button(action: resume) {
                    Label("Resume", systemImage: "play.fill").font(.headline)
                        .padding(.horizontal, 22).padding(.vertical, 12)
                        .background(.white, in: Capsule()).foregroundStyle(.black)
                }
                .buttonStyle(.plain)
                .padding(.top, 6)
            }
            .foregroundStyle(.white)
            .padding(28)
        }
        .ignoresSafeArea()
        .task(id: channel.id) {
            if channel.kind == .movie { info = await library.filmInfo(channel) }
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Paused, \(channel.name)")
    }
}
