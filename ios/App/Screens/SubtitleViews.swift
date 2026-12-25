import PlayerCore
import SwiftUI

/// Subtitles found online for what is playing, drawn by the app over either player.
@Observable
@MainActor
final class SubtitleState {
    private(set) var cues: [Cue] = []
    /// What they are, for the menu ("Arabic · Dark.S01E02.WEB").
    private(set) var label = ""
    /// Later (+) or earlier (−), in ms, when they don't match the speech.
    var delayMs: Int64 = 0

    var on: Bool { !cues.isEmpty }

    func use(_ text: String, label: String) {
        cues = SubtitleFile.parse(text)
        self.label = label
        delayMs = 0
    }

    func off() {
        cues = []
        label = ""
        delayMs = 0
    }
}

/// The subtitle lines, in the look picked in Settings.
struct SubtitleOverlay: View {
    let subs: SubtitleState
    private var prefs: AppSettings { Prefs.shared.settings }

    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.2)) { _ in
            let text = PlayState.position().flatMap { SubtitleFile.text(subs.cues, at: $0 - subs.delayMs) }
            VStack {
                Spacer()
                if let text {
                    line(text)
                }
            }
            .padding(.horizontal, 24)
            .padding(.bottom, 64)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private func line(_ text: String) -> some View {
        let size: CGFloat = [16, 20, 25, 31][min(max(prefs.subSize, 0), 3)]
        let colour: Color = prefs.subColor == "yellow" ? Color(red: 1, green: 0.9, blue: 0.25) : .white
        let box = prefs.subEdge == "box"
        return Text(text)
            .font(.system(size: size, weight: .semibold))
            .multilineTextAlignment(.center)
            .foregroundStyle(colour)
            .shadow(color: box ? .clear : .black, radius: 0, x: 1, y: 1)
            .shadow(color: box ? .clear : .black, radius: 2)
            .padding(.horizontal, box ? 10 : 0)
            .padding(.vertical, box ? 4 : 0)
            .background(box ? Color.black.opacity(0.7) : .clear, in: RoundedRectangle(cornerRadius: 6))
    }
}

/// Live captions over the picture, in the subtitles' look; and why they couldn't start, for a few seconds.
struct LiveCaptionOverlay: View {
    @State private var captions = LiveCaptions.shared

    var body: some View {
        VStack(spacing: 8) {
            Spacer()
            if let p = captions.problem {
                Text(p).font(.footnote.weight(.medium)).foregroundStyle(.white).multilineTextAlignment(.center)
                    .padding(.horizontal, 14).padding(.vertical, 8)
                    .background(.ultraThinMaterial, in: RoundedRectangle(cornerRadius: 12))
                    .task(id: p) {
                        try? await Task.sleep(for: .seconds(6))
                        if captions.problem == p { captions.problem = nil }
                    }
            }
            if captions.on && !captions.text.isEmpty {
                SubtitleLine(text: captions.text)
            }
        }
        .padding(.horizontal, 24)
        .padding(.bottom, 64)
        .allowsHitTesting(false)
        .animation(.easeOut(duration: 0.2), value: captions.text)
    }
}

/// One subtitle in the look picked in Settings.
struct SubtitleLine: View {
    let text: String
    private var prefs: AppSettings { Prefs.shared.settings }

    var body: some View {
        let size: CGFloat = [16, 20, 25, 31][min(max(prefs.subSize, 0), 3)]
        let colour: Color = prefs.subColor == "yellow" ? Color(red: 1, green: 0.9, blue: 0.25) : .white
        let box = prefs.subEdge == "box"
        Text(text)
            .font(.system(size: size, weight: .semibold))
            .multilineTextAlignment(.center)
            .foregroundStyle(colour)
            .shadow(color: box ? .clear : .black, radius: 0, x: 1, y: 1)
            .shadow(color: box ? .clear : .black, radius: 2)
            .padding(.horizontal, box ? 10 : 0)
            .padding(.vertical, box ? 4 : 0)
            .background(box ? Color.black.opacity(0.7) : .clear, in: RoundedRectangle(cornerRadius: 6))
    }
}

/// On a live channel: live captions only (a channel has no subtitle files).
struct LiveCaptionsMenu: View {
    @State private var captions = LiveCaptions.shared

    var body: some View {
        Menu {
            Section("Live captions, made on this iPhone") {
                ForEach(LiveCaptions.languages, id: \.0) { code, name in
                    Button {
                        Task { await captions.start(code) }
                    } label: {
                        if captions.language == code { Label(name, systemImage: "checkmark") } else { Text(name) }
                    }
                }
                if captions.on {
                    Button(role: .destructive) { captions.stop() } label: { Label("Turn live captions off", systemImage: "xmark") }
                }
            }
        } label: {
            Image(systemName: captions.on ? "captions.bubble.fill" : "captions.bubble")
                .font(.headline).foregroundStyle(.white).padding(12)
                .background(.ultraThinMaterial, in: Circle())
        }
        .accessibilityLabel("Live captions")
    }
}

/// The menu on the player: find subtitles, earlier or later, and off.
struct SubtitleMenu: View {
    let subs: SubtitleState
    /// Subtitles the add-ons have for a film or episode of theirs.
    var addonSubs: [AddonSub] = []
    let find: () -> Void

    var body: some View {
        Menu {
            if !addonSubs.isEmpty {
                Section("From your add-ons") {
                    ForEach(Array(addonSubs.prefix(12).enumerated()), id: \.offset) { _, sub in
                        Button("\(Addons.langName(sub.lang)) · \(sub.addonName)") {
                            Task { await AddonSubtitles.use(sub, in: subs) }
                        }
                    }
                }
            }
            Button { find() } label: { Label("Find subtitles online", systemImage: "magnifyingglass") }
            Section("Live captions, made on this iPhone") {
                ForEach(LiveCaptions.languages, id: \.0) { code, name in
                    Button {
                        Task { await LiveCaptions.shared.start(code) }
                    } label: {
                        if LiveCaptions.shared.language == code { Label(name, systemImage: "checkmark") } else { Text(name) }
                    }
                }
                if LiveCaptions.shared.on {
                    Button(role: .destructive) { LiveCaptions.shared.stop() } label: { Label("Turn live captions off", systemImage: "xmark") }
                }
            }
            if subs.on {
                Section(subs.label) {
                    Button { subs.delayMs -= 500 } label: { Label("Half a second earlier", systemImage: "backward") }
                    Button { subs.delayMs += 500 } label: { Label("Half a second later", systemImage: "forward") }
                    if subs.delayMs != 0 {
                        Button { subs.delayMs = 0 } label: { Label("Back in time as sent", systemImage: "arrow.uturn.backward") }
                    }
                    Button(role: .destructive) { subs.off() } label: { Label("Turn these subtitles off", systemImage: "xmark") }
                }
            }
        } label: {
            Image(systemName: subs.on || LiveCaptions.shared.on ? "captions.bubble.fill" : "captions.bubble")
                .font(.headline)
                .foregroundStyle(.white)
                .padding(12)
                .background(.ultraThinMaterial, in: Circle())
        }
        .accessibilityLabel("Subtitles")
    }
}

/// Subtitles from add-ons: one picked from the menu, or the first in the subtitle language, when subtitles are on.
@MainActor
enum AddonSubtitles {
    static func use(_ sub: AddonSub, in subs: SubtitleState) async {
        guard let text = try? await AddonStore.shared.subtitleText(sub), !SubtitleFile.parse(text).isEmpty else { return }
        subs.use(text, label: "\(Addons.langName(sub.lang)) · \(sub.addonName)")
    }

    /// Waits a little for the add-ons' answer, then puts on the first in the language picked in Settings.
    static func auto(for ch: Channel, in subs: SubtitleState) async {
        let s = Prefs.shared.settings
        guard AddonStore.isAddon(ch), s.subtitlesOn, !s.subtitleLang.isEmpty else { return }
        for _ in 0..<20 {
            if Task.isCancelled || subs.on { return }
            let all = AddonStore.shared.subtitles[ch.id] ?? []
            if let sub = all.first(where: { Addons.langCode($0.lang) == s.subtitleLang }) {
                await use(sub, in: subs)
                return
            }
            try? await Task.sleep(for: .milliseconds(500))
        }
    }
}

/// Search OpenSubtitles.com for the film or episode playing, in the subtitle language picked (and English).
struct SubtitleSearchView: View {
    let channel: Channel
    let subs: SubtitleState
    @Environment(Library.self) private var library
    @Environment(\.dismiss) private var dismiss
    @State private var results: [SubtitleResult]?
    @State private var problem: String?
    @State private var getting: Int64?
    @State private var title = ""

    private var prefs: AppSettings { Prefs.shared.settings }

    private var client: OpenSubtitles {
        let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "1.0"
        return OpenSubtitles(apiKey: prefs.osApiKey, user: prefs.osUser, pass: Keychain.get("osPass"), version: version)
    }

    var body: some View {
        NavigationStack {
            Group {
                if prefs.osApiKey.trimmingCharacters(in: .whitespaces).isEmpty {
                    ContentUnavailableView {
                        Label("Add your OpenSubtitles key", systemImage: "key")
                    } description: {
                        Text("Subtitles come from OpenSubtitles.com, with your own free key. Add it in Settings, under Player, then Online subtitles.")
                    } actions: {
                        NavigationLink("Add it now") { OnlineSubtitlesView() }
                    }
                } else if let problem {
                    ContentUnavailableView("Couldn't search", systemImage: "exclamationmark.triangle", description: Text(problem))
                } else if let results {
                    if results.isEmpty {
                        ContentUnavailableView("No subtitles for “\(title)”", systemImage: "captions.bubble")
                    } else {
                        List(results) { r in
                            Button { Task { await get(r) } } label: {
                                HStack(spacing: 12) {
                                    Text(r.language.uppercased())
                                        .font(.caption.weight(.bold))
                                        .frame(width: 34)
                                        .padding(.vertical, 4)
                                        .background(Theme.accent.opacity(0.2), in: RoundedRectangle(cornerRadius: 6))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(r.release).lineLimit(2)
                                        Text("Downloaded \(r.downloads) times").font(.caption).foregroundStyle(.secondary)
                                    }
                                    Spacer()
                                    if getting == r.fileId { ProgressView() }
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .disabled(getting != nil)
                        }
                        .listStyle(.plain)
                    }
                } else {
                    ProgressView("Searching for “\(title)”…")
                }
            }
            .navigationTitle("Subtitles")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .task { await search() }
    }

    private func search() async {
        guard !prefs.osApiKey.trimmingCharacters(in: .whitespaces).isEmpty else { return }
        let (name, year) = OpenSubtitles.cleanTitle(library.titleForSearch(channel))
        title = name
        var season: Int?
        var episode: Int?
        let bits = channel.info.components(separatedBy: " · ")
        if bits.count >= 2, bits[0].hasPrefix("S"), bits[1].hasPrefix("E") {
            season = Int(bits[0].dropFirst())
            episode = Int(bits[1].dropFirst())
        }
        let first = prefs.subtitleLang.isEmpty ? "en" : prefs.subtitleLang
        let langs = first == "en" ? ["en"] : [first, "en"]
        do {
            results = Array(try await client.search(title: name, year: year, season: season, episode: episode, languages: langs).prefix(40))
        } catch {
            problem = error.localizedDescription
        }
    }

    private func get(_ r: SubtitleResult) async {
        getting = r.fileId
        defer { getting = nil }
        do {
            let text = try await client.download(r)
            if SubtitleFile.parse(text).isEmpty {
                problem = "That file has no subtitles the app can read. Try another one."
                return
            }
            subs.use(text, label: "\(r.language.uppercased()) · \(r.release)")
            dismiss()
        } catch {
            problem = error.localizedDescription
        }
    }
}

/// Settings → Online subtitles: the OpenSubtitles key and account, and how subtitles look.
struct OnlineSubtitlesView: View {
    @Environment(Prefs.self) private var prefs
    @State private var password = Keychain.get("osPass")

    private var settings: Binding<AppSettings> {
        Binding(get: { prefs.settings }, set: { prefs.settings = $0 })
    }

    var body: some View {
        Form {
            Section {
                TextField("API key", text: settings.osApiKey)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .font(.body.monospaced())
                TextField("Username (optional)", text: settings.osUser)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .textContentType(.username)
                SecureField("Password (optional)", text: $password)
                    .textContentType(.password)
                    .onChange(of: password) { _, p in Keychain.set("osPass", p) }
            } header: {
                Text("OpenSubtitles.com")
            } footer: {
                Text("For films and episodes that come without subtitles. Make a free account on opensubtitles.com, then add an API key under Consumers in your profile. With your username and password you can download more subtitles a day. The password stays in this iPhone's Keychain.")
            }
            Section("How subtitles look") {
                Picker("Size", selection: settings.subSize) {
                    Text("Small").tag(0)
                    Text("Normal").tag(1)
                    Text("Large").tag(2)
                    Text("Extra large").tag(3)
                }
                Picker("Colour", selection: settings.subColor) {
                    Text("White").tag("white")
                    Text("Yellow").tag("yellow")
                }
                Picker("Behind the words", selection: settings.subEdge) {
                    Text("Dark box").tag("box")
                    Text("Dark outline").tag("outline")
                }
            }
        }
        .navigationTitle("Online subtitles")
        .navigationBarTitleDisplayMode(.inline)
    }
}
