import SwiftUI

/// Small landscapes drawn by the app: the wall behind the first screen.
struct SceneArt: View {
    enum Kind: Int, CaseIterable { case dune, sea, city, snow, wood, night }
    let kind: Kind

    private var look: (sky: UInt32, air: UInt32, land: UInt32, sun: UInt32, far: [(Double, Double)], near: [(Double, Double)]) {
        switch kind {
        case .dune: (0x2A2140, 0xC96F3B, 0x6B3A2E, 0xFFD27A, [(0, 0.60), (0.25, 0.48), (0.45, 0.56), (0.7, 0.40), (1, 0.55)], [(0, 0.78), (0.4, 0.66), (1, 0.80)])
        case .sea: (0x0F2740, 0x2F6D8F, 0x123A55, 0xF4E3B0, [(0, 0.58), (1, 0.58)], [(0, 0.76), (0.25, 0.72), (0.5, 0.76), (0.75, 0.72), (1, 0.76)])
        case .city: (0x151A30, 0x3B3F7A, 0x0D1020, 0xFF9D6B,
                     [(0, 0.60), (0.1, 0.60), (0.1, 0.46), (0.24, 0.46), (0.24, 0.58), (0.32, 0.58), (0.32, 0.38), (0.48, 0.38), (0.48, 0.60),
                      (0.58, 0.60), (0.58, 0.50), (0.72, 0.50), (0.72, 0.64), (0.82, 0.64), (0.82, 0.42), (0.94, 0.42), (0.94, 0.54), (1, 0.54)],
                     [(0, 0.80), (0.2, 0.80), (0.2, 0.70), (0.36, 0.70), (0.36, 0.84), (0.56, 0.84), (0.56, 0.72), (0.74, 0.72), (0.74, 0.84), (1, 0.84)])
        case .snow: (0x24405E, 0x8FB3C9, 0xE8F0F5, 0xFFF6DE, [(0, 0.66), (0.3, 0.36), (0.52, 0.60), (0.72, 0.44), (1, 0.66)], [(0, 0.82), (0.5, 0.72), (1, 0.84)])
        case .wood: (0x10291F, 0x2F6A4B, 0x0C1D16, 0xF5D98A,
                     [(0, 0.70), (0.1, 0.40), (0.2, 0.70), (0.32, 0.34), (0.44, 0.70), (0.56, 0.44), (0.66, 0.70), (0.8, 0.36), (1, 0.72)], [(0, 0.82), (0.5, 0.77), (1, 0.84)])
        case .night: (0x0E0F1E, 0x4A2F66, 0x1B1430, 0xF3E6FF, [(0, 0.64), (0.3, 0.55), (0.6, 0.62), (1, 0.56)], [(0, 0.80), (1, 0.72)])
        }
    }

    var body: some View {
        let l = look
        Canvas { c, s in
            func color(_ h: UInt32) -> GraphicsContext.Shading {
                .color(Color(red: Double(h >> 16 & 255) / 255, green: Double(h >> 8 & 255) / 255, blue: Double(h & 255) / 255))
            }
            func land(_ p: [(Double, Double)], _ h: UInt32) {
                var path = Path()
                path.move(to: CGPoint(x: 0, y: s.height))
                for (x, y) in p { path.addLine(to: CGPoint(x: s.width * x, y: s.height * y)) }
                path.addLine(to: CGPoint(x: s.width, y: s.height))
                c.fill(path, with: color(h))
            }
            c.fill(Path(CGRect(origin: .zero, size: s)), with: color(l.sky))
            c.fill(Path(CGRect(x: 0, y: s.height * 0.26, width: s.width, height: s.height * 0.46)), with: color(l.air))
            let r = s.width * 0.115
            c.fill(Path(ellipseIn: CGRect(x: s.width * 0.56, y: s.height * 0.24, width: r * 2, height: r * 2)), with: color(l.sun))
            land(l.far, l.land)
            land(l.near, l.sky)
        }
        .accessibilityHidden(true)
    }
}
