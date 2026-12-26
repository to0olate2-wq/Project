import PlayerCore
import SwiftUI

// What the Live TV page is drawn from: the group picked, its channels under the provider's headings, and how each
// channel is told apart from its neighbours (the words they share, the logo they repeat).

struct LiveContext {
    let chosen: String
    let title: String
    let list: [Channel]
    let pick: (String) -> Void
    let openPicker: () -> Void
    /// The TV guide, when this playlist has one.
    var openGuide: (() -> Void)? = nil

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
