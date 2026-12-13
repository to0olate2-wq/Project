import PlayerCore
import SwiftUI

/// Profile colours, the same as on Android: the main profile has the first, others `(color + 1) % 6`.
enum ProfileTints {
    static let all: [Color] = [0xFF6A4D, 0x3DB8A8, 0x5B8DEF, 0xB07CE8, 0x7BC86C, 0xE86FA6].map {
        Color(red: Double(($0 >> 16) & 0xFF) / 255, green: Double(($0 >> 8) & 0xFF) / 255, blue: Double($0 & 0xFF) / 255)
    }

    static func of(_ profile: Profile?) -> Color {
        guard let p = profile else { return all[0] }
        return all[((p.color + 1) % all.count + all.count) % all.count]
    }
}

/// A round picture with the profile's first letter.
struct ProfileBadge: View {
    let name: String
    let tint: Color
    var size: CGFloat = 44

    var body: some View {
        Text(String(name.trimmingCharacters(in: .whitespaces).prefix(1)).uppercased())
            .font(.system(size: size * 0.42, weight: .semibold, design: .rounded))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(tint.gradient, in: Circle())
            .accessibilityHidden(true)
    }
}

/// The Kids profile's colour (Android's amber).
let KidsTint = Color(red: 0xF2 / 255, green: 0xC1 / 255, blue: 0x4E / 255)

/// The Kids profile's round picture: a smiling face on amber.
struct KidsBadge: View {
    var size: CGFloat = 44

    var body: some View {
        Image(systemName: "face.smiling")
            .font(.system(size: size * 0.5, weight: .semibold))
            .foregroundStyle(.black.opacity(0.75))
            .frame(width: size, height: size)
            .background(KidsTint.gradient, in: Circle())
            .accessibilityHidden(true)
    }
}

/// "Who's watching?": shown when the app opens with profiles or kids mode on, and from the profile button.
/// With kids mode on, the grown-ups' profiles need the PIN (or the Kids profile would be one tap from everything).
struct WhoView: View {
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    @State private var asking: PinAsk?

    private struct Choice: Identifiable {
        let id: String
        let name: String
        let tint: Color
        var kids: Bool { id == KIDS_PROFILE }
    }

    private var choices: [Choice] {
        let s = prefs.settings
        var out = [Choice(id: "", name: s.mainProfileName.isEmpty ? "Me" : s.mainProfileName, tint: ProfileTints.of(nil))]
        if s.profilesOn { out += s.profiles.map { Choice(id: $0.id, name: $0.name, tint: ProfileTints.of($0)) } }
        if s.kidsMode { out.append(Choice(id: KIDS_PROFILE, name: "Kids", tint: KidsTint)) }
        return out
    }

    private var needsPin: Bool { prefs.settings.kidsMode && !prefs.settings.pin.isEmpty }

    var body: some View {
        VStack(spacing: 32) {
            Spacer()
            Text("Who's watching?")
                .font(.system(.largeTitle, design: .serif, weight: .semibold))
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), spacing: 24)], spacing: 28) {
                ForEach(choices) { c in
                    let locked = needsPin && !c.kids
                    Button {
                        if locked {
                            asking = PinAsk(group: c.id)
                        } else {
                            pick(c.id)
                        }
                    } label: {
                        VStack(spacing: 10) {
                            Group {
                                if c.kids { KidsBadge(size: 88) } else { ProfileBadge(name: c.name, tint: c.tint, size: 88) }
                            }
                            .overlay(Circle().strokeBorder(.white.opacity(c.id == prefs.activeProfile ? 0.9 : 0), lineWidth: 3))
                            .overlay(alignment: .bottomTrailing) {
                                if locked {
                                    Image(systemName: "lock.fill").font(.caption.weight(.bold))
                                        .padding(6).background(.thinMaterial, in: Circle())
                                }
                            }
                            Text(c.name).font(.headline).foregroundStyle(.primary).lineLimit(1)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(locked ? "\(c.name), needs the PIN" : c.name)
                }
            }
            .padding(.horizontal, 32)
            Spacer()
            Spacer()
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color(.systemBackground))
        .sheet(item: $asking) { ask in
            let name = choices.first { $0.id == ask.group }?.name ?? ""
            PinEntry(title: "Enter the PIN", message: "\(name)'s profile needs a grown-up's PIN while kids mode is on.") {
                pick(ask.group)
            }
        }
    }

    private func pick(_ id: String) {
        prefs.choose(id)
        dismiss()
    }
}

/// Settings → Profiles: up to five more people, each with their own favourites and Continue watching.
struct ProfilesView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var naming: Naming?
    @State private var deleting: Profile?
    @State private var choosing = false

    private struct Naming: Identifiable {
        let id: String // "" = main, "+" = new
        var text: String
    }

    var body: some View {
        List {
            Section {
                Toggle("Profiles", isOn: Binding(get: { prefs.settings.profilesOn }, set: { on in
                    prefs.settings.profilesOn = on
                    if !on && !prefs.kidsActive { prefs.activeProfile = "" }
                }))
            } footer: {
                Text("Each person gets their own favourites, recent channels and Continue watching. The Player asks who's watching when it opens.")
            }
            if prefs.settings.profilesOn {
                Section("Who's watching") {
                    row(id: "", name: prefs.settings.mainProfileName, tint: ProfileTints.of(nil), note: "Main profile")
                    ForEach(prefs.settings.profiles) { p in
                        row(id: p.id, name: p.name, tint: ProfileTints.of(p), note: nil)
                            .swipeActions {
                                Button("Delete", role: .destructive) { deleting = p }
                            }
                    }
                    if prefs.settings.profiles.count < Profile.most {
                        Button {
                            naming = Naming(id: "+", text: "")
                        } label: {
                            Label("Add a profile", systemImage: "person.badge.plus")
                        }
                    }
                }
                Section {
                    Button("Switch profile") { choosing = true }
                } footer: {
                    Text("Watching now: \(prefs.activeName). Swipe a profile to delete it.")
                }
            }
        }
        .navigationTitle("Profiles")
        .alert(naming?.id == "+" ? "New profile" : "Rename", isPresented: Binding(get: { naming != nil }, set: { if !$0 { naming = nil } })) {
            TextField("Name", text: Binding(get: { naming?.text ?? "" }, set: { naming?.text = $0 }))
            Button("Save") { save() }
            Button("Cancel", role: .cancel) { naming = nil }
        }
        .confirmationDialog("Delete \(deleting?.name ?? "")?", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }), titleVisibility: .visible) {
            Button("Delete", role: .destructive) {
                if let p = deleting { delete(p) }
                deleting = nil
            }
        } message: {
            Text("Their favourites, recent channels and Continue watching go too.")
        }
        .fullScreenCover(isPresented: $choosing) { WhoView() }
    }

    private func row(id: String, name: String, tint: Color, note: String?) -> some View {
        Button {
            naming = Naming(id: id, text: name)
        } label: {
            HStack(spacing: 12) {
                ProfileBadge(name: name, tint: tint, size: 36)
                VStack(alignment: .leading, spacing: 2) {
                    Text(name).foregroundStyle(.primary)
                    if let note { Text(note).font(.caption).foregroundStyle(.secondary) }
                }
                Spacer()
                if id == prefs.activeProfile {
                    Image(systemName: "checkmark").foregroundStyle(Theme.accent)
                }
            }
        }
        .tint(.primary)
    }

    private func save() {
        guard let n = naming else { return }
        let name = n.text.trimmingCharacters(in: .whitespacesAndNewlines)
        naming = nil
        var s = prefs.settings
        switch n.id {
        case "+":
            guard s.profiles.count < Profile.most else { return }
            let id = "p" + UUID().uuidString.lowercased().prefix(8)
            s.profiles.append(Profile(id: id, name: name.isEmpty ? "Profile" : name, color: s.profiles.count % 6))
        case "":
            if !name.isEmpty { s.mainProfileName = name }
        default:
            if !name.isEmpty, let i = s.profiles.firstIndex(where: { $0.id == n.id }) { s.profiles[i].name = name }
        }
        prefs.settings = s
    }

    private func delete(_ p: Profile) {
        prefs.settings.profiles.removeAll { $0.id == p.id }
        if prefs.activeProfile == p.id { prefs.activeProfile = "" }
        library.forgetProfile(p.id)
    }
}
