import SwiftUI
import UIKit

// The app's mark as a drawing, so it can move and fill (Ahmed picked 12A, 13 and 14 from pictures, Dec 30): the triangle comes
// first and the P forms round it, each time the app starts; it stands large on the first page; it fills from its foot up
// while a playlist comes in. (The drawn landscapes that stood behind the first page are gone: he said they looked made by AI.)

/// The mark's colours and measures: a P 39 wide and 50 high (the logo's own drawing), its triangle's middle at (19.5, 17).
enum Mark {
    static let ground = Color("LaunchGround")
    static let cream = UIColor(red: 0xF3 / 255, green: 0xEE / 255, blue: 0xE6 / 255, alpha: 1)
    static let orange = UIColor(red: 1, green: 0x57 / 255, blue: 0x33 / 255, alpha: 1)
    static let aspect: CGFloat = 39.0 / 50
    static let heart = UnitPoint(x: 19.5 / 39, y: 17.0 / 50)

    /// The P with its triangle cut out, [k] points to a unit.
    static func p(_ k: CGFloat) -> CGPath {
        let c = CGMutablePath()
        c.move(to: .zero)
        c.addLine(to: CGPoint(x: 22 * k, y: 0))
        c.addArc(center: CGPoint(x: 22 * k, y: 17 * k), radius: 17 * k, startAngle: -.pi / 2, endAngle: .pi / 2, clockwise: false)
        c.addLine(to: CGPoint(x: 13 * k, y: 34 * k))
        c.addLine(to: CGPoint(x: 13 * k, y: 50 * k))
        c.addLine(to: CGPoint(x: 0, y: 50 * k))
        c.closeSubpath()
        c.addPath(triangle(k))
        return c
    }

    static func triangle(_ k: CGFloat) -> CGPath {
        let c = CGMutablePath()
        c.move(to: CGPoint(x: 14 * k, y: 9.5 * k))
        c.addLine(to: CGPoint(x: 28 * k, y: 17 * k))
        c.addLine(to: CGPoint(x: 14 * k, y: 24.5 * k))
        c.closeSubpath()
        return c
    }

    struct P: Shape { func path(in r: CGRect) -> Path { Path(Mark.p(r.height / 50)).offsetBy(dx: r.minX, dy: r.minY) } }
    struct Triangle: Shape { func path(in r: CGRect) -> Path { Path(Mark.triangle(r.height / 50)).offsetBy(dx: r.minX, dy: r.minY) } }
}

/// The mark: [seen] is how much of the triangle is here, [formed] how far the P has come round it.
struct MarkView: View {
    var seen: CGFloat = 1
    var formed: CGFloat = 1

    var body: some View {
        GeometryReader { g in
            let k = g.size.height / 50
            ZStack(alignment: .topLeading) {
                Mark.P().fill(Color(Mark.cream), style: FillStyle(eoFill: true))
                    .mask {
                        Circle().frame(width: 88 * k, height: 88 * k).scaleEffect(formed).position(x: 19.5 * k, y: 17 * k)
                    }
                Mark.Triangle().fill(Color(Mark.orange)).scaleEffect(0.4 + 0.6 * seen, anchor: Mark.heart).opacity(seen)
            }
        }
        .aspectRatio(Mark.aspect, contentMode: .fit)
        .accessibilityHidden(true)
    }
}

/// The mark filling from its foot up: how much of the playlist is here.
struct FillingMark: View {
    let part: Double

    var body: some View {
        ZStack {
            Mark.P().fill(Color(.tertiarySystemFill), style: FillStyle(eoFill: true))
            Mark.P().fill(Color(uiColor: UIColor { $0.userInterfaceStyle == .dark ? Mark.cream : UIColor(red: 0.07, green: 0.067, blue: 0.06, alpha: 1) }),
                          style: FillStyle(eoFill: true))
                .mask(alignment: .bottom) {
                    GeometryReader { g in
                        Rectangle().frame(height: g.size.height * min(max(part, 0), 1)).frame(maxHeight: .infinity, alignment: .bottom)
                    }
                }
                .animation(.easeOut(duration: 0.4), value: part)
            Mark.Triangle().fill(Color(Mark.orange))
        }
        .aspectRatio(Mark.aspect, contentMode: .fit)
        .accessibilityElement()
        .accessibilityLabel("Loading")
        .accessibilityValue("\(Int(part * 100)) percent")
    }
}

/// Each start with a playlist: under a second over the page, which gets ready beneath it meanwhile. Moved by iOS's own
/// animation service, so reading a big playlist at the same time doesn't make it stutter; a touch ends it.
struct OpeningCover: UIViewRepresentable {
    let done: () -> Void

    /// Once each time the app starts.
    @MainActor static var due: Bool = {
        #if DEBUG
        if UserDefaults.standard.bool(forKey: "noOpening") { return false }
        #endif
        return true
    }()

    func makeUIView(context: Context) -> Cover { Cover(done: done) }
    func updateUIView(_ v: Cover, context: Context) {}

    final class Cover: UIView {
        private let done: () -> Void
        private let mark = CALayer()
        private var began = false

        init(done: @escaping () -> Void) {
            self.done = done
            super.init(frame: .zero)
            backgroundColor = UIColor(named: "LaunchGround") ?? .black
            isAccessibilityElement = false
            addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(end)))
        }

        @available(*, unavailable) required init?(coder: NSCoder) { nil }

        override func layoutSubviews() {
            super.layoutSubviews()
            mark.position = CGPoint(x: bounds.midX + 6, y: bounds.height * 0.474)
            guard window != nil, bounds.height > 0, !began else { return }
            began = true
            play()
        }

        private func play() {
            let k: CGFloat = 3.1
            mark.bounds = CGRect(x: 0, y: 0, width: 39 * k, height: 50 * k)
            mark.anchorPoint = CGPoint(x: Mark.heart.x, y: Mark.heart.y)
            layer.addSublayer(mark)
            let p = CAShapeLayer(), t = CAShapeLayer(), ring = CAShapeLayer()
            p.path = Mark.p(k)
            p.fillRule = .evenOdd
            p.fillColor = Mark.cream.cgColor
            t.path = Mark.triangle(k)
            t.fillColor = Mark.orange.cgColor
            let heart = CGPoint(x: 19.5 * k, y: 17 * k)
            for l in [p, t] { l.frame = mark.bounds; l.anchorPoint = mark.anchorPoint; l.position = heart; mark.addSublayer(l) }
            ring.path = CGPath(ellipseIn: CGRect(x: -44 * k, y: -44 * k, width: 88 * k, height: 88 * k), transform: nil)
            ring.position = heart
            p.mask = ring

            var hold: CFTimeInterval?
            #if DEBUG
            // "-openingAt 0.4": stopped there, for the screenshots.
            if UserDefaults.standard.object(forKey: "openingAt") != nil { hold = UserDefaults.standard.double(forKey: "openingAt") }
            #endif
            let start = layer.convertTime(CACurrentMediaTime(), from: nil)
            func move(_ l: CALayer, _ key: String, _ from: Any, _ to: Any, at: Double, for d: Double) {
                let a = CABasicAnimation(keyPath: key)
                a.fromValue = from
                a.toValue = to
                a.beginTime = start + at
                a.duration = d
                a.timingFunction = CAMediaTimingFunction(controlPoints: 0.2, 0.7, 0.2, 1)
                a.fillMode = .both
                a.isRemovedOnCompletion = false
                l.add(a, forKey: key + "\(at)")
            }
            if UIAccessibility.isReduceMotionEnabled {
                move(layer, "opacity", 1, 0, at: 0.6, for: 0.2)
            } else {
                move(t, "opacity", 0, 1, at: 0, for: 0.2)
                move(t, "transform.scale", 0.4, 1, at: 0, for: 0.24)
                move(ring, "transform.scale", 0.001, 1, at: 0.18, for: 0.4)
                move(mark, "transform.scale", 1, 1.25, at: 0.72, for: 0.25)
                move(layer, "opacity", 1, 0, at: 0.72, for: 0.23)
            }
            if let hold {
                layer.speed = 0
                layer.timeOffset = start + hold
                return
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.97) { [weak self] in self?.end() }
        }

        private var ended = false
        @objc private func end() {
            guard !ended else { return }
            ended = true
            done()
        }
    }
}
