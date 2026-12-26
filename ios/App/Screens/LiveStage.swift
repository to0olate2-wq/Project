import AVFoundation
import Network
import PlayerCore
import SwiftUI
import UIKit

// The fourth Live TV design (Dec 25, after the owner asked for better than the first three): the channel you stop on
// fills the top (its live picture, muted, once you stay on it; IPTVX, iMPlayer, YouTube TV), a short path from
// country to category under it, and the channels as coloured rows (UHF's guide) that read well with no guide at all.
// The owner approved it on Dec 25 ("iPhone live design" pictures); it is Live TV in the new look.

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

    /// Nothing else is reading from the provider either: a download, a recording or a small window would be cut off by a
    /// second connection.
    var allowed: Bool {
        guard wanted, playersOpen == 0 else { return false }
        return severalAtOnce || !(SmallWindow.shared.on || MiniPlayer.shared.on || downloading)
    }

    private var downloading: Bool {
        #if DEBUG
        if DemoData.on { return false }
        #endif
        return DownloadCenter.shared.items.contains { $0.state == .running }
    }

    /// The subscription plays on more than one device at once, as the provider said when it was last asked.
    private var severalAtOnce: Bool {
        guard let id = Library.shared.currentId, let data = UserDefaults.standard.data(forKey: "accountChecked.\(id)"),
              let account = try? JSONDecoder().decode(Account.self, from: data) else { return false }
        return (account.max ?? 1) > 1
    }

    /// Switched on, and on a connection it may use.
    var wanted: Bool {
        let d = UserDefaults.standard
        let on = d.object(forKey: "livePreview") as? Bool ?? true
        let mobile = d.object(forKey: "livePreviewMobile") as? Bool ?? false
        return on && (mobile || !onMobileData)
    }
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

// MARK: The page (as the owner approved it on Dec 25, "iPhone live design" pictures)

/// A channel's colour as a UIColor, to mix with the page's background.
enum StageColor {
    static func base(_ ch: Channel, logo: String, found: UIColor?) -> UIColor {
        if let spec = DemoLogo.Spec(logo) { return UIColor(spec.color) }
        if let found { return found }
        let pair = Artwork.hues[Int(Artwork.hueIndex(ch.name))]
        return UIColor(Artwork.color(pair.0))
    }

    /// The rows' colours, in order down a group, so neighbours always differ (as in the approved pictures):
    /// red, amber, purple, teal, blue, pink, indigo, slate, green.
    static let palette: [UIColor] = {
        let hex: [Int] = [0xC8412F, 0xC98A1E, 0x8E44AD, 0x23917A, 0x3466C4, 0xC23A79, 0x5B48C9, 0x55708A, 0x2E9447]
        return hex.map { (h: Int) -> UIColor in
            let r = CGFloat((h >> 16) & 255) / 255
            let g = CGFloat((h >> 8) & 255) / 255
            let b = CGFloat(h & 255) / 255
            return UIColor(red: r, green: g, blue: b, alpha: 1)
        }
    }()

    static func row(_ index: Int) -> UIColor { palette[((index % palette.count) + palette.count) % palette.count] }

    /// [c] laid over the page's background at [k] (the rows: 34% on dark, 17% on light).
    static func mix(_ c: UIColor, _ k: CGFloat, dark: Bool) -> Color {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        c.getRed(&r, green: &g, blue: &b, alpha: &a)
        let base: CGFloat = dark ? 0.043 : 1
        return Color(red: base + (r - base) * k, green: base + (g - base) * k, blue: base + (b - base) * k)
    }

    static func shade(_ c: UIColor, _ k: CGFloat) -> Color {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        c.getRed(&r, green: &g, blue: &b, alpha: &a)
        if k >= 0 { return Color(red: r + (1 - r) * k, green: g + (1 - g) * k, blue: b + (1 - b) * k) }
        return Color(red: r * (1 + k), green: g * (1 + k), blue: b * (1 + k))
    }
}

/// A country or kind (the part before the mark in the groups' names): its flag or a short badge, and its name.
enum GroupFolder {
    static func name(_ code: String) -> String {
        switch code.uppercased() {
        case "AR", "ARAB", "ARABIC": return "Arabic"
        case "UK", "GB": return "UK"
        case "US", "USA": return "USA"
        case "OTHER", "": return "Other"
        default:
            if let r = region(code), let n = Locale.current.localizedString(forRegionCode: r), n.count <= 14 { return n }
            return code
        }
    }

    /// "AR| مصر" names a country in Arabic: its flag beside the group's name.
    static func arabicCountryFlag(_ name: String) -> String? {
        let countries: [String: String] = ["مصر": "EG", "السعودية": "SA", "الامارات": "AE", "الإمارات": "AE", "الكويت": "KW",
                                           "قطر": "QA", "البحرين": "BH", "عمان": "OM", "عُمان": "OM", "الاردن": "JO", "الأردن": "JO",
                                           "لبنان": "LB", "سوريا": "SY", "العراق": "IQ", "فلسطين": "PS", "اليمن": "YE",
                                           "المغرب": "MA", "الجزائر": "DZ", "تونس": "TN", "ليبيا": "LY", "السودان": "SD"]
        let n = name.trimmingCharacters(in: .whitespaces)
        guard let code = countries.first(where: { n == $0.key || n.hasPrefix($0.key + " ") })?.value else { return nil }
        return flag(code)
    }

    /// The flag, for a code that is a country (AR is Arabic in IPTV lists, not Argentina: no flag).
    static func flag(_ code: String) -> String? {
        guard let r = region(code) else { return nil }
        return r.unicodeScalars.compactMap { UnicodeScalar(127_397 + $0.value) }.map(String.init).joined()
    }

    private static func region(_ code: String) -> String? {
        let c = code.uppercased()
        if c == "UK" { return "GB" }
        if c == "USA" { return "US" }
        guard c.count == 2, c != "AR", c.allSatisfy({ $0.isLetter }),
              Locale.Region.isoRegions.contains(where: { $0.identifier == c }) else { return nil }
        return c
    }
}

/// The flag, or the code in a small rounded square when it isn't a country.
struct FolderBadge: View {
    let code: String
    var size: CGFloat = 21

    var body: some View {
        if let f = GroupFolder.flag(code) {
            Text(f).font(.system(size: size))
        } else {
            Text(code == "Other" ? "•••" : code.uppercased())
                .font(.system(size: size * 0.45, weight: .heavy, design: .rounded))
                .lineLimit(1).minimumScaleFactor(0.5)
                .frame(width: size * 1.35, height: size * 0.95)
                .background(Color.secondary.opacity(0.25), in: RoundedRectangle(cornerRadius: size * 0.22))
        }
    }
}

struct LiveStage: View {
    let ctx: LiveContext
    @Binding var playing: Channel?
    let openSearch: () -> Void
    @Environment(Library.self) private var library
    @Environment(\.scenePhase) private var phase
    @Environment(\.colorScheme) private var scheme
    @State private var preview = LivePreview()
    @State private var focused: Channel?
    @State private var collapsed = false
    @State private var kept = StagePages()
    /// The channels come a frame after the picture at the top, the first time the page opens.
    @State private var rows = false

    var body: some View {
        let page = kept.page(ctx, library)
        let sections = page.sections
        let top = focused ?? lastWatchedHere(page.ids) ?? sections.first?.1.first
        let hasGuide = ctx.list.lazy.filter { !$0.isSeparator }.prefix(12).contains { library.nowPlaying($0) != nil }
        GeometryReader { g in
            VStack(spacing: 0) {
                if collapsed {
                    StageMini(channel: top, color: topColor(top, sections), preview: preview, safeTop: g.safeAreaInsets.top) { play(top) }
                } else {
                    StageHero(channel: top, color: topColor(top, sections), preview: preview, safeTop: g.safeAreaInsets.top, width: g.size.width,
                              subtitle: top.map(subtitle(for:)) ?? "") { play(top) }
                }
                StageBar(ctx: ctx, openSearch: openSearch)
                if hasGuide { StageRuler(width: g.size.width) }
                ScrollView {
                    GeometryReader { s in
                        Color.clear.preference(key: StageScroll.self, value: s.frame(in: .named("stage")).minY)
                    }
                    .frame(height: 0)
                    LazyVStack(alignment: .leading, spacing: 7) {
                        ForEach(Array((rows ? sections : []).enumerated()), id: \.offset) { i, part in
                            let look = page.looks[i]
                            if let h = part.0 {
                                Text(h).font(.system(size: 17, weight: .bold)).lineLimit(1)
                                    .padding(.horizontal, 4).padding(.top, i == 0 ? 0 : 9).padding(.bottom, 3)
                            }
                            ForEach(Array(part.1.enumerated()), id: \.element.id) { n, ch in
                                StageRow(channel: ch, look: look, color: StageColor.row(n), on: ch.id == top?.id, rowWidth: g.size.width - 28) {
                                    if ch.id == top?.id { play(ch) } else { withAnimation(.snappy) { focused = ch } }
                                }
                            }
                        }
                        if sections.isEmpty, let waiting = library.waiting {
                            ProgressView(waiting).frame(maxWidth: .infinity).padding(.top, 60)
                        } else if sections.isEmpty {
                            ContentUnavailableView("No channels here", systemImage: "tv",
                                                   description: Text("Pick another group from the line above."))
                        }
                    }
                    .padding(.horizontal, 14).padding(.top, 2).padding(.bottom, 100)
                }
                .coordinateSpace(name: "stage")
                .onPreferenceChange(StageScroll.self) { y in
                    if !collapsed && y < -70 { withAnimation(.snappy) { collapsed = true } }
                    else if collapsed && y > -4 { withAnimation(.snappy) { collapsed = false } }
                }
            }
            .ignoresSafeArea(edges: .top)
        }
        .toolbar(.hidden, for: .navigationBar)
        .task {
            guard !rows else { return }
            try? await Task.sleep(for: .milliseconds(20))
            rows = true
        }
        .onChange(of: top?.id, initial: true) { if playing == nil { preview.focus(top) } }
        .onChange(of: ctx.chosen) { focused = nil }
        .onChange(of: playing?.id) { _, id in
            if id != nil { preview.stop(); return }
            LiveCarry.stageWaits = false
            LiveCarry.toPlayer = nil
            if let back = LiveCarry.toStage {
                // The full screen closed: the same picture goes on here, small, on the channel it was left on.
                LiveCarry.toStage = nil
                focused = library.channel(id: back.channel.id) ?? back.channel
                preview.adopt(back)
            } else {
                preview.stop()
                preview.focus(top)
            }
        }
        // Pulling down the notifications is not leaving.
        .onChange(of: phase) { _, p in
            if p == .background { preview.stop() } else if p == .active, playing == nil { preview.focus(top) }
        }
        .onDisappear { preview.leave() }
        .onAppear {
            // The channel in the bar or the small window takes its place at the top again.
            if playing == nil, MiniPlayer.shared.on, let back = MiniPlayer.shared.hand() {
                DownloadCenter.shared.streaming(false)
                focused = library.channel(id: back.channel.id) ?? back.channel
                preview.adopt(back)
            }
            #if DEBUG
            if UserDefaults.standard.bool(forKey: "stageCollapsed") { collapsed = true }
            SelfTest.stage = (preview, { ch in withAnimation(.snappy) { focused = ch } })
            // "-stageOpen YES": the picture at the top is tapped once it has been playing for a while.
            if UserDefaults.standard.bool(forKey: "stageOpen") {
                Task {
                    try? await Task.sleep(for: .seconds(7))
                    play(focused ?? lastWatchedHere(page.ids) ?? sections.first?.1.first)
                }
            }
            #endif
        }
    }

    /// The colour of the channel at the top: the same as its row's.
    private func topColor(_ ch: Channel?, _ sections: [(String?, [Channel])]) -> UIColor {
        guard let ch else { return .darkGray }
        for part in sections { if let n = part.1.firstIndex(where: { $0.id == ch.id }) { return StageColor.row(n) } }
        return StageColor.row(Int(Artwork.hueIndex(ch.name)))
    }

    /// The channel last watched, when it is in this group: what the top shows first.
    private func lastWatchedHere(_ ids: Set<String>) -> Channel? {
        return library.recents(.live).first { ids.contains($0.id) }
    }

    /// "Evening Match · 38 min left" when the guide has it; else "UK · SKY CINEMA" (the country, then the group).
    private func subtitle(for ch: Channel) -> String {
        if let now = library.nowPlaying(ch) {
            let left = max(1, Int((now.stop - nowMs()) / 60_000))
            return "\(now.title) · \(left) min left"
        }
        let f = LiveGroups.folder(ch.group)
        let short = StageBar.short(ch.group, folder: f).capitalizedIfShouting
        return f.isEmpty ? ch.group.capitalizedIfShouting : "\(GroupFolder.name(f)) · \(short)"
    }

    /// The small picture itself goes full screen, still playing. Only a channel that isn't open yet is opened there.
    private func play(_ ch: Channel?) {
        guard let ch, playing == nil else { return }
        LiveCarry.stageWaits = true
        if let c = preview.hand(ch) {
            LiveCarry.toPlayer = c
            playing = c.channel
            return
        }
        preview.stop()
        playing = DownloadCenter.shared.playable(ch)
    }
}

/// A group's page worked out once (its headings, the words and logos its channels share), not on every redraw: the
/// page draws again for the picture at the top, a scroll that folds it, each answer about a programme.
@MainActor
private final class StagePages {
    struct Page {
        let sections: [(String?, [Channel])]
        let looks: [SectionLook]
        let ids: Set<String>
    }
    private var made: (String, Page)?

    func page(_ ctx: LiveContext, _ library: Library) -> Page {
        // The first and last ids and the count tell a changed Favourites list or a channel hidden as not working.
        let stamp = "\(ctx.chosen)|\(library.listVersion)|\(ctx.list.count)|\(ctx.list.first?.id ?? "")|\(ctx.list.last?.id ?? "")|\(library.guideLogos.count)|\(library.currentId ?? "")"
        if let m = made, m.0 == stamp, ctx.chosen != "★" { return m.1 }
        let sections = ctx.sections
        let p = Page(sections: sections, looks: sections.map { SectionLook($0.1, library: library) }, ids: Set(ctx.list.map(\.id)))
        made = (stamp, p)
        return p
    }
}

private struct StageScroll: PreferenceKey {
    static let defaultValue: CGFloat = 0
    static func reduce(value: inout CGFloat, nextValue: () -> CGFloat) { value = nextValue() }
}

/// The still picture under the live one: the channel's colour with its logo or its words, large.
private struct StageStill: View {
    let channel: Channel
    let logo: String
    let color: UIColor
    var markSize: CGFloat = 40

    var body: some View {
        ZStack {
            LinearGradient(colors: [StageColor.shade(color, 0.12), Color(color), StageColor.shade(color, -0.75)],
                           startPoint: .topTrailing, endPoint: .bottomLeading)
            #if DEBUG
            if UserDefaults.standard.bool(forKey: "demoArt") {
                // The screenshots have no streams: a still photo stands where the live picture plays.
                RemoteImage(url: "https://picsum.photos/seed/\(abs(channel.name.hashValue % 97))/800/450", points: 400) { EmptyView() }
            }
            #endif
        }
    }
}

/// The top: the channel stopped on, under the status bar, with its name, LIVE and quality on it and the sound and
/// full screen buttons at the right; its muted live picture once it plays.
private struct StageHero: View {
    let channel: Channel?
    let color: UIColor
    let preview: LivePreview
    let safeTop: CGFloat
    let width: CGFloat
    let subtitle: String
    let watch: () -> Void
    @Environment(Library.self) private var library

    var body: some View {
        let height: CGFloat = 238 + safeTop
        let logo = channel.map { $0.logo.isEmpty ? (library.guideLogos[$0.epgKey] ?? "") : $0.logo } ?? ""
        let now = channel.flatMap { library.nowPlaying($0) }
        ZStack(alignment: .bottomLeading) {
            if let channel {
                StageStill(channel: channel, logo: logo, color: color)
                if !preview.live && !UserDefaults.standard.bool(forKey: "demoArt") {
                    ChannelFace(channel: channel, logo: logo, look: SectionLook(), size: 42, points: 240)
                        .frame(width: width * 0.55, height: 120)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .padding(.bottom, 60)
                }
            } else {
                Color.black
            }
            PreviewSurface(carry: preview.carry)
                .opacity(preview.live ? 1 : 0)
                .animation(preview.live ? .easeOut(duration: 0.15) : nil, value: preview.live)
            LinearGradient(stops: [.init(color: .black.opacity(0.45), location: 0), .init(color: .clear, location: 0.26),
                                   .init(color: .clear, location: 0.45), .init(color: .black.opacity(0.78), location: 1)],
                           startPoint: .top, endPoint: .bottom)
            if let channel {
                HStack(alignment: .bottom, spacing: 9) {
                    VStack(alignment: .leading, spacing: 0) {
                        HStack(spacing: 6) {
                            Text("LIVE").font(.system(size: 11, weight: .bold))
                                .padding(.horizontal, 7).padding(.vertical, 4)
                                .background(Color(red: 1, green: 0.23, blue: 0.19), in: RoundedRectangle(cornerRadius: 6))
                            if let q = channel.tidyQuality {
                                Text(q).font(.system(size: 10.5, weight: .bold))
                                    .padding(.horizontal, 6).padding(.vertical, 2.5)
                                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(.white.opacity(0.75), lineWidth: 1.5))
                            }
                        }
                        Text(channel.name.capitalizedIfShouting).font(.system(size: 27, weight: .bold)).tracking(-0.6)
                            .lineLimit(2).minimumScaleFactor(0.6).padding(.top, 8)
                        if !subtitle.isEmpty {
                            Text(subtitle).font(.system(size: 14)).opacity(0.86).lineLimit(1).padding(.top, 2)
                        }
                    }
                    Spacer(minLength: 0)
                    StageRoundButton(symbol: preview.muted ? "speaker.slash" : "speaker.wave.2",
                                     label: preview.muted ? "Sound on" : "Sound off") { preview.toggleMute() }
                    StageRoundButton(symbol: "arrow.up.left.and.arrow.down.right", label: "Full screen", action: watch)
                }
                .foregroundStyle(.white)
                .padding(.leading, 18).padding(.trailing, 16).padding(.bottom, 18)
            }
            if let now {
                GeometryReader { g in
                    ZStack(alignment: .leading) {
                        Rectangle().fill(.white.opacity(0.28))
                        Rectangle().fill(Color(red: 1, green: 0.23, blue: 0.19)).frame(width: g.size.width * liveProgress(now))
                    }
                }
                .frame(height: 3)
            }
        }
        .frame(width: width, height: height)
        .clipped()
        .contentShape(Rectangle())
        .onTapGesture(perform: watch)
        .accessibilityElement(children: .contain)
        .accessibilityLabel(channel.map { "\($0.name), live. \(subtitle)" } ?? "")
    }
}

private struct StageRoundButton: View {
    let symbol: String
    let label: String
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Image(systemName: symbol).font(.system(size: 17, weight: .medium))
                .frame(width: 40, height: 40)
                .background(Color(white: 0.08, opacity: 0.55), in: Circle())
                .foregroundStyle(.white)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

/// The top once you scroll: a small bar that stays, with the picture, the name and LIVE.
private struct StageMini: View {
    let channel: Channel?
    let color: UIColor
    let preview: LivePreview
    let safeTop: CGFloat
    let watch: () -> Void
    @Environment(Library.self) private var library

    var body: some View {
        let logo = channel.map { $0.logo.isEmpty ? (library.guideLogos[$0.epgKey] ?? "") : $0.logo } ?? ""
        HStack(spacing: 11) {
            ZStack {
                if let channel {
                    StageStill(channel: channel, logo: logo, color: color)
                    if !preview.live && !UserDefaults.standard.bool(forKey: "demoArt") {
                        ChannelFace(channel: channel, logo: logo, look: SectionLook(), size: 14, points: 120)
                    }
                }
                PreviewSurface(carry: preview.carry).opacity(preview.live ? 1 : 0)
            }
            .frame(width: 112, height: 66)
            .clipped()
            VStack(alignment: .leading, spacing: 3) {
                Text(channel?.name.capitalizedIfShouting ?? "").font(.system(size: 14.5, weight: .bold)).lineLimit(1)
                HStack(spacing: 4) {
                    Circle().fill(Color(red: 1, green: 0.23, blue: 0.19)).frame(width: 7, height: 7)
                    Text("LIVE").font(.system(size: 11)).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
            Button { preview.toggleMute() } label: {
                Image(systemName: preview.muted ? "speaker.slash" : "speaker.wave.2").font(.system(size: 18)).frame(width: 38, height: 38)
            }
            .buttonStyle(.plain).accessibilityLabel(preview.muted ? "Sound on" : "Sound off")
            Button(action: watch) {
                Image(systemName: "arrow.up.left.and.arrow.down.right").font(.system(size: 18)).frame(width: 38, height: 38)
            }
            .buttonStyle(.plain).accessibilityLabel("Full screen")
        }
        .padding(.trailing, 8)
        .frame(height: 66)
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .padding(.horizontal, 14).padding(.top, safeTop + 4).padding(.bottom, 2)
        .contentShape(Rectangle())
        .onTapGesture(perform: watch)
    }
}

/// The one line of controls: the group with its flag (opens countries and categories), Favourites, search.
private struct StageBar: View {
    let ctx: LiveContext
    let openSearch: () -> Void
    @Environment(Library.self) private var library

    var body: some View {
        let fav = ctx.chosen == "★"
        let folder = fav ? "" : LiveGroups.folder(ctx.chosen)
        HStack(spacing: 6) {
            Button(action: ctx.openPicker) {
                HStack(spacing: 8) {
                    if fav {
                        Image(systemName: "star.fill").foregroundStyle(.yellow).font(.system(size: 19))
                    } else if let flag = GroupFolder.arabicCountryFlag(Self.short(ctx.chosen, folder: folder)) {
                        Text(flag).font(.system(size: 21))
                    } else {
                        FolderBadge(code: folder.isEmpty ? "Other" : folder)
                    }
                    Text(fav ? "Favourites" : Self.short(ctx.chosen, folder: folder).capitalizedIfShouting)
                        .font(.system(size: 20, weight: .semibold)).tracking(-0.3).lineLimit(1)
                    Image(systemName: "chevron.down").font(.system(size: 15, weight: .semibold)).foregroundStyle(.secondary)
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Group \(ctx.title). Change group")
            Spacer(minLength: 4)
            if library.favorites(.live).count > 0 {
                Button { ctx.pick(fav ? (LiveGroups.recent.first ?? "") : "★") } label: {
                    Image(systemName: fav ? "star.fill" : "star").font(.system(size: 21)).frame(width: 38, height: 38)
                        .foregroundStyle(fav ? Color.yellow : Color.primary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(fav ? "Leave Favourites" : "Favourites")
            }
            Button(action: openSearch) {
                Image(systemName: "magnifyingglass").font(.system(size: 21)).frame(width: 38, height: 38)
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Search channels")
        }
        .padding(.leading, 18).padding(.trailing, 14)
        .frame(minHeight: 58)
    }

    /// "UK| SKY CINEMA" under UK reads "SKY CINEMA".
    static func short(_ g: String, folder: String) -> String {
        guard !folder.isEmpty, let r = g.range(of: folder) else { return g }
        let rest = g[r.upperBound...].trimmingCharacters(in: CharacterSet(charactersIn: "|:▎┃]• "))
        return rest.isEmpty ? g : rest
    }
}

extension String {
    static let marks: Set<String> = ["BBC", "ITV", "MBC", "CNN", "HBO", "TNT", "OSN", "DMC", "TLC", "AMC", "BT", "RTL", "ZDF", "ARD",
                                     "TRT", "NBC", "CBS", "ABC", "ESPN", "MTV", "FHD", "UHD", "HEVC", "RAW", "VIP", "USA", "UAE",
                                     "KSA", "EPL", "UFC", "WWE", "NBA", "NFL", "F1", "TV", "FX", "SD", "HD", "EXYU", "CBC", "LBC",
                                     "LBCI", "MTV", "RT", "CNBC", "TF1", "M6", "BFM", "DAZN", "SSC", "TOD", "ART", "ADTV", "DW"]

    /// "SKY CINEMA" reads "Sky Cinema"; names already in mixed case, Arabic and short codes (HD, BBC) stay.
    var capitalizedIfShouting: String {
        let letters = filter(\.isLetter)
        guard letters.count > 4, letters == letters.uppercased(), letters != letters.lowercased() else { return self }
        return split(separator: " ").map { w in
            // Marks (HD, 4K, BBC, UK, MBC) stay in capitals; words (SKY, ONE) read as words.
            let word = String(w)
            if word.count <= 2 || word.contains(where: \.isNumber) || Self.marks.contains(word) { return word }
            return word.capitalized
        }.joined(separator: " ")
    }
}

/// Over the rows when the group has a guide: Now, then the half hours, where the programme blocks show them.
private struct StageRuler: View {
    let width: CGFloat

    var body: some View {
        let start = StageTimeline.windowStart(nowMs())
        let scale = StageTimeline.scale
        let origin: CGFloat = 14 + 104 + 2
        ZStack(alignment: .leading) {
            Text("Now").font(.system(size: 12, weight: .bold)).foregroundStyle(Color(red: 1, green: 0.32, blue: 0.28))
                .position(x: origin + CGFloat(nowMs() - start) / 60_000 * scale, y: 11)
            ForEach(StageTimeline.halfHours(after: nowMs(), count: 3), id: \.self) { t in
                let x = origin + CGFloat(t - start) / 60_000 * scale
                let nowX = origin + CGFloat(nowMs() - start) / 60_000 * scale
                if x < width - 20 && abs(x - nowX) > 52 {
                    Text(StageTimeline.time(t)).font(.system(size: 12)).foregroundStyle(.secondary).position(x: x, y: 11)
                }
            }
        }
        .frame(width: width, height: 22)
        .clipped()
    }
}

enum StageTimeline {
    /// Points per minute: about an hour and a half across a phone's row.
    static let scale: CGFloat = 2.9
    /// The rows start 25 minutes before now, so the programme on now and what's next both show.
    static func windowStart(_ now: Int64) -> Int64 { now - 25 * 60_000 }

    static func halfHours(after now: Int64, count: Int) -> [Int64] {
        let half: Int64 = 30 * 60_000
        let first = (now / half + 1) * half
        return (0..<count).map { first + Int64($0) * half }
    }

    private static let clock: DateFormatter = {
        let f = DateFormatter()
        f.setLocalizedDateFormatFromTemplate("j:mm")
        return f
    }()

    static func time(_ ms: Int64) -> String {
        clock.string(from: Date(timeIntervalSince1970: Double(ms) / 1000)).replacingOccurrences(of: " AM", with: "")
            .replacingOccurrences(of: " PM", with: "")
    }
}

/// A channel as one shape in its colour (UHF): the logo part at the left (its logo, or the words that tell it
/// apart when the logo repeats or is missing), then its name and qualities, or its programmes when there is a guide.
private struct StageRow: View {
    let channel: Channel
    let look: SectionLook
    let color: UIColor
    let on: Bool
    let rowWidth: CGFloat
    let tap: () -> Void
    @Environment(Library.self) private var library
    @Environment(\.openGuide) private var openGuide
    @State private var editing = false
    @Environment(\.colorScheme) private var scheme
    /// Larger text in the iPhone's settings makes the rows' words and height grow (up to a third more).
    @ScaledMetric(relativeTo: .body) private var textScale: CGFloat = 1
    private var k: CGFloat { min(max(textScale, 0.9), 1.35) }
    private var rowHeight: CGFloat { (61 * k).rounded() }

    var body: some View {
        let logo = channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo
        let base = color
        let dark = scheme == .dark
        let programmes = library.schedule(channel)
        let now = library.nowPlaying(channel)
        let fav = library.isFavorite(channel)
        Button(action: tap) {
            HStack(spacing: 0) {
                logoPart(logo: logo, base: base)
                if now != nil {
                    timeline(programmes, base: base, dark: dark)
                } else {
                    namePart
                }
            }
            .frame(height: rowHeight)
            .background(StageColor.mix(base, dark ? 0.34 : 0.17, dark: dark))
            .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
            .padding(on ? 4 : 0)
            .overlay {
                if on { RoundedRectangle(cornerRadius: 19, style: .continuous).stroke(Color(base), lineWidth: 2) }
            }
            .padding(on ? -4 : 0)
            .padding(.vertical, on ? 4 : 0)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu {
            Button { library.toggleFavorite(channel) } label: {
                Label(fav ? "Remove from Favourites" : "Add to Favourites", systemImage: fav ? "star.slash" : "star")
            }
            Button { openGuide(channel) } label: { Label("TV guide", systemImage: "list.bullet.rectangle") }
            if RecordCenter.canRecord(channel) { Menu { RecordMenu(channel: channel) } label: { Label("Record", systemImage: "record.circle") } }
            if !Prefs.shared.kidsActive && library.channel(id: channel.id) != nil {
                Button { library.channelToTop(channel) } label: { Label("Move to top", systemImage: "arrow.up.to.line") }
                Button { editing = true } label: { Label("Rename or change picture", systemImage: "pencil") }
            }
        }
        .sheet(isPresented: $editing) { EditChannelView(channel: channel) }
        .shortGuide(channel)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(channel.name + (now.map { ", now \($0.title)" } ?? "") + (on ? ", playing above" : ""))
        .accessibilityHint(on ? "Opens it full screen" : "Shows it above")
        .accessibilityAddTraits(.isButton)
    }

    /// The logo on the channel's colour; with no logo of its own, the name in two lines: the part its neighbours
    /// share, small, and the part that is its own, large.
    private func logoPart(logo: String, base: UIColor) -> some View {
        let own = !logo.isEmpty && !look.repeated.contains(logo)
        let mark = Artwork.mark(channel.name, shared: look.shared)
        let shared = look.shared.joined(separator: " ")
        return ZStack {
            LinearGradient(colors: [StageColor.shade(base, 0.12), Color(base), StageColor.shade(base, -0.18)],
                           startPoint: .topLeading, endPoint: .bottomTrailing)
            if own {
                RemoteImage(url: logo, points: 100, fit: true) { words(shared: shared, mark: mark) }
                    .padding(.horizontal, 12).padding(.vertical, 10)
            } else {
                words(shared: shared, mark: mark)
            }
        }
        .frame(width: 104)
    }

    private func words(shared: String, mark: String) -> some View {
        VStack(spacing: 2) {
            if !shared.isEmpty {
                Text(shared.uppercased()).font(.system(size: 8.5, weight: .semibold)).tracking(1.2).opacity(0.88).lineLimit(1)
            }
            let alone = shared.isEmpty ? Self.withoutChannelWord(mark) : mark.uppercased()
            Text(alone)
                .font(.system(size: shared.isEmpty ? (alone.count > 12 ? 15 : 17.5) : (mark.count > 7 ? 12.5 : 15), weight: .heavy))
                .multilineTextAlignment(.center)
                .lineLimit(2)
                .minimumScaleFactor(0.55)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 6)
    }

    /// "قناة النيل للدراما" shows "النيل للدراما" in the logo part: the word for channel says nothing there.
    static func withoutChannelWord(_ s: String) -> String {
        for w in ["قناة ", "قناه ", "Channel "] where s.hasPrefix(w) && s.count > w.count + 2 { return String(s.dropFirst(w.count)) }
        return s
    }

    private var namePart: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(channel.name.capitalizedIfShouting).font(.system(size: 16 * k, weight: .semibold)).tracking(-0.2).lineLimit(1)
                .truncationMode(look.shared.isEmpty ? .tail : .head)
            if on {
                HStack(spacing: 5) {
                    PlayingBars()
                    Text("Playing above").font(.system(size: 12 * k)).foregroundStyle(.secondary)
                }
            } else {
                let qualities = self.qualities
                if !qualities.isEmpty {
                    HStack(spacing: 5) {
                        ForEach(qualities, id: \.self) { q in
                            Text(q).font(.system(size: 9.5 * k, weight: .bold))
                                .padding(.horizontal, 4).padding(.vertical, 1.5)
                                .overlay(RoundedRectangle(cornerRadius: 4).stroke(lineWidth: 1))
                        }
                    }
                    .foregroundStyle(.secondary)
                }
            }
        }
        .padding(.horizontal, 14)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// Every quality the channel comes in (its versions, best first): 4K HD.
    private var qualities: [String] {
        let all = (library.versions[channel.id] ?? [channel]).compactMap(\.tidyQuality)
        var seen = Set<String>()
        return all.filter { seen.insert($0).inserted }
    }

    /// The programmes as blocks along time, the one on now stronger, a red line at now.
    private func timeline(_ list: [Program], base: UIColor, dark: Bool) -> some View {
        let start = StageTimeline.windowStart(nowMs())
        let scale = StageTimeline.scale
        let width = rowWidth - 104 - 2
        let end = start + Int64(width / scale * 60_000)
        let shown = list.filter { $0.stop > start && $0.start < end }
        let nowX = CGFloat(nowMs() - start) / 60_000 * scale
        return ZStack(alignment: .leading) {
            ForEach(Array(shown.enumerated()), id: \.offset) { _, p in
                let x0 = max(0, CGFloat(p.start - start) / 60_000 * scale)
                let x1 = min(width, CGFloat(p.stop - start) / 60_000 * scale)
                let isNow = p.start <= nowMs() && p.stop > nowMs()
                let w = x1 - x0 - 2
                VStack(alignment: .leading, spacing: 3) {
                    if w >= 76 { Text(StageTimeline.time(p.start)).font(.system(size: 11 * k)).opacity(0.72).lineLimit(1) }
                    if w >= 46 { Text(p.title).font(.system(size: 14.5 * k, weight: .semibold)).lineLimit(1) }
                }
                .padding(.horizontal, 11)
                .frame(width: max(0, x1 - x0 - 2), height: rowHeight, alignment: .leading)
                .background(StageColor.mix(base, isNow ? (dark ? 0.52 : 0.3) : (dark ? 0.26 : 0.14), dark: dark))
                .clipped()
                .offset(x: x0)
            }
            Rectangle().fill(Color(red: 1, green: 0.32, blue: 0.28).opacity(0.5)).frame(width: 2).offset(x: nowX)
        }
        .frame(width: width, height: rowHeight, alignment: .leading)
        .clipped()
        .padding(.leading, 2)
    }
}

/// Three small bars that move, beside "Playing above".
private struct PlayingBars: View {
    var body: some View {
        HStack(alignment: .bottom, spacing: 2) {
            ForEach([6.0, 11.0, 8.0], id: \.self) { h in
                RoundedRectangle(cornerRadius: 1).fill(Color(red: 1, green: 0.23, blue: 0.19)).frame(width: 3, height: h)
            }
        }
        .frame(height: 11)
        .accessibilityHidden(true)
    }
}

/// The 900 groups: countries (and kinds) with flags first, then that one's categories as coloured tiles, and a
/// search over every group.
/// A page reached from the groups sheet: the TV guide, Recently watched, Recordings.
struct StageLink: Identifiable {
    let title: String
    let symbol: String
    let color: Color
    let open: () -> Void
    var id: String { title }
}

struct StageGroups: View {
    let current: String
    var links: [StageLink] = []
    let pick: (String) -> Void
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var search = ""
    @State private var country: String?
    @State private var allFolders = false

    var body: some View {
        let groups = library.groups(.live)
        let folders = LiveGroups.folders(groups)
        let shown = country ?? (current == "★" ? folders.first?.0 : (LiveGroups.folder(current).isEmpty ? "Other" : LiveGroups.folder(current)))
        // Countries first (a flag, or Arabic), the chosen one leading and then the biggest; the rest under More.
        let isCountry = { (f: String) in GroupFolder.flag(f) != nil || GroupFolder.name(f) == "Arabic" }
        let ranked = folders.filter { isCountry($0.0) }.sorted { $0.1.count > $1.1.count }
        let lead = ranked.filter { $0.0 == shown } + ranked.filter { $0.0 != shown }
        let top = Array(lead.prefix(7))
        let rest = folders.filter { f in !top.contains { $0.0 == f.0 } }
        let shownFolders = allFolders || rest.count <= 1 ? top + rest : top
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 9) {
                    Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                    TextField("Search \(groups.count) groups", text: $search).autocorrectionDisabled()
                }
                .font(.system(size: 17))
                .padding(.horizontal, 15).frame(height: 48)
                .background(Color(.tertiarySystemFill), in: RoundedRectangle(cornerRadius: 15, style: .continuous))
                .padding(.top, 26)
                if !search.isBlank {
                    let words = search.lowercased().split(separator: " ")
                    let found = groups.filter { g in words.allSatisfy { g.lowercased().contains($0) } }
                    heading("\(found.count) groups")
                    self.tiles(Array(found.prefix(200)), folder: "")
                } else {
                    heading(ranked.isEmpty ? "Groups" : "Countries")
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 9), count: 4), spacing: 9) {
                        ForEach(shownFolders, id: \.0) { name, list in
                            folderTile(name, count: list.count, on: name == shown) { withAnimation(.snappy) { country = name } }
                        }
                        if shownFolders.count < folders.count {
                            folderTile("More", count: rest.reduce(0) { $0 + $1.1.count }, on: false) {
                                withAnimation(.snappy) { allFolders = true }
                            }
                        }
                    }
                    if let shown, let list = folders.first(where: { $0.0 == shown })?.1 {
                        heading(GroupFolder.name(shown))
                        self.tiles(list, folder: shown == "Other" ? "" : shown)
                    }
                    if library.favorites(.live).count > 0 || !LiveGroups.recent.isEmpty {
                        heading("Lately")
                        self.tiles((library.favorites(.live).isEmpty ? [] : ["★"]) + Array(LiveGroups.recent.filter { groups.contains($0) }.prefix(5)),
                                   folder: "")
                    }
                    if !links.isEmpty {
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 10) {
                                ForEach(links) { l in
                                    Button { dismiss(); l.open() } label: { ListPill(title: l.title, symbol: l.symbol, color: l.color) }
                                        .buttonStyle(.plain)
                                }
                            }
                        }
                        .padding(.top, 18)
                    }
                }
            }
            .padding(.horizontal, 18).padding(.bottom, 30)
        }
        .presentationDragIndicator(.visible)
        .accessibilityAction(.escape) { dismiss() }
    }

    /// A country (its flag, name and how many groups) or More (the rest).
    private func folderTile(_ name: String, count: Int, on: Bool, tap: @escaping () -> Void) -> some View {
        Button(action: tap) {
            VStack(spacing: 4) {
                if name == "More" {
                    Image(systemName: "globe.europe.africa.fill").font(.system(size: 27)).symbolRenderingMode(.multicolor)
                } else {
                    FolderBadge(code: name, size: 30)
                }
                Text(name == "More" ? "More" : GroupFolder.name(name)).font(.system(size: 15, weight: .bold)).lineLimit(1).minimumScaleFactor(0.7)
                Text("\(count)").font(.system(size: 12)).foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity).frame(height: 96)
            .background(Color(.secondarySystemFill), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay {
                if on {
                    RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(Color(red: 1, green: 0.32, blue: 0.28), lineWidth: 2.5)
                }
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name == "More" ? "More, \(count) groups" : "\(GroupFolder.name(name)), \(count) groups" + (on ? ", chosen" : ""))
    }

    private func heading(_ t: String) -> some View {
        Text(t).font(.system(size: 20, weight: .bold)).tracking(-0.3).padding(.top, 20).padding(.bottom, 11)
    }

    private func tiles(_ list: [String], folder: String) -> some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 9), GridItem(.flexible(), spacing: 9)], spacing: 9) {
            ForEach(Array(list.enumerated()), id: \.element) { n, g in
                let locked = library.isLocked(g) && !prefs.unlocked
                let name = g == "★" ? "Favourites" : StageBar.short(g, folder: folder.isEmpty ? LiveGroups.folder(g) : folder)
                let count = g == "★" ? library.favorites(.live).count : library.groupCount(.live, g)
                let c = StageColor.row([0, 4, 2, 1, 8, 7, 5, 6, 3][n % 9])
                Button { pick(g); dismiss() } label: {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(alignment: .top) {
                            Text(name.capitalizedIfShouting).font(.system(size: 16, weight: .bold)).lineLimit(2).minimumScaleFactor(0.7)
                            Spacer(minLength: 4)
                            if g == current { Image(systemName: "checkmark").font(.system(size: 14, weight: .bold)) }
                            if locked { Image(systemName: "lock.fill").font(.system(size: 12)) }
                        }
                        Spacer(minLength: 0)
                        Text("\(count) channels").font(.system(size: 12)).opacity(0.85)
                    }
                    .foregroundStyle(.white)
                    .padding(15)
                    .frame(maxWidth: .infinity, minHeight: 74, alignment: .leading)
                    .background(LinearGradient(colors: [Color(c), StageColor.shade(c, -0.42)], startPoint: .topLeading, endPoint: .bottomTrailing),
                                in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityLabel("\(name), \(count) channels" + (g == current ? ", chosen" : ""))
            }
        }
    }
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
