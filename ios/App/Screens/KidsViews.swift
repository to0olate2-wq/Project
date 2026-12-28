import PlayerCore
import SwiftUI

/// Settings in the Kids profile: a grown-up's PIN opens it for this visit.
struct KidsLockView: View {
    @Environment(Prefs.self) private var prefs
    @State private var asking = false
    @State private var choosing = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                Spacer()
                KidsBadge(size: 72)
                Text("Kids mode is on")
                    .font(.title.bold())
                Text("A grown-up's PIN opens Settings.")
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                Button("Enter the PIN") { asking = true }
                    .buttonStyle(.borderedProminent)
                    .padding(.top, 8)
                Button("Switch profile") { choosing = true }
                    .buttonStyle(.bordered)
                Spacer()
                Spacer()
            }
            .padding(32)
            .frame(maxWidth: .infinity)
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { prefs.settingsOpen = false } }
            }
            .sheet(isPresented: $asking) {
                PinEntry(title: "Enter the PIN", message: "Settings open with a grown-up's PIN.") {
                    prefs.kidsSettingsOpen = true
                }
            }
            .fullScreenCover(isPresented: $choosing) { WhoView() }
        }
    }
}

/// Kids screen time is up, or it's bedtime: a friendly page over the lists (playing stays off).
/// OK closes it; a grown-up's PIN adds time or lifts bedtime for tonight.
struct KidsTimePage: View {
    @Environment(Prefs.self) private var prefs
    @State private var asking = false
    @State private var choosing = false
    private var clock: KidsClock { .shared }

    private var bedtime: Bool { clock.blocked == .bedtime }

    private var watchedText: String {
        let minutes = max(prefs.settings.kidsDailyMinutes, Int(clock.usedMs() / 60_000))
        return KidsTime.duration(minutes)
    }

    var body: some View {
        VStack(spacing: 14) {
            Spacer()
            Image(systemName: bedtime ? "moon.stars.fill" : "sun.max.fill")
                .font(.system(size: 36))
                .foregroundStyle(KidsTint)
                .frame(width: 84, height: 84)
                .background(Color.blue.opacity(0.2), in: Circle())
            Text(bedtime ? "It's bedtime" : "That's all for today")
                .brandHeading(.largeTitle)
                .multilineTextAlignment(.center)
            Text(bedtime
                 ? "Sleep well! Watching starts again at \(clockText(prefs.settings.kidsWakeUp))."
                 : "You've watched \(watchedText) today. See you tomorrow!")
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
            VStack(spacing: 12) {
                Button { clock.dismiss() } label: { Text("OK").fontWeight(.semibold).frame(maxWidth: .infinity) }
                    .buttonStyle(.borderedProminent)
                Button { asking = true } label: { Text(bedtime ? "Grown-up: allow tonight" : "Grown-up: more time").frame(maxWidth: .infinity) }
                    .buttonStyle(.bordered)
            }
            .controlSize(.large)
            .frame(maxWidth: 300)
            .padding(.top, 12)
            Spacer()
            Spacer()
        }
        .padding(32)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(.systemBackground))
        .sheet(isPresented: $asking) {
            PinEntry(title: "Enter the PIN", message: bedtime ? "Allow watching tonight." : "Give more time today.") {
                if bedtime {
                    clock.liftBedtime(prefs.settings)
                } else {
                    // The choice comes up once the PIN sheet has gone.
                    Task { @MainActor in
                        try? await Task.sleep(nanoseconds: 450_000_000)
                        choosing = true
                    }
                }
            }
        }
        .confirmationDialog("More time today", isPresented: $choosing, titleVisibility: .visible) {
            Button("15 more minutes") { clock.addTime(15) }
            Button("30 more minutes") { clock.addTime(30) }
            Button("1 more hour") { clock.addTime(60) }
            Button("No limit today") { clock.unlimitedToday() }
            Button("Cancel", role: .cancel) {}
        }
    }
}

/// A time of day ("20:00" or "8:00 PM", as the iPhone shows times) from minutes after midnight.
func clockText(_ minute: Int) -> String {
    var c = DateComponents()
    c.hour = minute / 60
    c.minute = minute % 60
    let date = Calendar.current.date(from: c) ?? Date()
    return date.formatted(date: .omitted, time: .shortened)
}

/// Settings → Kids mode: the Kids profile, its groups, and how long and until when it may watch.
struct KidsSettingsView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var settingPin = false
    @State private var used = 0

    private var kidsHere: [String] { prefs.settings.kidsGroups[library.currentId ?? ""] ?? [] }

    var body: some View {
        List {
            Section {
                Toggle("Kids mode", isOn: Binding(get: { prefs.settings.kidsMode }, set: { on in
                    if on {
                        if kidsHere.isEmpty { library.setKidsGroups(library.kidsSuggestions(), true) }
                        if prefs.settings.pin.isEmpty {
                            settingPin = true
                        } else {
                            prefs.setKidsMode(true)
                        }
                    } else {
                        prefs.setKidsMode(false)
                    }
                }))
            } footer: {
                Text(prefs.settings.kidsMode
                     ? "\"Who's watching?\" offers a Kids profile when The Player opens. It shows only the groups you choose. Settings and the grown-ups' profiles need the PIN."
                     : "Adds a Kids profile you can pick when The Player opens. It needs a PIN, so children can't leave it.")
            }
            if prefs.settings.kidsMode {
                Section {
                    NavigationLink {
                        KidsGroupsView()
                    } label: {
                        HStack {
                            Text("Groups for kids")
                            Spacer()
                            Text(kidsHere.isEmpty ? "None yet" : "\(kidsHere.count)").foregroundStyle(.secondary)
                        }
                    }
                } footer: {
                    if let p = library.current {
                        Text(kidsHere.isEmpty ? "With no groups chosen in \(p.name), the Kids profile shows nothing." : "In \(p.name). Each playlist has its own.")
                    }
                }
                Section {
                    Picker("Watching time a day", selection: Binding(get: { prefs.settings.kidsDailyMinutes },
                                                                     set: { prefs.settings.kidsDailyMinutes = $0 })) {
                        Text("No limit").tag(0)
                        ForEach([30, 60, 90, 120, 180], id: \.self) { m in Text(KidsTime.duration(m)).tag(m) }
                    }
                    Picker("Bedtime", selection: Binding(get: { prefs.settings.kidsBedtime },
                                                         set: { prefs.settings.kidsBedtime = $0 })) {
                        Text("None").tag(-1)
                        ForEach([19, 20, 21, 22], id: \.self) { h in Text(clockText(h * 60)).tag(h * 60) }
                    }
                    if prefs.settings.kidsBedtime >= 0 {
                        Picker("Until", selection: Binding(get: { prefs.settings.kidsWakeUp },
                                                           set: { prefs.settings.kidsWakeUp = $0 })) {
                            ForEach([6, 7, 8], id: \.self) { h in Text(clockText(h * 60)).tag(h * 60) }
                        }
                    }
                    if used > 0 {
                        Button("Start today's time again") {
                            KidsClock.shared.resetToday()
                            used = 0
                        }
                    }
                } header: {
                    Text("Screen time")
                } footer: {
                    Text(timeNote)
                }
            }
        }
        .navigationTitle("Kids mode")
        .sheet(isPresented: $settingPin) {
            PinSetup { prefs.setKidsMode(true) }
        }
        .onAppear { used = Int(KidsClock.shared.usedMs() / 60_000) }
    }

    private var timeNote: String {
        var parts = ["Today: \(KidsTime.duration(used)) watched in the Kids profile."]
        if prefs.settings.kidsDailyMinutes > 0 { parts.append("When it's used up, playing stops until tomorrow.") }
        if prefs.settings.kidsBedtime >= 0 {
            parts.append("Nothing plays from \(clockText(prefs.settings.kidsBedtime)) until \(clockText(prefs.settings.kidsWakeUp)).")
        }
        parts.append("A film or programme that ends within 20 minutes finishes first. A grown-up's PIN can give more time.")
        return parts.joined(separator: " ")
    }
}

/// Choose the groups the Kids profile shows in the open playlist; ones that look made for children come first.
struct KidsGroupsView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var query = ""

    var body: some View {
        let parts: [(Kind, String)] = [(.live, "Live TV"), (.movie, "Films"), (.series, "Series")]
        let chosen = Set(prefs.settings.kidsGroups[library.currentId ?? ""] ?? [])
        List {
            ForEach(parts, id: \.0) { kind, title in
                let all = library.allGroups(kind)
                let found = query.isEmpty ? all : all.filter { $0.localizedCaseInsensitiveContains(query) }
                // Suggested ones first, then the rest in the playlist's order.
                let groups = found.filter(looksForKids) + found.filter { !looksForKids($0) }
                if !groups.isEmpty {
                    Section(title) {
                        ForEach(groups, id: \.self) { g in
                            Button {
                                library.setKidsGroups([g], !chosen.contains(g))
                            } label: {
                                HStack {
                                    Text(g).foregroundStyle(.primary)
                                    if looksForKids(g) {
                                        Text("Suggested").font(.caption2).foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    Image(systemName: chosen.contains(g) ? "checkmark.circle.fill" : "circle")
                                        .foregroundStyle(chosen.contains(g) ? Theme.accent : .secondary)
                                }
                            }
                            .accessibilityAddTraits(chosen.contains(g) ? .isSelected : [])
                        }
                    }
                }
            }
        }
        .searchable(text: $query, prompt: "Find a group")
        .navigationTitle("Groups for kids")
        .navigationBarTitleDisplayMode(.inline)
    }
}
