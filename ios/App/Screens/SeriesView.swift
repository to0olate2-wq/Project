import PlayerCore
import SwiftUI
import UIKit

/// A series: its details and episodes, read from the provider when opened.
struct SeriesView: View {
    let series: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var info: SeriesInfo?
    @State private var problem: String?
    @State private var season = 0
    @State private var showPlot = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                hero
                if let info, !info.seasons.isEmpty {
                    let index = min(season, info.seasons.count - 1)
                    if info.seasons.count > 1 { seasonPicker(info) }
                    episodeList(info.seasons[index].episodes)
                } else if let problem {
                    Label(problem, systemImage: "exclamationmark.triangle.fill").foregroundStyle(.red).padding(.horizontal)
                } else if info != nil {
                    Text("The provider lists no episodes for this series.").foregroundStyle(.secondary).padding(.horizontal)
                } else {
                    ProgressView().frame(maxWidth: .infinity).padding(.top, 30)
                }
            }
            .padding(.bottom, 30)
        }
        .ignoresSafeArea(edges: .top)
        .navigationTitle(series.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(.hidden, for: .navigationBar)
        .task(id: series.id) { await load() }
    }

    private var cover: String { info?.cover.isEmpty == false ? info!.cover : series.logo }

    /// The poster over a blurred copy of it, the name, the facts, Play and Follow, as the iPhone's TV app opens a show.
    private var hero: some View {
        VStack(alignment: .leading, spacing: 14) {
            ZStack(alignment: .bottomLeading) {
                AsyncImage(url: URL(string: cover)) { phase in
                    if let image = phase.image {
                        image.resizable().aspectRatio(contentMode: .fill).blur(radius: 28).opacity(0.7)
                    } else {
                        Theme.accent.opacity(0.25)
                    }
                }
                .frame(height: 300)
                .frame(maxWidth: .infinity)
                .clipped()
                .overlay(LinearGradient(colors: [.clear, Color(.systemBackground)], startPoint: .center, endPoint: .bottom))
                HStack(alignment: .bottom, spacing: 16) {
                    Logo(url: cover, name: series.name, wide: false)
                        .scaleEffect(2.4, anchor: .bottomLeading)
                        .frame(width: 106, height: 154, alignment: .bottomLeading)
                        .shadow(color: .black.opacity(0.4), radius: 10, y: 4)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(series.name).font(.title2.bold()).lineLimit(3)
                        let facts = [info?.year ?? "", info?.genre ?? "", info?.rating.isEmpty == false ? "★ " + info!.rating : ""]
                            .filter { !$0.isEmpty }
                        if !facts.isEmpty {
                            Text(facts.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
                        }
                    }
                }
                .padding(.horizontal)
            }
            HStack(spacing: 10) {
                if let next = nextUp {
                    Button {
                        playing = DownloadCenter.shared.playable(next.0)
                    } label: {
                        Label(next.1, systemImage: "play.fill").font(.headline).frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                }
                if !series.seriesId.isEmpty {
                    FollowButton(show: series, episodes: info.map { $0.seasons.reduce(0) { $0 + $1.episodes.count } })
                        .controlSize(.large)
                }
            }
            .padding(.horizontal)
            if let plot = info?.plot, !plot.isEmpty {
                Text(plot)
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .lineLimit(showPlot ? nil : 3)
                    .onTapGesture { withAnimation { showPlot.toggle() } }
                    .padding(.horizontal)
            }
        }
    }

    /// The episode to play next: one part-watched, else the one after the last finished, else the first.
    private var nextUp: (Channel, String)? {
        guard let info else { return nil }
        let all = info.seasons.flatMap { s in s.episodes.map { (s.number, $0) } }
        guard !all.isEmpty else { return nil }
        if let i = all.firstIndex(where: { if let w = library.watch($0.1) { return !w.done } else { return false } }) {
            return (all[i].1, "Resume" + label(all[i].0, all[i].1, in: info))
        }
        if let last = all.lastIndex(where: { library.watch($0.1)?.done == true }), last + 1 < all.count {
            return (all[last + 1].1, "Play" + label(all[last + 1].0, all[last + 1].1, in: info))
        }
        return (all[0].1, "Play" + label(all[0].0, all[0].1, in: info))
    }

    private func label(_ season: Int, _ ep: Channel, in info: SeriesInfo) -> String {
        guard let n = info.seasons.first(where: { $0.number == season })?.episodes.firstIndex(where: { $0.id == ep.id }) else { return "" }
        return " S\(season) E\(n + 1)"
    }

    /// The seasons as round buttons in a row.
    private func seasonPicker(_ info: SeriesInfo) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(info.seasons.indices, id: \.self) { i in
                    let on = i == season
                    Button {
                        withAnimation(.snappy) { season = i }
                    } label: {
                        Text("Season \(info.seasons[i].number)")
                            .font(.subheadline.weight(on ? .semibold : .regular))
                            .foregroundStyle(on ? .white : .primary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(on ? AnyShapeStyle(Theme.accent) : AnyShapeStyle(.quaternary), in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            .padding(.horizontal)
        }
    }

    private func episodeList(_ episodes: [Channel]) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(episodes.enumerated()), id: \.element.id) { n, ep in
                Button { playing = DownloadCenter.shared.playable(ep) } label: {
                    HStack(alignment: .top, spacing: 14) {
                        Text("\(n + 1)")
                            .font(.title3.weight(.semibold))
                            .foregroundStyle(.secondary)
                            .monospacedDigit()
                            .frame(width: 30, alignment: .leading)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(ep.name).font(.body.weight(.medium)).lineLimit(2)
                            if !ep.info.isEmpty {
                                Text(ep.info).font(.caption).foregroundStyle(.secondary)
                            }
                            if let w = library.watch(ep) {
                                if w.done {
                                    Label("Watched", systemImage: "checkmark.circle.fill").font(.caption).foregroundStyle(.secondary)
                                } else {
                                    ProgressView(value: w.fraction).tint(Theme.accent).frame(maxWidth: 160)
                                }
                            }
                        }
                        Spacer(minLength: 0)
                        DownloadMark(id: ep.id)
                        Image(systemName: "play.circle.fill")
                            .font(.title2)
                            .foregroundStyle(Theme.accent)
                            .accessibilityHidden(true)
                    }
                    .padding(.vertical, 12)
                    .padding(.horizontal)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .contextMenu { DownloadMenuItem(channel: ep, show: series) }
                if n < episodes.count - 1 { Divider().padding(.leading, 60) }
            }
            let left = episodes.filter { DownloadCenter.shared.canDownload($0) && DownloadCenter.shared.item($0.id) == nil }
            if !left.isEmpty {
                Button {
                    for ep in left { DownloadCenter.shared.download(ep, playlist: library.current, show: series) }
                } label: {
                    Label(left.count == episodes.count ? "Download this season" : "Download the other \(left.count) episodes",
                          systemImage: "arrow.down.circle")
                        .font(.subheadline)
                }
                .padding(.horizontal)
                .padding(.top, 14)
            }
        }
    }

    private func load() async {
        do {
            var got = try await library.seriesInfo(series)
            // Each episode knows its series (Continue watching, the show's learned intro, subtitles search).
            for s in got.seasons.indices {
                for e in got.seasons[s].episodes.indices where got.seasons[s].episodes[e].seriesId.isEmpty {
                    got.seasons[s].episodes[e].seriesId = series.seriesId
                }
            }
            info = got
            library.episodes = got.seasons.flatMap(\.episodes)
            library.currentShow = series
            // A followed series that's opened: what's here now has been seen.
            if FollowCenter.isFollowed(series, library) {
                FollowCenter.follow(series, episodes: got.seasons.reduce(0) { $0 + $1.episodes.count }, library)
            }
        } catch {
            problem = error.localizedDescription
        }
    }
}
