import PlayerCore
import SwiftUI

/// "Wrong TV guide?" in the player: what the guides say is on now on channels with names like this one. The person sees
/// which is on the screen and picks it; the channel keeps that guide.
struct WrongGuideView: View {
    let channel: Channel
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var found: [GuideFix.Offer] = []
    @State private var looking = true

    var body: some View {
        let now = nowMs(), shown = library.nowPlaying(channel)
        NavigationStack {
            List {
                Section {
                    LabeledContent(shown?.title ?? "Nothing") { Text("Now in the guide") }
                } header: {
                    Text(channel.name)
                }
                Section {
                    ForEach(GuideFix.worth(found, shown: shown, now: now)) { o in
                        Button { library.pickGuide(channel, o); dismiss() } label: { row(o, now) }
                    }
                    if looking {
                        HStack(spacing: 10) { ProgressView(); Text("Looking in the TV guides…").foregroundStyle(.secondary) }
                    } else if GuideFix.worth(found, shown: shown, now: now).isEmpty {
                        Text("No other guide has a channel with a name like this one.").foregroundStyle(.secondary)
                    }
                } header: {
                    Text("Which one is on the screen?")
                } footer: {
                    Text("Your choice is kept for this channel.")
                }
                Section {
                    if library.pickedGuide(channel) != "" {
                        Button("None of them: show no guide") { library.pickGuide(channel, nil); dismiss() }
                    }
                    if library.pickedGuide(channel) != nil {
                        Button("Go back to the automatic one") { library.unpickGuide(channel); dismiss() }
                    }
                }
            }
            .navigationTitle("TV guide")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .presentationDetents([.medium, .large])
        .task {
            await library.findGuides(channel) { found = $0 }
            looking = false
        }
    }

    private func row(_ o: GuideFix.Offer, _ now: Int64) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            if let p = o.now(now) {
                Text(p.title).font(.headline).foregroundStyle(Color.primary).lineLimit(2)
                Text("\(clock(p.start)) – \(clock(p.stop))" + (o.next(now).map { " · then \($0.title)" } ?? ""))
                    .font(.subheadline).foregroundStyle(Color.secondary).lineLimit(1)
            }
            Text(o.guideId == GuideFix.provider ? "Your provider" : o.name).font(.caption).foregroundStyle(Color.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
    }

    private func clock(_ ms: Int64) -> String {
        Date(timeIntervalSince1970: Double(ms) / 1000).formatted(date: .omitted, time: .shortened)
    }
}
