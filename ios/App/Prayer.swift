import PlayerCore
import SwiftUI
@preconcurrency import UserNotifications

/// Prayer times: worked out on the phone for the time zone's city, as on Android. On the iPhone the reminders are
/// notifications planned a week ahead, so they come even when the app is closed; with "pause", the player also
/// pauses at the time.
@MainActor
enum PrayerCenter {
    private static let table: [String: (Double, Double)] = {
        guard let url = Bundle.main.url(forResource: "zones", withExtension: "txt"),
              let text = try? String(contentsOf: url, encoding: .utf8) else { return [:] }
        return Place.table(text)
    }()

    static var place: Place { Place.of(TimeZone.current, table: table) }

    /// The five prayers of the day [date] falls on, here.
    static func prayers(on date: Date = Date()) -> [PrayerTimes.Prayer] {
        let s = Prefs.shared.settings
        let zone = TimeZone.current
        let p = place
        return PrayerTimes.forDay(date, zone: zone, lat: p.lat, lon: p.lon,
                                  method: PrayerTimes.methodFor(s.prayerMethod, zone: zone),
                                  hanafi: PrayerTimes.hanafiFor(s.prayerAsr, zone: zone))
    }

    /// When a prayer of [date]'s day comes, as a date.
    static func at(_ p: PrayerTimes.Prayer, on date: Date) -> Date {
        let start = Calendar.current.startOfDay(for: date)
        return Calendar.current.date(bySettingHour: p.minute / 60, minute: p.minute % 60, second: 0, of: start) ?? start
    }

    /// The next prayer after now.
    static func next(after now: Date = Date()) -> (PrayerTimes.Prayer, Date)? {
        for offset in 0...1 {
            let day = Calendar.current.date(byAdding: .day, value: offset, to: now) ?? now
            for p in prayers(on: day) {
                let when = at(p, on: day)
                if when > now { return (p, when) }
            }
        }
        return nil
    }

    static func label(_ minute: Int) -> String {
        let d = Calendar.current.date(bySettingHour: minute / 60, minute: minute % 60, second: 0, of: Date()) ?? Date()
        return d.formatted(date: .omitted, time: .shortened)
    }

    /// Plans the coming week's reminders (or takes them away when they are off).
    static func plan() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        let center = UNUserNotificationCenter.current()
        let mode = Prefs.shared.settings.prayerMode
        center.getPendingNotificationRequests { pending in
            let old = pending.map(\.identifier).filter { $0.hasPrefix("prayer-") }
            center.removePendingNotificationRequests(withIdentifiers: old)
            guard mode != "off" else { return }
            Task { @MainActor in add(center) }
        }
    }

    private static func add(_ center: UNUserNotificationCenter) {
        let now = Date()
        let city = place.guessed ? nil : place.city
        for offset in 0..<7 {
            let day = Calendar.current.date(byAdding: .day, value: offset, to: now) ?? now
            for p in prayers(on: day) {
                let when = at(p, on: day)
                guard when > now else { continue }
                let c = UNMutableNotificationContent()
                c.title = "\(p.name) · \(label(p.minute))"
                c.body = city.map { "Time for \(p.name) in \($0)." } ?? "Time for \(p.name)."
                c.sound = .default
                c.threadIdentifier = "prayer"
                let parts = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute], from: when)
                let trigger = UNCalendarNotificationTrigger(dateMatching: parts, repeats: false)
                center.add(UNNotificationRequest(identifier: "prayer-\(Int(when.timeIntervalSince1970))", content: c, trigger: trigger))
            }
        }
    }

    /// Turned on: asks once to show notifications, then plans them.
    static func turnedOn() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { _, _ in
            Task { @MainActor in plan() }
        }
    }
}

/// Settings → Prayer times.
struct PrayerSettingsView: View {
    @Environment(Prefs.self) private var prefs

    var body: some View {
        @Bindable var prefs = prefs
        let zone = TimeZone.current
        let place = PrayerCenter.place
        let auto = PrayerTimes.defaultMethod(zone: zone.identifier)
        List {
            Section {
                ForEach(PrayerCenter.prayers(), id: \.name) { p in
                    HStack {
                        Text(p.name)
                        Spacer()
                        Text(PrayerCenter.label(p.minute)).monospacedDigit().foregroundStyle(.secondary)
                    }
                }
            } header: {
                Text(place.guessed ? "Today" : "Today in \(place.city)")
            } footer: {
                Text(place.guessed
                     ? "Worked out from your \(Device.word)'s time zone, which has no city here, so the times are rough."
                     : "Worked out on your \(Device.word) for your time zone's city, with no internet. They can be a few minutes off your mosque's timetable.")
            }
            Section {
                Picker("Reminders", selection: $prefs.settings.prayerMode) {
                    Text("Off").tag("off")
                    Text("Remind me").tag("remind")
                    Text("Remind me and pause").tag("pause")
                }
                Picker("Method", selection: $prefs.settings.prayerMethod) {
                    Text("Automatic (\(auto.label))").tag("")
                    ForEach(PrayerTimes.methods) { m in Text(m.label).tag(m.key) }
                }
                Picker("Asr", selection: $prefs.settings.prayerAsr) {
                    Text(PrayerTimes.defaultHanafi(zone: zone.identifier) ? "Automatic (Hanafi)" : "Automatic (Standard)").tag("")
                    Text("Standard").tag("std")
                    Text("Hanafi").tag("hanafi")
                }
            } footer: {
                Text("Reminders come as notifications at each prayer, even when the app is closed. \"Remind me and pause\" also pauses what's playing.")
            }
            RamadanSettingsSection()
        }
        .navigationTitle("Prayer times")
        .navigationBarTitleDisplayMode(.inline)
        .onChange(of: prefs.settings.prayerMode) { old, new in
            if old == "off" && new != "off" { PrayerCenter.turnedOn() } else { PrayerCenter.plan() }
        }
        .onChange(of: prefs.settings.prayerMethod) { PrayerCenter.plan(); RamadanNow.plan() }
        .onChange(of: prefs.settings.prayerAsr) { PrayerCenter.plan(); RamadanNow.plan() }
    }
}
