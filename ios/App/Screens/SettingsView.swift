import PlayerCore
import SwiftUI

/// The pages Settings is made of. The front shows them as tiles (Ahmed picked tiles from the pictures, Dec 26), each with
/// what it's set to; every page has only what goes together, a few words under each setting.
enum SettingsPage: String, CaseIterable, Identifiable {
    case player, subtitles, live, downloads, look, lock, alerts, devices, connection, help, playlists

    var id: String { rawValue }
    static let tiles: [SettingsPage] = allCases.filter { $0 != .playlists }

    var title: String {
        switch self {
        case .player: "Player"
        case .subtitles: "Subtitles, Sound"
        case .live: "Live TV"
        case .downloads: "Downloads"
        case .look: "Look"
        case .lock: "PIN and Kids"
        case .alerts: "Alerts, Prayer"
        case .devices: "Devices, Backup"
        case .connection: "Connection"
        case .help: "Help, Update"
        case .playlists: "Playlists"
        }
    }

    var symbol: String {
        switch self {
        case .player: "play.fill"
        case .subtitles: "captions.bubble.fill"
        case .live: "tv.fill"
        case .downloads: "arrow.down"
        case .look: "paintpalette.fill"
        case .lock: "lock.fill"
        case .alerts: "bell.fill"
        case .devices: "arrow.left.arrow.right"
        case .connection: "wifi"
        case .help: "questionmark"
        case .playlists: "list.bullet"
        }
    }

    @MainActor var color: Color {
        switch self {
        case .player: .blue
        case .subtitles: .teal
        case .live: .red
        case .downloads: .indigo
        case .look: .orange
        case .lock: .pink
        case .alerts: .cyan
        case .devices: .mint
        case .connection: .green
        case .help: .gray
        case .playlists: Theme.accent
        }
    }

    /// Every setting by name, with other words it may be looked for by, and the page it's on.
    static let index: [(name: String, words: String, page: SettingsPage)] = [
        ("Plays with", "player vlc apple automatic", .player),
        ("Picture", "zoom fit fill stretch aspect size", .player),
        ("When you close a channel", "mini player bar window small", .player),
        ("Player buttons", "arrange order customize move more", .player),
        ("Next episode by itself", "autoplay series", .player),
        ("Still watching?", "sleep stop asleep", .player),
        ("Subtitles", "captions language arabic text", .subtitles),
        ("How subtitles look", "size colour color yellow box outline font", .subtitles),
        ("Online subtitles", "opensubtitles key", .subtitles),
        ("Same choice everywhere", "subtitles sound audio remember every channel film", .subtitles),
        ("Audio language", "sound dub track", .subtitles),
        ("Night sound", "compressor quiet loud volume", .subtitles),
        ("Live picture on top", "preview small picture mobile data", .live),
        ("Pause and rewind live TV", "timeshift buffer", .live),
        ("Tidy names", "clean channel film series codes", .live),
        ("One entry per channel", "duplicates quality merge", .live),
        ("Hide channels that don't work", "dead broken", .live),
        ("Choose what to see", "hidden groups show hide bring back filter countries films series live", .live),
        ("Forget what I usually watch", "habits hour", .live),
        ("Recordings", "record", .downloads),
        ("Home rows", "arrange order hide shelves", .look),
        ("Downloads", "offline films", .downloads),
        ("Download on Wi-Fi only", "mobile data", .downloads),
        ("Light or Dark", "appearance theme mode", .look),
        ("Colour", "color accent orange", .look),
        ("Opens on", "start home live first", .look),
        ("Tab bar", "tabs buttons bottom arrange order", .look),
        ("PIN", "lock password code adult face id touch id", .lock),
        ("Kids mode", "children time limit bedtime", .lock),
        ("Prayer times", "adhan ramadan suhoor", .alerts),
        ("Alerts for words", "notify notification match team", .alerts),
        ("iCloud", "sync icloud drive cloud iphone ipad same everywhere code", .devices),
        ("Your devices", "sync link android tv iphone share copy pair wifi step code", .devices),
        ("TV Remote", "control", .devices),
        ("Backup", "restore file save", .devices),
        ("Check the connection", "speed test slow internet", .connection),
        ("Bigger buffer", "stops loading pauses freeze", .connection),
        ("Blocked servers", "dns blocked provider name private", .connection),
        ("Update", "version new", .help),
        ("Show tips again", "guide tour", .help),
        ("Playlists", "add edit remove combine xtream m3u portal reload refresh", .playlists),
    ]

    static func find(_ query: String) -> [(name: String, words: String, page: SettingsPage)] {
        let words = query.lowercased().split(separator: " ")
        return index.filter { e in
            let all = (e.name + " " + e.words + " " + e.page.title).lowercased()
            return words.allSatisfy { all.contains($0) }
        }
    }
}

struct SettingsView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    /// Settings has a search of its own, as on Android and in the iPhone's Settings.
    @State private var query = ""
    /// Screenshots open a page with "-settingsPage player", or one of these.
    @State private var opened = UserDefaults.standard.string(forKey: "settingsPage").flatMap(SettingsPage.init)
    @State private var showHomeRows = UserDefaults.standard.string(forKey: "settingsPage") == "homeRows"
    @State private var showButtons = UserDefaults.standard.string(forKey: "settingsPage") == "buttons"
    @State private var showDevices = UserDefaults.standard.bool(forKey: "showDevices")
    @State private var showCloud = UserDefaults.standard.bool(forKey: "showCloud")
    @State private var showSharing = UserDefaults.standard.bool(forKey: "showSharing")
    @State private var showRemote = UserDefaults.standard.bool(forKey: "tvRemote")
    @State private var showPrayer = UserDefaults.standard.bool(forKey: "openPrayer")
    @State private var showTabBar = UserDefaults.standard.bool(forKey: "tabBar")
    @State private var showUpdate = UserDefaults.standard.bool(forKey: "openUpdate")
    @State private var showProfiles = UserDefaults.standard.bool(forKey: "openProfiles")
    @State private var editingPlaylist: Playlist?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 10) {
                    if query.isBlank { front } else { results }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 4)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Settings")
            .task { await AppUpdate.shared.check() }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search settings")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { prefs.settingsOpen = false } }
            }
            .navigationDestination(for: SettingsPage.self) { SettingsPageView(page: $0) }
            .navigationDestination(item: $opened) { SettingsPageView(page: $0) }
            .navigationDestination(isPresented: $showHomeRows) { HomeRowsPage() }
            .navigationDestination(isPresented: $showButtons) { PlayerButtonsPage() }
            .navigationDestination(isPresented: $showDevices) { DevicesView() }
            .navigationDestination(isPresented: $showSharing) { SharingView() }
            .navigationDestination(isPresented: $showCloud) { CloudView() }
            .navigationDestination(isPresented: $showRemote) { TVRemoteView() }
            .navigationDestination(isPresented: $showPrayer) { PrayerSettingsView() }
            .navigationDestination(isPresented: $showTabBar) { TabBarSettings() }
            .navigationDestination(isPresented: $showUpdate) { UpdateView() }
            .navigationDestination(isPresented: $showProfiles) { ProfilesView() }
            #if DEBUG
            .sheet(item: $editingPlaylist) { p in EditPlaylistView(p) }
            .task {
                if UserDefaults.standard.bool(forKey: "editPlaylist"), editingPlaylist == nil {
                    try? await Task.sleep(for: .milliseconds(600))
                    editingPlaylist = library.current
                }
            }
            #endif
        }
        .onChange(of: prefs.settings.cleanNames) { library.retidy() }
        .onChange(of: prefs.settings.mergeDuplicates) { library.retidy() }
        .onChange(of: prefs.settings.subtitleLang + prefs.settings.audioLang + "\(prefs.settings.subtitlesOn)") { TrackMemory.settingsChanged() }
    }

    @ViewBuilder private var front: some View {
        me
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 150), spacing: 9)], spacing: 9) {
            ForEach(SettingsPage.tiles) { p in
                NavigationLink(value: p) { tile(p) }.buttonStyle(.plain)
            }
        }
    }

    /// Who's watching, and the playlist open.
    private var me: some View {
        VStack(spacing: 0) {
            NavigationLink {
                ProfilesView()
            } label: {
                HStack(spacing: 12) {
                    ProfileBadge(avatar: Avatars.all(prefs.settings)[prefs.activeProfile] ?? Avatars.of(prefs.activeProfile), size: 46)
                    words(prefs.activeName, prefs.settings.profilesOn ? "Profiles, pictures and Kids" : "Add profiles for your family")
                    Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                }
                .frame(minHeight: 60)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            Divider()
            HStack(spacing: 12) {
                NavigationLink(value: SettingsPage.playlists) {
                    HStack(spacing: 12) {
                        IconTile(symbol: "list.bullet", color: Theme.accent, size: 34).frame(width: 46)
                        words(library.current?.name ?? "Playlists", playlistLine)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                if let p = library.current {
                    Button {
                        library.open(p, refresh: true)
                    } label: {
                        Group {
                            if library.loading != nil { ProgressView() } else { Image(systemName: "arrow.clockwise").fontWeight(.semibold) }
                        }
                        .frame(width: 44, height: 44)
                        .background(Color(.tertiarySystemFill), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .disabled(library.loading != nil)
                    .accessibilityLabel("Reload \(p.name)")
                }
            }
            .frame(minHeight: 58)
        }
        .padding(.horizontal, 14)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    private var playlistLine: String {
        let n = library.playlists.count
        let many = n == 1 ? "1 playlist" : "\(n) playlists"
        guard library.savedAt > 0 else { return many }
        let when = "Loaded " + Date(timeIntervalSince1970: Double(library.savedAt) / 1000).formatted(.relative(presentation: .named))
        return n == 1 ? when : when + " · " + many
    }

    private func words(_ title: String, _ line: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.headline).lineLimit(1)
            Text(line).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func tile(_ p: SettingsPage) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .center, spacing: 6) {
                IconTile(symbol: p.symbol, color: p.color, size: 26)
                Spacer(minLength: 0)
                Text(value(p)).font(.footnote).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.8)
            }
            Text(p.title).font(.callout.weight(.bold)).lineLimit(1).minimumScaleFactor(0.75)
        }
        .padding(.horizontal, 13)
        .padding(.vertical, 11)
        .frame(maxWidth: .infinity, minHeight: 76, alignment: .leading)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .accessibilityElement(children: .combine)
    }

    /// What each page is set to, in a word.
    private func value(_ p: SettingsPage) -> String {
        let s = prefs.settings
        switch p {
        case .player: return ["apple": "Apple's", "vlc": "VLC"][s.player] ?? "Automatic"
        case .subtitles: return s.subtitlesOn ? (PLAYER_LANGUAGES.first { $0.code == s.subtitleLang }?.name ?? "On") : "Off"
        case .live:
            let hidden = Kind.allCases.reduce(0) { $0 + library.groups($1, hidden: true).count }
            return hidden == 0 ? "" : "\(hidden) hidden"
        case .downloads: return DownloadCenter.shared.usedSpace > 0 ? Offline.sizeText(DownloadCenter.shared.usedSpace) : ""
        case .look: return ["light": "Light", "dark": "Dark"][s.themeMode] ?? "Automatic"
        case .lock: return s.pin.isEmpty ? (s.kidsMode ? "Kids on" : "Off") : "On"
        case .alerts: return s.prayerMode == "remind" || s.prayerMode == "pause" || !s.alertWords.isEmpty ? "On" : "Off"
        case .devices: return AutoSync.shared.linked || CloudSync.shared.on ? "In step" : (TVRemoteLink.shared.paired ? "Paired" : "")
        case .connection: return Net.shared.online ? "" : "Offline"
        case .help: return AppUpdate.shared.waiting.map { "New: \($0.version)" } ?? AppUpdate.shared.installed
        case .playlists: return ""
        }
    }

    /// A search names the setting itself, and the page it's on.
    @ViewBuilder private var results: some View {
        let hits = SettingsPage.find(query)
        if hits.isEmpty {
            ContentUnavailableView.search(text: query).padding(.top, 40)
        } else {
            SettingBox {
                ForEach(Array(hits.enumerated()), id: \.element.name) { i, h in
                    if i > 0 { Divider() }
                    NavigationLink(value: h.page) {
                        HStack(spacing: 12) {
                            IconTile(symbol: h.page.symbol, color: h.page.color)
                            words(h.name, h.page.title)
                            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                        }
                        .frame(minHeight: 48)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

/// The combine sheet: a new combined playlist, or one being edited.
struct CombineAsk: Identifiable {
    let id = UUID()
    let editing: Playlist?
}

/// The tab bar: drag to put the tabs in the order wanted, and add Downloads or Recordings to it.
struct TabBarSettings: View {
    @Environment(Prefs.self) private var prefs

    var body: some View {
        let bar = PhoneTabs.of(prefs.settings.phoneTabs)
        List {
            Section {
                ForEach(bar, id: \.self) { t in
                    Label(PhoneTabs.label(t), systemImage: PhoneTabs.icon(t))
                        .deleteDisabled(!PhoneTabs.extras.contains(t))
                }
                .onMove { from, to in
                    prefs.settings.phoneTabs = PhoneTabs.move(prefs.settings.phoneTabs, from: from, to: to)
                }
                .onDelete { rows in
                    for i in rows { prefs.settings.phoneTabs = PhoneTabs.toggle(bar[i], in: prefs.settings.phoneTabs) }
                }
            } header: {
                Text("On the bar")
            } footer: {
                Text(bar.count > 5
                     ? "Drag a tab by its handle to move it. The first four show at the bottom of the screen, and the rest are under More."
                     : "Drag a tab by its handle to move it.")
            }
            let off = PhoneTabs.extras.filter { !bar.contains($0) }
            if !off.isEmpty {
                Section("Add to the bar") {
                    ForEach(off, id: \.self) { t in
                        Button {
                            prefs.settings.phoneTabs = PhoneTabs.toggle(t, in: prefs.settings.phoneTabs)
                        } label: {
                            Label(PhoneTabs.label(t), systemImage: PhoneTabs.icon(t))
                        }
                    }
                }
            }
            if !prefs.settings.phoneTabs.isEmpty {
                Section {
                    Button("Put the tabs back as they came") { prefs.settings.phoneTabs = [] }
                }
            }
        }
        .environment(\.editMode, .constant(.active))
        .navigationTitle("Tab bar")
        .navigationBarTitleDisplayMode(.inline)
    }
}
