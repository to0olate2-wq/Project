import PlayerCore
import SwiftUI

/// One channel's guide, as the iPhone's TV app shows a channel: the channel and what's on now at the top with Watch live,
/// the days to pick from, then that day's programmes (tap one to replay, record or read about it).
struct ScheduleView: View {
    let channel: Channel
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @State private var picked: Program?
    @State private var day = Calendar.current.startOfDay(for: .now)

    var body: some View {
        let progs = library.schedule(channel)
        let now = nowMs()
        let cal = Calendar.current
        let days = Dictionary(grouping: progs) { cal.startOfDay(for: date($0.start)) }
        let dayList = days.keys.sorted()
        ScrollViewReader { reader in
            List {
                Section { top(progs, now: now) }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 8, leading: 4, bottom: 8, trailing: 4))
                if !dayList.isEmpty {
                    Section {
                        ForEach(days[day] ?? [], id: \.start) { p in
                            row(p, now: now).id(p.start)
                        }
                    } header: {
                        dayPicker(dayList, reader: reader, progs: progs, now: now)
                            .textCase(nil)
                            .padding(.horizontal, -16)
                            .padding(.bottom, 4)
                    }
                }
            }
            .overlay {
                if progs.isEmpty {
                    ContentUnavailableView("No guide for this channel", systemImage: "list.bullet.rectangle",
                                           description: Text("The playlist's TV guide has nothing for \(channel.name)."))
                        .padding(.top, 160)
                }
            }
            .onAppear {
                if days[day] == nil, let near = dayList.first(where: { $0 >= day }) ?? dayList.last { day = near }
                if let cur = Epg.current(progs, now) {
                    DispatchQueue.main.async { reader.scrollTo(cur.start, anchor: .center) }
                }
            }
        }
        .navigationTitle("TV guide")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(item: $picked) { p in
            ProgramSheet(channel: channel, program: p, playing: $playing)
                .presentationDetents([.medium, .large])
        }
    }

    /// The channel, what's on now with how long is left, and Watch live.
    @ViewBuilder private func top(_ progs: [Program], now: Int64) -> some View {
        let cur = Epg.current(progs, now)
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 14) {
                Logo(url: channel.logo, name: channel.name)
                VStack(alignment: .leading, spacing: 3) {
                    Text(channel.name).brandHeading(.title2).lineLimit(2)
                    Text(channel.group).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            if let cur {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        Text("NOW")
                            .font(.caption2.weight(.heavy))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 6).padding(.vertical, 2)
                            .background(Theme.accent, in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                        Text(cur.title).font(.headline).lineLimit(1)
                    }
                    ProgressView(value: Double(now - cur.start), total: Double(max(cur.stop - cur.start, 1)))
                        .tint(Theme.accent)
                    HStack {
                        Text("\(time(cur.start)) – \(time(cur.stop))")
                        Spacer()
                        Text(left(cur, now: now))
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .monospacedDigit()
                }
            }
            Button {
                playing = channel
            } label: {
                Label("Watch Live", systemImage: "play.fill").font(.headline).frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            if channel.hasCatchup {
                Label("You can replay the last \(channel.catchupDays) days. Tap a programme.", systemImage: "clock.arrow.circlepath")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
    }

    /// The days the guide covers, as round buttons in a row.
    private func dayPicker(_ list: [Date], reader: ScrollViewProxy, progs: [Program], now: Int64) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(list, id: \.self) { d in
                    let on = d == day
                    Button {
                        withAnimation(.snappy) { day = d }
                        if Calendar.current.isDateInToday(d), let cur = Epg.current(progs, now) {
                            DispatchQueue.main.async { reader.scrollTo(cur.start, anchor: .center) }
                        }
                    } label: {
                        Text(shortDay(d))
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
            .padding(.horizontal, 16)
        }
    }

    /// Wide enough for the hour at the iPhone's text size.
    @ScaledMetric(relativeTo: .subheadline) private var clockWidth: CGFloat = 72

    @ViewBuilder private func row(_ p: Program, now: Int64) -> some View {
        let isNow = p.start <= now && now < p.stop
        let past = p.stop <= now
        let canReplay = library.replay(channel, p) != nil
        Button { picked = p } label: {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text(time(p.start)).monospacedDigit()
                    .font(.subheadline.weight(isNow ? .semibold : .regular))
                    .foregroundStyle(isNow ? Theme.accent : .secondary)
                    .lineLimit(1).minimumScaleFactor(0.75)
                    .frame(width: clockWidth, alignment: .leading)
                VStack(alignment: .leading, spacing: 4) {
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
                    Image(systemName: past ? "gobackward" : "play.circle")
                        .foregroundStyle(Theme.accent)
                        .accessibilityLabel(past ? "Replay" : "Watch from the start")
                }
            }
            .foregroundStyle(past && !canReplay ? .secondary : .primary)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .listRowBackground(isNow ? Theme.accent.opacity(0.12) : nil)
    }

    private func date(_ ms: Int64) -> Date { Date(timeIntervalSince1970: Double(ms) / 1000) }
    private func time(_ ms: Int64) -> String { date(ms).formatted(date: .omitted, time: .shortened) }

    private func left(_ p: Program, now: Int64) -> String {
        let min = max(Int((p.stop - now) / 60_000), 1)
        return min < 60 ? "\(min) min left" : "\(min / 60) h \(min % 60) min left"
    }

    private func shortDay(_ d: Date) -> String {
        let cal = Calendar.current
        if cal.isDateInToday(d) { return "Today" }
        if cal.isDateInYesterday(d) { return "Yesterday" }
        if cal.isDateInTomorrow(d) { return "Tomorrow" }
        return d.formatted(.dateTime.weekday(.abbreviated).day())
    }
}

/// A programme's details, with Watch live or Replay.
struct ProgramSheet: View {
    let channel: Channel
    let program: Program
    @Binding var playing: Channel?
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var reminded = false
    /// The same film in your playlist: from its start, whenever you like.
    @State private var film: Channel?
    @State private var noNotifications = false

    var body: some View {
        let now = nowMs()
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(program.title).brandHeading(.title3)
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
                    }
                    if let film {
                        Button { play(DownloadCenter.shared.playable(film)) } label: {
                            Label("Play it from your films", systemImage: "film")
                        }
                    }
                    if library.replay(channel, program) == nil, program.stop <= now {
                        Text(channel.hasCatchup ? "This is older than the channel's replay keeps." : "This channel has no replay.")
                            .foregroundStyle(.secondary)
                    }
                }
                if program.start > now + 60_000 {
                    Section {
                        Button {
                            Task {
                                if reminded {
                                    ProgramReminders.cancel(channel, program)
                                    reminded = false
                                } else {
                                    reminded = await ProgramReminders.set(channel, program)
                                    if !reminded { noNotifications = true }
                                }
                            }
                        } label: {
                            Label(reminded ? "Remove Reminder" : "Remind Me", systemImage: reminded ? "bell.slash" : "bell")
                        }
                    } footer: {
                        if reminded { Text("You'll get a notification when it starts. Touch it to watch.") }
                    }
                }
                if RecordCenter.canRecord(channel) { recordSection(now) }
            }
            .task { film = await library.film(called: program.title) }
            .task { reminded = await ProgramReminders.pending().contains(ProgramReminders.id(channel, program)) }
            .alert("Notifications are off", isPresented: $noNotifications) {
                Button("OK") {}
            } message: {
                Text("Turn on notifications for The Player in the \(Device.word)'s Settings to get reminders.")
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
                    Label("Save to this \(Device.word)", systemImage: "arrow.down.circle")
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
