import PlayerCore
import SwiftUI

/// A series: its details and episodes, read from the provider when opened.
struct SeriesView: View {
    let series: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var info: SeriesInfo?
    @State private var problem: String?
    @State private var season = 0

    var body: some View {
        List {
            Section {
                HStack(alignment: .top, spacing: 14) {
                    Logo(url: info?.cover.isEmpty == false ? info!.cover : series.logo, name: series.name, wide: false)
                        .scaleEffect(1.6, anchor: .topLeading)
                        .frame(width: 70, height: 102, alignment: .topLeading)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(series.name).font(.headline)
                        let facts = [info?.year ?? "", info?.genre ?? "", info?.rating.isEmpty == false ? "★ " + info!.rating : ""]
                            .filter { !$0.isEmpty }
                        if !facts.isEmpty {
                            Text(facts.joined(separator: " · ")).font(.subheadline).foregroundStyle(.secondary)
                        }
                        if !series.seriesId.isEmpty {
                            FollowButton(show: series, episodes: info.map { $0.seasons.reduce(0) { $0 + $1.episodes.count } })
                                .padding(.top, 6)
                        }
                    }
                }
                if let plot = info?.plot, !plot.isEmpty {
                    Text(plot).font(.callout).foregroundStyle(.secondary)
                }
            }
            if let info, !info.seasons.isEmpty {
                if info.seasons.count > 1 {
                    Picker("Season", selection: $season) {
                        ForEach(info.seasons.indices, id: \.self) { i in Text("Season \(info.seasons[i].number)").tag(i) }
                    }
                }
                let episodes = info.seasons[min(season, info.seasons.count - 1)].episodes
                Section {
                    ForEach(episodes) { ep in
                        Button { playing = DownloadCenter.shared.playable(ep) } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(ep.name).lineLimit(2)
                                    Text(ep.info).font(.caption).foregroundStyle(.secondary)
                                }
                                Spacer(minLength: 0)
                                DownloadMark(id: ep.id)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .contextMenu { DownloadMenuItem(channel: ep, show: series) }
                    }
                } footer: {
                    let left = episodes.filter { DownloadCenter.shared.canDownload($0) && DownloadCenter.shared.item($0.id) == nil }
                    if !left.isEmpty {
                        Button {
                            for ep in left { DownloadCenter.shared.download(ep, playlist: library.current, show: series) }
                        } label: {
                            Label(left.count == episodes.count ? "Download this season" : "Download the other \(left.count) episodes",
                                  systemImage: "arrow.down.circle")
                                .font(.subheadline)
                        }
                        .padding(.top, 6)
                    }
                }
            } else if let problem {
                Text(problem).foregroundStyle(.red)
            } else if info != nil {
                Text("The provider lists no episodes for this series.").foregroundStyle(.secondary)
            } else {
                HStack { Spacer(); ProgressView(); Spacer() }
            }
        }
        .navigationTitle(series.name)
        .navigationBarTitleDisplayMode(.inline)
        .task(id: series.id) { await load() }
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
