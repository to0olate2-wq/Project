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

    static func hue(_ name: String) -> (Color, Color) {
        var h: UInt32 = 5381
        for u in name.unicodeScalars { h = (h &* 33) &+ u.value }
        let pair = hues[Int(h % UInt32(hues.count))]
        return (color(pair.0), color(pair.1))
    }

    static func initials(_ name: String) -> String {
        let words = name.split { !$0.isLetter && !$0.isNumber }
        return String(words.prefix(2).compactMap(\.first)).uppercased()
    }
}

/// A poster drawn for a title the provider sent none for: its colour and its name.
struct DrawnPoster: View {
    let name: String

    var body: some View {
        let (top, bottom) = Artwork.hue(name)
        ZStack(alignment: .bottomLeading) {
            LinearGradient(colors: [top, bottom], startPoint: .top, endPoint: .bottom)
            Text(name)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white)
                .lineLimit(3)
                .minimumScaleFactor(0.8)
                .padding(10)
        }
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
