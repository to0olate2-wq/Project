import PlayerCore
import SwiftUI

// The Player's iPhone look, after the best-rated iPhone players (UHF and iMPlayer), picked by the owner on Dec 24:
//
// - Home, Films and Series open on a full picture of something new, then rows (UHF's Home and film page).
// - Films and Series are a place to browse: Continue watching, the Top 10 with big numbers, your lists, the
//   groups as picture tiles, then a row for each group.
// - Live TV: the groups as chips along the top, the channel last watched in a big card, and the channels as cards
//   with what's on, how far in and what's next (iMPlayer).
// - Channels sit on their own colour (UHF's channel tiles; iMPlayer's "channel colour as EPG background").
// It follows the phone's light or dark appearance; the pictures at the top stay dark in both.

enum NewLook {
    static var on: Bool {
        #if DEBUG
        !UserDefaults.standard.bool(forKey: "oldLook")
        #else
        true
        #endif
    }
    /// A card on the page (dark grey on black, light grey on white).
    static let card = Color(.secondarySystemBackground)
    /// A chip or round button on the page.
    static let chip = Color(.tertiarySystemFill)
    /// How tall the picture at the top is.
    static func heroHeight(_ regular: Bool) -> CGFloat { regular ? 540 : 520 }
}

/// Rating badge in a poster's corner (iMPlayer).
struct RatingBadge: View {
    let rating: String
    var body: some View {
        if let r = Double(rating.replacingOccurrences(of: ",", with: ".")), r > 0 {
            Label(String(format: "%.1f", r), systemImage: "star.fill")
                .labelStyle(.titleAndIcon)
                .font(.caption2.weight(.bold))
                .padding(.horizontal, 6).padding(.vertical, 3)
                .background(.black.opacity(0.65), in: Capsule())
                .foregroundStyle(.white)
                .padding(6)
        }
    }
}

/// A round glass button for the bars over a picture.
struct GlassCircle<Content: View>: View {
    @ViewBuilder let content: Content
    var body: some View {
        content
            .font(.title3)
            .foregroundStyle(.white)
            .frame(width: 40, height: 40)
            .background(.ultraThinMaterial.opacity(0.9), in: Circle())
            .environment(\.colorScheme, .dark)
    }
}

/// The bar at the top of Home, Films and Series: the page's name, large, with buttons at the right. Over a picture
/// it is white with a shadow on a darkened top, so it reads on any poster; with no picture it is the page's text.
struct NLTopBar<Title: View, Trailing: View>: View {
    let top: CGFloat
    var overPicture = true
    @ViewBuilder let title: Title
    @ViewBuilder let trailing: Trailing

    var body: some View {
        HStack(spacing: 10) {
            title
                .font(.largeTitle.bold())
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .foregroundStyle(overPicture ? Color.white : Color.primary)
                .shadow(color: .black.opacity(overPicture ? 0.55 : 0), radius: 8, y: 1)
            Spacer(minLength: 8)
            trailing
        }
        .padding(.horizontal, 16)
        .padding(.top, top + 6)
    }
}

/// The big picture at the top of Home, Films and Series: something new, swiped through, with its name, what it
/// is and Play. On an iPad the poster stands beside the words over a blurred copy of itself.
struct NLHero: View {
    let items: [Channel]
    @Binding var playing: Channel?
    var label: (Channel) -> String = { $0.kind == .series ? "NEW SERIES" : "NEW FILM" }
    /// Only the first one for now (a page that is just opening): the ones to swipe to come a moment later.
    var whole = true
    @Environment(Library.self) private var library
    @Environment(\.horizontalSizeClass) private var size
    @Environment(\.verticalSizeClass) private var vsize
    @State private var page = 0

    /// A phone on its side: short, with the poster beside the words.
    private var flat: Bool { vsize == .compact }

    var body: some View {
        let regular = size == .regular || flat
        Group {
            if whole {
                TabView(selection: $page) {
                    ForEach(Array(items.enumerated()), id: \.element.id) { i, ch in
                        slide(ch, regular: regular).tag(i)
                    }
                }
                .tabViewStyle(.page(indexDisplayMode: items.count > 1 ? .always : .never))
            } else if let first = items.first {
                slide(first, regular: regular)
            }
        }
        .frame(height: flat ? 330 : NewLook.heroHeight(size == .regular))
        .background(Color.black)
        .environment(\.colorScheme, .dark)
    }

    private func slide(_ ch: Channel, regular: Bool) -> some View {
        ZStack(alignment: regular ? .leading : .bottom) {
            Color.black
            Color.clear.overlay {
                RemoteImage(url: ch.logo, points: 500) { DrawnPoster(name: ch.name) }
            }
            .blur(radius: regular ? 40 : 0)
            .opacity(regular ? 0.6 : 1)
            .clipped()
            // Darkened at the top for the bar and at the bottom for the words.
            LinearGradient(stops: [.init(color: .black.opacity(0.6), location: 0), .init(color: .clear, location: 0.28),
                                   .init(color: .clear, location: 0.45), .init(color: .black.opacity(0.85), location: 0.8),
                                   .init(color: .black, location: 1)],
                           startPoint: .top, endPoint: .bottom)
            if regular {
                HStack(alignment: .center, spacing: 28) {
                    Color.clear.frame(width: flat ? 150 : 220, height: flat ? 225 : 330)
                        .overlay { RemoteImage(url: ch.logo, points: 330) { DrawnPoster(name: ch.name) } }
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .shadow(color: .black.opacity(0.5), radius: 18, y: 8)
                    words(ch, align: .leading)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 40)
                .padding(.top, flat ? 70 : 150)
            } else {
                words(ch, align: .center)
                    .padding(.horizontal, 24)
                    .padding(.bottom, 36)
            }
        }
        .clipped()
    }

    private func words(_ ch: Channel, align: HorizontalAlignment) -> some View {
        VStack(alignment: align, spacing: 9) {
            Text(label(ch))
                .font(.caption2.weight(.heavy)).tracking(1.5)
                .foregroundStyle(.white)
                .padding(.horizontal, 8).padding(.vertical, 4)
                .background(Theme.accent, in: Capsule())
            TileButton(channel: ch, playing: $playing) {
                Text(ch.name)
                    .font(.system(size: 32, weight: .heavy))
                    .multilineTextAlignment(align == .center ? .center : .leading)
                    .lineLimit(2).minimumScaleFactor(0.6)
                    .shadow(color: .black.opacity(0.5), radius: 6)
                    .foregroundStyle(.white)
            }
            let facts = [ch.rating.isEmpty ? "" : "★ \(ch.rating)", ch.group].filter { !$0.isEmpty }
            if !facts.isEmpty {
                Text(facts.joined(separator: "  ·  ")).font(.subheadline).foregroundStyle(.white.opacity(0.8)).lineLimit(1)
            }
            HStack(spacing: 12) {
                TileButton(channel: ch, playing: $playing, opensPage: false) {
                    Label(ch.kind == .series ? "Episodes" : "Play", systemImage: "play.fill")
                        .font(.headline).foregroundStyle(.black)
                        .padding(.horizontal, 34).padding(.vertical, 13)
                        .background(.white, in: Capsule())
                }
                Button { library.toggleFavorite(ch) } label: {
                    Image(systemName: library.isFavorite(ch) ? "star.fill" : "star")
                        .font(.headline).foregroundStyle(.white)
                        .frame(width: 46, height: 46).background(.ultraThinMaterial, in: Circle())
                }
                .accessibilityLabel(library.isFavorite(ch) ? "Remove from Favourites" : "Add to Favourites")
            }
            .padding(.top, 4)
        }
        .foregroundStyle(.white)
    }
}

/// A title over a row that swipes sideways, its name opening all of it when there is more.
struct NLShelf<Content: View>: View {
    let title: String
    var all: Shelf? = nil
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Group {
                if let all {
                    NavigationLink(value: all) {
                        HStack(spacing: 4) {
                            Text(title)
                            Image(systemName: "chevron.right").font(.subheadline.weight(.bold)).foregroundStyle(.secondary)
                        }
                    }
                    .buttonStyle(.plain)
                } else {
                    Text(title)
                }
            }
            .font(.title3.bold())
            .lineLimit(1)
            .padding(.horizontal, 16)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .top, spacing: 12) { content }.padding(.horizontal, 16)
            }
        }
    }
}

/// One of the tab's own lists (Favourites, Downloads…) as a pill in a row, as the TV app's quick links.
struct ListPill: View {
    let title: String
    let symbol: String
    let color: Color
    var count: String = ""

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: symbol).font(.subheadline.weight(.semibold)).foregroundStyle(color)
            Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(.primary)
            if !count.isEmpty { Text(count).font(.subheadline).foregroundStyle(.secondary).monospacedDigit() }
        }
        .padding(.horizontal, 14).padding(.vertical, 10)
        .background(NewLook.card, in: Capsule())
    }
}

/// A group as a wide tile: its name over three of its posters fanned out, on a colour of its own.
struct GroupTile: View {
    let kind: Kind
    let group: String
    var locked = false
    @Environment(Library.self) private var library

    var body: some View {
        let three = locked ? [] : Array(library.groupItems(kind, group).prefix(3))
        ZStack(alignment: .bottomLeading) {
            LinearGradient(colors: [Artwork.hue(group).0, Artwork.hue(group).1], startPoint: .topLeading, endPoint: .bottomTrailing)
            HStack(spacing: -22) {
                ForEach(Array(three.enumerated()), id: \.element.id) { i, ch in
                    Color.clear.frame(width: 48, height: 72)
                        .overlay { RemoteImage(url: ch.logo, points: 72) { DrawnPoster(name: ch.name) } }
                        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                        .rotationEffect(.degrees(Double(i - 1) * 8))
                        .shadow(color: .black.opacity(0.35), radius: 4)
                }
                if locked { Image(systemName: "lock.fill").font(.title2).foregroundStyle(.white.opacity(0.85)) }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .trailing)
            .padding(.trailing, 14)
            Text(group).font(.headline.weight(.bold)).foregroundStyle(.white).lineLimit(2)
                .shadow(color: .black.opacity(0.3), radius: 3)
                .frame(width: 120, alignment: .leading)
                .padding(12)
        }
        .frame(width: 236, height: 96)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
    }
}

/// The Top 10 row: big numbers beside the posters.
struct TopTenRow: View {
    var title = "Top 10"
    let items: [Channel]
    @Binding var playing: Channel?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title).font(.title3.bold()).padding(.horizontal, 16)
            ScrollView(.horizontal, showsIndicators: false) {
                LazyHStack(alignment: .bottom, spacing: 16) {
                    ForEach(Array(items.enumerated()), id: \.element.id) { i, ch in
                        HStack(alignment: .bottom, spacing: -12) {
                            Text("\(i + 1)")
                                .font(.system(size: 92, weight: .black, design: .rounded))
                                .foregroundStyle(Color(.systemGray4))
                                .shadow(color: .primary.opacity(0.5), radius: 0, x: 1, y: 1)
                                .frame(height: 96, alignment: .bottom)
                                .offset(y: 12)
                            PosterTile(channel: ch, playing: $playing, named: false)
                        }
                    }
                }
                .padding(.horizontal, 16)
            }
        }
    }
}

/// The channel last watched as a big card at the top of Live TV: its colour, logo, what's on, how far in and
/// what's next, one tap back into it (the preview iMPlayer keeps at the top of its live screen). With no logo the
/// channel's name is written large across it.
struct NLOnNow: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let now = library.nowPlaying(channel)
        let logo = channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo
        let (a, b) = Artwork.hue(channel.name)
        Button { playing = DownloadCenter.shared.playable(channel) } label: {
            ZStack(alignment: .bottomLeading) {
                LinearGradient(colors: [a, b.opacity(0.7), .black], startPoint: .topTrailing, endPoint: .bottomLeading)
                // Soft rings in the corner so a card without a logo isn't flat.
                ZStack {
                    Circle().stroke(.white.opacity(0.10), lineWidth: 26).frame(width: 260)
                    Circle().stroke(.white.opacity(0.07), lineWidth: 20).frame(width: 170)
                }
                .offset(x: 120, y: -70)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                Group {
                    if logo.isEmpty {
                        Text(channel.name)
                            .font(.system(size: 30, weight: .black, design: .rounded))
                            .foregroundStyle(.white.opacity(0.9))
                            .lineLimit(2).minimumScaleFactor(0.5)
                            .multilineTextAlignment(.trailing)
                            .frame(maxWidth: 190, alignment: .trailing)
                    } else {
                        RemoteImage(url: logo, points: 140, fit: true) {
                            Text(Artwork.initials(channel.name)).font(.system(size: 44, weight: .heavy, design: .rounded))
                                .foregroundStyle(.white.opacity(0.9))
                        }
                        .frame(width: 120, height: 72)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                .padding(18)
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        Circle().fill(.red).frame(width: 8, height: 8)
                        Text("LIVE").font(.caption.weight(.heavy)).tracking(0.8)
                        Text(now == nil ? "Last watched" : channel.name).font(.caption.weight(.semibold)).lineLimit(1).opacity(0.85)
                    }
                    // With no guide, the channel's own name is the title.
                    Text(now?.title ?? channel.name).font(.title2.bold()).lineLimit(2).minimumScaleFactor(0.7)
                    if let now {
                        let len = Double(now.stop - now.start)
                        ProgressView(value: len > 0 ? min(max(Double(nowMs() - now.start) / len, 0), 1) : 0)
                            .tint(.white)
                            .padding(.trailing, 64)
                        if let next = library.schedule(channel).first(where: { $0.start >= now.stop }) {
                            Text("Next  \(next.title)").font(.footnote).foregroundStyle(.white.opacity(0.7)).lineLimit(1)
                        }
                    }
                }
                .foregroundStyle(.white)
                .padding(18)
                Image(systemName: "play.circle.fill").font(.system(size: 44)).foregroundStyle(.white)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    .padding(18)
            }
            .frame(height: 200)
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        }
        .buttonStyle(.plain)
        .shortGuide(channel)
        .accessibilityLabel("Watch \(channel.name)")
    }
}

/// A group of Live TV as a chip along the top.
struct GroupChip: View {
    let title: String
    let on: Bool
    var locked = false

    var body: some View {
        HStack(spacing: 5) {
            if locked { Image(systemName: "lock.fill").font(.caption2) }
            Text(title).lineLimit(1)
        }
        .font(.subheadline.weight(on ? .bold : .medium))
        .foregroundStyle(on ? Color(.systemBackground) : Color.primary)
        .padding(.horizontal, 14).padding(.vertical, 8)
        .background(on ? AnyShapeStyle(Color.primary) : AnyShapeStyle(NewLook.chip), in: Capsule())
    }
}

/// Opens every group as a list (with Arrange, Hide and Lock in each one's menu).
struct AllGroupsLink: Hashable {}
