import SwiftUI
import UIKit

/// The player's swipes over the picture, as Android's player has them: held sideways, up and down on the left half
/// sets the screen's brightness; upright, down closes the player (the sound has only the iPhone's own buttons: it was
/// changed by mistake, Ahmed, Dec 26). On a live channel, left and right is the next and previous channel, and up
/// from the foot of the picture (held sideways) brings the channels. They start away from the edges
/// (the edge closes the player) and from the buttons, and never take a touch from the player's own controls.
/// The screen's brightness goes back to what it was when the player closes.
struct PlayerSwipes: UIViewRepresentable {
    /// Where the picture is on the screen.
    var area: CGRect
    var tall: Bool
    var on: Bool
    /// Left (1, the next channel) or right (−1).
    var sideways: (Int) -> Void
    /// Up from the foot of the picture.
    var up: () -> Void
    /// Down, held upright: the player closes (the channel goes on in the bar), as the iPhone's own players do.
    var down: () -> Void
    /// A film may be held at double speed now; the buttons are on the picture (not those along its top and foot).
    var holds = false
    var buttons = false
    /// A finger rests on the picture (true), and is lifted (false).
    var held: (Bool) -> Void = { _ in }
    /// What changed and its new level, 0…1 (nil when the swipe ends).
    let changed: (Kind, Double?) -> Void

    enum Kind { case brightness }

    func makeUIView(context: Context) -> Watcher {
        let v = Watcher()
        v.now = self
        return v
    }

    func updateUIView(_ v: Watcher, context: Context) { v.now = self }

    static func dismantleUIView(_ v: Watcher, coordinator: ()) { v.restore() }

    final class Watcher: UIView, UIGestureRecognizerDelegate {
        var now: PlayerSwipes?
        private enum Going { case level(Kind), sideways, up, down }
        private var going: Going?
        private var pan: UIPanGestureRecognizer?
        private var press: UILongPressGestureRecognizer?
        private var holding = false
        private var startLevel: Double = 0
        private var brightnessAtStart: CGFloat?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if let p = pan { p.view?.removeGestureRecognizer(p); pan = nil }
            letGo()
            guard let window else { return }
            let p = UIPanGestureRecognizer(target: self, action: #selector(moved(_:)))
            p.cancelsTouchesInView = false
            p.delaysTouchesBegan = false
            p.delaysTouchesEnded = false
            p.maximumNumberOfTouches = 1
            p.delegate = self
            window.addGestureRecognizer(p)
            pan = p
            let l = UILongPressGestureRecognizer(target: self, action: #selector(pressed(_:)))
            l.minimumPressDuration = 0.45
            l.allowableMovement = 12
            l.cancelsTouchesInView = false
            l.delaysTouchesEnded = false
            l.delegate = self
            window.addGestureRecognizer(l)
            press = l
            if brightnessAtStart == nil { brightnessAtStart = window.screen.brightness }
        }

        func restore() {
            if let b = brightnessAtStart, let screen = window?.screen ?? UIApplication.shared.connectedScenes
                .compactMap({ ($0 as? UIWindowScene)?.screen }).first { screen.brightness = b }
            if let p = pan { p.view?.removeGestureRecognizer(p); pan = nil }
            letGo()
        }

        private func letGo() {
            if let l = press { l.view?.removeGestureRecognizer(l); press = nil }
            if holding { holding = false; now?.held(false) }
        }

        @objc private func pressed(_ l: UILongPressGestureRecognizer) {
            switch l.state {
            case .began:
                holding = true
                now?.held(true)
            case .ended, .cancelled, .failed:
                if holding { holding = false; now?.held(false) }
            default: break
            }
        }

        private func mayHold(_ l: UILongPressGestureRecognizer) -> Bool {
            guard let window, let now, now.on, now.holds else { return false }
            let at = l.location(in: window), a = now.area
            let edge: CGFloat = now.buttons ? (now.tall ? 48 : 64) : 16, foot: CGFloat = now.buttons ? (now.tall ? 40 : 118) : 16
            // The ones in the middle don't mind: a finger resting on them isn't a press (`PlayerScreen.resting`).
            return at.x > a.minX + 12 && at.x < a.maxX - 12 && at.y > a.minY + edge && at.y < a.maxY - foot
        }

        func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

        override func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
            if let l = g as? UILongPressGestureRecognizer { return mayHold(l) }
            if holding { return false }
            guard let p = g as? UIPanGestureRecognizer, let window, let now, now.on else { return false }
            let moved = p.translation(in: window), here = p.location(in: window), v = p.velocity(in: window)
            let at = CGPoint(x: here.x - moved.x, y: here.y - moved.y), a = now.area
            going = nil
            guard at.x > a.minX + 44, at.x < a.maxX - (now.tall ? 44 : 24), at.y > a.minY, at.y < a.maxY else { return false }
            let foot: CGFloat = now.tall ? 40 : 118
            let clear = at.y > a.minY + (now.tall ? 44 : 64) && at.y < a.maxY - foot
            if abs(v.y) > abs(v.x) * 1.5 {
                if now.tall {
                    if v.y > 0 { going = .down }
                } else if clear {
                    if at.x < a.midX { going = .level(.brightness) }
                } else if v.y < 0, at.y >= a.maxY - foot, at.y < a.maxY - 12 {
                    going = .up
                }
            } else if abs(v.x) > abs(v.y) * 1.5, clear {
                going = .sideways
            }
            return going != nil
        }

        @objc private func moved(_ p: UIPanGestureRecognizer) {
            guard let window, let now, let going else { return }
            let by = p.translation(in: window)
            switch (going, p.state) {
            case let (.level(kind), .began):
                startLevel = Double(window.screen.brightness)
            case let (.level(kind), .changed):
                let level = min(max(startLevel - Double(by.y / max(now.area.height * 0.6, 220)), 0), 1)
                window.screen.brightness = level
                now.changed(kind, level)
            case let (.level(kind), _):
                now.changed(kind, nil)
                self.going = nil
            case (.sideways, .ended):
                if abs(by.x) > 60 { now.sideways(by.x < 0 ? 1 : -1) }
                self.going = nil
            case (.up, .ended):
                if by.y < -30 { now.up() }
                self.going = nil
            case (.down, .ended):
                if by.y > 60 || p.velocity(in: window).y > 700 { now.down() }
                self.going = nil
            case (_, .cancelled), (_, .failed):
                self.going = nil
            default: break
            }
        }

    }
}

/// The level shown while a swipe sets the brightness or the sound.
struct SwipeLevelBadge: View {
    let kind: PlayerSwipes.Kind
    let level: Double

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "sun.max.fill")
                .frame(width: 22)
            ProgressView(value: level).tint(.white).frame(width: 120)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 16).padding(.vertical, 12)
        .background(.ultraThinMaterial, in: Capsule())
        .environment(\.colorScheme, .dark)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Brightness \(Int(level * 100)) percent")
    }
}
