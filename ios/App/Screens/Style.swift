import ImageIO
import PlayerCore
import SwiftUI
import UIKit

// The iPhone's own style: the system's fonts, colours and light/dark mode, with the app's colour as the tint.
// Pictures from the provider are loaded small, off the screen, and kept; titles with none get a drawn one.

extension View {
    /// A section or page heading in the iPhone's own type, sized by its text style (it grows with the
    /// iPhone's text size setting).
    func brandHeading(_ size: CGFloat, relativeTo style: Font.TextStyle = .title) -> some View {
        font(.system(style, weight: .bold))
    }
}

/// A colour for each name, the same every time, for drawn posters and logos.
enum Artwork {
    static let hues: [(UInt32, UInt32)] = [
        (0x9C6A1E, 0x5A3C0F), (0x5E3F8F, 0x34234F), (0x1F6E73, 0x113D40), (0x8C3B26, 0x4E2015),
        (0x3F6B35, 0x233C1D), (0x2D4F86, 0x192C4A), (0x8A3657, 0x4C1E30), (0x4A5563, 0x2A3038),
    ]

    static func color(_ v: UInt32) -> Color {
        Color(red: Double((v >> 16) & 0xFF) / 255, green: Double((v >> 8) & 0xFF) / 255, blue: Double(v & 0xFF) / 255)
    }

    static func hueIndex(_ name: String) -> UInt32 {
        var h: UInt32 = 5381
        for u in name.unicodeScalars { h = (h &* 33) &+ u.value }
        return h % UInt32(hues.count)
    }

    static func hue(_ name: String) -> (Color, Color) {
        let pair = hues[Int(hueIndex(name))]
        return (color(pair.0), color(pair.1))
    }

    /// The words that tell a channel apart from the others it is listed with: "SKY CINEMA ACTION" among
    /// "SKY CINEMA …" is "ACTION". The whole name when nothing is shared.
    static func mark(_ name: String, shared: [String]) -> String {
        guard !shared.isEmpty else { return name }
        let words = name.split(whereSeparator: \.isWhitespace)
        guard words.count > shared.count else { return name }
        return words.dropFirst(shared.count).joined(separator: " ")
    }

    /// The first words every name in a list shares (three names or more), for [mark].
    static func sharedWords(_ names: [String]) -> [String] {
        guard names.count >= 3, let first = names.first else { return [] }
        var common = first.split(whereSeparator: \.isWhitespace).map(String.init)
        for name in names.dropFirst() {
            let w = name.split(whereSeparator: \.isWhitespace)
            var n = 0
            while n < common.count, n < w.count, common[n].caseInsensitiveCompare(w[n]) == .orderedSame { n += 1 }
            common.removeLast(common.count - n)
            if common.isEmpty { break }
        }
        return common
    }

    /// Logos a list gives to many of its channels at once (a provider's one Sky Cinema logo for all of them):
    /// three times or more and on a third of the list. Those channels are drawn by their words instead.
    static func repeatedLogos(_ logos: [String]) -> Set<String> {
        var count: [String: Int] = [:]
        for l in logos where !l.isEmpty { count[l, default: 0] += 1 }
        let least = max(3, logos.count / 3)
        return Set(count.filter { $0.value >= least }.keys)
    }

    /// "4K - Harbour Run" is HR: a word that starts with a digit counts only when there is nothing else.
    static func initials(_ name: String) -> String {
        let all = name.split { !$0.isLetter && !$0.isNumber }
        let lettered = all.filter { $0.first?.isLetter == true }
        let words = lettered.count > 1 ? lettered : all
        return String(words.prefix(2).compactMap(\.first)).uppercased()
    }
}

/// The time left, one way everywhere: "38 min", "1 h", "1 h 10 min".
enum TimeLeft {
    static func words(_ ms: Int64) -> String {
        let m = max(1, Int(ms / 60_000))
        return m < 60 ? "\(m) min" : m % 60 == 0 ? "\(m / 60) h" : "\(m / 60) h \(m % 60) min"
    }
}

/// Under a film's or a series' name: the rating in a chip, year and length, then the genre.
struct TitleFacts: View {
    let rating: String
    let line: [String]
    let genre: String

    var body: some View {
        let words = line.filter { !$0.isEmpty }.joined(separator: "  ·  ")
        VStack(spacing: 6) {
            HStack(spacing: 10) {
                if !rating.isEmpty {
                    Text("★ \(rating)").font(.subheadline.weight(.bold))
                        .padding(.horizontal, 8).padding(.vertical, 3)
                        .background(NewLook.chip, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                }
                if !words.isEmpty { Text(words).font(.subheadline).foregroundStyle(.secondary) }
            }
            if !genre.isEmpty {
                Text(genre).font(.subheadline).foregroundStyle(.secondary).lineLimit(2).multilineTextAlignment(.center)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 16)
    }
}

/// A poster drawn for a title the provider sent none for: its colour and its initials (its name is under it).
struct DrawnPoster: View {
    let name: String

    var body: some View {
        let (top, bottom) = Artwork.hue(name)
        ZStack {
            LinearGradient(colors: [top, bottom], startPoint: .top, endPoint: .bottom)
            Text(Artwork.initials(name))
                .font(.system(size: 34, weight: .bold, design: .rounded))
                .foregroundStyle(.white.opacity(0.4))
        }
        .accessibilityHidden(true)
    }
}

/// A channel's square with its initials in its colour, when it has no logo.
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
            if let spec = DemoLogo.Spec(url) {
                DemoLogo(spec: spec)
            } else if let image = image ?? ImageStore.shared.cached(url, pixels) {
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
