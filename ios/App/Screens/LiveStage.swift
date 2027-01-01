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

// MARK: The page (as the owner approved it on Dec 25, "iPhone live design" pictures)

/// A channel's colour as a UIColor, to mix with the page's background.
enum StageColor {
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
    @State private var preview = LivePreview()
    @State private var focused: Channel?
    @State private var kept = StagePages()
    /// The channels come a frame after the picture at the top, the first time the page opens.
    @State private var rows = false
    /// Sports: which matches the list shows, and the match whose page is open.
    @AppStorage("sportsFilter") private var filter = SportsFilter.all
    @State private var matchOpen: OnNow?
    @State private var matchAsk: MatchAsk?

    var body: some View {
        let page = kept.page(ctx, library)
        let sections = page.sections
        // Sports today: the matches are the rows, and the page works the same way.
        let sports = ctx.chosen == LiveGroups.sports
        let matches = sports ? SportsBoard.shared.all(library) : []
        let top = focused ?? (sports ? SportsBoard.first(matches, library) : lastWatchedHere(page.ids) ?? sections.first?.1.first)
        let match = sports ? top.flatMap { SportsBoard.showing($0, matches) } : nil
        GeometryReader { g in
            VStack(spacing: 0) {
                StageHero(channel: top, color: topColor(top, sections), preview: preview, safeTop: g.safeAreaInsets.top, size: g.size,
                          title: match?.title, subtitle: under(top, match), more: match.map { m in { matchOpen = m } }) { play(top) }
                if let match, let top, match.channels.count > 1 {
                    MatchChannels(match: match, on: top) { ch in withAnimation(.snappy) { focused = ch } }
                }
                StageBar(ctx: ctx, openSearch: openSearch)
                if sports, !matches.isEmpty { SportsChips(matches: matches, filter: $filter) }
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 8) {
                        ForEach(Array((rows ? sections : []).enumerated()), id: \.offset) { i, part in
                            let look = page.looks[i]
                            if let h = part.0 {
                                Text(h).font(.system(size: 17, weight: .bold)).lineLimit(1)
                                    .padding(.horizontal, 4).padding(.top, i == 0 ? 0 : 9).padding(.bottom, 3)
                            }
                            ForEach(Array(part.1.enumerated()), id: \.element.id) { n, ch in
                                StageRow(channel: ch, look: look, color: StageColor.row(n), on: ch.id == top?.id) {
                                    if ch.id == top?.id { play(ch) } else { withAnimation(.snappy) { focused = ch } }
                                }
                            }
                        }
                        if sports {
                            if rows {
                                MatchList(all: matches, top: match, filter: filter, open: { matchOpen = $0 }, playing: top) { ch in
                                    if ch.id == top?.id { play(ch) } else { withAnimation(.snappy) { focused = ch } }
                                }
                            }
                        } else if sections.isEmpty, let waiting = library.waiting {
                            WaitingView(text: waiting).padding(.top, 40)
                        } else if sections.isEmpty {
                            ContentUnavailableView("No channels here", systemImage: "tv",
                                                   description: Text("Pick another group from the line above."))
                        }
                    }
                    .padding(.horizontal, 16).padding(.top, 2).padding(.bottom, 100)
                }
            }
            .ignoresSafeArea(edges: .top)
        }
        .toolbar(.hidden, for: .navigationBar)
        .sheet(item: $matchOpen, onDismiss: doAsked) { m in
            MatchPage(match: m, on: m.id == match?.id ? top : nil,
                      others: matches.filter { $0.id != m.id && $0.live(nowMs()) }) { matchAsk = $0 }
        }
        .task {
            guard !rows else { return }
            try? await Task.sleep(for: .milliseconds(20))
            rows = true
        }
        .onChange(of: top?.id, initial: true) {
            // (A match ending or the guide coming in never changes the one being watched.)
            if sports, focused == nil { focused = top }
            if playing == nil { preview.focus(top) }
        }
        .modifier(SportsKept(on: sports))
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
                focused = library.channel(id: back.channel.id) ?? back.channel
                preview.adopt(back)
                DownloadCenter.shared.streaming(false)
            }
            #if DEBUG
            SelfTest.stage = (preview, { ch in withAnimation(.snappy) { focused = ch } })
            // "-matchPage now" or "later": a match's own page, for the pictures.
            if let w = UserDefaults.standard.string(forKey: "matchPage") {
                Task {
                    try? await Task.sleep(for: .seconds(4))
                    let all = SportsBoard.shared.all(library)
                    if w == "now", let side = all.first.flatMap({ Sports.sides($0.title) })?.0, !MyTeams.has(side) { Prefs.shared.settings.alertWords.append(side) }
                    matchOpen = all.first { $0.live(nowMs()) == (w == "now") }
                }
            }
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

    /// What was touched on a match's page, now that it has closed.
    private func doAsked() {
        guard let a = matchAsk else { return }
        matchAsk = nil
        switch a {
        case let .top(ch): withAnimation(.snappy) { focused = ch }
        case let .watch(ch): play(ch)
        case let .fromStart(ch): preview.stop(); playing = ch
        case let .both(a, b): preview.stop(); PlayerScreen.beside = b; playing = a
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

    private func under(_ ch: Channel?, _ match: OnNow?) -> String {
        guard let ch else { return "" }
        guard let match else { return subtitle(for: ch) }
        return ch.name.capitalizedIfShouting + " · " + MatchTime.left(match)
    }

    /// "Evening Match · 38 min left" when the guide has it; else "UK · SKY CINEMA" (the country, then the group).
    private func subtitle(for ch: Channel) -> String {
        if let now = library.nowPlaying(ch) {
            return "\(now.title) · \(TimeLeft.words(now.stop - nowMs())) left"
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

/// The still picture under the live one: the channel's colour with its logo or its words, large.
private struct StageStill: View {
    let channel: Channel
    let color: UIColor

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

/// The top (Ahmed picked it, Dec 27): the whole picture, nothing cut off and nothing written on it, as wide as the
/// screen, and it stays there at that size while the list under it is gone through. Its name and buttons are below it.
private struct StageHero: View {
    let channel: Channel?
    let color: UIColor
    let preview: LivePreview
    let safeTop: CGFloat
    let size: CGSize
    /// What stands in place of the channel's name: the match it shows.
    var title: String? = nil
    let subtitle: String
    /// The match's own page.
    var more: (() -> Void)? = nil
    let watch: () -> Void
    @Environment(Library.self) private var library

    var body: some View {
        // The same place and size as the player's own picture held upright, so making it full screen moves nothing.
        let height = min(size.width * 9 / 16, size.height * 0.45).rounded()
        let logo = channel.map { $0.logo.isEmpty ? (library.guideLogos[$0.epgKey] ?? "") : $0.logo } ?? ""
        let now = channel.flatMap { library.nowPlaying($0) }
        VStack(spacing: 0) {
            ZStack(alignment: .bottomLeading) {
                Color.black
                if let channel, !preview.live {
                    StageStill(channel: channel, color: color)
                    if !UserDefaults.standard.bool(forKey: "demoArt") {
                        ChannelFace(channel: channel, logo: logo, look: SectionLook(), size: 42, points: 240)
                            .frame(width: size.width * 0.55, height: height * 0.5)
                            .frame(maxWidth: .infinity, maxHeight: .infinity)
                    }
                    if preview.opening {
                        ProgressView().tint(.white).padding(14).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    }
                }
                PreviewSurface(carry: preview.carry, covers: false)
                    .opacity(preview.live ? 1 : 0)
                    .animation(preview.live ? .easeOut(duration: 0.15) : nil, value: preview.live)
                if let now {
                    GeometryReader { g in
                        ZStack(alignment: .leading) {
                            Rectangle().fill(.white.opacity(0.28))
                            Rectangle().fill(Theme.accent).frame(width: g.size.width * liveProgress(now))
                        }
                    }
                    .frame(height: 3)
                }
            }
            .frame(width: size.width, height: height)
            .clipped()
            .contentShape(Rectangle())
            .onTapGesture(perform: watch)
            .accessibilityElement()
            .accessibilityLabel(channel.map { "\(title ?? $0.name), live. \(subtitle)" } ?? "")
            .accessibilityHint("Opens it full screen")
            .accessibilityAddTraits(.isButton)
            .padding(.top, safeTop)
            // (The strip under the clock is the page's own colour, so the clock can be read in the light look.)
            .background(Color(.systemBackground))
            if let channel {
                HStack(spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 8) {
                            Text(title ?? channel.name.capitalizedIfShouting).font(.system(size: 21, weight: .heavy)).tracking(-0.3).lineLimit(1).minimumScaleFactor(0.7)
                            // (A match's name needs the room: its mark stands on the line under it.)
                            if title == nil { LiveMark() }
                            if title == nil, let q = channel.tidyQuality {
                                Text(q).font(.system(size: 11, weight: .bold)).foregroundStyle(.secondary).fixedSize()
                            }
                        }
                        HStack(spacing: 7) {
                            if title != nil { LiveMark() }
                            if !subtitle.isEmpty { Text(subtitle).font(.system(size: 14)).foregroundStyle(.secondary).lineLimit(1) }
                        }
                    }
                    Spacer(minLength: 4)
                    Button { preview.toggleMute() } label: { BarCircle(symbol: preview.muted ? "speaker.slash" : "speaker.wave.2") }
                        .accessibilityLabel(preview.muted ? "Sound on" : "Sound off")
                    if let more { Button(action: more) { BarCircle(symbol: "ellipsis") }.accessibilityLabel("More about this match") }
                    Button(action: watch) { BarCircle(symbol: "arrow.up.left.and.arrow.down.right") }.accessibilityLabel("Full screen")
                }
                .buttonStyle(.plain)
                .padding(.horizontal, 16)
                .frame(minHeight: 60)
            }
        }
    }
}

/// The bar's round buttons, all one size.
private struct BarCircle: View {
    let symbol: String
    var color = Color.primary
    var body: some View {
        Image(systemName: symbol).font(.system(size: 18, weight: .semibold)).foregroundStyle(color)
            .frame(width: 44, height: 44).background(Color(.tertiarySystemFill), in: Circle()).contentShape(Circle())
    }
}

/// The one line of controls: the group with its flag (opens countries and categories), Favourites, search.
struct StageBar: View {
    let ctx: LiveContext
    let openSearch: () -> Void
    @Environment(Library.self) private var library

    var body: some View {
        let fav = ctx.chosen == "★"
        let sports = ctx.chosen == LiveGroups.sports
        let folder = fav || sports ? "" : LiveGroups.folder(ctx.chosen)
        HStack(spacing: 8) {
            Button(action: ctx.openPicker) {
                HStack(spacing: 8) {
                    if fav {
                        Image(systemName: "star.fill").foregroundStyle(.yellow).font(.system(size: 19))
                    } else if sports {
                        Image(systemName: "soccerball").foregroundStyle(Theme.accent).font(.system(size: 22))
                    } else if let flag = GroupFolder.arabicCountryFlag(Self.short(ctx.chosen, folder: folder)) {
                        Text(flag).font(.system(size: 21))
                    } else {
                        FolderBadge(code: folder.isEmpty ? "Other" : folder)
                    }
                    Text(fav ? "Favourites" : sports ? "Sports" : Self.short(ctx.chosen, folder: folder).capitalizedIfShouting)
                        .font(.system(size: 20, weight: .semibold)).tracking(-0.3).lineLimit(1)
                    Image(systemName: "chevron.down").font(.system(size: 15, weight: .semibold)).foregroundStyle(.secondary)
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Group \(ctx.title). Change group")
            Spacer(minLength: 4)
            if let guide = ctx.openGuide {
                Button(action: guide) { BarCircle(symbol: "calendar.day.timeline.left") }.buttonStyle(.plain).accessibilityLabel("TV guide")
            }
            if library.favorites(.live).count > 0, !sports {
                Button { ctx.pick(fav ? (LiveGroups.recent.first ?? "") : "★") } label: {
                    BarCircle(symbol: fav ? "star.fill" : "star", color: fav ? .yellow : .primary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(fav ? "Leave Favourites" : "Favourites")
            }
            Button(action: openSearch) {
                BarCircle(symbol: "magnifyingglass")
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Search channels")
        }
        .padding(.horizontal, 16)
        .frame(minHeight: 54)
        .padding(.bottom, 4)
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

/// A channel (Ahmed picked the calm rows, Dec 27): its logo on its own colour, or the words that tell it apart when the
/// logo repeats or is missing, then its name, what's on, the minutes left and how far in it is.
private struct StageRow: View {
    let channel: Channel
    let look: SectionLook
    let color: UIColor
    let on: Bool
    let tap: () -> Void
    @Environment(Library.self) private var library
    @Environment(\.openGuide) private var openGuide
    @State private var editing = false
    @Environment(\.colorScheme) private var scheme
    /// Larger text in the iPhone's settings makes the rows' words and height grow (up to a third more).
    @ScaledMetric(relativeTo: .body) private var textScale: CGFloat = 1
    private var k: CGFloat { min(max(textScale, 0.9), 1.35) }
    private var rowHeight: CGFloat { (64 * k).rounded() }

    var body: some View {
        let logo = channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo
        let now = library.nowPlaying(channel)
        let fav = library.isFavorite(channel)
        Button(action: tap) {
            HStack(spacing: 13) {
                logoPart(logo: logo, base: color)
                details(now)
            }
            .padding(.leading, 9).padding(.trailing, 14)
            .frame(height: rowHeight)
            .background(on ? Color(.tertiarySystemFill) : Color(.secondarySystemGroupedBackground).opacity(scheme == .dark ? 0.72 : 1),
                        in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay { if on { RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Theme.accent.opacity(0.55), lineWidth: 1) } }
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
                    .padding(.horizontal, 8).padding(.vertical, 6)
            } else {
                words(shared: shared, mark: mark)
            }
        }
        .frame(width: 72, height: rowHeight - 16)
        .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
    }

    private func words(shared: String, mark: String) -> some View {
        VStack(spacing: 2) {
            if !shared.isEmpty {
                Text(shared.uppercased()).font(.system(size: 7.5, weight: .bold)).tracking(0.6).minimumScaleFactor(0.7).opacity(0.88).lineLimit(1)
            }
            let alone = shared.isEmpty ? Self.withoutChannelWord(mark) : mark.uppercased()
            Text(alone)
                .font(.system(size: shared.isEmpty ? (alone.count > 12 ? 11.5 : 14) : (mark.count > 7 ? 11 : 13.5), weight: .heavy))
                .multilineTextAlignment(.center)
                .lineLimit(2)
                .minimumScaleFactor(0.55)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 5)
    }

    /// "قناة النيل للدراما" shows "النيل للدراما" in the logo part: the word for channel says nothing there.
    static func withoutChannelWord(_ s: String) -> String {
        for w in ["قناة ", "قناه ", "Channel "] where s.hasPrefix(w) && s.count > w.count + 2 { return String(s.dropFirst(w.count)) }
        return s
    }

    /// The name; what's on with the minutes left and how far in it is; with no guide, the qualities.
    private func details(_ now: Program?) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            HStack(spacing: 6) {
                Text(channel.name.capitalizedIfShouting).font(.system(size: 16 * k, weight: .bold)).tracking(-0.2).lineLimit(1)
                    .truncationMode(look.shared.isEmpty ? .tail : .head)
                if library.isFavorite(channel) { Image(systemName: "star.fill").font(.system(size: 10 * k)).foregroundStyle(.yellow) }
                Spacer(minLength: 0)
                if now == nil && on { above }
            }
            if let now {
                HStack(spacing: 8) {
                    Text(now.title).lineLimit(1)
                    Spacer(minLength: 0)
                    if on { above } else { Text(TimeLeft.words(now.stop - nowMs())).monospacedDigit().fixedSize() }
                }
                .font(.system(size: 13 * k)).foregroundStyle(.secondary)
                GeometryReader { g in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Color(.systemFill))
                        Capsule().fill(on ? Theme.accent : Color.secondary).frame(width: g.size.width * liveProgress(now))
                    }
                }
                .frame(height: 3)
                .padding(.top, 3)
            } else {
                let q = qualities
                if !q.isEmpty { Text(q.joined(separator: " · ")).font(.system(size: 13 * k)).foregroundStyle(.secondary).lineLimit(1) }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var above: some View {
        HStack(spacing: 5) {
            PlayingBars()
            Text("On top").font(.system(size: 13 * k, weight: .bold)).foregroundStyle(Theme.accent)
        }
        .fixedSize()
    }

    /// Every quality the channel comes in (its versions, best first): 4K HD.
    private var qualities: [String] {
        let all = (library.versions[channel.id] ?? [channel]).compactMap(\.tidyQuality)
        var seen = Set<String>()
        return all.filter { seen.insert($0).inserted }
    }
}

/// Three small bars that move, beside "Playing above".
struct PlayingBars: View {
    var body: some View {
        HStack(alignment: .bottom, spacing: 2) {
            ForEach([6.0, 11.0, 8.0], id: \.self) { h in
                RoundedRectangle(cornerRadius: 1).fill(Theme.accent).frame(width: 3, height: h)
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
        let shown = country ?? (current == "★" || current == LiveGroups.sports ? folders.first?.0 : (LiveGroups.folder(current).isEmpty ? "Other" : LiveGroups.folder(current)))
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
                    if !prefs.kidsActive, !library.guide.isEmpty {
                        SportsTile(on: current == LiveGroups.sports) { pick(LiveGroups.sports); dismiss() }.padding(.top, 16)
                    }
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
                    let lately = (library.favorites(.live).isEmpty ? [] : ["★"]) + Array(LiveGroups.recent.filter { groups.contains($0) }.prefix(5))
                    if !lately.isEmpty {
                        heading("Lately")
                        self.tiles(lately, folder: "")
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
