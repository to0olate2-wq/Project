import PlayerCore
import SwiftUI

/// One tab: the groups of live channels, films or series, and a search over them.
struct BrowseView: View {
    let kind: Kind
    let title: String
    @Environment(Library.self) private var library
    @State private var search = ""
    @State private var playing: Channel?
    @State private var path = NavigationPath()
    @State private var openedAtStart = false

    var body: some View {
        NavigationStack(path: $path) {
            content
                .navigationTitle(title)
                .navigationDestination(for: String.self) { group in
                    ChannelList(kind: kind, group: group, playing: $playing)
                }
                .navigationDestination(for: Channel.self) { series in
                    SeriesView(series: series, playing: $playing)
                }
                .searchable(text: $search, prompt: "Search \(title.lowercased())")
                .refreshable {
                    if let p = library.current { library.open(p, refresh: true) }
                }
        }
        .fullScreenCover(item: $playing) { ch in
            PlayerScreen(channel: ch)
        }
        .onAppear {
            // The screenshots open a group with the launch argument "-openGroup".
            if !openedAtStart, kind == .live, let g = UserDefaults.standard.string(forKey: "openGroup") {
                path.append(g)
            }
            openedAtStart = true
        }
    }

    @ViewBuilder private var content: some View {
        if !search.isBlank {
            let words = search.lowercased().split(separator: " ")
            let found = library.items(kind).filter { ch in
                let n = ch.name.lowercased()
                return words.allSatisfy { n.contains($0) }
            }
            List(found.prefix(300)) { ch in
                ChannelRow(channel: ch, playing: $playing)
            }
            .listStyle(.plain)
            .overlay {
                if found.isEmpty { ContentUnavailableView.search(text: search) }
            }
        } else {
            let groups = library.groups(kind)
            List {
                if let error = library.error {
                    Section { Label(error, systemImage: "exclamationmark.triangle").foregroundStyle(.orange) }
                }
                ForEach(groups, id: \.self) { g in
                    NavigationLink(value: g) {
                        HStack {
                            Text(g)
                            Spacer()
                            Text("\(count(g))").foregroundStyle(.secondary).monospacedDigit()
                        }
                    }
                }
            }
            .overlay {
                if groups.isEmpty {
                    if let loading = library.loading {
                        ProgressView(loading)
                    } else {
                        ContentUnavailableView("Nothing here", systemImage: "tray",
                                               description: Text("This playlist has no \(title.lowercased())."))
                    }
                }
            }
        }
    }

    private func count(_ group: String) -> Int {
        library.channels.reduce(0) { $0 + ($1.kind == kind && $1.group == group ? 1 : 0) }
    }
}

struct ChannelList: View {
    let kind: Kind
    let group: String
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        let list = library.channels.filter { $0.kind == kind && $0.group == group }
        List(list) { ch in
            ChannelRow(channel: ch, playing: $playing)
        }
        .listStyle(.plain)
        .navigationTitle(group)
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct ChannelRow: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library

    var body: some View {
        if channel.kind == .series && channel.isSeriesFolder {
            NavigationLink(value: channel) { row }
        } else {
            Button { playing = channel } label: { row }
                .buttonStyle(.plain)
        }
    }

    private var row: some View {
        HStack(spacing: 12) {
            Logo(url: channel.logo.isEmpty ? (library.guideLogos[channel.epgKey] ?? "") : channel.logo,
                 name: channel.name, wide: channel.kind == .live)
            VStack(alignment: .leading, spacing: 2) {
                Text(channel.name).lineLimit(1)
                if channel.kind == .live, let now = library.nowPlaying(channel) {
                    Text(now.title).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    ProgressView(value: progress(now)).tint(Theme.accent)
                } else if !channel.info.isEmpty {
                    Text(channel.info).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                } else if !channel.rating.isEmpty {
                    Label(channel.rating, systemImage: "star.fill").font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
            if channel.hasCatchup {
                Image(systemName: "clock.arrow.circlepath").foregroundStyle(.secondary)
                    .accessibilityLabel("Replay")
            }
        }
        .contentShape(Rectangle())
    }

    private func progress(_ p: Program) -> Double {
        let len = Double(p.stop - p.start)
        return len > 0 ? min(max(Double(nowMs() - p.start) / len, 0), 1) : 0
    }
}

/// A channel's logo or a film's poster, with the name's first letters while it loads or when there is none.
struct Logo: View {
    let url: String
    let name: String
    var wide = true

    var body: some View {
        let size = wide ? CGSize(width: 64, height: 40) : CGSize(width: 44, height: 64)
        AsyncImage(url: URL(string: url)) { phase in
            if let image = phase.image {
                image.resizable().aspectRatio(contentMode: .fit)
            } else {
                Text(initials).font(.caption.bold()).foregroundStyle(.secondary)
            }
        }
        .frame(width: size.width, height: size.height)
        .background(.quaternary, in: RoundedRectangle(cornerRadius: 6))
        .accessibilityHidden(true)
    }

    private var initials: String {
        String(name.split(separator: " ").prefix(2).compactMap(\.first)).uppercased()
    }
}
