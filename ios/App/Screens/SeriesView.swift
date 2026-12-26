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
                    VStack(alignment: .leading, spacing: 12) {
                        Label(problem, systemImage: "exclamationmark.triangle.fill").foregroundStyle(.red)
                        Button("Try Again") { self.problem = nil; Task { await load() } }.buttonStyle(.bordered)
                    }
                    .padding(.horizontal)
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

    @ViewBuilder private var hero: some View {
        if NewLook.on { newHero } else { oldHero }
    }

    /// The new look: the poster full width fading into the page, the name and facts centred, a wide Play and
    /// Follow beside it (UHF).
    private var newHero: some View {
        VStack(spacing: 14) {
            ZStack(alignment: .bottom) {
                Color.clear.frame(height: 460)
                    .overlay { RemoteImage(url: cover, points: 460) { DrawnPoster(name: series.name) } }
                    .clipped()
                LinearGradient(colors: [.clear, .clear, Color(.systemBackground)], startPoint: .top, endPoint: .bottom)
                Text(series.name).font(.system(size: 34, weight: .heavy)).multilineTextAlignment(.center)
                    .lineLimit(3).minimumScaleFactor(0.6)
                    .padding(.horizontal, 24)
            }
            let facts = [info?.year ?? "", info?.genre ?? "", info?.rating.isEmpty == false ? "★ " + info!.rating : ""]
                .filter { !$0.isEmpty }
            if !facts.isEmpty {
                Text(facts.joined(separator: "  ·  ")).font(.subheadline).foregroundStyle(.secondary)
                    .multilineTextAlignment(.center).lineLimit(2).padding(.horizontal, 20)
            }
            HStack(spacing: 12) {
                if let next = nextUp {
                    Button {
                        playing = DownloadCenter.shared.playable(next.0)
                    } label: {
                        Label(next.1, systemImage: "play.fill")
                            .font(.headline).foregroundStyle(.white).lineLimit(1).minimumScaleFactor(0.7)
                            .frame(maxWidth: .infinity).padding(.vertical, 15)
                            .background(Theme.accent, in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
                if !series.seriesId.isEmpty {
                    FollowButton(show: series, episodes: info.map { $0.seasons.reduce(0) { $0 + $1.episodes.count } })
                        .controlSize(.large)
                }
            }
            .padding(.horizontal, 20)
            if let plot = info?.plot, !plot.isEmpty {
                Text(plot)
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .lineLimit(showPlot ? nil : 3)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .onTapGesture { withAnimation { showPlot.toggle() } }
                    .padding(.horizontal, 20)
            }
            if let cast = info?.cast, !cast.isEmpty {
                CastRow(line: cast).padding(.horizontal, 20).frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    /// The poster over a blurred copy of it, the name, the facts, Play and Follow, as the iPhone's TV app opens a show.
    private var oldHero: some View {
        VStack(alignment: .leading, spacing: 14) {
            ZStack(alignment: .bottomLeading) {
                RemoteImage(url: cover, points: 300) {
                    LinearGradient(colors: [Artwork.hue(series.name).0, .clear], startPoint: .top, endPoint: .bottom)
                }
                .blur(radius: 28)
                .opacity(0.75)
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
                        Text(series.name).font(.title.bold()).lineLimit(3)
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
            if let cast = info?.cast, !cast.isEmpty {
                CastRow(line: cast).padding(.horizontal)
            }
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

    /// The seasons in a menu over the episodes, as Apple's TV app has it.
    @ViewBuilder private func seasonPicker(_ info: SeriesInfo) -> some View {
        if NewLook.on {
            // The seasons as chips to tap through (iMPlayer, UHF).
            ScrollViewReader { proxy in
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(info.seasons.indices, id: \.self) { i in
                            Button { withAnimation { season = i } } label: {
                                GroupChip(title: "Season \(info.seasons[i].number)", on: min(season, info.seasons.count - 1) == i)
                            }
                            .buttonStyle(.plain)
                            .id(i)
                        }
                    }
                    .padding(.horizontal, 16)
                }
                .onAppear { proxy.scrollTo(min(season, info.seasons.count - 1)) }
            }
        } else {
            oldSeasonPicker(info)
        }
    }

    private func oldSeasonPicker(_ info: SeriesInfo) -> some View {
        Menu {
            Picker("Season", selection: $season) {
                ForEach(info.seasons.indices, id: \.self) { i in
                    Text("Season \(info.seasons[i].number)").tag(i)
                }
            }
        } label: {
            HStack(spacing: 6) {
                Text("Season \(info.seasons[min(season, info.seasons.count - 1)].number)")
                Image(systemName: "chevron.down").font(.subheadline.weight(.semibold))
            }
            .font(.title3.bold())
            .foregroundStyle(.primary)
        }
        .padding(.horizontal)
    }

    private func episodeList(_ episodes: [Channel]) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(episodes.enumerated()), id: \.element.id) { n, ep in
                Button { playing = DownloadCenter.shared.playable(ep) } label: {
                    EpisodeRow(episode: ep, number: n + 1, cover: cover, watch: library.watch(ep))
                }
                .buttonStyle(.plain)
                .contextMenu {
                    WatchedMenuItem(channel: ep)
                    if n > 0 {
                        Button { for e in episodes.prefix(n + 1) { library.setWatched(e, true) } } label: {
                            Label("Mark all up to here as watched", systemImage: "checkmark.circle.badge.plus")
                        }
                    }
                    DownloadMenuItem(channel: ep, show: series)
                }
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
            got.belong(to: series.seriesId)
            info = got
            problem = nil
            // The season you're in, not always the first one.
            if let next = nextUp?.0, let i = got.seasons.firstIndex(where: { $0.episodes.contains { $0.id == next.id } }) { season = i }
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

/// An episode: its picture (the series' when the provider sends none) with how far it was watched, its number and
/// name, and what's left of it (the picture Ahmed approved on Dec 26).
private struct EpisodeRow: View {
    let episode: Channel
    let number: Int
    let cover: String
    let watch: Watch?

    var body: some View {
        let done = watch?.done == true
        let going = watch.map { !$0.done && $0.pos > 0 } ?? false
        HStack(spacing: 13) {
            Color.clear.frame(width: 132, height: 75)
                .overlay {
                    RemoteImage(url: episode.logo.isEmpty ? cover : episode.logo, points: 140) { DrawnPoster(name: "") }
                }
                .overlay {
                    if done {
                        Color.black.opacity(0.45)
                        Image(systemName: "checkmark.circle.fill").font(.system(size: 28)).symbolRenderingMode(.palette)
                            .foregroundStyle(.black, .white)
                    }
                }
                .overlay(alignment: .bottom) {
                    if going, let watch { ProgressView(value: watch.fraction).tint(Theme.accent).padding(.horizontal, 8).padding(.bottom, 7) }
                }
                .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
            VStack(alignment: .leading, spacing: 4) {
                Text("\(number). \(name)").font(.callout.weight(.bold)).foregroundStyle(done ? .secondary : .primary).lineLimit(2)
                if done {
                    Text("Watched").font(.footnote).foregroundStyle(.secondary)
                } else if going, let watch {
                    Text("\(max(1, Int((watch.dur - watch.pos) / 60_000))) min left").font(.footnote).foregroundStyle(Theme.accent)
                } else if !facts.isEmpty {
                    Text(facts).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            Spacer(minLength: 0)
            DownloadMark(id: episode.id)
        }
        .padding(.vertical, 6.5)
        .padding(.horizontal, 20)
        .contentShape(Rectangle())
    }

    /// Its length and date, without the season and number.
    private var facts: String {
        episode.info.components(separatedBy: " · ")
            .filter { $0.range(of: "^[SE] ?[0-9]+$", options: .regularExpression) == nil }.joined(separator: " · ")
    }

    /// Without the number a provider puts in front of it.
    private var name: String {
        var t = episode.name
        for front in ["\(number). ", "\(number) - ", "E\(number) ", "Episode \(number): "] where t.hasPrefix(front) { t = String(t.dropFirst(front.count)) }
        return t
    }
}
