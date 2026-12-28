import PlayerCore
import SwiftUI

/// Everything saved to watch without internet, and what's on its way.
struct DownloadsView: View {
    @Environment(Library.self) private var library
    @State private var downloads = DownloadCenter.shared
    @State private var playing: Channel?
    @State private var deleting: OfflineItem?

    var body: some View {
        List {
            let saved = downloads.items.filter { $0.state == .done }
            let going = downloads.items.filter { $0.state != .done }
            if !going.isEmpty {
                Section {
                    ForEach(going) { row($0) }
                } header: {
                    Text("Downloading")
                } footer: {
                    if !downloads.waitingNote.isEmpty { Text(downloads.waitingNote + ".") }
                }
            }
            if !saved.isEmpty {
                Section {
                    ForEach(saved) { row($0) }
                } header: {
                    Text("On this \(Device.word)")
                } footer: {
                    Text("\(Offline.sizeText(downloads.usedSpace)) used, \(Offline.sizeText(downloads.freeSpace)) free.")
                }
            }
        }
        .overlay {
            if downloads.items.isEmpty {
                ContentUnavailableView("No downloads", systemImage: "arrow.down.circle",
                                       description: Text("Touch and hold a film or an episode and choose Download to watch it without internet."))
            }
        }
        .navigationTitle("Downloads")
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
        .confirmationDialog("Delete \(deleting?.title ?? "")?", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
                            titleVisibility: .visible) {
            Button("Delete download", role: .destructive) {
                if let d = deleting { downloads.delete(d.id) }
                deleting = nil
            }
        }
    }

    private func row(_ d: OfflineItem) -> some View {
        Button {
            switch d.state {
            case .done: playing = downloads.playable(d.channel)
            case .paused, .failed: downloads.resume(d.id)
            case .running, .queued: downloads.pause(d.id)
            }
        } label: {
            HStack(spacing: 12) {
                Logo(url: d.showPoster.isEmpty ? d.logo : d.showPoster, name: d.show.isEmpty ? d.name : d.show, wide: false)
                VStack(alignment: .leading, spacing: 3) {
                    Text(d.title).lineLimit(1).foregroundStyle(.primary)
                    if !d.show.isEmpty { Text(d.name).font(.subheadline).foregroundStyle(.secondary).lineLimit(1) }
                    switch d.state {
                    case .done:
                        if let w = library.watch(d.channel), !w.done, w.pos > 0 {
                            ProgressView(value: w.fraction).tint(Theme.accent)
                        } else {
                            Text(Offline.sizeText(d.size)).font(.caption).foregroundStyle(.secondary)
                        }
                    case .running:
                        ProgressView(value: d.fraction).tint(Theme.accent)
                        Text(d.size > 0 ? "\(Offline.sizeText(d.done)) of \(Offline.sizeText(d.size))" : "Starting…")
                            .font(.caption).foregroundStyle(.secondary).monospacedDigit()
                    case .queued:
                        Text(downloads.waitingNote.isEmpty ? "Waiting" : downloads.waitingNote).font(.caption).foregroundStyle(.secondary)
                    case .paused:
                        Text("Paused. Tap to carry on.").font(.caption).foregroundStyle(.secondary)
                    case .failed:
                        Text(d.note).font(.caption).foregroundStyle(.orange).lineLimit(2)
                    }
                }
                Spacer(minLength: 0)
                Image(systemName: icon(d.state)).font(.system(size: 26)).frame(width: 34, height: 44).foregroundStyle(d.state == .done ? Theme.accent : .secondary)
                    .accessibilityHidden(true)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .swipeActions {
            Button("Delete", role: .destructive) { deleting = d }
        }
        .contextMenu {
            if d.state == .running || d.state == .queued {
                Button { downloads.pause(d.id) } label: { Label("Pause", systemImage: "pause") }
            }
            Button(role: .destructive) { deleting = d } label: { Label("Delete download", systemImage: "trash") }
        }
    }

    private func icon(_ s: OfflineState) -> String {
        switch s {
        case .done: "play.circle.fill"
        case .running: "pause.circle"
        case .queued: "clock.circle"
        case .paused: "arrow.down.circle"
        case .failed: "arrow.clockwise.circle"
        }
    }
}

/// The Download button's words and picture for a film or episode, as it stands.
struct DownloadMenuItem: View {
    let channel: Channel
    var show: Channel? = nil
    @Environment(Library.self) private var library
    @State private var downloads = DownloadCenter.shared

    var body: some View {
        if downloads.canDownload(channel) {
            if let d = downloads.item(channel.id) {
                Button(role: .destructive) { AskDelete.download(d.id) } label: {
                    Label(d.state == .done ? "Delete download" : "Cancel download", systemImage: "trash")
                }
            } else {
                Button { downloads.download(channel, playlist: library.current, show: show) } label: {
                    Label("Download", systemImage: "arrow.down.circle")
                }
            }
        }
    }
}

/// A small mark beside a saved or downloading film or episode.
struct DownloadMark: View {
    let id: String
    @State private var downloads = DownloadCenter.shared

    var body: some View {
        if let d = downloads.item(id) {
            switch d.state {
            case .done:
                Image(systemName: "arrow.down.circle.fill").font(.caption2).foregroundStyle(Theme.accent)
                    .accessibilityLabel("Downloaded")
            case .running, .queued:
                Image(systemName: "arrow.down.circle").font(.caption2).foregroundStyle(.secondary)
                    .accessibilityLabel("Downloading")
            default:
                EmptyView()
            }
        }
    }
}
