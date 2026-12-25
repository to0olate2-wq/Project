import PlayerCore
import SwiftUI

// Three ways to lay out Live TV, drawn for the owner to choose from (Dec 25). Shown with "-liveLayout rails",
// "guide" or "grid" until he picks one.

enum LiveLayout {
    static var picked: String {
        #if DEBUG
        UserDefaults.standard.string(forKey: "liveLayout") ?? ""
        #else
        ""
        #endif
    }
}

/// How far into what's on now, 0…1.
func liveProgress(_ p: Program) -> Double {
    let len = Double(p.stop - p.start)
    return len > 0 ? min(max(Double(nowMs() - p.start) / len, 0), 1) : 0
}

/// A live channel as a wide card of what's on now: its colour, its logo large and faint, LIVE, the programme,
/// the channel and how far in (Apple TV app's live rows).
struct LiveNowCard: View {
    let channel: Channel
    @Binding var playing: Channel?
    var width: CGFloat = 250
    @Environment(Library.self) private var library

    var body: some View {
        let now = library.nowPlaying(channel)
        let logo = channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo
        let (a, b) = Artwork.hue(channel.name)
        Button { playing = DownloadCenter.shared.playable(channel) } label: {
            VStack(alignment: .leading, spacing: 7) {
                ZStack(alignment: .bottomLeading) {
                    LinearGradient(colors: [a, b], startPoint: .topLeading, endPoint: .bottomTrailing)
                    RemoteImage(url: logo, points: 160, fit: true) {
                        Text(Artwork.initials(channel.name))
                            .font(.system(size: 54, weight: .black, design: .rounded))
                            .foregroundStyle(.white.opacity(0.35))
                    }
                    .padding(26)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    LinearGradient(colors: [.clear, .black.opacity(0.55)], startPoint: .center, endPoint: .bottom)
                    HStack(spacing: 5) {
                        Text("LIVE").font(.caption2.weight(.heavy)).padding(.horizontal, 5).padding(.vertical, 2)
                            .background(.red, in: RoundedRectangle(cornerRadius: 4))
                        if let now {
                            Text(Self.left(now)).font(.caption2.weight(.semibold))
                        }
                    }
                    .foregroundStyle(.white)
                    .padding(10)
                    if let now {
                        ProgressView(value: liveProgress(now)).tint(.white)
                            .padding(.horizontal, 10).padding(.bottom, 2)
                            .frame(maxHeight: .infinity, alignment: .bottom)
                    }
                }
                .frame(width: width, height: width * 9 / 16)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                Text(now?.title ?? channel.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                Text(now == nil ? "No guide for this channel" : channel.name)
                    .font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            .frame(width: width, alignment: .leading)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    static func left(_ p: Program) -> String {
        let mins = max(Int((p.stop - nowMs()) / 60_000), 0)
        return mins >= 60 ? "\(mins / 60) h \(mins % 60) min left" : "\(mins) min left"
    }
}

// MARK: 1. Rows of what's on (Apple TV app, UHF)

/// Live TV as rows: Favourites first, then a row for each group, each channel a wide card of what's on.
struct LiveRails: View {
    @Binding var playing: Channel?
    let open: (String) -> Void
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs

    var body: some View {
        let favs = library.favorites(.live)
        let groups = library.groups(.live).filter { !(library.isLocked($0) && !prefs.unlocked) }
        let last = library.recents(.live).first
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 26) {
                if let last {
                    NLOnNow(channel: last, playing: $playing).padding(.horizontal, 16)
                }
                if !favs.isEmpty { rail("Favourites", favs, group: nil) }
                ForEach(groups, id: \.self) { g in
                    let items = library.groupItems(.live, g)
                    if !items.isEmpty { rail(g, items, group: g) }
                }
            }
            .padding(.vertical, 8)
        }
    }

    private func rail(_ title: String, _ items: [Channel], group: String?) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Button { if let group { open(group) } } label: {
                HStack(spacing: 4) {
                    Text(title).font(.title3.bold()).lineLimit(1)
                    if group != nil {
                        Image(systemName: "chevron.right").font(.subheadline.weight(.bold)).foregroundStyle(.secondary)
                    }
                    Spacer()
                    Text("\(items.count)").font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
                }
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 16)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) {
                    ForEach(items.prefix(30)) { ch in LiveNowCard(channel: ch, playing: $playing) }
                }
                .padding(.horizontal, 16)
            }
        }
    }
}

// MARK: 2. Preview on top, guide under it (TiviMate, Pluto TV, iMPlayer)

/// Live TV as a guide: the picked channel large at the top, the groups as chips, then every channel with what's
/// on now and next side by side. Touch a channel to pick it; touch it again, or the top, to watch.
struct LivePreviewGuide: View {
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @AppStorage("liveGroup") private var liveGroup = ""
    @State private var picked: Channel?

    var body: some View {
        let groups = library.groups(.live).filter { !(library.isLocked($0) && !prefs.unlocked) }
        let favs = library.favorites(.live)
        let chosen = liveGroup == "★" && !favs.isEmpty ? "★" : (groups.contains(liveGroup) ? liveGroup : (favs.isEmpty ? groups.first ?? "" : "★"))
        let list = chosen == "★" ? favs : library.groupItems(.live, chosen)
        let top = picked ?? library.recents(.live).first ?? list.first
        VStack(spacing: 0) {
            if let top { preview(top) }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    if !favs.isEmpty {
                        Button { liveGroup = "★" } label: { GroupChip(title: "Favourites", on: chosen == "★") }.buttonStyle(.plain)
                    }
                    ForEach(groups, id: \.self) { g in
                        Button { liveGroup = g } label: { GroupChip(title: g, on: chosen == g) }.buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16).padding(.vertical, 10)
            }
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(list) { ch in
                        row(ch, on: ch.id == top?.id)
                        Divider().padding(.leading, 82)
                    }
                }
            }
        }
    }

    private func preview(_ ch: Channel) -> some View {
        let now = library.nowPlaying(ch)
        let (a, b) = Artwork.hue(ch.name)
        return Button { playing = DownloadCenter.shared.playable(ch) } label: {
            ZStack(alignment: .bottomLeading) {
                LinearGradient(colors: [a, b, .black], startPoint: .topTrailing, endPoint: .bottomLeading)
                Image(systemName: "play.circle.fill").font(.system(size: 52)).foregroundStyle(.white.opacity(0.9))
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                VStack(alignment: .leading, spacing: 4) {
                    Text(ch.name).font(.caption.weight(.semibold)).opacity(0.8).lineLimit(1)
                    Text(now?.title ?? ch.name).font(.headline).lineLimit(1)
                    if let now { ProgressView(value: liveProgress(now)).tint(.white) }
                }
                .foregroundStyle(.white)
                .padding(14)
            }
            .aspectRatio(16 / 9, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, 16)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Watch \(ch.name)")
    }

    private func row(_ ch: Channel, on: Bool) -> some View {
        let now = library.nowPlaying(ch)
        let next = now.flatMap { n in library.schedule(ch).first(where: { $0.start >= n.stop }) }
        return Button {
            if on { playing = DownloadCenter.shared.playable(ch) } else { withAnimation(.snappy) { picked = ch } }
        } label: {
            HStack(spacing: 10) {
                Logo(url: ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo, name: ch.name)
                VStack(alignment: .leading, spacing: 3) {
                    Text(ch.name).font(.caption.weight(.semibold)).foregroundStyle(.secondary).lineLimit(1)
                    HStack(spacing: 6) {
                        block(now?.title ?? "No guide", sub: now.map { "Now · " + LiveNowCard.left($0) } ?? "", on: true,
                              progress: now.map(liveProgress))
                        if let next {
                            block(next.title, sub: next.startText, on: false, progress: nil)
                        }
                    }
                }
            }
            .padding(.horizontal, 16).padding(.vertical, 8)
            .background(on ? Theme.accent.opacity(0.14) : Color.clear)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func block(_ title: String, sub: String, on: Bool, progress: Double?) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.subheadline.weight(on ? .semibold : .regular)).lineLimit(1)
            if !sub.isEmpty { Text(sub).font(.caption2).foregroundStyle(.secondary).lineLimit(1) }
            if let progress { ProgressView(value: progress).tint(Theme.accent) }
        }
        .padding(8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(on ? NewLook.card : NewLook.card.opacity(0.5), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

extension Program {
    /// "At 10:45 PM".
    var startText: String {
        "At " + Date(timeIntervalSince1970: Double(start) / 1000).formatted(date: .omitted, time: .shortened)
    }
}

// MARK: 3. A wall of channels (UHF's channel tiles, the TV app's channel icons)

/// Live TV as a wall: the groups as chips, then the channels as tiles three across (more on an iPad), each its
/// colour, logo and name with what's on under it.
struct LiveWall: View {
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @AppStorage("liveGroup") private var liveGroup = ""

    var body: some View {
        let groups = library.groups(.live).filter { !(library.isLocked($0) && !prefs.unlocked) }
        let favs = library.favorites(.live)
        let chosen = liveGroup == "★" && !favs.isEmpty ? "★" : (groups.contains(liveGroup) ? liveGroup : (favs.isEmpty ? groups.first ?? "" : "★"))
        let list = chosen == "★" ? favs : library.groupItems(.live, chosen)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        if !favs.isEmpty {
                            Button { liveGroup = "★" } label: { GroupChip(title: "Favourites", on: chosen == "★") }.buttonStyle(.plain)
                        }
                        ForEach(groups, id: \.self) { g in
                            Button { liveGroup = g } label: { GroupChip(title: g, on: chosen == g) }.buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                }
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 104, maximum: 160), spacing: 12, alignment: .top)], spacing: 16) {
                    ForEach(list) { ch in tile(ch) }
                }
                .padding(.horizontal, 16)
            }
            .padding(.vertical, 8)
        }
    }

    private func tile(_ ch: Channel) -> some View {
        let now = library.nowPlaying(ch)
        let logo = ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo
        let (a, b) = Artwork.hue(ch.name)
        return TileButton(channel: ch, playing: $playing) {
            VStack(alignment: .leading, spacing: 5) {
                ZStack(alignment: .topTrailing) {
                    LinearGradient(colors: [a, b], startPoint: .topLeading, endPoint: .bottomTrailing)
                    RemoteImage(url: logo, points: 120, fit: true) {
                        Text(Artwork.initials(ch.name)).font(.system(size: 30, weight: .heavy, design: .rounded))
                            .foregroundStyle(.white)
                    }
                    .padding(18)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    if library.isFavorite(ch) {
                        Image(systemName: "star.fill").font(.caption2).foregroundStyle(.yellow).padding(7)
                    }
                }
                .aspectRatio(1, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(alignment: .bottom) {
                    if let now {
                        ProgressView(value: liveProgress(now)).tint(.white).padding(.horizontal, 10).padding(.bottom, 8)
                    }
                }
                Text(ch.name).font(.caption.weight(.semibold)).lineLimit(2)
                Text(now?.title ?? "No guide").font(.caption2).foregroundStyle(.secondary).lineLimit(1)
            }
        }
    }
}
