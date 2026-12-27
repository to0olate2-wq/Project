import PlayerCore
import SwiftUI
import UIKit

/// The channel that goes on, with its sound, while you go through the app after closing its page: the same open player,
/// never opened again (Ahmed, Dec 26: a bar over the tabs unless the other is picked, or a small window to move about).
@Observable
@MainActor
final class MiniPlayer {
    static let shared = MiniPlayer()

    enum Look: String { case bar, window, off }
    static var look: Look { Look(rawValue: UserDefaults.standard.string(forKey: "miniLook") ?? "") ?? .bar }

    private(set) var carry: LiveCarry?
    private(set) var playing = false
    /// Being opened again after its connection was lost.
    private(set) var trying = false
    var on: Bool { carry != nil }
    /// When the sleep timer set in the player stops it.
    @ObservationIgnored private(set) var sleepAt: Date?
    @ObservationIgnored private var paused = false
    @ObservationIgnored private var work: Task<Void, Never>?
    /// What was playing when the app was left, to go on with when it's opened again.
    @ObservationIgnored private var left: (LiveCarry, Date)?

    /// Goes on with [c], from a player that is closing.
    func keep(_ c: LiveCarry, sleepAt: Date? = nil) {
        close()
        carry = c
        self.sleepAt = sleepAt
        c.model.needsMore = {}
        c.model.gaveUp = {}
        c.model.setMuted(false)
        c.model.resume()
        // The headphones, the lock screen, a call: all follow the bar too.
        c.model.title = c.channel.name
        c.model.picture = c.channel.logo
        c.model.step = nil
        c.model.takeCommands()
        c.model.showNowPlaying()
        paused = false
        playing = true
        DownloadCenter.shared.streaming(true)
        work = Task { [weak self] in await self?.watch() }
    }

    func toggle() {
        guard let m = carry?.model else { return }
        paused.toggle()
        if paused { m.pause() } else { m.resume() }
        playing = !paused
    }

    func close() {
        let c = drop()
        c?.close()
        if c != nil { DownloadCenter.shared.streaming(false) }
        left = nil
        sleepAt = nil
    }

    private func drop() -> LiveCarry? {
        let c = carry
        work?.cancel()
        work = nil
        carry = nil
        playing = false
        trying = false
        return c
    }

    /// Hands what is open to the full screen, or to Live TV's own picture.
    func hand() -> LiveCarry? {
        guard !trying else { close(); return nil }
        let was = paused
        let c = drop()
        c?.model.dropCommands()
        if was { c?.model.resume() }
        return c
    }

    /// The sleep timer goes along with the channel, once.
    func takeSleep() -> Date? {
        let at = sleepAt
        sleepAt = nil
        return at
    }

    /// Back to the whole screen.
    func open(_ library: Library) {
        guard let ch = carry?.channel else { return }
        LiveCarry.toPlayer = hand()
        library.request(ch)
    }

    /// The app is left: the subscription's connection is let go of, and taken up again on coming back.
    func appLeft() {
        guard let c = carry else { return }
        let was = paused, sleep = sleepAt
        close()
        if !was { left = (c, Date()); sleepAt = sleep }
    }

    func appBack() {
        guard let (c, at) = left else { return }
        left = nil
        guard Date().timeIntervalSince(at) < 1800, LivePreviewGate.shared.playersOpen == 0,
              let again = LiveCarry.open(c.channel, resolved: c.resolved, way: c.way) else { return }
        keep(again, sleepAt: takeSleep())
    }

    /// Stopped by the sleep timer; opened again, three times at most in three minutes, when the picture stands still.
    private func watch() async {
        var last: Int64 = -1, still = 0
        var tries: [Date] = []
        while !Task.isCancelled, let c = carry {
            try? await Task.sleep(for: .seconds(1))
            if Task.isCancelled { return }
            if let at = sleepAt, at < Date() { close(); return }
            // Paused or played from outside (the headphones, a call).
            if !trying, paused == c.model.meansToPlay {
                paused = !c.model.meansToPlay
                playing = !paused
            }
            if paused { still = 0; continue }
            let now = c.model.positionMs
            if now != last && !c.failed { last = now; still = 0; trying = false; continue }
            still += 1
            guard c.failed || c.model.ended || still >= 12, Net.shared.online else { continue }
            tries = tries.filter { Date().timeIntervalSince($0) < 180 }
            guard tries.count < 3 else { close(); return }
            tries.append(Date())
            trying = true
            c.close()
            // The provider counts the lost connection for a moment still.
            try? await Task.sleep(for: .milliseconds(1200))
            guard !Task.isCancelled, carry === c else { return }
            guard let again = LiveCarry.open(c.channel, resolved: c.resolved, way: c.way) else { close(); return }
            again.model.title = c.channel.name
            again.model.picture = c.channel.logo
            carry = again
            again.model.takeCommands()
            last = -1
            still = 0
        }
    }
}

/// The bar over the tabs: the picture, what's on, pause and close.
struct MiniBar: View {
    @Environment(Library.self) private var library
    private var mini: MiniPlayer { .shared }

    var body: some View {
        if let c = mini.carry {
            let now = library.nowPlaying(c.channel)
            HStack(spacing: 0) {
                Button { mini.open(library) } label: {
                    HStack(spacing: 12) {
                        PreviewSurface(carry: c).frame(width: 117, height: 66).background(.black).clipped()
                        VStack(alignment: .leading, spacing: 2) {
                            Text(now?.title ?? c.channel.name).font(.subheadline.weight(.bold)).foregroundStyle(.primary).lineLimit(1)
                            Text(line(c.channel, now)).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(c.channel.name), full screen")
                MiniButton(symbol: mini.playing ? "pause.fill" : "play.fill", label: mini.playing ? "Pause" : "Play") { mini.toggle() }
                MiniButton(symbol: "xmark", label: "Close") { withAnimation(.snappy) { mini.close() } }
                    .padding(.trailing, 4)
            }
            .frame(height: 66)
            .background(Color(.secondarySystemBackground))
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .shadow(color: .black.opacity(0.35), radius: 12, y: 5)
            .frame(maxWidth: 620)
            .padding(.horizontal, 10).padding(.bottom, 8)
            .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }

    private func line(_ ch: Channel, _ now: Program?) -> String {
        if mini.trying { return "Reconnecting…" }
        guard let now else { return "Live" }
        return "\(ch.name) · \(TimeLeft.words(now.stop - nowMs())) left"
    }
}

private struct MiniButton: View {
    let symbol: String
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 18, weight: .semibold)).frame(width: 44, height: 50).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// The small window over the app: dragged anywhere, it goes to the nearest side and stays where it was put.
struct MiniWindow: View {
    @Environment(Library.self) private var library
    @AppStorage("miniX") private var x = 1.0
    @AppStorage("miniY") private var y = 1.0
    @State private var drag: CGSize = .zero
    private var mini: MiniPlayer { .shared }

    var body: some View {
        if let c = mini.carry {
            GeometryReader { g in
                let size = CGSize(width: 216, height: 122)
                // Between the top bar and the tabs.
                let area = CGRect(x: 12, y: 8, width: max(g.size.width - size.width - 24, 1), height: max(g.size.height - size.height - 76, 1))
                let at = CGPoint(x: area.minX + area.width * x + drag.width, y: area.minY + area.height * y + drag.height)
                ZStack(alignment: .top) {
                    Color.black
                    PreviewSurface(carry: c)
                    LinearGradient(stops: [.init(color: .black.opacity(0.55), location: 0), .init(color: .clear, location: 0.4),
                                           .init(color: .clear, location: 0.6), .init(color: .black.opacity(0.65), location: 1)],
                                   startPoint: .top, endPoint: .bottom)
                    HStack {
                        MiniButton(symbol: mini.playing ? "pause.fill" : "play.fill", label: mini.playing ? "Pause" : "Play") { mini.toggle() }
                        Spacer()
                        MiniButton(symbol: "xmark", label: "Close") { withAnimation(.snappy) { mini.close() } }
                    }
                    Text(mini.trying ? "Reconnecting…" : c.channel.name).font(.footnote.weight(.bold)).lineLimit(1)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                        .padding(.horizontal, 11).padding(.bottom, 8)
                        .allowsHitTesting(false)
                }
                .foregroundStyle(.white)
                .frame(width: size.width, height: size.height)
                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                .shadow(color: .black.opacity(0.5), radius: 14, y: 6)
                .contentShape(Rectangle())
                .onTapGesture { mini.open(library) }
                .gesture(DragGesture(minimumDistance: 6)
                    .onChanged { drag = $0.translation }
                    .onEnded { v in
                        // Where a push would carry it.
                        let end = CGPoint(x: area.width * x + v.predictedEndTranslation.width, y: area.height * y + v.predictedEndTranslation.height)
                        withAnimation(.snappy) {
                            x = end.x > area.width / 2 ? 1 : 0
                            y = min(max(end.y / area.height, 0), 1)
                            drag = .zero
                        }
                    })
                .offset(x: at.x, y: at.y)
                .accessibilityElement(children: .contain)
                .accessibilityLabel("\(c.channel.name), small window")
            }
            .transition(.scale(scale: 0.8).combined(with: .opacity))
        }
    }
}

extension View {
    /// The bar over the tabs, on the tab that is open.
    func miniBar(_ here: Bool) -> some View {
        safeAreaInset(edge: .bottom, spacing: 0) {
            if here && MiniPlayer.shared.on { MiniBar() }
        }
    }
}
