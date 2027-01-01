import AVKit
import PlayerCore
import SwiftUI

/// Full-screen playback, in the look Ahmed picked on Dec 26: held sideways the picture fills the screen with named
/// buttons under it, and the subtitles, sound and channel lists open beside the picture; held upright the picture is at
/// the top and the channels (or the episodes) under it. The buttons are the app's own over both players: Apple's for
/// what it can open, VLC for the rest (.ts links, .mkv films, rtmp/udp), and also when Apple's gives up on a link.
///
/// This file is what the page knows and does; PlayerControls.swift draws the buttons over the picture and
/// PlayerPanels.swift the lists.
struct PlayerScreen: View {
    @Environment(\.dismiss) var dismiss
    @Environment(Library.self) var library
    @State var current: Channel
    /// [current] as the player opens it (a MAC portal's link is asked for first).
    @State var resolved: Channel?
    @State var problem: String?
    @State var useVLC: Bool
    /// The player that is on.
    @State var holder = PlayerHolder()
    /// Both players were tried and neither started it.
    @State var gaveUp = false
    /// The players already tried on this channel ("vlc", "apple", "buffer"), so each is tried once.
    @State private var tried: Set<String> = []
    /// Pause and rewind live TV: the channel read into a buffer on this iPhone, and the address VLC plays it from.
    @State var shift: Timeshift?
    @State private var shiftURL: String?
    @State private var shiftEpoch = 0
    /// What VLC may open now: through the buffer or straight, decided before VLC is made. (It used to open the channel
    /// itself first and again through the buffer: two connections for every channel, which a subscription of one
    /// refuses, and twice the wait: Ahmed's "very slow", Dec 25.)
    @State private var routed = ""
    /// The connection is weak: live channels read more ahead before they start, for as long as the player is open.
    @State private var steady = false
    /// When what's on was asked for, to know how long it took; nil once it has started.
    @State private var askedAt: Date? = Date()

    /// Came from Live TV's small picture, already playing: used once, for the first picture here.
    @State private var carried: LiveCarry?

    /// The list that is open beside or under the picture.
    @State var panel: PlayerPanel?
    /// The small strip or menu over the picture's foot.
    @State var tool: PlayerTool?
    /// Arranging the buttons, and how often they were changed (the row reads them again).
    @State var arranging = false
    @State var arranged = 0
    /// The channels along the bottom, after a swipe up.
    @State var strip = false
    /// Which channels the lists show, and the group the player was opened in (its button stays first).
    @State var source: ChannelSource
    @State var startGroup: String
    /// The list the last channel was picked from: the next and previous ones follow it.
    @State private var queue: [Channel] = []
    /// Nothing on the screen answers but the lock itself.
    @State var locked = false
    @State var lockShown = false
    /// The iPhone is held upright.
    @State var upright = true
    /// Turned sideways by the full screen button, not by the hand: closing turns it back first.
    @State var turned = false
    /// An iPad held upright, with the picture on the whole screen.
    @State var filled = false
    @State private var lastTap: (side: Int, at: Date, chrome: Bool) = (0, .distantPast, true)
    @State private var jumped: Int?

    @State var sleep = SleepTimer()
    @State private var still = StillWatching()
    /// Series: the episode that starts by itself in a few seconds.
    @State private var coming: Channel?
    @State private var comingIn = 8
    /// A short note ("10 minutes of watching left today") for a few seconds.
    @State private var note: String?
    /// Two to four channels at once, while on.
    @State var multi: [Channel]?
    @State var pickingSecond = false
    /// Skip intro: what the show learned, and the button while it's up.
    @State private var intro = IntroWatch()
    /// Subtitles found online, drawn over the picture.
    @State var subs = SubtitleState()
    @State var findingSubs = false
    @State var fixingGuide = false
    @State private var touches = 0
    @State var chrome = true
    /// Paused for five seconds with no touch: a page about what's paused (Android 8.71, NuvioTV).
    @State private var pausePage = false
    /// A swipe setting the brightness or the sound, and its level.
    /// The speed it had before a finger rested on the picture (double speed while it does).
    @State var hurried: Float?
    @State var hurryEnded = Date.distantPast
    @State private var swipeLevel: (PlayerSwipes.Kind, Double)?
    /// Chromecast: connected, and what was sent to it.
    @State private var cast = CastCenter.shared
    /// A Chromecast plays it: nothing is open here, so the subscription's one connection is the Chromecast's.
    @State var away = false
    /// The channel goes on in the small window over other apps: Apple's player reads this iPhone's buffer of it.
    @State var floating = false
    @State private var appleURL: String?
    @State private var afterMini = false
    /// Where a film goes on after its connection was lost.
    @State private var goOnAt: Int64?
    /// It played before it stopped: tried again by itself.
    @State private var comesBack = false
    /// What the provider says about it, when nothing plays.
    @State var why: String?
    /// The film's year, length and story.
    @State var film: VodInfo?

    init(channel: Channel) {
        if let b = Self.beside { _multi = State(initialValue: [channel, b]) }
        #if DEBUG
        _panel = State(initialValue: UserDefaults.standard.string(forKey: "openPanel").flatMap(PlayerPanel.init(rawValue:)))
        _strip = State(initialValue: UserDefaults.standard.bool(forKey: "openStrip"))
        _fixingGuide = State(initialValue: UserDefaults.standard.bool(forKey: "fixGuide"))
        if UserDefaults.standard.bool(forKey: "zoomTest") { PictureSize.set(TrackMemory.key(channel), 2) }
        _tool = State(initialValue: UserDefaults.standard.string(forKey: "openTool").flatMap(PlayerTool.init(rawValue:)))
        #endif
        _current = State(initialValue: channel)
        _source = State(initialValue: .group(channel.group))
        _startGroup = State(initialValue: channel.group)
        // The same channel in the bar or the small window: the player is only made bigger.
        let mini = MiniPlayer.shared
        if mini.carry?.channel.id == channel.id { LiveCarry.toPlayer = mini.hand() }
        let c = LiveCarry.forPlayer(channel)
        let vlc = c.map { $0.way != .apple } ?? (Sources.vlcAvailable && Sources.prefersVLC(channel))
        // Another channel there: its connection is let go of first.
        let opens = c?.resolved ?? (Portal.parseLink(channel.url) == nil && !mini.on ? channel : nil)
        _resolved = State(initialValue: opens)
        _useVLC = State(initialValue: vlc)
        if let c {
            _carried = State(initialValue: c)
            _shift = State(initialValue: c.shift)
            _shiftURL = State(initialValue: c.shiftURL)
            _routed = State(initialValue: Self.route(c.resolved, vlc))
            _askedAt = State(initialValue: c.shows ? nil : c.askedAt)
            _tried = State(initialValue: c.way == .buffer ? [] : (c.way == .vlc ? ["buffer"] : (Sources.prefersVLC(c.resolved) ? ["buffer", "vlc"] : [])))
        }
        let demo = UserDefaults.standard.integer(forKey: "demoMulti")
        if demo > 1, UserDefaults.standard.bool(forKey: "demo") {
            let group = Library.shared.groupItems(.live, channel.group)
            _multi = State(initialValue: Array(group.prefix(min(demo, MultiView.maxScreens))))
        }
    }

    /// Pictures of the screens keep the buttons up.
    private var hold: Bool {
        UserDefaults.standard.bool(forKey: "keepButtons") || UserDefaults.standard.bool(forKey: "playLive")
    }

    /// The channels to switch through: the list this one was picked from, or its group.
    var siblings: [Channel] {
        guard current.kind == .live else { return [] }
        if queue.contains(where: { $0.id == current.id }) { return queue }
        return library.groupItems(.live, current.group)
    }

    // MARK: The page

    var body: some View {
        watching(changing(opening(frame)))
            .alert("Still watching?", isPresented: Binding(get: { still.asking }, set: { if !$0 { still.touched() } })) {
                Button("Keep watching") { still.touched() }
                Button("Stop", role: .cancel) { dismiss() }
            } message: {
                Text("It stops in a minute if nobody answers.")
            }
            .sheet(isPresented: $fixingGuide) { WrongGuideView(channel: current) }
            .sheet(isPresented: $findingSubs) {
                SubtitleSearchView(channel: current, subs: subs)
                    .presentationDetents([.medium, .large])
            }
            .sheet(isPresented: $arranging) {
                NavigationStack {
                    PlayerButtonsPage(live: current.kind == .live) { arranged += 1 }
                        .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { arranging = false } } }
                }
                .presentationDetents([.medium, .large])
            }
            .sheet(isPresented: $pickingSecond) {
                MultiPicker(startGroup: current.group, taken: [current.id], saved: { multi = $0 }) { ch in
                    library.started(ch)
                    multi = [current, ch]
                }
                .presentationDetents([.medium, .large])
            }
    }

    private var frame: some View {
        GeometryReader { geo in
            let ins = geo.safeAreaInsets
            let full = CGSize(width: geo.size.width + ins.leading + ins.trailing, height: geo.size.height + ins.top + ins.bottom)
            page(full, ins)
                .ignoresSafeArea()
                .onChange(of: full, initial: true) { _, s in upright = s.height > s.width }
        }
        .background(Color.black.ignoresSafeArea())
        .environment(\.colorScheme, .dark)
        .modifier(DarkPlayer())
        // Buttons and lists around a picture: larger words than this push each other out.
        .dynamicTypeSize(...DynamicTypeSize.xxLarge)
        .statusBarHidden(!upright || filled)
        .persistentSystemOverlays(upright ? .automatic : .hidden)
        .defersSystemGestures(on: upright ? [] : .bottom)
        // Swipe in from the left edge to close the player, as a page goes back.
        .modifier(EdgeSwipeToClose(on: !locked) { close() })
    }

    /// Everything on the screen. [full] is the whole screen, [ins] the parts the camera and the home bar need.
    @ViewBuilder private func page(_ full: CGSize, _ ins: EdgeInsets) -> some View {
        let tall = full.height > full.width && !filled
        let side: CGFloat = !tall && panel != nil ? min(full.width * 0.44, 340) + ins.trailing : 0
        let pic = tall ? CGSize(width: full.width, height: min(full.width * 9 / 16, full.height * 0.45).rounded())
            : CGSize(width: full.width - side - (panel == nil ? 0 : ins.leading), height: full.height)
        // Beside an open list the picture stands clear of the camera.
        let left = !tall && panel != nil ? ins.leading : 0
        ZStack(alignment: .topLeading) {
            Color.black
            if multi != nil {
                MultiView(channels: Binding(get: { multi ?? [] }, set: { multi = $0 }), safe: ins) { keep in
                    multi = nil
                    if keep.id != current.id { switchTo(keep) }
                }
            } else {
                // Always in this place, so turning the iPhone never opens the channel again.
                picture(tall, ins)
                    .frame(width: pic.width, height: pic.height)
                    .clipped()
                    .padding(.top, tall ? ins.top : 0)
                    .padding(.leading, left)
                if tall {
                    underPicture()
                        .frame(width: full.width, height: max(full.height - ins.top - pic.height, 0))
                        .padding(.top, ins.top + pic.height)
                } else if let panel {
                    openPanel(panel, tall: false)
                        .padding(.top, max(ins.top, 12))
                        .padding(.trailing, ins.trailing)
                        .frame(width: side, height: full.height)
                        .background(PlayerStyle.sheet)
                        .frame(maxWidth: .infinity, alignment: .trailing)
                }
            }
            TouchWatcher {
                still.touched()
                touches += 1
            }
            .frame(width: 0, height: 0)
            if multi == nil {
                PlayerSwipes(area: CGRect(x: left, y: tall ? ins.top : 0, width: pic.width, height: pic.height), tall: tall,
                             on: !locked && !strip && !pausePage && !findingSubs && !pickingSecond,
                             sideways: { by in if current.kind == .live && siblings.count > 1 { step(by) } },
                             up: { if current.kind == .live { openStrip() } },
                             down: { close() },
                             holds: current.kind != .live && started && !away && tool == nil,
                             buttons: chrome,
                             held: { hurry($0) }) { kind, level in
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
        }
        .frame(width: full.width, height: full.height)
    }

    /// The picture with all that is drawn on it.
    private func picture(_ tall: Bool, _ ins: EdgeInsets) -> some View {
        ZStack {
            Color.black
            if let resolved, !away {
                ZStack {
                    Color.black
                    if !useVLC || routed == route(resolved) { engine(resolved) }
                }
                .id(engineId)
                .task(id: engineId) { await watchStart(resolved) }
            }
            if current.kind != .live && subs.on { SubtitleOverlay(subs: subs, bottom: linesUp(tall)) }
            LiveCaptionOverlay(bottom: linesUp(tall))
            GeometryReader { g in
                Color.clear.contentShape(Rectangle())
                    .gesture(SpatialTapGesture().onEnded { tapped($0.location.x, g.size.width) })
                    .accessibilityElement()
                    .accessibilityLabel(chrome ? "Hide the buttons" : "Show the buttons")
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { withAnimation { chrome.toggle() } }
            }
            if let problem {
                VStack(spacing: 8) {
                    Image(systemName: "exclamationmark.triangle").font(.title)
                    Text(problem).font(.subheadline).multilineTextAlignment(.center)
                }
                .foregroundStyle(.white)
                .padding(30)
                .allowsHitTesting(false)
            }
            if gaveUp { notPlaying(tall) }
            WithPlayer(model: holder.model) { m in
                let waiting = (m.buffering || m.failed || !m.playing && askedAt != nil) && !gaveUp && problem == nil
                ZStack {
                    if (chrome || gaveUp || away) && !locked {
                        controls(m, tall: tall, ins: ins, waiting: waiting).transition(.opacity)
                    } else if waiting {
                        ProgressView().controlSize(.large).tint(.white)
                    }
                    if tall && !chrome { ThinProgress(channel: current, clock: m.clock) }
                }
            }
            if away { CastingCard(device: cast.device ?? "your Chromecast", title: title, tall: tall) { cast.stop() } }
            if locked { lockCover(ins) }
            if let jumped {
                Label(jumped > 0 ? "+10 s" : "\u{2212}10 s", systemImage: jumped > 0 ? "goforward.10" : "gobackward.10")
                    .font(.headline).foregroundStyle(.white)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.black.opacity(0.6), in: Capsule())
                    .frame(maxWidth: .infinity, alignment: jumped > 0 ? .trailing : .leading)
                    .padding(.horizontal, tall ? 24 : 90)
                    .allowsHitTesting(false)
            }
            if hurried != nil {
                Label("2×", systemImage: "forward.fill")
                    .font(.subheadline.weight(.bold)).foregroundStyle(.white)
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(.black.opacity(0.6), in: Capsule())
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, tall ? 14 : 60)
                    .allowsHitTesting(false)
                    .transition(.opacity)
                    .accessibilityLabel("Double speed")
            }
            if let swipe = swipeLevel {
                SwipeLevelBadge(level: swipe.1)
                    .frame(maxHeight: .infinity, alignment: .top)
                    .padding(.top, tall ? 14 : 60)
                    .allowsHitTesting(false)
                    .transition(.opacity)
            }
            if let note {
                Text(note)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(.black.opacity(0.7), in: Capsule())
                    .padding(.top, tall ? 14 : 50).padding(.horizontal, 20)
                    .frame(maxHeight: .infinity, alignment: .top)
                    .allowsHitTesting(false)
                    .transition(.opacity)
            }
            if let coming { nextUp(coming, tall) }
            if coming == nil, !locked, let target = intro.offer {
                Button {
                    intro.skip(current, to: target)
                } label: {
                    Label("Skip intro", systemImage: "forward.end.fill")
                        .font(.headline)
                        .foregroundStyle(.black)
                        .padding(.horizontal, 18).padding(.vertical, 12)
                        .background(.white, in: Capsule())
                }
                .padding(.trailing, tall ? 14 : max(ins.trailing, 24)).padding(.bottom, tall ? 44 : 120)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                .transition(.opacity)
            }
        }
    }

    /// Another one of these is another player.
    private var engineId: String { current.id + (floating ? "~small" : (useVLC ? "~vlc" : "~apple")) + "\(shiftEpoch)" }

    /// How far above the picture's foot the app's own subtitle lines stand: over the buttons while they're up.
    private func linesUp(_ tall: Bool) -> CGFloat {
        if tall { return tool != nil ? 66 : (chrome ? 44 : 14) }
        if tool != nil && tool != .more && tool != .about { return 178 }
        return strip ? 190 : (chrome && !locked ? 122 : 34)
    }

    // MARK: Touches

    /// One tap shows or hides the buttons, at once. A second one on the same side goes ten seconds back or ahead.
    /// Double speed for as long as a finger rests on the picture, then the speed it had.
    func hurry(_ on: Bool) {
        if on {
            let m = holder.model
            guard hurried == nil, current.kind != .live, m.meansToPlay else { return }
            withAnimation(.easeOut(duration: 0.15)) {
                hurried = m.rate
                chrome = false
            }
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            UserDefaults.standard.set(9, forKey: "holdHints")
            m.setRate(2)
        } else if let was = hurried {
            holder.model.setRate(was)
            hurryEnded = Date()
            withAnimation(.easeOut(duration: 0.15)) { hurried = nil }
        }
    }

    var resting: Bool { hurried != nil || Date().timeIntervalSince(hurryEnded) < 0.3 }

    /// Said once the buttons have gone, on the first two films: nothing on the screen shows that it can be done.
    private func hintHold() {
        let d = UserDefaults.standard, told = d.integer(forKey: "holdHints")
        guard told < 2, current.kind != .live, started, !away, note == nil, holder.model.seekable, holder.model.meansToPlay else { return }
        d.set(told + 1, forKey: "holdHints")
        show("Touch and hold the picture for 2× speed")
    }

    private func tapped(_ x: CGFloat, _ width: CGFloat) {
        // The finger lifted after holding isn't a tap.
        if resting { return }
        if locked {
            withAnimation(.easeOut(duration: 0.15)) { lockShown = true }
            return
        }
        if strip {
            withAnimation(.easeOut(duration: 0.2)) { strip = false; chrome = false }
            return
        }
        if tool != nil {
            withAnimation(.easeOut(duration: 0.2)) { tool = nil }
            return
        }
        let side = x < width * 0.33 ? -1 : (x > width * 0.67 ? 1 : 0)
        let now = Date()
        let canJump = current.kind == .live ? shift != nil : holder.model.seekable
        if side != 0, side == lastTap.side, canJump, now.timeIntervalSince(lastTap.at) < 0.35 {
            chrome = lastTap.chrome
            lastTap.at = now
            jump(side * 10)
            jumped = side
            Task {
                try? await Task.sleep(for: .milliseconds(700))
                if lastTap.at == now { jumped = nil }
            }
            return
        }
        lastTap = (side, now, chrome)
        withAnimation(.easeOut(duration: 0.15)) { chrome.toggle() }
    }

    func openStrip() {
        withAnimation(.easeOut(duration: 0.2)) {
            panel = nil
            tool = nil
            strip = true
            chrome = true
        }
    }

    func jump(_ seconds: Int) {
        if current.kind != .live { holder.model.jump(Int64(seconds)); return }
        guard let shift else { return }
        goTo(shift.openedAt + max(PlayState.position() ?? 0, 0) + Int64(seconds) * 1000)
    }

    func lock() {
        withAnimation(.easeOut(duration: 0.2)) {
            locked = true
            lockShown = true
            chrome = false
            panel = nil
            tool = nil
            strip = false
        }
    }

    /// The arrow at the top: the iPhone turns back first when the full screen button turned it.
    func leave() {
        if filled { filled = false; return }
        if turned && !upright {
            turned = false
            ScreenTurn.to(.portrait)
        } else {
            close()
        }
    }

    /// Closing: Live TV's page takes the picture back, small and still playing, when it was opened from there.
    func close() {
        let m = holder.model
        // In the small window it goes on while you go through the app.
        if m.isSmall, let a = m as? AppleModel {
            holder.handedBack = m
            m.letGo()
            SmallWindow.shared.keep(a, shift, current)
            shift = nil
            dismiss()
            return
        }
        let toStage = LiveCarry.stageWaits && LivePreviewGate.shared.wanted
        if toStage || (MiniPlayer.look != .off && !Prefs.shared.kidsActive), multi == nil, current.kind == .live, !current.id.hasPrefix("cu:"),
           let r = resolved, started, !floating, cast.device == nil,
           !(Prefs.shared.kidsActive && KidsClock.shared.state(Prefs.shared.settings).block != nil) {
            let way: LiveCarry.Way = !useVLC ? .apple : (shift == nil ? .vlc : .buffer)
            let c = LiveCarry(channel: current, resolved: r, way: way, model: m, shift: shift, shiftURL: shiftURL)
            holder.handedBack = m
            m.letGo()
            shift = nil
            if toStage { LiveCarry.toStage = c } else { MiniPlayer.shared.keep(c, sleepAt: sleep.endsAt) }
        }
        dismiss()
    }

    func fullScreen() {
        if UIDevice.current.userInterfaceIdiom == .pad {
            filled = true
        } else {
            turned = true
            ScreenTurn.to(.landscapeRight)
        }
    }

    /// Picked from a list: the arrows and swipes go on in that list.
    func pick(_ ch: Channel, from list: [Channel]) {
        queue = list
        switchTo(ch)
    }

    /// One of the last channels: the next and previous ones are those of the list on now when it's in it, else its own group's.
    func pickLast(_ ch: Channel) {
        let now = siblings
        pick(ch, from: now.contains { $0.id == ch.id } ? now : library.openItems(.live, ch.group))
    }

    /// A second channel to open beside the first (a match's "Add a second match").
    static var beside: Channel?

    // MARK: What goes on while it's open

    /// What happens as it opens, closes and changes channel (in pieces: one long chain is too much for Swift to read).
    private func opening(_ page: some View) -> some View {
        page
            .onAppear {
                still.start(hours: Prefs.shared.settings.stillWatchingHours)
                if cast.device != nil { castNow() }
                Self.beside = nil
                library.started(current)
                SmallWindow.shared.end()
                if let at = MiniPlayer.shared.takeSleep(), at > Date(), carried != nil { sleep.set(minutes: max(1, Int(at.timeIntervalSinceNow / 60))) }
                if MiniPlayer.shared.on { afterMini = true; MiniPlayer.shared.close() }
                LivePreviewGate.shared.playersOpen += 1
                #if DEBUG
                SelfTest.screen = self
                if UserDefaults.standard.bool(forKey: "stageBack") {
                    Task {
                        try? await Task.sleep(for: .seconds(7))
                        PlayCheck.small("full screen: \(type(of: holder.model)) at \(holder.model.positionMs) ms, closing")
                        close()
                    }
                }
                if UserDefaults.standard.bool(forKey: "turn") {
                    Task {
                        // (Asked while the app is still opening, iOS lets it pass.)
                        for _ in 0..<4 {
                            try? await Task.sleep(for: .seconds(2))
                            if upright { fullScreen() }
                        }
                    }
                }
                #endif
            }
            .onDisappear {
                LiveCaptions.shared.stop()
                LivePreviewGate.shared.playersOpen = max(0, LivePreviewGate.shared.playersOpen - 1)
                if LivePreviewGate.shared.playersOpen == 0 { LastPlace.playing = nil; ReminderCard.shared.several = false }
                DownloadCenter.shared.streaming(MiniPlayer.shared.on || SmallWindow.shared.on)
                stopShift()
                if turned { ScreenTurn.to(.portrait) }
            }
            .onChange(of: current.id, initial: true) { ShortGuide.shared.want(current); LastPlace.playing = current }
            .onChange(of: multi != nil, initial: true) { _, on in ReminderCard.shared.several = on }
            // Downloads wait while the provider streams (many allow one stream at once).
            .onChange(of: current.url, initial: true) { _, url in DownloadCenter.shared.streaming(!url.hasPrefix("file:")) }
            .onChange(of: (resolved?.id ?? "") + (useVLC ? "~vlc" : ""), initial: true) { _, _ in
                if let r = resolved, useVLC, multi == nil, !away, shift?.capture.url != r.url.trimmingCharacters(in: .whitespacesAndNewlines) {
                    startShift(r)
                } else if (!useVLC && !floating) || resolved == nil {
                    stopShift()
                }
                if let r = resolved { routed = route(r) }
            }
    }

    private func changing(_ page: some View) -> some View {
        page
            .onChange(of: multi == nil) { _, single in if !single { stopShift() } }
            .onChange(of: upright) { _, up in
                guard up else { return }
                Task {
                    // While it turns, the size can say "upright" for a moment.
                    try? await Task.sleep(for: .milliseconds(400))
                    guard upright else { return }
                    turned = false
                    strip = false
                    // Upright the channels and episodes are on the page already.
                    if panel == .channels || panel == .episodes { panel = nil }
                }
            }
            .onChange(of: current.id) { subs.off(); goOnAt = nil; why = nil }
            // A reminder or Siri asked for something while this is open.
            .onChange(of: library.forOpenPlayer, initial: true) { _, ch in
                guard let ch else { return }
                library.forOpenPlayer = nil
                multi = nil
                switchTo(ch)
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.didEnterBackgroundNotification)) { _ in
                keepPlace()
                Disk.flush()
            }
            .onChange(of: still.gaveUp) { _, gave in if gave { dismiss() } }
            .onChange(of: sleep.fired) { _, fired in if fired { dismiss() } }
            .onChange(of: cast.device) { old, new in
                if old == nil && new != nil { castNow() }
                if new == nil && away { backHere() }
            }
            .onChange(of: resolved?.id) { _, _ in if cast.device != nil { castNow() } }
    }

    private func watching(_ page: some View) -> some View {
        page
            .task(id: current.id) { await resolve() }
            .task(id: current.id) { await intro.watch(current, in: library.currentId) }
            .task(id: current.id) { await watchHealth(current) }
            .task(id: current.id) { await keepAlive(current) }
            .task(id: current.id) { await library.loadEpisodes(for: current) }
            .task(id: current.id) {
                film = nil
                if current.kind == .movie { film = await library.filmInfo(current) }
            }
            #if DEBUG
            .task { await PlayCheck.rewind(self) }
            #endif
            .task { await watchPrayers() }
            .task { await kidsClock() }
            .task {
                var n = 0
                while !Task.isCancelled {
                    cast.refresh()
                    n += 1
                    if away, n % 15 == 0, current.kind != .live { library.keepPlace(current, at: cast.ms, of: cast.length) }
                    try? await Task.sleep(nanoseconds: 1_000_000_000)
                }
            }
            .task(id: touches) { await waitForPause() }
            .task(id: touches) { await hideButtons() }
    }

    /// Paused for five seconds and nothing touched: the page about what's paused. Held upright the channels are there.
    private func waitForPause() async {
        if pausePage { withAnimation(.easeOut(duration: 0.2)) { pausePage = false } }
        // Screenshots: "-pausePage YES" shows the page at once.
        if UserDefaults.standard.bool(forKey: "pausePage") {
            withAnimation { pausePage = true; chrome = false }
            return
        }
        try? await Task.sleep(for: .seconds(5))
        while !Task.isCancelled {
            let paused = multi == nil && !upright && !locked && panel == nil && !strip && !findingSubs
                && !PlayState.playing() && PlayState.position() != nil && !holder.model.buffering
            if paused != pausePage {
                withAnimation(.easeInOut(duration: 0.35)) {
                    pausePage = paused
                    if paused { chrome = false }
                }
            }
            try? await Task.sleep(for: .seconds(1))
        }
    }

    /// The buttons go after a while without a touch: never while something is being chosen or a finger is on the
    /// screen, nor before the picture is there.
    private func hideButtons() async {
        try? await Task.sleep(nanoseconds: 4_500_000_000)
        while !Task.isCancelled && (hold || (panel != nil && !upright) || strip || MenuWatch.open || TouchWatcher.down || (!started && !gaveUp)) {
            try? await Task.sleep(for: .milliseconds(700))
        }
        if !Task.isCancelled {
            withAnimation { chrome = false; lockShown = false; tool = nil }
            hintHold()
        }
    }

    /// A Chromecast is connected: what's open goes to it (its own link) and this player pauses. A download or
    /// a link only this iPhone can reach plays here as before.
    private func castNow() {
        guard multi == nil, let r = resolved else { return }
        if cast.sentId == r.id { leaveToTV(); return }
        guard cast.canSend(r) else {
            if away { away = false; retryChannel() }
            show("This one can't go to a Chromecast, so it plays here (downloads stay on this \(Device.word)).")
            return
        }
        let was = away
        let from = r.kind == .live ? 0 : ((away ? nil : PlayState.position()).flatMap { $0 > 0 ? $0 : nil } ?? library.resumeAt(current))
        leaveToTV()
        Task {
            // This iPhone's connection is closed first, for a subscription that allows one.
            if !was { try? await Task.sleep(for: .milliseconds(1000)) }
            guard away, resolved?.id == r.id, cast.device != nil else { return }
            if !cast.send(r, from: from) { backHere() }
        }
    }

    private func leaveToTV() {
        away = true
        askedAt = nil
        gaveUp = false
        tool = nil
        panel = nil
        strip = false
        stopShift()
    }

    /// The Chromecast stopped: it goes on here, a film where the TV was.
    private func backHere() {
        guard away else { return }
        away = false
        if current.kind != .live, cast.ms > 0 { goOnAt = cast.ms }
        Task {
            try? await Task.sleep(for: .milliseconds(800))
            if !away { retryChannel() }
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

    func show(_ text: String) {
        withAnimation { self.note = text }
        Task {
            try? await Task.sleep(nanoseconds: 5_000_000_000)
            withAnimation { if note == text { note = nil } }
        }
    }

    private func stopForKids(_ block: KidsTime.Block) {
        coming = nil
        KidsClock.shared.stop(block)
        dismiss()
    }

    /// [passing]: reached with a swipe or the next button; it counts as watched after ten seconds there.
    func switchTo(_ wanted: Channel, passing: Bool = false) {
        guard wanted.id != current.id else { return }
        let ch = DownloadCenter.shared.playable(wanted)
        coming = nil
        current = ch
        floating = false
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
        guard passing else { return library.started(ch) }
        Task {
            try? await Task.sleep(for: .seconds(10))
            if current.id == ch.id { library.started(ch) }
        }
    }

    private func resolve() async {
        guard resolved == nil else { return }
        // (Through the buffer a refusal is asked again at once, so only the other ways wait for the mini player's connection.)
        if afterMini {
            afterMini = false
            if current.kind != .live || Prefs.shared.settings.liveBuffer == "off" { try? await Task.sleep(for: .milliseconds(700)) }
        }
        do {
            let r = try await library.playable(current)
            useVLC = Sources.vlcAvailable && Sources.prefersVLC(r)
            resolved = r
        } catch {
            problem = error.localizedDescription
        }
    }

    func step(_ by: Int) {
        let list = siblings
        guard let i = list.firstIndex(where: { $0.id == current.id }), list.count > 1 else { return }
        // Past the provider's headings ("#### SPORTS ####") and the channels known not to work.
        let dead = library.deadNow()
        var j = i
        for _ in 1 ..< list.count {
            j = (j + by + list.count) % list.count
            if !list[j].isSeparator && !dead.contains(list[j].id) { switchTo(list[j], passing: true); return }
        }
    }

    /// Two to four live channels at once; not in the Kids profile.
    var canMulti: Bool { current.kind == .live && !Prefs.shared.kidsActive && !library.items(.live).isEmpty }

    /// Saves where [item] was left; made when its player opens, so a switch to the next episode keeps them apart.
    private func stopped(for item: Channel) -> (Int64, Int64, Bool) -> Void {
        let library = self.library
        return { pos, dur, ended in library.stopped(item, at: pos, of: dur, ended: ended) }
    }

    /// A film or episode played to the end: the next episode comes after a short countdown.
    private func finished() {
        // Kids' time is up: the episode that just ended was the last one.
        if Prefs.shared.kidsActive, KidsClock.shared.state(Prefs.shared.settings).block != nil { return }
        guard let next = library.nextEpisode(after: current) else {
            // Nothing after it: back to its page, not a black screen.
            let id = current.id
            Task {
                try? await Task.sleep(for: .seconds(1))
                if current.id == id, holder.model.ended, multi == nil { dismiss() }
            }
            return
        }
        coming = next
    }

    private func nextUp(_ next: Channel, _ tall: Bool) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(Prefs.shared.settings.autoNextEpisode ? "Next episode in \(max(comingIn, 1))" : "Next episode").font(.caption).monospacedDigit()
                .foregroundStyle(.secondary)
            Text(next.shownName).font(.headline).lineLimit(2)
            HStack {
                Button("Play now") { switchTo(next) }.buttonStyle(.borderedProminent)
                Button("Cancel") { coming = nil }.buttonStyle(.bordered)
            }
        }
        .foregroundStyle(.white)
        .padding(16)
        .frame(maxWidth: 320, alignment: .leading)
        .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 16))
        .padding(tall ? 10 : 24)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
        .task(id: next.id) {
            guard Prefs.shared.settings.autoNextEpisode else { return }
            for left in stride(from: 8, to: 0, by: -1) {
                comingIn = left
                try? await Task.sleep(for: .seconds(1))
                if Task.isCancelled { return }
            }
            if coming?.id == next.id { switchTo(next) }
        }
    }

    private func route(_ ch: Channel) -> String { Self.route(ch, useVLC) }
    private static func route(_ ch: Channel, _ vlc: Bool) -> String { "\(ch.id)|\(ch.url)|\(vlc)" }

    /// How much VLC reads ahead: a live channel starts after a second's worth (VLC's own measure); more when it keeps
    /// stopping, or with the big buffer picked in Settings.
    private static var slowHosts: Set<String> = []

    private func caching(_ ch: Channel) -> Int {
        let big = Prefs.shared.settings.bigBuffer
        if ch.kind != .live { return big ? 5000 : 1500 }
        // Shorter than VLC's usual second: what's read ahead is waited for at every change of channel. A provider whose
        // channels stood still at that gets the second back.
        return big ? 6000 : (steady ? 3000 : Self.slowHosts.contains(BlockedNames.host(ch.url) ?? "") ? 1200 : 600)
    }

    /// The channel stood still twice: opened again a few seconds back in the buffer, with more read ahead.
    private func steadier() {
        guard !steady else { return }
        steady = true
        if current.kind == .live, let h = resolved.flatMap({ BlockedNames.host($0.url) }) { Self.slowHosts.insert(h) }
        if let shift { shiftURL = shift.at(max(nowMs() - 4_000, shift.oldest() ?? 0)) }
        shiftEpoch += 1
    }

    /// The small window over other apps. Apple's player does it by itself; a channel VLC plays goes on in Apple's player,
    /// read from the buffer on this iPhone (the provider sees the same one connection).
    func goSmall() {
        let m = holder.model
        if m.canSmallWindow { m.smallWindow(); return }
        guard let shift, !floating else { return }
        Task {
            guard let url = await shift.forApple(m.positionMs) else {
                show("This channel's kind of picture or sound can't go in a small window.")
                return
            }
            guard self.shift === shift, !floating else { return }
            appleURL = url
            askedAt = Date()
            floating = true
            useVLC = false
        }
    }

    /// The small window closed, or couldn't open: VLC again, live.
    func backFromSmall(_ words: String?) {
        guard floating else { return }
        floating = false
        askedAt = Date()
        useVLC = true
        shiftURL = shift?.live()
        shiftEpoch += 1
        if let words { show(words) }
    }

    /// A film's place, kept while it plays.
    private func keepPlace() {
        let m = holder.model
        if current.kind != .live { library.keepPlace(current, at: m.positionMs, of: m.clock.length) }
    }

    /// Once it plays: when the picture stands still though nobody paused it (the internet was lost, the provider cut it
    /// off), it's opened again by itself, a film where it was. Three times in three minutes, then the page says so.
    private func keepAlive(_ ch: Channel) async {
        var last: Int64 = -1, still = 0, sinceKept = 0
        var tries: [Date] = []
        // What played and then stopped for good is tried again by itself for a while: 8 s, 15 s, then every half minute.
        var place: Int64 = 0, later = 0
        comesBack = false
        while !Task.isCancelled {
            try? await Task.sleep(for: .seconds(1))
            guard !Task.isCancelled, current.id == ch.id else { return }
            if gaveUp, comesBack, multi == nil, cast.device == nil, resolved != nil {
                for _ in 0 ..< (later == 0 ? 8 : (later == 1 ? 15 : 30)) where gaveUp {
                    try? await Task.sleep(for: .seconds(1))
                    if Task.isCancelled || current.id != ch.id { return }
                }
                guard gaveUp, Net.shared.online else { continue }
                later += 1
                if later >= 20 { comesBack = false }
                if ch.kind != .live { goOnAt = place }
                last = -1
                still = 0
                retryChannel()
                continue
            }
            guard multi == nil, askedAt == nil, !gaveUp, !away, !SoundWatch.shared.interrupted, problem == nil, coming == nil, cast.device == nil, resolved != nil,
                  UIApplication.shared.applicationState == .active || holder.model.isSmall else { still = 0; last = -1; continue }
            let m = holder.model
            let live = ch.kind == .live
            let at = m.positionMs
            let over = m.failed || (live && m.ended)
            if !over {
                if m.ended || !m.meansToPlay { still = 0; continue }
                if at != last {
                    if at > 0 { last = at; place = at; comesBack = true; if later > 0 && !gaveUp { later = 0; tries = [] } }
                    still = 0
                    sinceKept += 1
                    if sinceKept >= 45 { sinceKept = 0; keepPlace() }
                    continue
                }
                still += 1
                // The buffer behind it is still coming in: VLC is only catching its breath.
                if still < (live ? 12 : 20) { continue }
            }
            if !Net.shared.online {
                show("No internet connection. It goes on by itself when it's back.")
                while !Net.shared.online && !Task.isCancelled { try? await Task.sleep(for: .seconds(1)) }
                try? await Task.sleep(for: .seconds(2))
                if Task.isCancelled || current.id != ch.id { return }
            }
            tries = tries.filter { Date().timeIntervalSince($0) < 180 }
            guard tries.count < 3 else { gaveUp = true; continue }
            tries.append(Date())
            show("Reconnecting…")
            await openAgain(ch, at: last)
            still = 0
            last = -1
        }
    }

    /// The same thing from the provider afresh; a film at [at].
    private func openAgain(_ ch: Channel, at: Int64) async {
        guard let r = resolved else { return }
        askedAt = Date()
        tried = []
        if ch.kind != .live { goOnAt = max(at, 0) }
        floating = false
        routed = ""
        stopShift()
        shiftEpoch += 1
        // The provider counts the lost connection for a moment still.
        try? await Task.sleep(for: .milliseconds(1200))
        guard !Task.isCancelled, current.id == ch.id else { return }
        useVLC = Sources.vlcAvailable && Sources.prefersVLC(r)
        if useVLC { startShift(r) }
        routed = route(r)
        shiftEpoch += 1
    }

    /// Why nothing plays, from what the provider says about the subscription.
    private func findWhy() async {
        why = nil
        guard Net.shared.online, let p = library.current, !p.isCombined, p.isPortal || p.type == .xtream else { return }
        guard let a = await library.account(p) else {
            why = "Your provider's server isn't answering. Nothing is wrong on this \(Device.word)."
            return
        }
        if let end = a.expires, end < nowMs() {
            why = "Your subscription ended on \(Date(timeIntervalSince1970: Double(end) / 1000).formatted(date: .long, time: .omitted))."
        } else if !a.isActive {
            why = "Your provider says this subscription is: \(a.status)."
        } else if let on = a.active, let most = a.max, most > 0, on >= most {
            why = "Your subscription plays on \(most) \(most == 1 ? "device" : "devices") at once, and it's in use now. Stop it on the other one, then try again."
        } else {
            why = current.kind == .live ? "Your subscription is fine: this channel is off at your provider for now."
                : "Your subscription is fine: your provider doesn't have this one's file for now."
        }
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

    /// To [time] in the buffer (as far as it keeps), or back to live near its end.
    func goTo(_ time: Int64) {
        guard let shift else { return }
        if time > nowMs() - 5_000 { goLive(); return }
        shiftURL = shift.at(max(time, shift.oldest() ?? 0))
        shiftEpoch += 1
    }

    /// Back to live from the buffer.
    func goLive() {
        guard let shift else { return }
        shiftURL = shift.live()
        shiftEpoch += 1
    }

    /// The player for [ch]: made when its place on the page is, and stopped with it.
    private func engine(_ ch: Channel) -> some View {
        let item = current
        let at = goOnAt ?? library.resumeAt(item)
        let done = stopped(for: item)
        return EngineView(holder: holder, ended: { if item.kind != .live { finished() } }, appeared: {
            // The next pictures are this page's own.
            carried = nil
            if LiveCarry.toPlayer?.channel.id == item.id { LiveCarry.toPlayer = nil }
        }) {
            let hop: ((Int) -> Void)? = item.kind == .live && siblings.count > 1 ? { step($0) } : nil
            if let c = carried, c.channel.id == item.id {
                c.model.step = hop
                c.model.picture = item.logo
                c.model.needsMore = { steadier() }
                c.model.gaveUp = { otherPlayer() }
                c.model.title = title
                return c.model
            }
            if floating, let appleURL {
                var source = ch
                source.url = appleURL
                let m = AppleModel(channel: source, title: item.shownName, subtitle: library.nowPlaying(item)?.title, startAt: 0)
                m.smallWhenReady = true
                m.gaveUp = { backFromSmall("This channel can't go in a small window.") }
                m.smallEnded = { _ in backFromSmall(nil) }
                return m
            }
            #if canImport(MobileVLCKit)
            if useVLC {
                var source = ch
                if let u = shiftURL, shift?.capture.url == ch.url.trimmingCharacters(in: .whitespacesAndNewlines) { source.url = u }
                let m = VLCModel(channel: source, startAt: at, caching: caching(ch))
                m.step = hop
                m.picture = item.logo
                m.needsMore = { steadier() }
                m.stopped = done
                m.title = title
                return m
            }
            #endif
            let m = AppleModel(channel: ch, title: item.shownName, subtitle: library.nowPlaying(item)?.title, startAt: at)
            m.step = hop
            m.picture = item.logo
            m.stopped = done
            m.gaveUp = { otherPlayer() }
            return m
        }
    }

    var title: String {
        if current.kind == .live, let now = library.nowPlaying(current) { return "\(current.name) · \(now.title)" }
        return current.shownName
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
                PlayCheck.started(ch, useVLC ? (shift == nil ? "VLC" : "VLC through the buffer") : "Apple's player", holder)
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
    var started: Bool {
        guard PlayState.playing() else { return false }
        return !useVLC || (PlayState.position() ?? 0) > 0 || holder.model.hasPicture
    }

    /// The player in use couldn't start it: the other one tries (VLC with the original link, Apple's with
    /// the HLS form), and when both have tried, a note says so.
    private func otherPlayer() {
        if floating { backFromSmall("This channel can't go in a small window."); return }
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

    private func notPlaying(_ tall: Bool) -> some View {
        // With no internet the channel isn't at fault: say so, and try again by itself once it's back.
        let offline = !Net.shared.online
        return VStack(spacing: tall ? 7 : 12) {
            if !tall { Image(systemName: offline ? "wifi.slash" : "antenna.radiowaves.left.and.right.slash").font(.largeTitle) }
            Text(offline ? "No internet connection" : (current.kind == .live ? "This channel isn't playing right now" : "This isn't playing right now")).font(.headline)
            Text(offline ? "It plays again by itself as soon as the \(Device.word) is back online."
                         : why ?? "Asking your provider why…")
                .font(tall ? .footnote : .subheadline).foregroundStyle(.secondary).multilineTextAlignment(.center)
            if comesBack && !offline {
                Text("It's tried again by itself in a moment.").font(.footnote).foregroundStyle(.secondary)
            }
            Button("Try Again") { retryChannel() }
                .buttonStyle(.borderedProminent)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 30).padding(.top, tall ? 34 : 0)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.black)
        .task {
            guard offline else {
                await findWhy()
                if why == nil { why = "Both players tried it. The provider may be down, or it may be off for now." }
                return
            }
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
        problem = nil
        // A MAC portal's links last a short while: a new one is asked for.
        if Portal.parseLink(current.url) != nil { Task { await resolve() }; return }
        Task { @MainActor in
            useVLC = Sources.vlcAvailable && Sources.prefersVLC(ch)
            resolved = ch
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
    /// A finger is on the screen now.
    @MainActor static var down = false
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
            TouchWatcher.down = r.state == .began || r.state == .changed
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

    static func dismantleUIView(_ v: Spy, coordinator: ()) {
        TouchWatcher.down = false
        v.removeFromSuperview()
    }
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
                Text(now?.title ?? channel.shownName).font(.largeTitle.bold()).lineLimit(2).minimumScaleFactor(0.6)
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

/// The clock over the player's black page is white in light mode too. Set on the player's own page alone: SwiftUI's
/// preferredColorScheme reaches past a full-screen page, and the app behind it kept a wrong mode once it closed.
private struct DarkPlayer: ViewModifier {
    func body(content: Content) -> some View {
        content.background(DarkPage())
    }
}

private struct DarkPage: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> Holder { Holder() }
    func updateUIViewController(_ holder: Holder, context: Context) {}

    final class Holder: UIViewController {
        override func viewWillAppear(_ animated: Bool) {
            super.viewWillAppear(animated)
            var top: UIViewController = self
            while let up = top.parent { top = up }
            // Only a page of its own (the player's), never the app's first one.
            guard top.presentingViewController != nil, top.overrideUserInterfaceStyle != .dark else { return }
            top.overrideUserInterfaceStyle = .dark
            top.setNeedsStatusBarAppearanceUpdate()
        }
    }
}
