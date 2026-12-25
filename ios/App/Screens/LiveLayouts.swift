import PlayerCore
import SwiftUI

// Three ways to lay out Live TV, drawn for the owner to choose from (Dec 25), on a list shaped like his: ~900
// groups with marks in their names, provider headings ("#### SKY CINEMA ####") among the channels, one logo for a
// whole group and little or no guide. Shown with "-liveLayout rails", "guide" or "grid" until he picks one.

enum LiveLayout {
    static var picked: String {
        #if DEBUG
        UserDefaults.standard.string(forKey: "liveLayout") ?? ""
        #else
        ""
        #endif
    }
}

/// What every layout shows: the group picked, its channels in order (headings included), and how to change group.
struct LiveContext {
    let chosen: String
    let title: String
    let list: [Channel]
    let pick: (String) -> Void
    let openPicker: () -> Void

    /// The channels under each provider heading (nil before the first heading).
    var sections: [(String?, [Channel])] {
        var out: [(String?, [Channel])] = []
        var head: String?
        var run: [Channel] = []
        for ch in list {
            if ch.isSeparator {
                if !run.isEmpty || head != nil { out.append((head, run)) }
                head = ch.separatorTitle
                run = []
            } else {
                run.append(ch)
            }
        }
        if !run.isEmpty || head != nil { out.append((head, run)) }
        return out.filter { !$0.1.isEmpty }
    }

    var playable: [Channel] { list.filter { !$0.isSeparator } }
}

/// How a run of channels under one heading is drawn: the words they all share, and the logos most of them repeat.
struct SectionLook {
    var shared: [String] = []
    var repeated: Set<String> = []

    @MainActor init(_ list: [Channel], library: Library) {
        shared = Artwork.sharedWords(list.map(\.name))
        repeated = Artwork.repeatedLogos(list.map { $0.logo.isEmpty ? (library.guideLogos[$0.epgKey] ?? "") : $0.logo })
    }

    init() {}
}

/// A channel's square: its logo, or (no logo, or the same logo as its neighbours) the words that tell it apart,
/// with the shared logo small in the corner.
struct ChannelFace: View {
    let channel: Channel
    let logo: String
    let look: SectionLook
    var size: CGFloat = 22
    var points: CGFloat = 120

    var body: some View {
        let dup = look.repeated.contains(logo)
        ZStack(alignment: .bottomTrailing) {
            if dup || logo.isEmpty {
                NameMark(name: channel.name, shared: look.shared, size: size)
                    .padding(12)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                RemoteImage(url: logo, points: points, fit: true) {
                    NameMark(name: channel.name, shared: look.shared, size: size)
                }
                .padding(20)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            if dup {
                RemoteImage(url: logo, points: 60, fit: true) { EmptyView() }
                    .frame(width: 30, height: 20)
                    .padding(.trailing, 8).padding(.bottom, 18)
                    .opacity(0.9)
            }
        }
    }
}

/// A channel with no logo, drawn as the words that tell it apart from its neighbours, large and in its colour.
struct NameMark: View {
    let name: String
    var shared: [String] = []
    var size: CGFloat = 24

    var body: some View {
        Text(Artwork.mark(name, shared: shared))
            .font(.system(size: size, weight: .heavy, design: .rounded))
            .foregroundStyle(.white)
            .multilineTextAlignment(.center)
            .lineLimit(3)
            .minimumScaleFactor(0.45)
    }
}

/// How far into what's on now, 0…1.
func liveProgress(_ p: Program) -> Double {
    let len = Double(p.stop - p.start)
    return len > 0 ? min(max(Double(nowMs() - p.start) / len, 0), 1) : 0
}

/// The group switcher and the groups used lately as chips, at the top of every layout.
struct LiveHeader: View {
    let ctx: LiveContext
    @Environment(Library.self) private var library

    var body: some View {
        let favs = library.favorites(.live).count
        let recent = LiveGroups.recent.filter { $0 != ctx.chosen }.prefix(8)
        VStack(alignment: .leading, spacing: 10) {
            GroupSwitchButton(title: ctx.title, count: ctx.playable.count, action: ctx.openPicker)
                .padding(.horizontal, 16)
            if favs > 0 || !recent.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        if favs > 0 && ctx.chosen != "★" {
                            Button { ctx.pick("★") } label: { GroupChip(title: "★ Favourites", on: false) }.buttonStyle(.plain)
                        }
                        ForEach(Array(recent), id: \.self) { g in
                            Button { ctx.pick(g) } label: { GroupChip(title: g, on: false) }.buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                }
            }
        }
    }
}

/// HD, 4K… as a small badge.
struct QualityBadge: View {
    let channel: Channel
    var body: some View {
        if let q = channel.tidyQuality {
            Text(q).font(.caption2.weight(.heavy))
                .padding(.horizontal, 5).padding(.vertical, 2)
                .background(.black.opacity(0.55), in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                .foregroundStyle(.white)
        }
    }
}

/// A provider heading among the channels.
struct LiveHeading: View {
    let title: String
    var body: some View {
        Text(title).font(.headline).lineLimit(1)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16).padding(.top, 6)
    }
}

/// A live channel as a wide card: its colour and logo large, LIVE, what's on (or its name alone when there is no
/// guide) and how far in (Apple TV app's live rows).
struct LiveNowCard: View {
    let channel: Channel
    @Binding var playing: Channel?
    var width: CGFloat = 220
    var look = SectionLook()
    @Environment(Library.self) private var library

    var body: some View {
        let now = library.nowPlaying(channel)
        let logo = channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo
        let (a, b) = Artwork.hue(channel.name)
        Button { playing = DownloadCenter.shared.playable(channel) } label: {
            VStack(alignment: .leading, spacing: 6) {
                ZStack(alignment: .bottomLeading) {
                    LinearGradient(colors: [a, b], startPoint: .topLeading, endPoint: .bottomTrailing)
                    ChannelFace(channel: channel, logo: logo, look: look, size: 28, points: 160)
                        .padding(.horizontal, 14).padding(.vertical, 10)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    HStack(spacing: 5) {
                        Text("LIVE").font(.caption2.weight(.heavy)).padding(.horizontal, 5).padding(.vertical, 2)
                            .background(.red, in: RoundedRectangle(cornerRadius: 4))
                            .foregroundStyle(.white)
                        QualityBadge(channel: channel)
                    }
                    .padding(9)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    if let now {
                        ProgressView(value: liveProgress(now)).tint(.white)
                            .padding(.horizontal, 10).padding(.bottom, 8)
                    }
                }
                .frame(width: width, height: width * 9 / 16)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                Text(channel.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                    .truncationMode(look.shared.isEmpty ? .tail : .head)
                if let now {
                    Text(now.title).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            .frame(width: width, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .shortGuide(channel)
        .accessibilityLabel(channel.name + (now.map { ", now \($0.title)" } ?? ""))
    }
}

// MARK: 1. Rows (Apple TV app, UHF)

/// Live TV as rows: Favourites and Recently watched first, then the group's channels in a row under each of
/// the provider's headings (or one row of everything when it has none).
struct LiveRails: View {
    let ctx: LiveContext
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let favs = library.favorites(.live)
        let recent = library.recents(.live)
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 24) {
                LiveHeader(ctx: ctx)
                if ctx.chosen != "★" && !favs.isEmpty { rail("Favourites", favs) }
                if !recent.isEmpty { rail("Recently watched", recent) }
                ForEach(Array(ctx.sections.enumerated()), id: \.offset) { _, part in
                    rail(part.0 ?? ctx.title, part.1, look: SectionLook(part.1, library: library))
                }
            }
            .padding(.vertical, 8)
        }
    }

    private func rail(_ title: String, _ items: [Channel], look: SectionLook = SectionLook()) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(title).font(.title3.bold()).lineLimit(1)
                Spacer()
                Text("\(items.count)").font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
            }
            .padding(.horizontal, 16)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(items) { ch in LiveNowCard(channel: ch, playing: $playing, look: look) }
                }
                .padding(.horizontal, 16)
            }
        }
    }
}

// MARK: 2. Picture on top, list under it (TiviMate, Pluto TV, iMPlayer)

/// Live TV with the picked channel large at the top and a compact list under it: logo, name, quality, and what's
/// on now and next when the guide has it. Touch a channel to bring it up top; touch it again to watch.
struct LivePreviewList: View {
    let ctx: LiveContext
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var picked: Channel?

    var body: some View {
        let top = picked ?? library.recents(.live).first ?? ctx.playable.first
        VStack(spacing: 10) {
            if let top { preview(top) }
            LiveHeader(ctx: ctx)
            List {
                ForEach(Array(ctx.sections.enumerated()), id: \.offset) { _, part in
                    Section {
                        let look = SectionLook(part.1, library: library)
                        ForEach(part.1) { ch in row(ch, on: ch.id == top?.id, look: look) }
                    } header: {
                        if let h = part.0 { Text(h).font(.subheadline.weight(.semibold)).textCase(nil) }
                    }
                }
            }
            .listStyle(.plain)
        }
    }

    private func preview(_ ch: Channel) -> some View {
        let now = library.nowPlaying(ch)
        let logo = ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo
        let (a, b) = Artwork.hue(ch.name)
        return Button { playing = DownloadCenter.shared.playable(ch) } label: {
            ZStack(alignment: .bottomLeading) {
                LinearGradient(colors: [a, b, .black], startPoint: .topTrailing, endPoint: .bottomLeading)
                RemoteImage(url: logo, points: 120, fit: true) { EmptyView() }
                    .frame(width: 96, height: 60)
                    .padding(14)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                HStack(alignment: .bottom, spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text("LIVE").font(.caption2.weight(.heavy)).padding(.horizontal, 5).padding(.vertical, 2)
                            .background(.red, in: RoundedRectangle(cornerRadius: 4))
                        QualityBadge(channel: ch)
                    }
                    Text(ch.name).font(.title3.bold()).lineLimit(2).minimumScaleFactor(0.7)
                    if let now {
                        Text(now.title).font(.subheadline).opacity(0.85).lineLimit(1)
                        ProgressView(value: liveProgress(now)).tint(.white)
                    }
                }
                Spacer(minLength: 0)
                Image(systemName: "play.circle.fill").font(.system(size: 46)).foregroundStyle(.white.opacity(0.95))
                }
                .foregroundStyle(.white)
                .padding(14)
            }
            .frame(height: 190)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .padding(.horizontal, 16)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Watch \(ch.name)")
    }

    private func row(_ ch: Channel, on: Bool, look: SectionLook = SectionLook()) -> some View {
        let logo = ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo
        let now = library.nowPlaying(ch)
        let next = now.flatMap { n in library.schedule(ch).first(where: { $0.start >= n.stop }) }
        return Button {
            if on { playing = DownloadCenter.shared.playable(ch) } else { withAnimation(.snappy) { picked = ch } }
        } label: {
            HStack(spacing: 12) {
                Logo(url: look.repeated.contains(logo) ? "" : logo, name: Artwork.mark(ch.name, shared: look.shared))
                    .scaleEffect(0.8)
                    .frame(width: 46, height: 46)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(ch.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                            .truncationMode(look.shared.isEmpty ? .tail : .head)
                        if let q = ch.tidyQuality {
                            Text(q).font(.caption2.weight(.bold)).foregroundStyle(.secondary)
                                .padding(.horizontal, 4).overlay(RoundedRectangle(cornerRadius: 3).stroke(.secondary.opacity(0.5)))
                        }
                    }
                    if let now {
                        Text("Now  \(now.title)" + (next.map { "   ·   Next  \($0.title)" } ?? ""))
                            .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 0)
                if on { Image(systemName: "play.fill").foregroundStyle(Theme.accent) }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .shortGuide(ch)
        .listRowBackground(on ? Theme.accent.opacity(0.12) : Color.clear)
        .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
    }
}

// MARK: 3. A wall of channels (UHF's channel tiles)

/// Live TV as a wall: the group's channels as tiles three across (more on an iPad) under the provider's headings,
/// each its colour, logo, name and quality, with what's on under it when the guide has it.
struct LiveWall: View {
    let ctx: LiveContext
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                LiveHeader(ctx: ctx)
                ForEach(Array(ctx.sections.enumerated()), id: \.offset) { _, part in
                    if let h = part.0 { LiveHeading(title: h) }
                    let look = SectionLook(part.1, library: library)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 104, maximum: 160), spacing: 12, alignment: .top)], spacing: 16) {
                        ForEach(part.1) { ch in tile(ch, look: look) }
                    }
                    .padding(.horizontal, 16)
                }
            }
            .padding(.vertical, 8)
        }
    }

    private func tile(_ ch: Channel, look: SectionLook) -> some View {
        let now = library.nowPlaying(ch)
        let logo = ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo
        let (a, b) = Artwork.hue(ch.name)
        return TileButton(channel: ch, playing: $playing) {
            VStack(alignment: .leading, spacing: 5) {
                ZStack(alignment: .topLeading) {
                    LinearGradient(colors: [a, b], startPoint: .topLeading, endPoint: .bottomTrailing)
                    ChannelFace(channel: ch, logo: logo, look: look)
                    HStack {
                        QualityBadge(channel: ch)
                        Spacer()
                        if library.isFavorite(ch) { Image(systemName: "star.fill").font(.caption2).foregroundStyle(.yellow) }
                    }
                    .padding(7)
                }
                .aspectRatio(1, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(alignment: .bottom) {
                    if let now {
                        ProgressView(value: liveProgress(now)).tint(.white).padding(.horizontal, 10).padding(.bottom, 8)
                    }
                }
                // A long name keeps its end ("…CINEMA ACTION") when the start is what its neighbours share.
                Text(ch.name).font(.caption.weight(.semibold)).lineLimit(2)
                    .truncationMode(look.shared.isEmpty ? .tail : .head)
                if let now { Text(now.title).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
            }
        }
        .shortGuide(ch)
    }
}
