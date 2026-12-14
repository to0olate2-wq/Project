import PlayerCore
import PhotosUI
import SwiftUI
import UIKit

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

/// A profile's round picture: one of the cartoon characters (Avatars), the same as on Android.
struct ProfileBadge: View {
    let avatar: String
    var size: CGFloat = 44

    var body: some View {
        picture
            .resizable()
            .scaledToFill()
            .frame(width: size, height: size)
            .clipShape(Circle())
            .accessibilityHidden(true)
    }

    private var picture: Image {
        if let url = Avatars.photoFile(avatar), let ui = ProfilePhotos.image(url) { return Image(uiImage: ui) }
        return Image("avatar_" + (Avatars.keys.contains(avatar) ? avatar : Avatars.keys[0]))
    }
}

/// Profile photos picked from the iPhone's photos: small square copies in the app's own folder (they don't go
/// into backups or to other devices, which show the profile's cartoon instead).
enum ProfilePhotos {
    static let dir: URL = {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let d = base.appendingPathComponent("avatars", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()

    private static let cache = NSCache<NSURL, UIImage>()

    @MainActor static func image(_ url: URL) -> UIImage? {
        if let hit = cache.object(forKey: url as NSURL) { return hit }
        guard let img = UIImage(contentsOfFile: url.path) else { return nil }
        cache.setObject(img, forKey: url as NSURL)
        return img
    }

    /// Saves the middle square of a photo, 320 points across, and gives its key ("photo:<file>").
    static func save(_ data: Data) -> String? {
        guard let img = UIImage(data: data) else { return nil }
        let side = min(img.size.width, img.size.height)
        guard side > 0 else { return nil }
        let out = CGSize(width: 320, height: 320)
        let scale = out.width / side
        let drawn = CGSize(width: img.size.width * scale, height: img.size.height * scale)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let square = UIGraphicsImageRenderer(size: out, format: format).image { _ in
            img.draw(in: CGRect(x: (out.width - drawn.width) / 2, y: (out.height - drawn.height) / 2,
                                width: drawn.width, height: drawn.height))
        }
        guard let jpg = square.jpegData(compressionQuality: 0.85) else { return nil }
        let name = UUID().uuidString.lowercased() + ".jpg"
        do {
            try jpg.write(to: dir.appendingPathComponent(name), options: .atomic)
        } catch {
            return nil
        }
        return Avatars.photo + name
    }

    /// Deletes a photo no profile uses any more.
    static func forget(_ key: String, unlessIn s: AppSettings) {
        guard let url = Avatars.photoFile(key) else { return }
        let inUse = [s.mainAvatar, s.kidsAvatar] + s.profiles.map(\.avatar)
        if !inUse.contains(key) { try? FileManager.default.removeItem(at: url) }
    }
}

/// The Kids profile's colour (Android's amber).
let KidsTint = Color(red: 0xF2 / 255, green: 0xC1 / 255, blue: 0x4E / 255)

/// The Kids profile's round picture (the octopus unless another was picked).
struct KidsBadge: View {
    @Environment(Prefs.self) private var prefs
    var size: CGFloat = 44

    var body: some View {
        ProfileBadge(avatar: Avatars.all(prefs.settings)[KIDS_PROFILE] ?? Avatars.kidsDefault, size: size)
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
        let avatar: String
        var kids: Bool { id == KIDS_PROFILE }
    }

    private var choices: [Choice] {
        let s = prefs.settings
        let pics = Avatars.all(s)
        func pic(_ id: String) -> String { pics[id] ?? Avatars.of(id) }
        var out = [Choice(id: "", name: s.mainProfileName.isEmpty ? "Me" : s.mainProfileName, avatar: pic(""))]
        if s.profilesOn { out += s.profiles.map { Choice(id: $0.id, name: $0.name, avatar: pic($0.id)) } }
        if s.kidsMode { out.append(Choice(id: KIDS_PROFILE, name: "Kids", avatar: pic(KIDS_PROFILE))) }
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
                                ProfileBadge(avatar: c.avatar, size: 88)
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
    @State private var editing: Editing?
    @State private var deleting: Profile?
    @State private var choosing = false

    private struct Naming: Identifiable {
        let id: String // "" = main, "+" = new
        var text: String
    }

    /// A profile whose name and picture are being changed ("" = main, KIDS_PROFILE = Kids).
    private struct Editing: Identifiable { let id: String }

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
                    row(id: "", name: prefs.settings.mainProfileName, note: "Main profile")
                    ForEach(prefs.settings.profiles) { p in
                        row(id: p.id, name: p.name, note: nil)
                            .swipeActions {
                                Button("Delete", role: .destructive) { deleting = p }
                            }
                    }
                    if prefs.settings.kidsMode {
                        row(id: KIDS_PROFILE, name: "Kids", note: "Kids mode")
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
                    Text("Watching now: \(prefs.activeName). Tap a profile to rename it or pick its picture; swipe it to delete it.")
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
        .sheet(item: $editing) { e in ProfileEditor(id: e.id) }
        #if DEBUG
        .task {
            if UserDefaults.standard.bool(forKey: "pickAvatar") {
                try? await Task.sleep(for: .milliseconds(600))
                editing = Editing(id: prefs.settings.profiles.first?.id ?? "")
            }
        }
        #endif
    }

    private func row(id: String, name: String, note: String?) -> some View {
        Button {
            editing = Editing(id: id)
        } label: {
            HStack(spacing: 12) {
                ProfileBadge(avatar: Avatars.all(prefs.settings)[id] ?? Avatars.of(id), size: 36)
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
            s.profiles.append(Profile(id: id, name: name.isEmpty ? "Profile" : name, color: s.profiles.count % 6,
                                      avatar: Avatars.random(taken: Array(Avatars.all(s).values))))
        case "":
            if !name.isEmpty { s.mainProfileName = name }
        default:
            if !name.isEmpty, let i = s.profiles.firstIndex(where: { $0.id == n.id }) { s.profiles[i].name = name }
        }
        prefs.settings = s
    }

    private func delete(_ p: Profile) {
        prefs.settings.profiles.removeAll { $0.id == p.id }
        ProfilePhotos.forget(p.avatar, unlessIn: prefs.settings)
        if prefs.activeProfile == p.id { prefs.activeProfile = "" }
        library.forgetProfile(p.id)
    }
}

/// A profile's name and picture. The Kids profile keeps its name; its picture can change.
struct ProfileEditor: View {
    @Environment(Prefs.self) private var prefs
    @Environment(\.dismiss) private var dismiss
    let id: String
    @State private var name = ""
    @State private var photoItem: PhotosPickerItem?

    private var kids: Bool { id == KIDS_PROFILE }

    var body: some View {
        let pics = Avatars.all(prefs.settings)
        let current = pics[id] ?? Avatars.of(id)
        NavigationStack {
            ScrollView {
                VStack(spacing: 24) {
                    ProfileBadge(avatar: current, size: 110)
                        .padding(.top, 8)
                    if !kids {
                        TextField("Name", text: $name)
                            .textFieldStyle(.roundedBorder)
                            .multilineTextAlignment(.center)
                            .font(.title3.weight(.semibold))
                            .submitLabel(.done)
                            .onSubmit(saveName)
                            .padding(.horizontal, 40)
                    }
                    PhotosPicker(selection: $photoItem, matching: .images) {
                        Label("Use a photo", systemImage: "photo.on.rectangle")
                    }
                    .buttonStyle(.bordered)
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 64), spacing: 14)], spacing: 14) {
                        ForEach(Avatars.keys, id: \.self) { key in
                            let others = pics.contains { $0.key != id && $0.value == key }
                            Button {
                                pick(key)
                            } label: {
                                ProfileBadge(avatar: key, size: 64)
                                    .overlay(Circle().strokeBorder(Theme.accent, lineWidth: key == current ? 3 : 0))
                                    .opacity(others && key != current ? 0.45 : 1)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(key.capitalized + (others ? ", another profile has it" : ""))
                            .accessibilityAddTraits(key == current ? .isSelected : [])
                        }
                    }
                    .padding(.horizontal)
                    Text("Faded pictures belong to another profile; you can still pick one. A photo stays on this iPhone; other devices show a cartoon.")
                        .font(.footnote).foregroundStyle(.secondary)
                        .multilineTextAlignment(.center).padding(.horizontal)
                }
                .padding(.bottom, 24)
            }
            .navigationTitle(kids ? "Kids" : "Profile")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { saveName(); dismiss() }
                }
            }
        }
        .onAppear { name = currentName }
        .onChange(of: photoItem) { _, item in
            guard let item else { return }
            Task {
                if let data = try? await item.loadTransferable(type: Data.self), let key = ProfilePhotos.save(data) {
                    pick(key)
                }
                photoItem = nil
            }
        }
    }

    private var currentName: String {
        if id.isEmpty { return prefs.settings.mainProfileName }
        return prefs.settings.profiles.first { $0.id == id }?.name ?? ""
    }

    private func saveName() {
        let n = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !kids, !n.isEmpty, n != currentName else { return }
        if id.isEmpty {
            prefs.settings.mainProfileName = n
        } else if let i = prefs.settings.profiles.firstIndex(where: { $0.id == id }) {
            prefs.settings.profiles[i].name = n
        }
    }

    private func pick(_ key: String) {
        let old = Avatars.all(prefs.settings)[id] ?? ""
        defer { if old != key { ProfilePhotos.forget(old, unlessIn: prefs.settings) } }
        if id.isEmpty {
            prefs.settings.mainAvatar = key
        } else if kids {
            prefs.settings.kidsAvatar = key
        } else if let i = prefs.settings.profiles.firstIndex(where: { $0.id == id }) {
            prefs.settings.profiles[i].avatar = key
        }
    }
}
