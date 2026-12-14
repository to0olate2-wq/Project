import PlayerCore
import SwiftUI
import UIKit

// The guide over the app's buttons (Android's first-start guide, 8.27): the rest of the screen dimmed, a ring around
// one button, and a card beside it with an arrow pointing at it, saying what it does. Next goes on; Skip ends it.
// Once, after the first playlist is in; again from Settings.

/// One card of the guide: [keys], the places it may point at (the first on screen); none: a card in the middle.
struct GuideStep: Equatable {
    let keys: [String]
    let title: String
    let text: String
}

@MainActor @Observable
final class Guide {
    static let shared = Guide()

    /// Where the buttons are, in the window (kept quietly: only the guide reads them, when it starts a card).
    @ObservationIgnored var anchors: [String: CGRect] = [:]
    private(set) var steps: [GuideStep]?
    private(set) var at = 0
    /// Where each card's place is, worked out when the guide starts.
    private(set) var spots: [CGRect?] = []

    static let tour: [GuideStep] = [
        GuideStep(keys: ["tab.Home"], title: "Home",
                  text: "What's new on your playlist, what you were watching, the channels you watch at this hour and today's matches."),
        GuideStep(keys: ["tab.Live TV"], title: "Live TV",
                  text: "Every channel by group, with what's on now. Touch and hold a channel for its TV guide or to add it to Favourites."),
        GuideStep(keys: ["tab.Films"], title: "Films",
                  text: "Browse by group or by collection, and pick up where you stopped."),
        GuideStep(keys: ["tab.Series"], title: "Series",
                  text: "Follow a show and you're told when a new episode arrives."),
        GuideStep(keys: ["tab.Search"], title: "Search",
                  text: "Channels, films, series and what's on, in one search. Or ask Siri to play a channel."),
        GuideStep(keys: ["tab.Downloads"], title: "Downloads",
                  text: "Films and episodes kept on this iPhone, to watch without the internet."),
        GuideStep(keys: ["tab.Recordings"], title: "Recordings",
                  text: "Programmes you recorded from the TV guide."),
        GuideStep(keys: ["settings"], title: "Settings",
                  text: "Your playlists, profiles, the look of the app, the PIN lock, prayer times and backups."),
        GuideStep(keys: [], title: "While you watch",
                  text: "Swipe or use the arrows to change channel, watch four at once, record, or send it to your TV with AirPlay or Chromecast. You can see this guide again in Settings."),
    ]

    /// Starts [all], leaving out the cards whose place isn't on this screen.
    func start(_ all: [GuideStep] = Guide.tour) {
        var tabs: [String] = []
        for step in all { for k in step.keys where k.hasPrefix("tab.") { tabs.append(String(k.dropFirst(4))) } }
        let bar = TabSpots.frames(tabs)
        var kept: [GuideStep] = []
        var places: [CGRect?] = []
        for step in all {
            if step.keys.isEmpty { kept.append(step); places.append(nil); continue }
            let found = step.keys.lazy.compactMap { k -> CGRect? in
                if k.hasPrefix("tab.") { return bar[String(k.dropFirst(4))] }
                return self.anchors[k]
            }.first { $0.width > 0 && $0.height > 0 }
            if let found { kept.append(step); places.append(found) }
        }
        guard !kept.isEmpty else { return }
        spots = places
        at = 0
        steps = kept
    }

    func next() {
        guard let s = steps else { return }
        if at + 1 < s.count { withAnimation(.snappy) { at += 1 } } else { finish() }
    }

    func finish() {
        withAnimation(.easeOut(duration: 0.2)) { steps = nil }
        at = 0
        WelcomeTour.seen = true
    }
}

extension View {
    /// Tells the guide where this is (by [key], as in Guide.tour).
    func guideAnchor(_ key: String) -> some View {
        onGeometryChange(for: CGRect.self, of: { $0.frame(in: .global) }) { r in
            Guide.shared.anchors[key] = r
        }
    }
}

/// Where the tab bar's buttons are: found by their names, or the bar shared out evenly when they can't be.
enum TabSpots {
    @MainActor static func frames(_ labels: [String]) -> [String: CGRect] {
        let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
        guard let window = windows.first(where: \.isKeyWindow) ?? windows.first,
              let bar = find(in: window, { ($0 as? UITabBar).map { !$0.isHidden && $0.alpha > 0 } ?? false }) as? UITabBar
        else { return [:] }
        let shown = (bar.items ?? []).compactMap(\.title)
        var out: [String: CGRect] = [:]
        for label in labels where shown.contains(label) {
            if let v = find(in: bar, { $0.accessibilityLabel == label && $0.bounds.width < bar.bounds.width / 2 && $0.bounds.width > 20 }) {
                out[label] = v.convert(v.bounds, to: nil)
            }
        }
        if out.count < labels.filter({ shown.contains($0) }).count, !shown.isEmpty {
            let r = bar.convert(bar.bounds, to: nil).insetBy(dx: bar.bounds.width * 0.05, dy: 0)
            let w = r.width / CGFloat(shown.count)
            for (i, label) in shown.enumerated() where labels.contains(label) && out[label] == nil {
                out[label] = CGRect(x: r.minX + w * CGFloat(i), y: r.minY + 2, width: w, height: min(r.height, 58))
            }
        }
        return out
    }

    @MainActor private static func find(in view: UIView, _ match: (UIView) -> Bool) -> UIView? {
        if match(view) { return view }
        for sub in view.subviews { if let hit = find(in: sub, match) { return hit } }
        return nil
    }
}

/// The guide running now, over everything (nothing when none is).
struct GuideOverlay: View {
    @State private var guide = Guide.shared
    @Environment(Prefs.self) private var prefs

    var body: some View {
        if let steps = guide.steps {
            let i = min(guide.at, steps.count - 1)
            GeometryReader { g in
                let origin = g.frame(in: .global).origin
                let hole = guide.spots.indices.contains(i) ? guide.spots[i].map { $0.offsetBy(dx: -origin.x, dy: -origin.y).insetBy(dx: -6, dy: -6) } : nil
                ZStack(alignment: .topLeading) {
                    // The dim, with a hole where the button is.
                    Rectangle().fill(.black.opacity(0.74))
                        .overlay {
                            if let hole {
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .frame(width: hole.width, height: hole.height)
                                    .position(x: hole.midX, y: hole.midY)
                                    .blendMode(.destinationOut)
                            }
                        }
                        .compositingGroup()
                        .contentShape(Rectangle())
                        .onTapGesture { guide.next() }
                    if let hole {
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(Theme.accent, lineWidth: 2.5)
                            .frame(width: hole.width, height: hole.height)
                            .position(x: hole.midX, y: hole.midY)
                            .allowsHitTesting(false)
                    }
                    card(steps[i], index: i, count: steps.count, hole: hole, in: g.size)
                }
            }
            .ignoresSafeArea()
            .transition(.opacity)
            .id(i)
        }
    }

    @ViewBuilder
    private func card(_ step: GuideStep, index: Int, count: Int, hole: CGRect?, in size: CGSize) -> some View {
        let width = min(340, size.width - 32)
        let below = hole.map { $0.midY < size.height / 2 } ?? false
        // The arrow's tip at the button's middle, kept inside the card's corners.
        let cardX = hole.map { min(max($0.midX - width / 2, 16), size.width - width - 16) } ?? (size.width - width) / 2
        let arrowX = hole.map { min(max($0.midX - cardX, 26), width - 26) } ?? 0
        VStack(spacing: 0) {
            if hole != nil && below { Arrow(up: true).frame(width: 22, height: 12).offset(x: arrowX - width / 2) }
            VStack(alignment: .leading, spacing: 8) {
                if count > 1 {
                    Text("\(index + 1) of \(count)").font(.caption).foregroundStyle(.secondary)
                }
                Text(step.title).brandHeading(22, relativeTo: .title3)
                Text(step.text).font(.subheadline).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
                HStack {
                    if index + 1 < count {
                        Button("Skip") { guide.finish() }.foregroundStyle(.secondary)
                    }
                    Spacer()
                    Button(index + 1 < count ? "Next" : "Done") { guide.next() }
                        .buttonStyle(.borderedProminent)
                        .buttonBorderShape(.capsule)
                }
                .padding(.top, 6)
            }
            .padding(18)
            .frame(width: width, alignment: .leading)
            .background(Palette.current.ink2, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).stroke(.white.opacity(0.12), lineWidth: 0.5))
            if hole != nil && !below { Arrow(up: false).frame(width: 22, height: 12).offset(x: arrowX - width / 2) }
        }
        .frame(width: width)
        .background(GeometryReader { c in Color.clear.preference(key: CardHeight.self, value: c.size.height) })
        .modifier(CardPlace(hole: hole, below: below, x: cardX, size: size))
    }
}

private struct CardHeight: PreferenceKey {
    static let defaultValue: CGFloat = 220
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}

/// Puts the card under the button (a button in the top half) or over it, or in the middle when it points at none.
private struct CardPlace: ViewModifier {
    let hole: CGRect?
    let below: Bool
    let x: CGFloat
    let size: CGSize
    @State private var height: CGFloat = 220

    func body(content: Content) -> some View {
        let y: CGFloat = {
            guard let hole else { return max((size.height - height) / 2, 40) }
            return below ? hole.maxY + 6 : max(hole.minY - 6 - height, 40)
        }()
        content
            .onPreferenceChange(CardHeight.self) { height = $0 }
            .offset(x: x, y: y)
    }
}

/// The card's pointer: a small triangle toward the button.
private struct Arrow: View {
    let up: Bool
    var body: some View {
        Path { p in
            if up {
                p.move(to: CGPoint(x: 0, y: 12)); p.addLine(to: CGPoint(x: 11, y: 0)); p.addLine(to: CGPoint(x: 22, y: 12))
            } else {
                p.move(to: CGPoint(x: 0, y: 0)); p.addLine(to: CGPoint(x: 11, y: 12)); p.addLine(to: CGPoint(x: 22, y: 0))
            }
            p.closeSubpath()
        }
        .fill(Palette.current.ink2)
    }
}
