import PlayerCore
import SwiftUI

/// One channel's guide: what's on now, what's next, and what was on (to replay where the provider keeps it).
struct ScheduleView: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var picked: Program?

    var body: some View {
        let progs = library.schedule(channel)
        let now = nowMs()
        let days = Dictionary(grouping: progs) { Calendar.current.startOfDay(for: date($0.start)) }
        ScrollViewReader { reader in
            List {
                Section {
                    Button { playing = channel } label: {
                        Label("Watch live", systemImage: "play.fill").font(.headline)
                    }
                    if channel.hasCatchup {
                        Label("Replay of the last \(channel.catchupDays) days", systemImage: "clock.arrow.circlepath")
                            .foregroundStyle(.secondary)
                    }
                }
                ForEach(days.keys.sorted(), id: \.self) { day in
                    Section(dayTitle(day)) {
                        ForEach(days[day] ?? [], id: \.start) { p in
                            row(p, now: now).id(p.start)
                        }
                    }
                }
            }
            .overlay {
                if progs.isEmpty {
                    ContentUnavailableView("No guide for this channel", systemImage: "list.bullet.rectangle",
                                           description: Text("The playlist's TV guide has nothing for \(channel.name)."))
                }
            }
            .onAppear {
                if let cur = Epg.current(progs, now) { reader.scrollTo(cur.start, anchor: .center) }
            }
        }
        .navigationTitle(channel.name)
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $picked) { p in
            ProgramSheet(channel: channel, program: p, playing: $playing)
                .presentationDetents([.medium, .large])
        }
    }

    @ViewBuilder private func row(_ p: Program, now: Int64) -> some View {
        let isNow = p.start <= now && now < p.stop
        let past = p.stop <= now
        let canReplay = library.replay(channel, p) != nil
        Button { picked = p } label: {
            HStack(alignment: .top, spacing: 12) {
                Text(time(p.start)).monospacedDigit().foregroundStyle(isNow ? Theme.accent : .secondary)
                    .lineLimit(1).minimumScaleFactor(0.75)
                    .frame(width: 76, alignment: .leading)
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(p.title).fontWeight(isNow ? .semibold : .regular).lineLimit(2)
                        if !p.tag.isEmpty {
                            Text(p.tag).font(.caption2.bold()).padding(.horizontal, 5).padding(.vertical, 1)
                                .background(.quaternary, in: Capsule())
                        }
                    }
                    if isNow {
                        ProgressView(value: Double(now - p.start), total: Double(max(p.stop - p.start, 1)))
                            .tint(Theme.accent)
                    }
                }
                Spacer(minLength: 0)
                if canReplay {
                    Image(systemName: "play.circle").foregroundStyle(Theme.accent).accessibilityLabel("Replay")
                }
            }
            .foregroundStyle(past && !canReplay ? .secondary : .primary)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func date(_ ms: Int64) -> Date { Date(timeIntervalSince1970: Double(ms) / 1000) }
    private func time(_ ms: Int64) -> String { date(ms).formatted(date: .omitted, time: .shortened) }

    private func dayTitle(_ d: Date) -> String {
        let cal = Calendar.current
        if cal.isDateInToday(d) { return "Today" }
        if cal.isDateInYesterday(d) { return "Yesterday" }
        if cal.isDateInTomorrow(d) { return "Tomorrow" }
        return d.formatted(.dateTime.weekday(.wide).day().month(.wide))
    }
}

extension Program: Identifiable {
    public var id: Int64 { start }
}

/// A programme's details, with Watch live or Replay.
struct ProgramSheet: View {
    let channel: Channel
    let program: Program
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let now = nowMs()
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(program.title).font(.title3.bold())
                        Text(when).foregroundStyle(.secondary)
                        if !program.tag.isEmpty { Text(program.tag).font(.subheadline).foregroundStyle(Theme.accent) }
                    }
                    if !program.desc.isEmpty { Text(program.desc) }
                }
                Section {
                    if program.start <= now && now < program.stop {
                        Button { play(channel) } label: { Label("Watch live", systemImage: "play.fill") }
                    }
                    if let r = library.replay(channel, program) {
                        Button { play(r) } label: {
                            Label(program.stop <= now ? "Replay" : "Watch from the start", systemImage: "gobackward")
                        }
                    } else if program.stop <= now {
                        Text(channel.hasCatchup ? "This is older than the channel's replay keeps." : "This channel has no replay.")
                            .foregroundStyle(.secondary)
                    }
                }
                if RecordCenter.canRecord(channel) { recordSection(now) }
            }
            .navigationTitle(channel.name)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
    }

    @ViewBuilder private func recordSection(_ now: Int64) -> some View {
        let center = RecordCenter.shared
        Section {
            if program.stop > now {
                if let r = center.planned(channel.id, program) {
                    Button(role: .destructive) { r.state == .recording ? center.stop(r.id) : center.cancel(r.id) } label: {
                        Label(r.state == .recording ? "Stop recording" : "Don't record", systemImage: "record.circle")
                    }
                } else {
                    Button { center.schedule(library.current, channel, program) } label: {
                        Label("Record", systemImage: "record.circle")
                    }
                }
                if let rule = center.ruleFor(channel.id, program.title) {
                    Button(role: .destructive) { center.removeRule(rule.id) } label: {
                        Label("Stop recording every time", systemImage: "repeat")
                    }
                } else {
                    Button {
                        let g = library
                        center.addRule(library.current, channel, program, programsOf: { g.scheduleFor(key: $0) })
                    } label: {
                        Label("Record every time it's on", systemImage: "repeat")
                    }
                }
            } else if let r = library.replay(channel, program), center.planned(channel.id, program)?.replay != true {
                Button { center.saveReplay(library.current, channel, program, url: r.url) } label: {
                    Label("Save to this iPhone", systemImage: "arrow.down.circle")
                }
            }
        } footer: {
            if program.stop > now {
                Text("Recordings are made while The Player is open or playing. You get a reminder when it starts.")
            }
        }
    }

    private var when: String {
        let s = Date(timeIntervalSince1970: Double(program.start) / 1000)
        let e = Date(timeIntervalSince1970: Double(program.stop) / 1000)
        return "\(s.formatted(.dateTime.weekday(.abbreviated).day().month())) · \(s.formatted(date: .omitted, time: .shortened)) to \(e.formatted(date: .omitted, time: .shortened))"
    }

    private func play(_ ch: Channel) {
        dismiss()
        // Opens once the sheet has gone.
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) { playing = ch }
    }
}
