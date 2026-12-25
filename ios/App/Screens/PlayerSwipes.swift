import AVFoundation
import MediaPlayer
import SwiftUI
import UIKit

/// The player's sideways-free swipes, as Android's player has them: up and down on the left half sets the
/// screen's brightness, on the right half the sound. They start away from the edges (the edge closes the
/// player) and from the buttons at the top and bottom, and never take a touch from the player's own controls.
/// The screen's brightness goes back to what it was when the player closes.
struct PlayerSwipes: UIViewRepresentable {
    /// What changed and its new level, 0…1 (nil when the swipe ends).
    let changed: (Kind, Double?) -> Void

    enum Kind { case brightness, volume }

    func makeUIView(context: Context) -> Watcher {
        let v = Watcher()
        v.changed = changed
        return v
    }

    func updateUIView(_ v: Watcher, context: Context) { v.changed = changed }

    static func dismantleUIView(_ v: Watcher, coordinator: ()) { v.restore() }

    final class Watcher: UIView, UIGestureRecognizerDelegate {
        var changed: (Kind, Double?) -> Void = { _, _ in }
        private var pan: UIPanGestureRecognizer?
        private let volumeView = MPVolumeView(frame: CGRect(x: -2000, y: -2000, width: 10, height: 10))
        private var kind: Kind?
        private var startLevel: Double = 0
        private var brightnessAtStart: CGFloat?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            if let p = pan { p.view?.removeGestureRecognizer(p); pan = nil }
            guard let window else { return }
            if volumeView.superview == nil { addSubview(volumeView) }
            let p = UIPanGestureRecognizer(target: self, action: #selector(moved(_:)))
            p.cancelsTouchesInView = false
            p.delaysTouchesBegan = false
            p.delaysTouchesEnded = false
            p.maximumNumberOfTouches = 1
            p.delegate = self
            window.addGestureRecognizer(p)
            pan = p
            if brightnessAtStart == nil { brightnessAtStart = window.screen.brightness }
        }

        func restore() {
            if let b = brightnessAtStart, let screen = window?.screen ?? UIApplication.shared.connectedScenes
                .compactMap({ ($0 as? UIWindowScene)?.screen }).first { screen.brightness = b }
            if let p = pan { p.view?.removeGestureRecognizer(p); pan = nil }
        }

        func gestureRecognizer(_ g: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool { true }

        override func gestureRecognizerShouldBegin(_ g: UIGestureRecognizer) -> Bool {
            guard let p = g as? UIPanGestureRecognizer, let window else { return false }
            let at = p.location(in: window), size = window.bounds.size, v = p.velocity(in: window)
            // Up or down only, away from the edges and the button rows.
            return abs(v.y) > abs(v.x) * 1.5 && at.x > 44 && at.x < size.width - 44
                && at.y > 110 && at.y < size.height - 150
        }

        @objc private func moved(_ p: UIPanGestureRecognizer) {
            guard let window else { return }
            let size = window.bounds.size
            switch p.state {
            case .began:
                let left = p.location(in: window).x < size.width / 2
                kind = left ? .brightness : .volume
                startLevel = left ? Double(window.screen.brightness) : Double(AVAudioSession.sharedInstance().outputVolume)
            case .changed:
                guard let kind else { return }
                let level = min(max(startLevel - Double(p.translation(in: window).y / (size.height * 0.6)), 0), 1)
                switch kind {
                case .brightness: window.screen.brightness = level
                case .volume: slider?.value = Float(level)
                }
                changed(kind, level)
            default:
                if let kind { changed(kind, nil) }
                kind = nil
            }
        }

        private var slider: UISlider? { volumeView.subviews.compactMap { $0 as? UISlider }.first }
    }
}

/// The level shown while a swipe sets the brightness or the sound.
struct SwipeLevelBadge: View {
    let kind: PlayerSwipes.Kind
    let level: Double

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: kind == .brightness ? "sun.max.fill" : (level < 0.01 ? "speaker.slash.fill" : "speaker.wave.2.fill"))
                .frame(width: 22)
            ProgressView(value: level).tint(.white).frame(width: 120)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 16).padding(.vertical, 12)
        .background(.ultraThinMaterial, in: Capsule())
        .environment(\.colorScheme, .dark)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(kind == .brightness ? "Brightness \(Int(level * 100)) percent" : "Volume \(Int(level * 100)) percent")
    }
}
