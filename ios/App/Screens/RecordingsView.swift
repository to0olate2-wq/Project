import PlayerCore
import SwiftUI

/// Recordings: what's recording now, what's planned, and what's saved on this iPhone.
struct RecordingsView: View {
    @State private var center = RecordCenter.shared
    @State private var playing: Channel?
    @State private var deleting: Recording?

    var body: some View {
        let all = center.book.recordings
        let now = all.filter { $0.state == .recording }
        let planned = all.filter { $0.state == .scheduled }.sorted { $0.start < $1.start }
        let saved = all.filter { $0.state == .done || $0.state == .failed }.sorted { $0.addedAt > $1.addedAt }
        List {
            if !now.isEmpty {
                Section("Recording now") { ForEach(now) { row($0) } }
            }
            if !planned.isEmpty {
                Section {
                    ForEach(planned) { row($0) }
                } header: {
                    Text("Planned")
                } footer: {
                    Text("The Player records while it's open or playing. At each start time you get a reminder to open it.")
                }
            }
            if !saved.isEmpty {
                Section {
                    ForEach(saved) { row($0) }
                } header: {
                    Text("On this \(Device.word)")
                } footer: {
                    Text("\(Offline.sizeText(center.usedSpace)) used.")
                }
            }
            if !center.book.rules.isEmpty {
                Section {
                    ForEach(center.book.rules) { rule in
                        VStack(alignment: .leading, spacing: 2) {
                            Text(rule.title)
                            Text(rule.channelName).font(.caption).foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button("Stop", role: .destructive) { center.removeRule(rule.id) }
                        }
                    }
                } header: {
                    Text("Recorded every time")
                } footer: {
                    Text("Swipe a show to stop recording it.")
                }
            }
        }
        .overlay {
            if all.isEmpty && center.book.rules.isEmpty {
                ContentUnavailableView("No recordings", systemImage: "record.circle",
                                       description: Text("Record a channel from the player, or a programme from the TV guide."))
            }
        }
        .navigationTitle("Recordings")
        .fullScreenCover(item: $playing) { ch in PlayerScreen(channel: ch) }
        .confirmationDialog(deleting?.state == .scheduled ? "Cancel \(deleting?.title ?? "")?" : "Delete \(deleting?.title ?? "")?",
                            isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }), titleVisibility: .visible) {
            Button(deleting?.state == .scheduled ? "Cancel recording" : "Delete recording", role: .destructive) {
                if let d = deleting { d.state == .scheduled ? center.cancel(d.id) : center.delete(d.id) }
                deleting = nil
            }
        }
    }

    private func row(_ r: Recording) -> some View {
        Button {
            if r.state == .done, let ch = center.playable(r) { playing = ch }
        } label: {
            HStack(spacing: 12) {
                Logo(url: r.logo, name: r.channelName, wide: true)
                VStack(alignment: .leading, spacing: 3) {
                    Text(r.title).lineLimit(1).foregroundStyle(.primary)
                    Text(detail(r)).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    if !r.note.isEmpty {
                        Text(r.note).font(.caption).foregroundStyle(r.state == .failed ? .orange : .secondary).lineLimit(2)
                    }
                }
                Spacer(minLength: 0)
                switch r.state {
                case .recording:
                    Button { center.stop(r.id) } label: {
                        Image(systemName: "stop.circle.fill").font(.system(size: 26)).foregroundStyle(.red).frame(width: 34, height: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(.borderless)
                    .accessibilityLabel("Stop recording")
                case .done:
                    Image(systemName: "play.circle.fill").font(.system(size: 26)).frame(width: 34, height: 44).foregroundStyle(Theme.accent).accessibilityHidden(true)
                case .scheduled:
                    Image(systemName: "clock.circle").font(.system(size: 26)).frame(width: 34, height: 44).foregroundStyle(.secondary).accessibilityHidden(true)
                case .failed:
                    Image(systemName: "exclamationmark.circle").font(.system(size: 26)).frame(width: 34, height: 44).foregroundStyle(.orange).accessibilityHidden(true)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .contextMenu {
            if r.state == .done, let ch = center.playable(r), let file = URL(string: ch.url) {
                ShareLink(item: file) { Label("Share or save to Files", systemImage: "square.and.arrow.up") }
            }
            Button(role: .destructive) { deleting = r } label: { Label(r.state == .scheduled ? "Cancel" : "Delete", systemImage: "trash") }
        }
        .swipeActions {
            Button(r.state == .scheduled ? "Cancel" : "Delete", role: .destructive) { deleting = r }
        }
    }

    private func detail(_ r: Recording) -> String {
        let s = Date(timeIntervalSince1970: Double(r.progStart > 0 ? r.progStart : r.start) / 1000)
        let when = "\(s.formatted(.dateTime.weekday(.abbreviated).day().month())) \(s.formatted(date: .omitted, time: .shortened))"
        switch r.state {
        case .recording: return "\(r.channelName) · \(Offline.sizeText(r.size)) so far"
        case .done: return "\(r.channelName) · \(when) · \(Offline.sizeText(r.size))"
        default: return "\(r.channelName) · \(when)"
        }
    }
}

/// The player's Record menu for a live channel.
struct RecordMenu: View {
    let channel: Channel
    @Environment(Library.self) private var library
    @State private var center = RecordCenter.shared

    var body: some View {
        if let busy = center.busyNow(channel.id) {
            Button(role: .destructive) { center.stop(busy.id) } label: {
                Label("Stop recording", systemImage: "stop.circle")
            }
        } else {
            if let now = library.nowPlaying(channel) {
                Button { center.recordNow(library.current, channel, now, until: now.stop + 5 * 60_000) } label: {
                    Label("Record \(now.title) until it ends", systemImage: "record.circle")
                }
            }
            ForEach([30, 60, 120], id: \.self) { mins in
                Button { center.recordNow(library.current, channel, nil, until: nowMs() + Int64(mins) * 60_000) } label: {
                    Label(mins < 60 ? "Record for \(mins) minutes" : "Record for \(mins / 60) hour\(mins > 60 ? "s" : "")", systemImage: "timer")
                }
            }
        }
    }
}
