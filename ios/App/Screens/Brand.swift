import CoreText
import ImageIO
import PlayerCore
import SwiftUI
import UIKit

// The Player's own look, as the Android app's: three looks (Cinema, Classic, Aura), each with its colours and
// heading face, posters drawn in colour when the provider sends none, and pictures kept once loaded.

/// The app's look, picked in Settings → Look. Android's three.
enum Look: String, CaseIterable, Identifiable {
    case cinema, classic, aura
    var id: String { rawValue }

    var name: String {
        switch self {
        case .cinema: "Cinema"
        case .classic: "Classic"
        case .aura: "Aura"
        }
    }

    var blurb: String {
        switch self {
        case .cinema: "Warm black, like a screening room, with serif headings."
        case .classic: "Cool and plain, in the iPhone's own type."
        case .aura: "Violet black with spaced capitals. Always dark."
        }
    }

    @MainActor static var current: Look { Look(rawValue: Prefs.shared.settings.appLook) ?? .cinema }
}

/// The look's colours: ink is the page, ink2 and ink3 raised surfaces, paper the text.
struct Palette {
    let ink: Color
    let ink2: Color
    let ink3: Color
    let paper: Color
    let muted: Color
    let faint: Color
    let amber: Color
    /// How strong the film grain is over the page (0 = none).
    let grain: Double

    static func of(_ look: Look) -> Palette {
        switch look {
        case .cinema:
            Palette(ink: dyn(0x121110, 0xF6F2EA), ink2: dyn(0x1B1918, 0xFFFFFF), ink3: dyn(0x282523, 0xEBE5DA),
                    paper: dyn(0xF7F3EC, 0x16130F), muted: dyn(0xD2CBC1, 0x4A423A), faint: dyn(0xA0988E, 0x756C62),
                    amber: dyn(0xF4BF55, 0xA86F12), grain: 0.05)
        case .classic:
            Palette(ink: dyn(0x0F1316, 0xF3F5F7), ink2: dyn(0x171C21, 0xFFFFFF), ink3: dyn(0x222A31, 0xE4E8EC),
                    paper: dyn(0xEEF2F5, 0x12171C), muted: dyn(0xC3CCD4, 0x3E4852), faint: dyn(0x8E99A4, 0x66717C),
                    amber: dyn(0xF4BF55, 0xA86F12), grain: 0)
        case .aura:
            Palette(ink: rgb(0x0C0A12), ink2: rgb(0x15121D), ink3: rgb(0x221D2C),
                    paper: rgb(0xF5F2FB), muted: rgb(0xD2CCE0), faint: rgb(0x9C95B0),
                    amber: rgb(0xF5C518), grain: 0.03)
        }
    }

    @MainActor static var current: Palette { of(Look.current) }

    private static func dyn(_ dark: UInt32, _ light: UInt32) -> Color {
        Color(UIColor { t in t.userInterfaceStyle == .light ? ui(light) : ui(dark) })
    }

    private static func rgb(_ v: UInt32) -> Color { Color(ui(v)) }

    static func ui(_ v: UInt32) -> UIColor {
        UIColor(red: CGFloat((v >> 16) & 0xFF) / 255, green: CGFloat((v >> 8) & 0xFF) / 255,
                blue: CGFloat(v & 0xFF) / 255, alpha: 1)
    }
}

/// The headings' faces: a serif in Cinema (the iPhone's own New York, close to the Android app's Lora), the iPhone's
/// own sans in Classic and Aura. Built into iOS, so the app carries no font files.
enum BrandFont {
    /// Kept for the start-up call; nothing to load since the faces are the iPhone's own.
    static func setUp() {}

    /// A heading in the look's face.
    static func heading(_ size: CGFloat, look: Look, relativeTo style: Font.TextStyle = .title) -> Font {
        switch look {
        case .cinema: .system(size: size, weight: .semibold, design: .serif)
        case .classic: .system(size: size, weight: .semibold)
        case .aura: .system(size: size, weight: .medium)
        }
    }

    /// The iPhone's serif at a size, for the title bars.
    static func serif(_ size: CGFloat, _ weight: UIFont.Weight) -> UIFont {
        let base = UIFont.systemFont(ofSize: size, weight: weight)
        guard let d = base.fontDescriptor.withDesign(.serif) else { return base }
        return UIFont(descriptor: d, size: size)
    }

    /// The title bars in the look's face (new bars; the root is drawn again when the look changes).
    @MainActor static func styleBars(_ look: Look) {
        let bar = UINavigationBar.appearance()
        if look == .cinema {
            bar.largeTitleTextAttributes = [.font: UIFontMetrics(forTextStyle: .largeTitle).scaledFont(for: serif(34, .semibold))]
            bar.titleTextAttributes = [.font: UIFontMetrics(forTextStyle: .headline).scaledFont(for: serif(18, .semibold))]
        } else if look == .aura {
            bar.largeTitleTextAttributes = [.font: UIFont.systemFont(ofSize: 30, weight: .medium), .kern: 2.5]
            bar.titleTextAttributes = [.font: UIFont.systemFont(ofSize: 15, weight: .semibold), .kern: 1.5]
        } else {
            bar.largeTitleTextAttributes = nil
            bar.titleTextAttributes = nil
        }
    }
}

extension View {
    /// A heading in the look's face (Aura's in spaced capitals).
    func brandHeading(_ size: CGFloat, relativeTo style: Font.TextStyle = .title) -> some View {
        modifier(BrandHeading(size: size, style: style))
    }

    /// The look's page behind a list, a form or a scroll view: its ink, Aura's violet glow, Cinema's grain.
    func brandPage() -> some View {
        scrollContentBackground(.hidden)
            .background { Backdrop().ignoresSafeArea() }
    }
}

private struct BrandHeading: ViewModifier {
    let size: CGFloat
    let style: Font.TextStyle
    @Environment(Prefs.self) private var prefs

    func body(content: Content) -> some View {
        let look = Look(rawValue: prefs.settings.appLook) ?? .cinema
        content
            .font(BrandFont.heading(look == .aura ? size * 0.82 : size, look: look, relativeTo: style))
            .textCase(look == .aura ? .uppercase : nil)
            .tracking(look == .aura ? size * 0.09 : 0)
    }
}

/// Small spaced capitals in the accent colour over a title ("NEW FILM", "ON NOW"), as on Android.
struct Kicker: View {
    let text: String
    var body: some View {
        Text(text.uppercased())
            .font(.caption2.weight(.bold))
            .tracking(1.4)
            .foregroundStyle(Theme.accent)
    }
}

/// The page under everything: the look's ink, with Aura's violet glow at the top and Cinema's faint grain.
struct Backdrop: View {
    @Environment(Prefs.self) private var prefs
    @Environment(\.colorScheme) private var scheme

    var body: some View {
        let look = Look(rawValue: prefs.settings.appLook) ?? .cinema
        let p = Palette.of(look)
        ZStack {
            p.ink
            if look == .aura {
                RadialGradient(colors: [Color(Palette.ui(0x5B3D99)).opacity(0.55), .clear],
                               center: .init(x: 0.7, y: 0), startRadius: 10, endRadius: 520)
            }
            if p.grain > 0 && scheme == .dark {
                Grain.image.resizable(resizingMode: .tile).opacity(p.grain).blendMode(.screen)
            }
        }
    }
}

/// A tile of film grain, made once.
enum Grain {
    @MainActor static let image: Image = {
        let side = 128
        var rng = SystemRandomNumberGenerator()
        var bytes = [UInt8](repeating: 0, count: side * side * 4)
        for i in 0..<(side * side) {
            let v = UInt8.random(in: 0...255, using: &rng)
            bytes[i * 4] = v; bytes[i * 4 + 1] = v; bytes[i * 4 + 2] = v; bytes[i * 4 + 3] = 255
        }
        let cs = CGColorSpaceCreateDeviceRGB()
        guard let provider = CGDataProvider(data: Data(bytes) as CFData),
              let cg = CGImage(width: side, height: side, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: side * 4,
                               space: cs, bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipLast.rawValue),
                               provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent)
        else { return Image(systemName: "circle") }
        return Image(decorative: cg, scale: 2)
    }()
}

// MARK: Pictures when the provider sends none

/// A steady colour for a title (the same name always gets the same), from a set of deep, warm ones.
enum Artwork {
    static let hues: [(UInt32, UInt32)] = [
        (0x9C6A1E, 0x2A1E10), // amber
        (0x5E3F8F, 0x1E1630), // plum
        (0x1F6E73, 0x10262A), // teal
        (0x8C3B26, 0x2A1410), // rust
        (0x3F6B35, 0x15221A), // forest
        (0x2D4F86, 0x121C30), // navy
        (0x8A3657, 0x2A121D), // rose
        (0x4A5563, 0x171C22), // slate
    ]

    static func hue(_ name: String) -> (Color, Color) {
        var h: UInt32 = 5381
        for u in name.unicodeScalars { h = (h &* 33) &+ u.value }
        let pair = hues[Int(h % UInt32(hues.count))]
        return (Color(Palette.ui(pair.0)), Color(Palette.ui(pair.1)))
    }

    static func initials(_ name: String) -> String {
        let words = name.split { !$0.isLetter && !$0.isNumber }
        return String(words.prefix(2).compactMap(\.first)).uppercased()
    }
}

/// A poster drawn for a title with none: its colour, a shade at the foot and its name in the heading face.
struct DrawnPoster: View {
    let name: String
    @Environment(Prefs.self) private var prefs

    var body: some View {
        let (top, bottom) = Artwork.hue(name)
        ZStack(alignment: .bottomLeading) {
            LinearGradient(colors: [top, bottom], startPoint: .top, endPoint: .bottom)
            LinearGradient(colors: [.clear, .black.opacity(0.55)], startPoint: .center, endPoint: .bottom)
            Text(name)
                .brandHeading(15, relativeTo: .subheadline)
                .foregroundStyle(.white)
                .lineLimit(3)
                .minimumScaleFactor(0.8)
                .padding(.horizontal, 10)
                .padding(.top, 10)
                .padding(.bottom, 16)
        }
    }
}

/// A channel's square drawn with its initials in its colour (as Android's "AN"), when it has no logo.
struct DrawnLogo: View {
    let name: String
    var body: some View {
        let (top, _) = Artwork.hue(name)
        GeometryReader { g in
            let side = min(g.size.width, g.size.height)
            Text(Artwork.initials(name))
                .font(.system(size: side * 0.36, weight: .bold, design: .rounded))
                .foregroundStyle(.white)
                .frame(width: side, height: side)
                .background(top.gradient, in: RoundedRectangle(cornerRadius: side * 0.22, style: .continuous))
                .frame(width: g.size.width, height: g.size.height)
        }
    }
}

// MARK: Pictures from the provider, kept once loaded

/// Loads pictures away from the screen, at the size they're shown, and keeps them (memory, and on disk by
/// the address), so a list of thousands of logos and posters scrolls without stopping.
@MainActor
final class ImageStore {
    static let shared = ImageStore()
    private let memory: NSCache<NSString, UIImage> = {
        let c = NSCache<NSString, UIImage>()
        c.countLimit = 600
        c.totalCostLimit = 80 * 1024 * 1024
        return c
    }()
    private var loading: [String: Task<UIImage?, Never>] = [:]
    private var failed: Set<String> = []

    nonisolated static let session: URLSession = {
        let config = URLSessionConfiguration.default
        config.urlCache = URLCache(memoryCapacity: 16 * 1024 * 1024, diskCapacity: 300 * 1024 * 1024, directory: nil)
        config.requestCachePolicy = .returnCacheDataElseLoad
        config.timeoutIntervalForRequest = 20
        config.httpMaximumConnectionsPerHost = 6
        return URLSession(configuration: config)
    }()

    func cached(_ url: String, _ pixels: Int) -> UIImage? { memory.object(forKey: "\(pixels)|\(url)" as NSString) }

    func load(_ url: String, _ pixels: Int) async -> UIImage? {
        let key = "\(pixels)|\(url)"
        if let hit = memory.object(forKey: key as NSString) { return hit }
        if failed.contains(url) { return nil }
        if let running = loading[key] { return await running.value }
        guard let address = URL(string: url), address.scheme?.hasPrefix("http") == true else { return nil }
        let task = Task.detached(priority: .utility) { () -> UIImage? in
            guard let (data, response) = try? await ImageStore.session.data(from: address),
                  (response as? HTTPURLResponse)?.statusCode ?? 200 < 400 else { return nil }
            return ImageStore.shrink(data, to: pixels)
        }
        loading[key] = task
        let image = await task.value
        loading[key] = nil
        if let image {
            let cost = Int(image.size.width * image.size.height * image.scale * image.scale * 4)
            memory.setObject(image, forKey: key as NSString, cost: cost)
        } else {
            failed.insert(url)
        }
        return image
    }

    /// The picture made only as big as it's shown (a 2000-pixel poster in a 116-point tile costs 16 times less).
    nonisolated static func shrink(_ data: Data, to pixels: Int) -> UIImage? {
        guard let source = CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary)
        else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceThumbnailMaxPixelSize: pixels,
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { return nil }
        return UIImage(cgImage: cg)
    }
}

/// A picture from an address, loaded once and kept; [placeholder] until it's in (and when there's none).
struct RemoteImage<Placeholder: View>: View {
    let url: String
    /// The longest side it's shown at, in points.
    var points: CGFloat = 200
    var fit = false
    @ViewBuilder var placeholder: () -> Placeholder
    @State private var image: UIImage?
    @Environment(\.displayScale) private var scale

    var body: some View {
        let pixels = Int(points * max(scale, 2))
        Group {
            if let image {
                Image(uiImage: image).resizable().aspectRatio(contentMode: fit ? .fit : .fill)
            } else {
                placeholder()
            }
        }
        .task(id: url) {
            if let hit = ImageStore.shared.cached(url, pixels) { image = hit; return }
            image = nil
            guard !url.isEmpty else { return }
            let got = await ImageStore.shared.load(url, pixels)
            if !Task.isCancelled { image = got }
        }
    }
}

// MARK: Home's top: the newest films and series, one at a time, as on Android

/// What's new (or what you were watching), large at the top of Home: its picture, a line in capitals over its
/// name, its rating and group, and Play, details and Favourite. Swipes sideways; a dot for each.
struct HomeHero: View {
    let items: [(Channel, String)]
    @Binding var playing: Channel?
    @State private var page = 0
    @Environment(Library.self) private var library

    var body: some View {
        VStack(spacing: 10) {
            TabView(selection: $page) {
                ForEach(Array(items.enumerated()), id: \.offset) { i, item in
                    HeroPage(channel: item.0, kicker: item.1, playing: $playing).tag(i)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 470)
            if items.count > 1 {
                HStack(spacing: 6) {
                    ForEach(items.indices, id: \.self) { i in
                        Capsule()
                            .fill(i == page ? Color.primary : Color.secondary.opacity(0.4))
                            .frame(width: i == page ? 18 : 6, height: 6)
                    }
                }
                .animation(.snappy, value: page)
                .accessibilityHidden(true)
            }
        }
    }
}

private struct HeroPage: View {
    let channel: Channel
    let kicker: String
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let p = Palette.current
        ZStack(alignment: .bottomLeading) {
            RemoteImage(url: channel.logo, points: 470) {
                let (top, bottom) = Artwork.hue(channel.name)
                LinearGradient(colors: [top, bottom], startPoint: .topTrailing, endPoint: .bottomLeading)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()
            LinearGradient(stops: [.init(color: .clear, location: 0.25), .init(color: p.ink.opacity(0.75), location: 0.65),
                                   .init(color: p.ink, location: 1)], startPoint: .top, endPoint: .bottom)
            VStack(alignment: .leading, spacing: 8) {
                Kicker(text: kicker)
                Text(channel.name)
                    .brandHeading(32, relativeTo: .largeTitle)
                    .foregroundStyle(p.paper)
                    .lineLimit(2)
                    .minimumScaleFactor(0.7)
                let facts = [channel.rating.isEmpty || channel.rating == "0" ? "" : "★ " + channel.rating, channel.group]
                    .filter { !$0.isEmpty }
                if !facts.isEmpty {
                    Text(facts.joined(separator: "  ·  ")).font(.footnote).foregroundStyle(p.muted).lineLimit(1)
                }
                HStack(spacing: 10) {
                    if channel.kind == .series && channel.isSeriesFolder {
                        NavigationLink(value: channel) { playLabel("Episodes") }
                            .buttonStyle(.plain)
                    } else {
                        Button { playing = DownloadCenter.shared.playable(channel) } label: { playLabel("Play") }
                            .buttonStyle(.plain)
                    }
                    let fav = library.isFavorite(channel)
                    Button { library.toggleFavorite(channel) } label: {
                        Image(systemName: fav ? "heart.fill" : "heart")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(fav ? Theme.accent : p.paper)
                            .frame(width: 44, height: 44)
                            .overlay(Circle().stroke(p.paper.opacity(0.35), lineWidth: 1))
                            .contentShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(fav ? "Remove from Favourites" : "Add to Favourites")
                }
                .padding(.top, 6)
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 18)
        }
        .clipped()
    }

    private func playLabel(_ text: String) -> some View {
        Label(text, systemImage: "play.fill")
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(Palette.current.ink)
            .padding(.horizontal, 22)
            .frame(height: 44)
            .background(Palette.current.paper, in: Capsule())
    }
}

/// "The Player." as on the store pages: "The" in italic, "Player" in the serif, and the orange dot.
struct Wordmark: View {
    var size: CGFloat = 44
    var body: some View {
        HStack(alignment: .lastTextBaseline, spacing: size * 0.18) {
            Text("The")
                .font(.system(size: size * 0.86, design: .serif).italic())
                .foregroundStyle(.secondary)
            HStack(alignment: .lastTextBaseline, spacing: size * 0.06) {
                Text("Player").font(.system(size: size, weight: .semibold, design: .serif))
                Circle().fill(Theme.accent).frame(width: size * 0.2, height: size * 0.2)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("The Player")
    }
}

/// Settings → Look: the three looks, each drawn small as it looks, to pick one.
struct LookPicker: View {
    @Environment(Prefs.self) private var prefs

    var body: some View {
        let chosen = Look(rawValue: prefs.settings.appLook) ?? .cinema
        Section {
            HStack(spacing: 10) {
                ForEach(Look.allCases) { look in
                    Button {
                        BrandFont.styleBars(look)
                        prefs.settings.appLook = look.rawValue
                    } label: {
                        VStack(spacing: 8) {
                            LookPreview(look: look)
                                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                                    .stroke(look == chosen ? Theme.accent : .white.opacity(0.12), lineWidth: look == chosen ? 2.5 : 0.5))
                            HStack(spacing: 4) {
                                if look == chosen { Image(systemName: "checkmark.circle.fill").foregroundStyle(Theme.accent) }
                                Text(look.name).font(.subheadline.weight(.semibold))
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(look.name)
                    .accessibilityAddTraits(look == chosen ? .isSelected : [])
                }
            }
            .padding(.vertical, 6)
        } footer: {
            Text(chosen.blurb)
        }
    }
}

/// A look drawn small: its page, a line in capitals, a title in its face and two tiles.
struct LookPreview: View {
    let look: Look

    var body: some View {
        let p = Palette.of(look)
        ZStack(alignment: .topLeading) {
            p.ink
            if look == .aura {
                RadialGradient(colors: [Color(Palette.ui(0x5B3D99)).opacity(0.7), .clear], center: .topTrailing, startRadius: 2, endRadius: 120)
            }
            VStack(alignment: .leading, spacing: 4) {
                Spacer(minLength: 0)
                Text("NEW FILM").font(.system(size: 6, weight: .bold)).tracking(0.8).foregroundStyle(Theme.accent)
                Group {
                    if look == .aura {
                        Text("THE LONG HARBOUR").font(.system(size: 8, weight: .medium)).tracking(1)
                    } else {
                        Text("The Long Harbour").font(BrandFont.heading(11, look: look))
                    }
                }
                .foregroundStyle(p.paper)
                .lineLimit(2)
                HStack(spacing: 4) {
                    RoundedRectangle(cornerRadius: 3).fill(look == .cinema ? p.ink3 : Color(Palette.ui(0x9C6A1E)))
                    RoundedRectangle(cornerRadius: 3).fill(look == .cinema ? p.ink3 : Color(Palette.ui(0x5E3F8F)))
                }
                .frame(height: 30)
                .padding(.top, 4)
            }
            .padding(8)
        }
        .aspectRatio(0.72, contentMode: .fit)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        .environment(\.colorScheme, .dark)
    }
}
