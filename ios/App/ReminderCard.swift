import PlayerCore
import SwiftUI
import UIKit

/// A reminder whose time comes while the app is open: a card over whatever is on the screen that changes to the channel
/// by itself after ten seconds, or only asks when that would cut off a film, a recording or several screens.
@MainActor @Observable
final class ReminderCard {
    static let shared = ReminderCard()

    struct Ask: Equatable {
        let channel: Channel
        let title: String
        let counts: Bool
    }

    private(set) var ask: Ask?
    private(set) var left = ReminderRule.seconds
    @ObservationIgnored private var window: CardWindow?
    @ObservationIgnored private var work: Task<Void, Never>?
    @ObservationIgnored private var waiting: [String: Task<Void, Never>] = [:]
    /// Several screens are open.
    @ObservationIgnored var several = false

    /// A notification came while the app is on the screen; true when the card shows it instead.
    func came(channel id: String, playlist: String?, title: String, startsIn ms: Int64) -> Bool {
        let library = Library.shared
        guard playlist == nil || playlist == library.currentId, let ch = library.channel(id: id), library.isShown(ch) else { return false }
        if ms > 15_000 {
            // Five minutes before a match: the notification now, the card when it starts.
            waiting[id]?.cancel()
            waiting[id] = Task { [weak self] in
                try? await Task.sleep(for: .milliseconds(ms))
                guard !Task.isCancelled, UIApplication.shared.applicationState != .background else { return }
                _ = self?.show(ch, title)
            }
            return false
        }
        return show(ch, title)
    }

    private func show(_ ch: Channel, _ title: String) -> Bool {
        let recording = RecordCenter.shared.book.recordings.contains { $0.state == .recording }
        let rule = ReminderRule.of(channel: ch.id, playing: LastPlace.playing, recording: recording, several: several)
        if rule == .nothing { return false }
        guard let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first(where: { $0.activationState == .foregroundActive || $0.activationState == .foregroundInactive }) else { return false }
        ask = Ask(channel: ch, title: title, counts: rule == .count)
        left = ReminderRule.seconds
        if window == nil {
            let w = CardWindow(windowScene: scene)
            w.windowLevel = .normal + 1
            w.backgroundColor = .clear
            let host = UIHostingController(rootView: ReminderCardView { [weak w] r in w?.card = r })
            host.view.backgroundColor = .clear
            w.rootViewController = host
            window = w
        }
        window?.isHidden = false
        UIAccessibility.post(notification: .announcement, argument: "\(title) starts now on \(ch.name)")
        work?.cancel()
        work = Task { [weak self] in
            // (When it only asks, it goes away after a while.)
            for _ in 0..<(rule == .count ? ReminderRule.seconds : 30) {
                try? await Task.sleep(for: .seconds(1))
                if Task.isCancelled { return }
                self?.left -= 1
            }
            if rule == .count, UIApplication.shared.applicationState != .background { self?.watch() } else { self?.stay() }
        }
        return true
    }

    func watch() {
        guard let a = ask else { return }
        stay()
        Library.shared.play(id: a.channel.id)
    }

    func stay() {
        work?.cancel()
        work = nil
        ask = nil
        window?.isHidden = true
        window = nil
    }
}

/// Only the card takes touches; everything around it goes to the page under it.
private final class CardWindow: UIWindow {
    var card = CGRect.zero
    override func point(inside point: CGPoint, with event: UIEvent?) -> Bool { card.contains(point) }
}

private struct ReminderCardView: View {
    let placed: (CGRect) -> Void
    private let center = ReminderCard.shared

    var body: some View {
        VStack {
            if let a = center.ask {
                card(a)
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { placed($0) }
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.top, 8)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .environment(\.colorScheme, .dark)
    }

    private func card(_ a: ReminderCard.Ask) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                Logo(url: a.channel.logo.isEmpty ? (Library.shared.guideLogos[a.channel.epgKey] ?? "") : a.channel.logo, name: a.channel.name)
                VStack(alignment: .leading, spacing: 2) {
                    Text(a.title).font(.headline).lineLimit(2)
                    Text("Starts now on \(a.channel.name)").font(.subheadline).foregroundStyle(.white.opacity(0.7)).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            HStack(spacing: 10) {
                Button { center.stay() } label: {
                    Text("Stay here").frame(maxWidth: .infinity, minHeight: 44).background(.white.opacity(0.16), in: Capsule()).contentShape(Capsule())
                }
                Button { center.watch() } label: {
                    Text(a.counts ? "Watch now · \(max(center.left, 0))" : "Watch now").monospacedDigit()
                        .foregroundStyle(.black).frame(maxWidth: .infinity, minHeight: 44).background(.white, in: Capsule()).contentShape(Capsule())
                }
                .accessibilityLabel(a.counts ? "Watch now. It changes by itself in \(max(center.left, 0)) seconds" : "Watch now")
            }
            .font(.subheadline.weight(.semibold))
            .buttonStyle(.plain)
        }
        .foregroundStyle(.white)
        .padding(14)
        .frame(maxWidth: 460)
        .background(Color(white: 0.11).opacity(0.97), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(.white.opacity(0.12)))
        .shadow(color: .black.opacity(0.4), radius: 18, y: 6)
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
    }
}
