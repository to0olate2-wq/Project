import PlayerCore
import SwiftUI

/// Opens the TV guide grid for a group of live channels ("" = favourites, or the first group).
struct GuideGridLink: Hashable {
    let group: String
}

/// The whole TV guide as a grid, as the TV apps show it: a channel on each row, its programmes along a
/// three-hour window that moves an hour at a time (the arrows, or a swipe sideways). A red line marks now.
/// Touch what's on now to watch it; touch anything else for its details, reminder and replay.
struct GuideGridView: View {
    let group: String
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @Environment(\.openGuide) private var openGuide
    /// The window's start, on the half hour.
    @State private var start = GuideGridView.halfHour(nowMs())
    private static let span: Int64 = 3 * 3_600_000
    private static let logoWidth: CGFloat = 70

    private var channels: [Channel] {
        if !group.isEmpty { return library.openItems(.live, group) }
        let favs = library.favorites(.live)
        if !favs.isEmpty { return favs }
        for g in library.groups(.live) {
            let list = library.openItems(.live, g)
            if !list.isEmpty { return list }
        }
        return []
    }

    private var title: String {
        if !group.isEmpty { return group }
        return library.favorites(.live).isEmpty ? "TV Guide" : "Favourites"
    }

    var body: some View {
        let list = channels
        GeometryReader { g in
            let width = max(g.size.width - Self.logoWidth, 100)
            VStack(spacing: 0) {
                controls
                timeBar(width: width)
                Divider()
                ScrollView {
                    LazyVStack(spacing: 0) {
                        ForEach(list) { ch in
                            row(ch, width: width)
                            Divider().padding(.leading, Self.logoWidth)
                        }
                    }
                    // Behind the programmes, so it never runs through their names and times.
                    .background(alignment: .topLeading) { nowLine(width: width) }
                }
            }
        }
        // Alongside the back swipe, not instead of it: one starting at the screen's edge is left to go back.
        .simultaneousGesture(DragGesture(minimumDistance: 30, coordinateSpace: .global).onEnded { v in
            guard abs(v.translation.width) > abs(v.translation.height), v.startLocation.x > 40 else { return }
            move(v.translation.width < 0 ? 1 : -1)
        })
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }

    /// The day and Earlier, Now and Later, over the grid.
    private var controls: some View {
        HStack {
            Button { move(-1) } label: { Image(systemName: "chevron.backward").frame(width: 36, height: 30) }
                .accessibilityLabel("An hour earlier")
            Spacer()
            Text(Date(timeIntervalSince1970: Double(start) / 1000).formatted(.dateTime.weekday(.wide).day().month()))
                .font(.subheadline.weight(.semibold))
            if start != Self.halfHour(nowMs()) {
                Button("Now") { withAnimation(.snappy) { start = Self.halfHour(nowMs()) } }
                    .font(.subheadline.weight(.semibold))
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.capsule)
                    .controlSize(.small)
            }
            Spacer()
            Button { move(1) } label: { Image(systemName: "chevron.forward").frame(width: 36, height: 30) }
                .accessibilityLabel("An hour later")
        }
        .font(.headline)
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
    }

    private func move(_ hours: Int64) {
        withAnimation(.snappy) { start += hours * 3_600_000 }
    }

    private static func halfHour(_ ms: Int64) -> Int64 { ms - ms % 1_800_000 }

    private func x(_ ms: Int64, _ width: CGFloat) -> CGFloat {
        CGFloat(Double(ms - start) / Double(Self.span)) * width
    }

    private func timeBar(width: CGFloat) -> some View {
        ZStack(alignment: .topLeading) {
            Color.clear.frame(height: 28)
            // The hours named ("10 PM", or "22" on a 24-hour clock), the half hours as a tick: six times in a row
            // ran into each other on a phone.
            let nowAt = nowMs()
            let nowShown = nowAt >= start && nowAt <= start + Self.span
            ForEach(0..<6, id: \.self) { i in
                let t = start + Int64(i) * 1_800_000
                // An hour right under the red now time is left out, so the two never overlap.
                let underNow = nowShown && abs(x(t, width) - x(nowAt, width)) < 58
                if t % 3_600_000 == 0 && !underNow {
                    Text(Date(timeIntervalSince1970: Double(t) / 1000).formatted(.dateTime.hour()))
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .fixedSize()
                        .offset(x: Self.logoWidth + x(t, width) + 6, y: 6)
                } else if !underNow {
                    Rectangle().fill(.tertiary).frame(width: 1, height: 8)
                        .offset(x: Self.logoWidth + x(t, width), y: 14)
                }
            }
            let now = nowMs()
            if now >= start && now <= start + Self.span {
                Text(Date(timeIntervalSince1970: Double(now) / 1000).formatted(date: .omitted, time: .shortened))
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(.white)
                    .fixedSize()
                    .padding(.horizontal, 5).padding(.vertical, 2)
                    .background(.red, in: Capsule())
                    .offset(x: Self.logoWidth + x(now, width) - 24, y: 5)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .clipped()
    }

    @ViewBuilder private func nowLine(width: CGFloat) -> some View {
        let now = nowMs()
        if now >= start && now <= start + Self.span {
            Rectangle().fill(.red).frame(width: 1.5)
                .offset(x: Self.logoWidth + x(now, width))
                .allowsHitTesting(false)
        }
    }

    /// What's on now stands out; in the new look each row takes its channel's colour (as UHF's guide).
    private func blockStyle(_ ch: Channel, _ onNow: Bool) -> AnyShapeStyle {
        if NewLook.on { return AnyShapeStyle(Color(StageColor.row(Int(Artwork.hueIndex(ch.name)))).opacity(onNow ? 0.55 : 0.22)) }
        return onNow ? AnyShapeStyle(.tint.opacity(0.18)) : AnyShapeStyle(.quaternary.opacity(0.5))
    }

    private func row(_ ch: Channel, width: CGFloat) -> some View {
        let end = start + Self.span
        // Programmes in the window, leaving out slivers too thin to read (a few minutes at either edge).
        let shown = library.schedule(ch).filter { $0.stop > start + 300_000 && $0.start < end - 300_000 }
        let now = nowMs()
        return HStack(spacing: 0) {
            Button { playing = DownloadCenter.shared.playable(ch) } label: {
                Logo(url: ch.logo.isEmpty ? (library.guideLogos[ch.epgKey] ?? "") : ch.logo, name: ch.name)
                    .frame(width: Self.logoWidth - 6, height: 56)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(ch.name)
            .frame(width: Self.logoWidth)
            ZStack(alignment: .leading) {
                if shown.isEmpty {
                    Text(ch.name).font(.subheadline).foregroundStyle(.tertiary).padding(.leading, 8)
                }
                ForEach(shown, id: \.start) { p in
                    let a = max(x(p.start, width), 0)
                    let b = min(x(p.stop, width), width)
                    let onNow = p.start <= now && now < p.stop
                    Button {
                        if onNow { playing = DownloadCenter.shared.playable(ch) } else { openGuide(ch) }
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            // Too narrow to read (a few minutes at the window's edge): only its colour.
                            if b - a >= 44 {
                                Text(p.title).font(.subheadline.weight(onNow ? .semibold : .regular)).lineLimit(1)
                                Text(Date(timeIntervalSince1970: Double(p.start) / 1000).formatted(date: .omitted, time: .shortened))
                                    .font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                            }
                        }
                        .padding(.horizontal, b - a < 70 ? 5 : 8)
                        .frame(width: max(b - a - 2, 1), height: 56, alignment: .leading)
                        .background(blockStyle(ch, onNow), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                        .clipped()
                    }
                    .buttonStyle(.plain)
                    .offset(x: a + 1)
                }
            }
            .frame(width: width, height: 64, alignment: .leading)
            .clipped()
        }
    }
}
