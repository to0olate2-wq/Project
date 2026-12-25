import AVFoundation
import Network
import PlayerCore
import SwiftUI
import UIKit

// The fourth Live TV design (Dec 25, after the owner asked for better than the first three): the channel you stop on
// fills the top (its live picture, muted, once you stay on it; IPTVX, iMPlayer, YouTube TV), a short path from
// country to category under it, and the channels as coloured rows (UHF's guide) that read well with no guide at all.
// Shown with "-liveLayout stage" until the owner picks it.

// MARK: The live picture at the top, and when it may play

/// Whether the muted picture at the top may play: switched on in Settings, no player open (it would take a second
/// connection from the subscription), and not on mobile data unless allowed there too.
@MainActor
final class LivePreviewGate {
    static let shared = LivePreviewGate()
    /// Players open now (the full-screen player counts itself in and out).
    var playersOpen = 0
    private(set) var onMobileData = false
    private let monitor = NWPathMonitor()

    private init() {
        monitor.pathUpdateHandler = { path in
            let costly = path.isExpensive || path.isConstrained
            Task { @MainActor in LivePreviewGate.shared.onMobileData = costly }
        }
        monitor.start(queue: DispatchQueue(label: "live-preview-path", qos: .utility))
    }

    var allowed: Bool {
        let d = UserDefaults.standard
        let on = d.object(forKey: "livePreview") as? Bool ?? true
        let mobile = d.object(forKey: "livePreviewMobile") as? Bool ?? false
        return on && playersOpen == 0 && (mobile || !onMobileData)
    }
}

/// The muted live picture: asked for only after you stay on a channel for a moment, one at a time, stopped the
/// moment you leave, open the player, or the app goes to the background.
@MainActor @Observable
final class LivePreview {
    let player = AVPlayer()
    /// The picture is moving (the still card fades out under it).
    private(set) var live = false
    @ObservationIgnored private var current: String?
    @ObservationIgnored private var dwell: Task<Void, Never>?
    @ObservationIgnored private var itemWatch: NSKeyValueObservation?
    @ObservationIgnored private var playWatch: NSKeyValueObservation?

    init() {
        player.isMuted = true
        player.preventsDisplaySleepDuringVideoPlayback = false
        playWatch = player.observe(\.timeControlStatus) { [weak self] p, _ in
            let playing = p.timeControlStatus == .playing
            Task { @MainActor in self?.live = playing && self?.player.currentItem != nil }
        }
    }

    /// The channel stopped on (nil: none). Waits 1.5 seconds before it asks the provider for anything.
    func focus(_ ch: Channel?) {
        guard ch?.id != current else { return }
        stop()
        current = ch?.id
        guard let ch, ch.kind == .live, !ch.url.isEmpty else { return }
        dwell = Task { [weak self] in
            try? await Task.sleep(for: .milliseconds(1500))
            guard let self, !Task.isCancelled, self.current == ch.id, LivePreviewGate.shared.allowed else { return }
            let item = AVPlayerItem(asset: Sources.asset(for: ch))
            item.preferredForwardBufferDuration = 2
            item.preferredPeakBitRate = 1_500_000
            self.itemWatch = item.observe(\.status) { [weak self] it, _ in
                guard it.status == .failed else { return }
                // Apple's player can't open this one: the still card stays, nothing is tried again.
                Task { @MainActor in self?.halt() }
            }
            self.player.replaceCurrentItem(with: item)
            self.player.play()
        }
    }

    /// Stops and lets go of the stream, keeping which channel it was (so it isn't asked for again).
    func halt() {
        dwell?.cancel()
        dwell = nil
        itemWatch = nil
        player.pause()
        player.replaceCurrentItem(with: nil)
        live = false
    }

    /// Stops and forgets the channel.
    func stop() {
        halt()
        current = nil
    }
}

/// Shows the preview's picture, filling its frame.
private struct PreviewSurface: UIViewRepresentable {
    let player: AVPlayer

    final class Surface: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    }

    func makeUIView(context: Context) -> Surface {
        let v = Surface()
        v.playerLayer.player = player
        v.playerLayer.videoGravity = .resizeAspectFill
        v.isUserInteractionEnabled = false
        return v
    }

    func updateUIView(_ uiView: Surface, context: Context) {}
}

// MARK: A logo's own colour

/// The colour around a logo (its border pixels), so the logo sits on its own brand colour as in UHF; nil for a logo
/// with a see-through or white background, which then takes the channel's drawn colour.
@MainActor
final class LogoColors {
    static let shared = LogoColors()
    private var made: [String: UIColor?] = [:]

    func cached(_ url: String) -> UIColor?? { made[url] }

    func color(_ url: String) async -> UIColor? {
        if let hit = made[url] { return hit }
        guard !url.isEmpty, let image = await ImageStore.shared.load(url, 48), let cg = image.cgImage else {
            made[url] = .some(nil)
            return nil
        }
        let found = await Task.detached(priority: .utility) { LogoColors.border(cg) }.value
        made[url] = .some(found)
        return found
    }

    nonisolated static func border(_ cg: CGImage) -> UIColor? {
        let side = 16
        var px = [UInt8](repeating: 0, count: side * side * 4)
        guard let ctx = CGContext(data: &px, width: side, height: side, bitsPerComponent: 8, bytesPerRow: side * 4,
                                  space: CGColorSpaceCreateDeviceRGB(),
                                  bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return nil }
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: side, height: side))
        var r = 0, g = 0, b = 0, n = 0
        for y in 0..<side {
            for x in 0..<side where x == 0 || y == 0 || x == side - 1 || y == side - 1 {
                let i = (y * side + x) * 4
                guard px[i + 3] > 200 else { continue }
                r += Int(px[i]); g += Int(px[i + 1]); b += Int(px[i + 2]); n += 1
            }
        }
        guard n >= side * 2 else { return nil }
        let (cr, cg2, cb) = (Double(r) / Double(n) / 255, Double(g) / Double(n) / 255, Double(b) / Double(n) / 255)
        // White or near-white backgrounds say nothing about the brand.
        if cr > 0.9 && cg2 > 0.9 && cb > 0.9 { return nil }
        return UIColor(red: cr, green: cg2, blue: cb, alpha: 1)
    }
}

/// A channel's colour: its logo's own, or the one drawn from its name.
struct ChannelColor {
    static func pair(_ ch: Channel, logo: String, found: UIColor?) -> (Color, Color) {
        if let spec = DemoLogo.Spec(logo) { return (spec.color, spec.color.opacity(0.75)) }
        if let found { return (Color(found), Color(found).opacity(0.75)) }
        return Artwork.hue(ch.name)
    }
}

// MARK: The page

struct LiveStage: View {
    let ctx: LiveContext
    @Binding var playing: Channel?
    let openSearch: () -> Void
    @Environment(Library.self) private var library
    @Environment(\.scenePhase) private var phase
    @State private var preview = LivePreview()
    @State private var focused: Channel?
    @State private var folderPick: String?

    var body: some View {
        let sections = ctx.sections
        let first = sections.first?.1.first
        let top = focused ?? lastWatchedHere ?? first
        GeometryReader { g in
            VStack(spacing: 0) {
                StageScreen(channel: top, preview: preview, safeTop: g.safeAreaInsets.top, width: g.size.width,
                            heading: top.flatMap(heading(of:)), openSearch: openSearch, openGroups: ctx.openPicker) {
                    play(top)
                }
                StageBar(ctx: ctx, folderPick: $folderPick)
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 8, pinnedViews: [.sectionHeaders]) {
                        ForEach(Array(sections.enumerated()), id: \.offset) { _, part in
                            let look = SectionLook(part.1, library: library)
                            Section {
                                ForEach(part.1) { ch in
                                    StageRow(channel: ch, look: look, on: ch.id == top?.id) {
                                        if ch.id == top?.id { play(ch) } else { withAnimation(.snappy) { focused = ch } }
                                    }
                                }
                            } header: {
                                if let h = part.0 {
                                    Text(h).font(.subheadline.weight(.bold)).foregroundStyle(.secondary)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(.horizontal, 16).padding(.vertical, 6)
                                        .background(.bar)
                                }
                            }
                        }
                        if sections.isEmpty {
                            ContentUnavailableView("No channels here", systemImage: "tv",
                                                   description: Text("Pick another group from the line above."))
                        }
                    }
                    .padding(.top, 8).padding(.bottom, 90)
                }
            }
            .ignoresSafeArea(edges: .top)
        }
        .toolbar(.hidden, for: .navigationBar)
        .onChange(of: top?.id, initial: true) { preview.focus(top) }
        .onChange(of: ctx.chosen) { focused = nil }
        .onChange(of: playing?.id) { _, id in if id != nil { preview.stop() } else { preview.focus(top) } }
        .onChange(of: phase) { _, p in if p != .active { preview.stop() } else { preview.focus(top) } }
        .onDisappear { preview.stop() }
    }

    /// The channel last watched, when it is in this group: what the top shows first.
    private var lastWatchedHere: Channel? {
        let ids = Set(ctx.list.map(\.id))
        return library.recents(.live).first { ids.contains($0.id) }
    }

    private func heading(of ch: Channel) -> String? {
        ctx.sections.first { $0.1.contains { $0.id == ch.id } }?.0
    }

    /// The preview lets go of its stream first, so the player never shares the subscription with it.
    private func play(_ ch: Channel?) {
        guard let ch else { return }
        preview.stop()
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(250))
            playing = DownloadCenter.shared.playable(ch)
        }
    }
}

/// The top: the channel stopped on, large. Its live picture (muted) once it plays, its colour, logo and name
/// before that or when there's none; the page's buttons over it.
private struct StageScreen: View {
    let channel: Channel?
    let preview: LivePreview
    let safeTop: CGFloat
    let width: CGFloat
    let heading: String?
    let openSearch: () -> Void
    let openGroups: () -> Void
    let watch: () -> Void
    @Environment(Library.self) private var library
    @State private var logoColor: UIColor?

    var body: some View {
        let height = safeTop + min(width * 9 / 16, 300)
        let logo = channel.map { $0.logo.isEmpty ? (library.guideLogos[$0.epgKey] ?? "") : $0.logo } ?? ""
        let (a, b) = channel.map { ChannelColor.pair($0, logo: logo, found: logoColor) } ?? (.gray, .black)
        let now = channel.flatMap { library.nowPlaying($0) }
        ZStack(alignment: .bottomLeading) {
            LinearGradient(colors: [a, b, .black], startPoint: .topTrailing, endPoint: .bottomLeading)
            #if DEBUG
            if UserDefaults.standard.bool(forKey: "demoArt"), let channel {
                // The screenshots have no streams: a still photo stands where the live picture plays.
                RemoteImage(url: "https://picsum.photos/seed/\(abs(channel.id.hashValue % 97))/800/450", points: 400) { EmptyView() }
                    .frame(width: width, height: height).clipped()
            }
            #endif
            if let channel {
                ChannelFace(channel: channel, logo: logo, look: SectionLook(), size: 40, points: 240)
                    .frame(width: width * 0.5, height: (height - safeTop) * 0.55)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .padding(.top, safeTop)
                    .opacity(preview.live ? 0 : 1)
            }
            PreviewSurface(player: preview.player)
                .opacity(preview.live ? 1 : 0)
                .animation(.easeInOut(duration: 0.35), value: preview.live)
            LinearGradient(colors: [.black.opacity(0.55), .clear, .clear, .black.opacity(0.8)], startPoint: .top, endPoint: .bottom)
            VStack(spacing: 0) {
                HStack(spacing: 10) {
                    Text("Live TV").font(.title2.bold()).foregroundStyle(.white).shadow(radius: 6)
                    Spacer()
                    Button(action: openSearch) { GlassCircle { Image(systemName: "magnifyingglass") } }
                        .accessibilityLabel("Search channels")
                    Button(action: openGroups) { GlassCircle { Image(systemName: "square.grid.2x2") } }
                        .accessibilityLabel("All groups")
                    GlassCircle { AccountButton() }
                }
                .padding(.horizontal, 16).padding(.top, safeTop + 4)
                Spacer()
                if let channel {
                    HStack(alignment: .bottom, spacing: 12) {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text("LIVE").font(.caption2.weight(.heavy)).padding(.horizontal, 5).padding(.vertical, 2)
                                    .background(.red, in: RoundedRectangle(cornerRadius: 4))
                                QualityBadge(channel: channel)
                                if preview.live {
                                    Image(systemName: "speaker.slash.fill").font(.caption2).accessibilityLabel("Muted")
                                }
                            }
                            Text(channel.name).font(.title3.bold()).lineLimit(2).minimumScaleFactor(0.7)
                            if let now {
                                Text(now.title).font(.subheadline).opacity(0.9).lineLimit(1)
                                ProgressView(value: liveProgress(now)).tint(.white).frame(maxWidth: 200)
                            } else if let heading {
                                Text(heading).font(.subheadline).opacity(0.8).lineLimit(1)
                            }
                        }
                        Spacer(minLength: 0)
                        Button(action: watch) {
                            Label("Watch", systemImage: "play.fill").font(.headline)
                                .padding(.horizontal, 18).padding(.vertical, 11)
                                .background(.white, in: Capsule()).foregroundStyle(.black)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Watch \(channel.name)")
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16).padding(.bottom, 14)
                }
            }
        }
        .frame(width: width, height: height)
        .clipped()
        .contentShape(Rectangle())
        .onTapGesture(perform: watch)
        .task(id: logo) { logoColor = await LogoColors.shared.color(logo) }
        .shortGuide(channel ?? Channel(id: "", name: "", group: "", url: ""))
    }
}

/// Under the top: the country or kind (the part before the mark in the groups' names), then that one's
/// categories, two short lines in place of a box holding 900 groups.
private struct StageBar: View {
    let ctx: LiveContext
    @Binding var folderPick: String?
    @Environment(Library.self) private var library

    var body: some View {
        let groups = library.groups(.live)
        let folders = LiveGroups.folders(groups)
        let favs = library.favorites(.live).count
        let current = ctx.chosen == "★" ? "★" : (LiveGroups.folder(ctx.chosen).isEmpty ? "Other" : LiveGroups.folder(ctx.chosen))
        let shown = folderPick ?? current
        VStack(alignment: .leading, spacing: 8) {
            ScrollViewReader { reader in
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        if favs > 0 {
                            Button { folderPick = nil; ctx.pick("★") } label: { GroupChip(title: "★ Favourites", on: shown == "★") }
                                .buttonStyle(.plain).id("★")
                        }
                        ForEach(folders, id: \.0) { name, list in
                            Button {
                                folderPick = name
                                if list.count == 1, let only = list.first { ctx.pick(only) }
                            } label: {
                                GroupChip(title: folders.count > 1 ? name : "All", on: shown == name)
                            }
                            .buttonStyle(.plain).id(name)
                        }
                    }
                    .padding(.horizontal, 16)
                }
                .onAppear { reader.scrollTo(shown, anchor: .center) }
            }
            if shown != "★", let list = folders.first(where: { $0.0 == shown })?.1, list.count > 1 {
                ScrollViewReader { reader in
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(list, id: \.self) { g in
                                Button { ctx.pick(g) } label: {
                                    Text(short(g, folder: shown))
                                        .font(.footnote.weight(g == ctx.chosen ? .bold : .medium))
                                        .foregroundStyle(g == ctx.chosen ? Theme.accent : .secondary)
                                        .padding(.horizontal, 10).padding(.vertical, 6)
                                        .background(g == ctx.chosen ? Theme.accent.opacity(0.14) : .clear, in: Capsule())
                                }
                                .buttonStyle(.plain).id(g)
                            }
                        }
                        .padding(.horizontal, 12)
                    }
                    .onAppear { reader.scrollTo(ctx.chosen, anchor: .center) }
                    .onChange(of: shown) { reader.scrollTo(ctx.chosen, anchor: .center) }
                }
            }
        }
        .padding(.vertical, 10)
        .background(.bar)
    }

    /// "UK| SKY CINEMA" under UK reads "SKY CINEMA".
    private func short(_ g: String, folder: String) -> String {
        guard folder != "Other", let r = g.range(of: folder) else { return g }
        let rest = g[r.upperBound...].trimmingCharacters(in: CharacterSet(charactersIn: "|:▎┃]• "))
        return rest.isEmpty ? g : rest
    }
}

/// A channel as a coloured row (UHF): its logo on its own colour, its name with the part that tells it apart in
/// bold, its quality, and what's on now and next when the guide has them.
private struct StageRow: View {
    let channel: Channel
    let look: SectionLook
    let on: Bool
    let tap: () -> Void
    @Environment(Library.self) private var library
    @Environment(\.openGuide) private var openGuide
    @State private var logoColor: UIColor?

    var body: some View {
        let logo = channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo
        let (a, _) = ChannelColor.pair(channel, logo: logo, found: logoColor)
        let now = library.nowPlaying(channel)
        let next = library.upNext(channel)
        let fav = library.isFavorite(channel)
        Button(action: tap) {
            HStack(spacing: 8) {
                ZStack {
                    RoundedRectangle(cornerRadius: 12, style: .continuous).fill(a.gradient)
                    ChannelFace(channel: channel, logo: logo, look: look, size: 15, points: 120)
                        .padding(-6)
                }
                .frame(width: 84, height: 58)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                HStack(spacing: 6) {
                    VStack(alignment: .leading, spacing: 3) {
                        nameLine
                        if let now {
                            Text(now.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                            Text(Self.time(now.start) + " – " + Self.time(now.stop))
                                .font(.caption2).foregroundStyle(.secondary).monospacedDigit()
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    if let next, now != nil {
                        VStack(alignment: .leading, spacing: 3) {
                            Text("Next").font(.caption2.weight(.bold)).foregroundStyle(.secondary)
                            Text(next.title).font(.caption.weight(.medium)).lineLimit(2)
                        }
                        .frame(width: 92, alignment: .leading)
                        .padding(.leading, 6)
                        .overlay(alignment: .leading) { Rectangle().fill(.secondary.opacity(0.3)).frame(width: 1) }
                    } else if fav {
                        Image(systemName: "star.fill").font(.caption).foregroundStyle(.yellow)
                    }
                }
                .padding(.horizontal, 12)
                .frame(maxHeight: .infinity)
                .background(alignment: .leading) {
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            a.opacity(0.16)
                            if let now { a.opacity(0.22).frame(width: g.size.width * liveProgress(now)) }
                        }
                    }
                }
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            }
            .frame(height: 58)
            .padding(3)
            .overlay {
                if on { RoundedRectangle(cornerRadius: 14, style: .continuous).stroke(Theme.accent, lineWidth: 2) }
            }
            .padding(.horizontal, 13)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button { library.toggleFavorite(channel) } label: {
                Label(fav ? "Remove from Favourites" : "Add to Favourites", systemImage: fav ? "star.slash" : "star")
            }
            Button { openGuide(channel) } label: { Label("TV guide", systemImage: "list.bullet.rectangle") }
        }
        .task(id: logo) { logoColor = await LogoColors.shared.color(logo) }
        .shortGuide(channel)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(channel.name + (now.map { ", now \($0.title)" } ?? "") + (on ? ", at the top" : ""))
        .accessibilityHint(on ? "Plays it" : "Shows it at the top")
    }

    /// "SKY CINEMA ACTION": the shared start light, the rest bold; then the quality.
    @ViewBuilder private var nameLine: some View {
        let mark = Artwork.mark(channel.name, shared: look.shared)
        let start = mark == channel.name ? "" : String(channel.name.dropLast(mark.count))
        HStack(spacing: 5) {
            (Text(start).foregroundStyle(.secondary) + Text(mark).fontWeight(.bold))
                .font(library.nowPlaying(channel) == nil ? .body : .caption)
                .lineLimit(1)
                .truncationMode(.head)
            if let q = channel.tidyQuality {
                Text(q).font(.caption2.weight(.heavy)).foregroundStyle(.secondary)
                    .padding(.horizontal, 4).overlay(RoundedRectangle(cornerRadius: 3).stroke(.secondary.opacity(0.5)))
            }
        }
    }

    private static let clock: DateFormatter = {
        let f = DateFormatter()
        f.timeStyle = .short
        return f
    }()

    static func time(_ ms: Int64) -> String { clock.string(from: Date(timeIntervalSince1970: Double(ms) / 1000)) }
}

// MARK: Logos for the screenshots

/// The screenshots' made-up logos ("demologo:Name|RRGGBB|style"): a wordmark on a brand colour, so the pictures
/// show what a list with logos looks like. Never in a real playlist.
struct DemoLogo: View {
    struct Spec {
        let text: String
        let color: Color
        let style: Int
        init?(_ url: String) {
            guard url.hasPrefix("demologo:") else { return nil }
            let parts = url.dropFirst(9).split(separator: "|", omittingEmptySubsequences: false).map(String.init)
            text = parts.first ?? ""
            let hex = UInt32(parts.count > 1 ? parts[1] : "444444", radix: 16) ?? 0x444444
            color = Color(red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
            style = parts.count > 2 ? Int(parts[2]) ?? 0 : 0
        }
    }

    let spec: Spec

    var body: some View {
        GeometryReader { g in
            let h = g.size.height
            ZStack {
                spec.color
                switch spec.style {
                case 1:
                    Text(spec.text.lowercased()).font(.system(size: h * 0.42, weight: .black, design: .rounded))
                case 2:
                    VStack(spacing: 0) {
                        Text(spec.text.uppercased()).font(.system(size: h * 0.3, weight: .heavy))
                        Capsule().fill(.white).frame(width: g.size.width * 0.45, height: max(2, h * 0.05))
                    }
                default:
                    Text(spec.text).font(.system(size: h * 0.34, weight: .bold, design: .serif)).italic()
                }
            }
            .foregroundStyle(.white)
            .lineLimit(1)
            .minimumScaleFactor(0.3)
        }
    }
}
