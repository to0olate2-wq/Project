import PlayerCore
import SwiftUI
@preconcurrency import UserNotifications

/// Ramadan mode where the user is, as on Android: today's phase and its lines, the Suhoor reminders (notifications
/// planned ahead, so they come with the app closed) and the provider's Ramadan series.
@MainActor
enum RamadanNow {
    /// Now, or in the screenshots a moment in Ramadan ("-ramadanNow 2027-02-19T15:30").
    nonisolated static func now(_ real: Date = Date()) -> Date {
        #if DEBUG
        if let s = UserDefaults.standard.string(forKey: "ramadanNow") {
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.timeZone = .current
            f.dateFormat = "yyyy-MM-dd'T'HH:mm"
            if let d = f.date(from: s) { return d }
        }
        #endif
        return real
    }

    /// The day's prayers for a yyyymmdd day, here.
    static func prayers(_ ymd: Int) -> [PrayerTimes.Prayer] {
        PrayerCenter.prayers(on: Ramadan.noonOf(ymd, zone: .current))
    }

    /// The Ramadan on the Umm al-Qura calendar, without dates moved by hand.
    static func calendar(_ now: Date = now()) -> Ramadan.Span {
        Ramadan.current(now, moved: [:], zone: .current)
    }

    /// This year's Ramadan (dates moved in Settings included); nil when Ramadan mode is off.
    static func span(_ now: Date = now()) -> Ramadan.Span? {
        let s = Prefs.shared.settings
        guard s.ramadanMode != "off" else { return nil }
        return Ramadan.current(now, moved: s.ramadanDates, zone: .current)
    }

    /// Where today stands; nil outside Ramadan (and the days just before it) or when it's off.
    static func phase(_ now: Date = now()) -> (Ramadan.Span, Ramadan.Phase)? {
        guard let span = span(now), let p = Ramadan.phase(span, now: now, zone: .current, prayers: prayers) else { return nil }
        return (span, p)
    }

    static func clock(_ d: Date) -> String { d.formatted(date: .omitted, time: .shortened) }

    static func day(_ ymd: Int) -> String {
        Ramadan.noonOf(ymd, zone: .current).formatted(.dateTime.weekday(.wide).day().month(.wide))
    }

    /// The card's two lines.
    static func lines(_ phase: Ramadan.Phase, now: Date) -> (String, String) {
        switch phase {
        case let .fasting(day, iftar):
            ("Iftar in \(Ramadan.countdown(from: now, to: iftar))", "Ramadan · day \(day) · Maghrib at \(clock(iftar))")
        case let .night(day, imsak):
            ("Suhoor until \(clock(imsak))", "Ramadan · day \(day) begins · Imsak in \(Ramadan.countdown(from: now, to: imsak))")
        case let .soon(days, first):
            (days == 1 ? "Ramadan begins tomorrow" : "Ramadan begins in \(days) days", "Ramadan Kareem · the first fast is on \(day(first))")
        case .eid:
            ("Eid Mubarak", "Eid al-Fitr · Ramadan is over")
        }
    }

    /// The Ramadan series (or films) of the open playlist, newest first, and the group to open for all of them.
    static func titles(_ library: Library, _ span: Ramadan.Span) -> ([Channel], String?) {
        library.ramadanTitles("\(span)") {
            Ramadan.titles(series: library.items(.series), movies: library.items(.movie), span: span, excluded: [])
        }
    }

    // MARK: Suhoor reminders

    /// Plans this Ramadan's Suhoor reminders (or takes them away when they're off).
    static func plan() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        let center = UNUserNotificationCenter.current()
        center.getPendingNotificationRequests { pending in
            let old = pending.map(\.identifier).filter { $0.hasPrefix("suhoor-") }
            center.removePendingNotificationRequests(withIdentifiers: old)
            Task { @MainActor in add(center) }
        }
    }

    private static func add(_ center: UNUserNotificationCenter) {
        let minutes = Prefs.shared.settings.suhoorReminder
        guard minutes > 0, let span = span(Date()) else { return }
        // iOS keeps 64 waiting notifications per app; the prayer reminders take a week's worth (35), so the
        // coming 25 days here. Planned again each time the app opens.
        for t in Ramadan.suhoorTimes(span, now: Date(), zone: .current, minutesBefore: minutes, prayers: prayers).prefix(25) {
            let c = UNMutableNotificationContent()
            c.title = "Suhoor · Imsak at \(clock(t.imsak))"
            c.body = "Ramadan · day \(t.day). \(minutes == 60 ? "An hour" : "\(minutes) minutes") until Imsak."
            c.sound = .default
            c.threadIdentifier = "suhoor"
            let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: t.remind)
            let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
            center.add(UNNotificationRequest(identifier: "suhoor-\(Int(t.imsak.timeIntervalSince1970))", content: c, trigger: trigger))
        }
    }

    /// Turned on: asks once to show notifications, then plans them.
    static func turnedOn() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in
            Task { @MainActor in plan() }
        }
    }
}

/// Home during Ramadan: Iftar in…, Suhoor until…, the days before it, and Eid; kept up to date each minute.
struct RamadanCard: View {
    var body: some View {
        TimelineView(.everyMinute) { ctx in
            let now = RamadanNow.now(ctx.date)
            if let phase = RamadanNow.phase(now)?.1 {
                let text = RamadanNow.lines(phase, now: now)
                HStack(spacing: 14) {
                    Image(systemName: icon(phase))
                        .font(.title2)
                        .foregroundStyle(.orange)
                        .frame(width: 36)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(text.0).font(.headline).monospacedDigit()
                        Text(text.1).font(.subheadline).foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 4)
                .accessibilityElement(children: .combine)
            }
        }
    }

    private func icon(_ p: Ramadan.Phase) -> String {
        switch p {
        case .fasting: "sun.haze.fill"
        case .night: "moon.stars.fill"
        case .soon: "moon.fill"
        case .eid: "sparkles"
        }
    }
}

/// Settings → Prayer times: Ramadan mode, its dates (movable a day or two), and the Suhoor reminder.
struct RamadanSettingsSection: View {
    @Environment(Prefs.self) private var prefs

    var body: some View {
        @Bindable var prefs = prefs
        let calendar = RamadanNow.calendar()
        let span = Ramadan.withMoves(calendar, prefs.settings.ramadanDates)
        Section {
            Toggle("Ramadan mode", isOn: Binding(
                get: { prefs.settings.ramadanMode != "off" },
                set: { prefs.settings.ramadanMode = $0 ? "auto" : "off" }))
        } header: {
            Text("Ramadan")
        } footer: {
            Text("During Ramadan, Home counts down to Iftar and to Imsak (\(Ramadan.imsakMinutes) minutes before Fajr) and gathers your provider's Ramadan series.")
        }
        if prefs.settings.ramadanMode != "off" {
            let l = Ramadan.limits(calendar: calendar, now: span)
            Section {
                stepper("First day", RamadanNow.day(span.first),
                        back: span.first > l.firstMin ? { move(calendar, Ramadan.plusDays(span.first, -1), span.last) } : nil,
                        forward: span.first < l.firstMax ? { move(calendar, Ramadan.plusDays(span.first, 1), span.last) } : nil)
                stepper("Last day", RamadanNow.day(span.last) + " · Eid the day after",
                        back: span.last > l.lastMin ? { move(calendar, span.first, Ramadan.plusDays(span.last, -1)) } : nil,
                        forward: span.last < l.lastMax ? { move(calendar, span.first, Ramadan.plusDays(span.last, 1)) } : nil)
                if span.moved {
                    Button("Back to the calendar's dates") { move(calendar, calendar.first, calendar.last) }
                }
                Picker("Suhoor reminder", selection: $prefs.settings.suhoorReminder) {
                    Text("Off").tag(0)
                    Text("30 min before Imsak").tag(30)
                    Text("1 h before Imsak").tag(60)
                }
            } header: {
                Text("Ramadan \(span.hijriYear) · \(span.days) days · \(span.moved ? "moved by hand" : "Umm al-Qura calendar")")
            } footer: {
                Text("If the moon was sighted a day apart from the calendar where you are, move the first or last day here. The Suhoor reminder comes as a notification, even when the app is closed.")
            }
            .onChange(of: prefs.settings.suhoorReminder) { old, new in
                if old == 0 && new > 0 { RamadanNow.turnedOn() } else { RamadanNow.plan() }
            }
        }
    }

    private func move(_ calendar: Ramadan.Span, _ first: Int, _ last: Int) {
        prefs.settings.ramadanDates = Ramadan.move(prefs.settings.ramadanDates, calendar: calendar, first: first, last: last)
        RamadanNow.plan()
    }

    private func stepper(_ title: String, _ value: String, back: (() -> Void)?, forward: (() -> Void)?) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                Text(value).font(.subheadline).foregroundStyle(.secondary)
            }
            Spacer()
            Button { back?() } label: { Image(systemName: "chevron.left") }
                .buttonStyle(.bordered)
                .disabled(back == nil)
                .accessibilityLabel("A day earlier")
            Button { forward?() } label: { Image(systemName: "chevron.right") }
                .buttonStyle(.bordered)
                .disabled(forward == nil)
                .accessibilityLabel("A day later")
        }
    }
}
