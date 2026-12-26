import AVKit
import PlayerCore
import SwiftUI

/// The player's colours: plain, with no glass over the moving picture (blurring it costs power and smoothness).
enum PlayerStyle {
    static let sheet = Color(red: 0.105, green: 0.105, blue: 0.118)
    static let tile = Color.white.opacity(0.12)
    static let quiet = Color.white.opacity(0.62)
}

/// Turns the screen for the full screen button, and back.
@MainActor
enum ScreenTurn {
    static func to(_ mask: UIInterfaceOrientationMask) {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first else { return }
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
    }
}

// MARK: The buttons over the picture

extension PlayerScreen {
    /// Sideways: what's on at the top, the arrows and pause in the middle, the bar and the named buttons at the foot.
    /// Upright: the arrows and pause, and only what belongs to the picture; the rest is under it.
    @ViewBuilder func controls(_ m: PlayerModel, tall: Bool, ins: EdgeInsets, waiting: Bool) -> some View {
        ZStack {
            LinearGradient(colors: [.black.opacity(0.62), .black.opacity(0.12), .black.opacity(0.12), .black.opacity(0.6)],
                           startPoint: .top, endPoint: .bottom)
                .opacity(tall && tool != nil ? 0 : 1)
                .allowsHitTesting(false)
            // Darker under the names and the bar, so a subtitle of the film's own doesn't show through them.
            LinearGradient(colors: [.clear, .black.opacity(0.86), .black.opacity(0.92)], startPoint: .top, endPoint: .bottom)
                .opacity(tall && tool != nil ? 0 : 1)
                .frame(height: tall ? 58 : (panel == nil && !strip ? 112 : 64))
                .frame(maxHeight: .infinity, alignment: .bottom)
                .allowsHitTesting(false)
            if !gaveUp && problem == nil && !strip && !(tool != nil && (tall || tool == .more || tool == .about)) { middle(m, tall: tall, waiting: waiting) }
            VStack(spacing: 0) {
                // Upright the strip has the picture to itself.
                if !(tall && tool != nil) { topBar(m, tall: tall) }
                Spacer(minLength: 0)
                if let tool, !strip { toolView(tool, m, tall: tall).padding(.bottom, tall ? 2 : 8) }
                if strip && !tall {
                    ChannelStrip(source: $source, startGroup: startGroup, current: current) { pick($0, from: $1) }
                } else if !gaveUp && !(tall && tool != nil) {
                    bar(m, tall: tall)
                    if !tall && panel == nil { actions(m).padding(.top, 6) }
                }
            }
            .padding(.leading, tall ? 8 : (panel == nil ? max(ins.leading, 20) : 14))
            .padding(.trailing, tall ? 8 : (panel == nil ? max(ins.trailing, 20) : 14))
            .padding(.top, tall ? 4 : max(ins.top, 12))
            .padding(.bottom, tall ? 6 : max(ins.bottom - 6, 12))
        }
        .foregroundStyle(.white)
        .buttonStyle(.plain)
    }

    private func icon(_ symbol: String, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 18, weight: .semibold))
                .frame(width: 44, height: 44)
                .background(Self.glass, in: Circle())
                .contentShape(Circle())
        }
        .accessibilityLabel(label)
    }

    /// Behind the round buttons: dark enough to read over any picture (no blur, which costs power over video).
    static let glass = Color(red: 0.08, green: 0.08, blue: 0.094).opacity(0.55)

    private func topBar(_ m: PlayerModel, tall: Bool) -> some View {
        HStack(spacing: tall ? 7 : 10) {
            icon("chevron.down", "Close") { leave() }
            if !tall {
                if current.kind == .live {
                    ChannelTile(channel: current, index: siblings.firstIndex { $0.id == current.id } ?? 0, look: .none)
                        .frame(width: 58, height: 38)
                        .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
                }
                VStack(alignment: .leading, spacing: 1) {
                    Text(headline).font(.headline).lineLimit(1)
                    Text(underHeadline(m)).font(.footnote).foregroundStyle(.white.opacity(0.78)).lineLimit(1)
                }
                .padding(.leading, 4)
                .accessibilityElement(children: .combine)
            }
            Spacer(minLength: 8)
            if m.canSmallWindow || (shift != nil && !floating && AVPictureInPictureController.isPictureInPictureSupported()) {
                icon("pip.enter", "Small window") { goSmall() }
            }
            if m.isApple { AirPlayButton().frame(width: 44, height: 44).background(Self.glass, in: Circle()) }
            CastButton().frame(width: 44, height: 44).background(Self.glass, in: Circle())
            if !tall {
                if current.kind == .live {
                    let fav = library.isFavorite(current)
                    icon(fav ? "star.fill" : "star", fav ? "Remove from Favourites" : "Add to Favourites") { library.toggleFavorite(current) }
                }
                Menu { SleepMenu(sleep: sleep) } label: {
                    Image(systemName: sleep.endsAt == nil ? "moon.zzz" : "moon.zzz.fill").font(.system(size: 17, weight: .semibold))
                        .frame(width: 44, height: 44).background(Self.glass, in: Circle()).contentShape(Circle())
                }
                .accessibilityLabel("Sleep timer")
            }
            if tall {
                icon("arrow.up.left.and.arrow.down.right", "Full screen") { fullScreen() }
            } else {
                icon("lock.open", "Lock the buttons") { lock() }
            }
        }
    }

    /// The programme on a channel, or the film's name.
    var headline: String {
        current.kind == .live ? (library.nowPlaying(current)?.title ?? current.name) : current.name
    }

    /// "Sport 1 · FHD · 38 min left", "2025 · 1 h 52 min".
    func underHeadline(_ m: PlayerModel) -> String {
        var parts: [String] = []
        if current.kind == .live {
            let now = library.nowPlaying(current)
            if now != nil { parts.append(current.name) }
            parts.append(m.quality)
            if let now { parts.append("\(max(Int((now.stop - nowMs()) / 60_000), 0)) min left") }
        } else {
            if let year = film?.year { parts.append(String(year.prefix(4))) }
            let minutes = Int(m.clock.length / 60_000)
            if minutes > 0 { parts.append(minutes < 60 ? "\(minutes) min" : "\(minutes / 60) h \(minutes % 60) min") }
            parts.append(m.quality)
        }
        return parts.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    private func middle(_ m: PlayerModel, tall: Bool, waiting: Bool) -> some View {
        // A channel read into the buffer goes back and ahead like a film.
        let steps = current.kind == .live ? shift != nil : m.seekable
        let arrows = current.kind == .live && siblings.count > 1
        return HStack(spacing: arrows && steps ? (tall ? 4 : 26) : (tall ? 40 : 60)) {
            if arrows { big("backward.end.fill", "Previous channel") { step(-1) } }
            if steps { big("gobackward.10", "Back 10 seconds") { jump(-10) } }
            Button { m.toggle() } label: {
                ZStack {
                    if !tall { Circle().fill(.white) }
                    if waiting {
                        ProgressView().controlSize(.large).tint(tall ? .white : .black)
                            .environment(\.colorScheme, tall ? .dark : .light)
                    } else {
                        Image(systemName: m.playing ? "pause.fill" : "play.fill")
                            .font(.system(size: tall ? 42 : 30, weight: .bold))
                            .foregroundStyle(tall ? Color.white : Color.black)
                            .contentTransition(.identity)
                    }
                }
                .frame(width: 74, height: 74)
                .contentShape(Rectangle())
            }
            .accessibilityLabel(m.playing ? "Pause" : "Play")
            if steps { big("goforward.10", "Forward 10 seconds") { jump(10) } }
            if arrows { big("forward.end.fill", "Next channel") { step(1) } }
        }
    }

    private func big(_ symbol: String, _ label: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 27, weight: .semibold))
                .frame(width: 60, height: 60).contentShape(Rectangle())
        }
        .accessibilityLabel(label)
    }

    @ViewBuilder private func bar(_ m: PlayerModel, tall: Bool) -> some View {
        if current.kind == .live {
            LiveBar(channel: current, shift: shift, tall: tall, go: { goTo($0) }, live: { goLive() })
                .padding(.horizontal, tall ? 8 : 0)
        } else if m.seekable {
            FilmBar(model: m, clock: m.clock).padding(.horizontal, tall ? 8 : 0)
        }
    }

    /// The buttons under the picture, sideways: names where they fit, else only their pictures.
    private func actions(_ m: PlayerModel) -> some View {
        ViewThatFits(in: .horizontal) {
            actionRow(m, named: true)
            actionRow(m, named: false)
        }
        .frame(maxWidth: .infinity)
    }

    private func actionRow(_ m: PlayerModel, named: Bool) -> some View {
        HStack(spacing: 0) {
            action("Subtitles", subtitlesOn(m) ? "captions.bubble.fill" : "captions.bubble", named, on: tool == .subtitles) { use(.subtitles) }
            Spacer(minLength: 6)
            action("Sound", "speaker.wave.2", named, on: tool == .sound) { use(.sound) }
            Spacer(minLength: 6)
            action("Picture", "aspectratio", named, on: tool == .picture) { use(.picture) }
            if current.kind == .live {
                Spacer(minLength: 6)
                action("Channels", "list.bullet", named) { tool = nil; panel = .channels }
                if RecordCenter.canRecord(current) {
                    Spacer(minLength: 6)
                    Menu { RecordMenu(channel: current) } label: {
                        actionLabel(recording ? "Recording" : "Record", recording ? "record.circle.fill" : "record.circle", named, tint: recording ? .red : Theme.accent)
                    }
                }
            } else {
                Spacer(minLength: 6)
                action("Speed", "speedometer", named, on: tool == .speed) { use(.speed) }
                if hasEpisodes {
                    Spacer(minLength: 6)
                    action("Episodes", "list.bullet", named) { tool = nil; panel = .episodes }
                }
            }
            Spacer(minLength: 6)
            action("More", "ellipsis", named, on: tool == .more || tool == .about) { use(.more) }
        }
    }

    private func action(_ name: String, _ symbol: String, _ named: Bool, on: Bool = false, _ act: @escaping () -> Void) -> some View {
        Button(action: act) { actionLabel(name, symbol, named, on: on) }.accessibilityLabel(name)
    }

    private func actionLabel(_ name: String, _ symbol: String, _ named: Bool, on: Bool = false, tint: Color? = nil) -> some View {
        HStack(spacing: 8) {
            Image(systemName: symbol).font(.system(size: 16, weight: .semibold)).foregroundStyle(on ? .black : tint ?? .white).frame(width: 22)
            if named { Text(name).font(.subheadline.weight(.bold)).lineLimit(1).fixedSize() }
        }
        .foregroundStyle(on ? .black : .white)
        .padding(.horizontal, named ? 15 : 14)
        .frame(height: 44)
        .background(on ? Color.white : Self.glass, in: Capsule())
        .contentShape(Capsule())
    }

    var recording: Bool { RecordCenter.shared.busyNow(current.id) != nil }

    func subtitlesOn(_ m: PlayerModel) -> Bool { m.subtitleTrack != -1 || subs.on || LiveCaptions.shared.on }

    var hasEpisodes: Bool { library.episodesVersion >= 0 && current.kind == .series && library.episodes.count > 1 && library.episodes.contains { $0.id == current.id } }

    /// Locked: a tap shows only the lock, and one on it opens everything again.
    func lockCover(_ ins: EdgeInsets) -> some View {
        ZStack(alignment: .bottom) {
            if lockShown {
                Button {
                    withAnimation(.easeOut(duration: 0.2)) {
                        locked = false
                        lockShown = false
                        chrome = true
                    }
                } label: {
                    Label("Unlock", systemImage: "lock.fill").font(.headline).foregroundStyle(.black)
                        .padding(.horizontal, 22).padding(.vertical, 13)
                        .background(.white, in: Capsule())
                }
                .buttonStyle(.plain)
                .padding(.bottom, max(ins.bottom, 16) + 20)
                .transition(.opacity)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
    }
}

// MARK: The bars

/// "0:42", "1:05:09".
func playedText(_ ms: Int64) -> String {
    let s = Int(max(ms, 0) / 1000)
    return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
}

/// The film's bar: where it is, how much is left, and a finger to move it.
struct FilmBar: View {
    let model: PlayerModel
    @ObservedObject var clock: PlayerClock
    @State private var drag: Double?

    var body: some View {
        let length = Double(max(clock.length, 1))
        let at = drag ?? min(Double(clock.ms) / length, 1)
        HStack(spacing: 12) {
            Text(playedText(Int64(at * length))).monospacedDigit().frame(minWidth: 44, alignment: .leading)
            Track(filled: at, light: nil, knob: true) { drag = $0 } end: { f in
                model.seek(ms: Int64(f * length))
                drag = nil
            }
            .accessibilityElement()
            .accessibilityLabel("Place in the film")
            .accessibilityValue(playedText(clock.ms))
            .accessibilityAdjustableAction { model.jump($0 == .increment ? 30 : -30) }
            Text("-" + playedText(Int64((1 - at) * length))).monospacedDigit().frame(minWidth: 50, alignment: .trailing)
        }
        .font(.caption.weight(.semibold))
    }
}

/// A live channel's bar: the programme from its start to its end, how much of it this iPhone keeps to go back to, and
/// the way back to live.
struct LiveBar: View {
    let channel: Channel
    let shift: Timeshift?
    let tall: Bool
    let go: (Int64) -> Void
    let live: () -> Void
    @Environment(Library.self) private var library
    @State private var drag: Int64?
    /// The bar's two ends stay put under the finger.
    @State private var held: (Int64, Int64)?

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { _ in
            let now = nowMs()
            let showing = shift.map { min($0.openedAt + max(PlayState.position() ?? 0, 0), now) } ?? now
            let behind = now - (drag ?? showing)
            let isLive = behind < 8_000
            let at = isLive && drag == nil ? now : (drag ?? showing)
            let oldest = shift.map { max($0.oldest() ?? now, 0) } ?? now
            let (from, to) = held ?? ends(at, now: now, oldest: oldest)
            let length = Double(max(to - from, 1))
            let place: (Int64) -> Double = { min(max(Double($0 - from) / length, 0), 1) }
            HStack(spacing: 12) {
                Text(isLive ? time(from) : "-" + playedText(behind)).monospacedDigit().frame(minWidth: 40, alignment: .leading)
                Track(filled: place(at), light: shift == nil ? nil : place(oldest)...max(place(now), place(oldest)), knob: shift != nil) { f in
                    guard shift != nil else { return }
                    if held == nil { held = (from, to) }
                    drag = min(max(from + Int64(f * length), oldest), now)
                } end: { _ in
                    if let t = drag { go(t) }
                    held = nil
                    // Until the picture is there, the bar stays where the finger left it.
                    Task {
                        try? await Task.sleep(for: .milliseconds(900))
                        if held == nil { drag = nil }
                    }
                }
                .accessibilityHidden(shift == nil)
                if isLive {
                    HStack(spacing: 5) {
                        Circle().fill(.red).frame(width: 7, height: 7)
                        Text("Live")
                    }
                    .frame(minWidth: 40, alignment: .trailing)
                    .accessibilityElement(children: .combine)
                } else {
                    Button(action: live) {
                        HStack(spacing: 6) {
                            Circle().fill(Theme.accent).frame(width: 7, height: 7)
                            Text("Go live")
                        }
                        .padding(.horizontal, 12).padding(.vertical, 7)
                        .background(Color.white.opacity(0.2), in: Capsule())
                    }
                }
            }
            .font(.caption.weight(.semibold))
        }
    }

    private func ends(_ at: Int64, now: Int64, oldest: Int64) -> (Int64, Int64) {
        if let p = library.schedule(channel).last(where: { $0.start <= at && at < $0.stop }) { return (p.start, p.stop) }
        return (min(oldest, now - 30 * 60_000), now)
    }

    private func time(_ ms: Int64) -> String {
        Date(timeIntervalSince1970: Double(ms) / 1000).formatted(date: .omitted, time: .shortened)
    }
}

/// A thin bar that a finger can move anywhere on, wide enough to hit.
private struct Track: View {
    let filled: Double
    /// The part that can be gone back to.
    let light: ClosedRange<Double>?
    let knob: Bool
    let moved: (Double) -> Void
    let end: (Double) -> Void

    init(filled: Double, light: ClosedRange<Double>?, knob: Bool, moved: @escaping (Double) -> Void, end: @escaping (Double) -> Void) {
        self.filled = filled
        self.light = light
        self.knob = knob
        self.moved = moved
        self.end = end
    }

    var body: some View {
        GeometryReader { g in
            let w = max(g.size.width, 1)
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.25)).frame(height: 5)
                if let light {
                    Capsule().fill(.white.opacity(0.3)).frame(width: w * (light.upperBound - light.lowerBound), height: 5)
                        .offset(x: w * light.lowerBound)
                }
                Capsule().fill(Theme.accent).frame(width: w * filled, height: 5)
                if knob { Circle().fill(.white).frame(width: 15, height: 15).offset(x: w * filled - 7.5) }
            }
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0)
                .onChanged { moved(min(max($0.location.x / w, 0), 1)) }
                .onEnded { end(min(max($0.location.x / w, 0), 1)) }, including: knob ? .all : .none)
        }
        .frame(height: 30)
        .environment(\.layoutDirection, .leftToRight)
    }
}

/// Upright with the buttons away: how far in, along the picture's foot.
struct ThinProgress: View {
    let channel: Channel
    @ObservedObject var clock: PlayerClock
    @Environment(Library.self) private var library

    var body: some View {
        let now = channel.kind == .live ? library.nowPlaying(channel) : nil
        let part: Double = now.map { Double(nowMs() - $0.start) / Double(max($0.stop - $0.start, 1)) }
            ?? (channel.kind != .live && clock.length > 0 ? Double(clock.ms) / Double(clock.length) : 0)
        GeometryReader { g in
            ZStack(alignment: .leading) {
                Rectangle().fill(.white.opacity(0.25))
                Rectangle().fill(Theme.accent).frame(width: g.size.width * min(max(part, 0), 1))
            }
        }
        .frame(height: 3)
        .frame(maxHeight: .infinity, alignment: .bottom)
        .opacity(part > 0 ? 1 : 0)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
