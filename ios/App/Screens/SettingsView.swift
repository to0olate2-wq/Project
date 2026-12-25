import PlayerCore
import SwiftUI

struct SettingsView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var adding = false
    @State private var tipsBack = false
    /// Live TV's muted picture of the channel you stop on (it uses the subscription's connection and data).
    @AppStorage("livePreview") private var livePreview = true
    @AppStorage("livePreviewMobile") private var livePreviewMobile = false
    /// Settings has a search of its own, as on Android and in the iPhone's Settings.
    @State private var query = ""
    @State private var combining: CombineAsk?
    @State private var editingPlaylist: Playlist?
    @State private var removing: Playlist?
    @State private var settingPin = false
    @State private var deletingDownloads = false
    @State private var showDevices = UserDefaults.standard.bool(forKey: "showDevices")
    /// Screenshots: "-tvRemote YES" opens the TV remote's pairing page.
    @State private var showRemote = UserDefaults.standard.bool(forKey: "tvRemote")
    /// The screenshots open Prayer times with "-openPrayer YES".
    @State private var showPrayer = UserDefaults.standard.bool(forKey: "openPrayer")
    /// And the tab bar with "-tabBar YES".
    @State private var showTabBar = UserDefaults.standard.bool(forKey: "tabBar")
    /// And Update with "-openUpdate YES".
    @State private var showUpdate = UserDefaults.standard.bool(forKey: "openUpdate")
    /// And Profiles with "-openProfiles YES".
    @State private var showProfiles = UserDefaults.standard.bool(forKey: "openProfiles")

    var body: some View {
        NavigationStack {
            List {
                Section {
                    NavigationLink {
                        ProfilesView()
                    } label: {
                        HStack(spacing: 14) {
                            ProfileBadge(avatar: Avatars.all(prefs.settings)[prefs.activeProfile] ?? Avatars.of(prefs.activeProfile),
                                         size: 58)
                            VStack(alignment: .leading, spacing: 3) {
                                Text(prefs.activeName).font(.title3.weight(.semibold))
                                Text(prefs.settings.profilesOn ? "Profiles, pictures and Kids" : "Add profiles for your family")
                                    .font(.subheadline).foregroundStyle(.secondary)
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
                Section("Playlists") {
                    ForEach(library.playlists) { p in
                        // As the iPhone's Wi-Fi list: tap a row to use it, the ⓘ for its page.
                        HStack(spacing: 12) {
                            Button {
                                library.open(p)
                            } label: {
                                HStack(spacing: 12) {
                                    IconTile(symbol: p.tileSymbol, color: p.tileColor)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(p.name).foregroundStyle(.primary)
                                        Text(p.isCombined ? combinedLine(p) : kindName(p) + " · " + maskHost(p.url))
                                            .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                    }
                                    Spacer(minLength: 0)
                                    if p.id == library.currentId {
                                        Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(Theme.accent)
                                    }
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            Button {
                                editingPlaylist = p
                            } label: {
                                Image(systemName: "info.circle").font(.title3).foregroundStyle(Theme.accent)
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel("About \(p.name)")
                        }
                        .contextMenu {
                            Button("Edit", systemImage: "pencil") { editingPlaylist = p }
                            if p.isCombined {
                                Button("Choose its playlists", systemImage: "square.stack.3d.up") {
                                    combining = CombineAsk(editing: p)
                                }
                            }
                            Button("Remove", systemImage: "trash", role: .destructive) { removing = p }
                        }
                        .swipeActions {
                            Button("Remove", role: .destructive) { removing = p }
                            Button("Edit") { editingPlaylist = p }.tint(.blue)
                            if p.isCombined {
                                Button("Playlists") { combining = CombineAsk(editing: p) }.tint(.indigo)
                            }
                        }
                    }
                    Button {
                        adding = true
                    } label: {
                        Label("Add playlist", systemImage: "plus")
                    }
                    if library.playlists.filter({ !$0.isCombined }).count >= 2 {
                        Button {
                            combining = CombineAsk(editing: nil)
                        } label: {
                            Label("Combine my playlists", systemImage: "square.stack.3d.up")
                        }
                    }
                }
                if let p = library.current {
                    Section {
                        Button {
                            library.open(p, refresh: true)
                        } label: {
                            HStack {
                                Label("Reload \(p.name)", systemImage: "arrow.clockwise")
                                Spacer()
                                if library.loading != nil { ProgressView() }
                            }
                        }
                        .disabled(library.loading != nil)
                    } footer: {
                        if library.savedAt > 0 {
                            Text("Loaded \(Date(timeIntervalSince1970: Double(library.savedAt) / 1000).formatted(.relative(presentation: .named))).")
                        }
                    }
                }
                Section {
                    row("Appearance", "paintpalette.fill", .orange, value: themeName) {
                        page("Appearance") { lookSection }
                    }
                    row("PIN Lock and Kids", "lock.fill", .red,
                        value: prefs.settings.pin.isEmpty ? (prefs.settings.kidsMode ? "Kids on" : "Off") : "On") {
                        page("PIN Lock and Kids") { lockSection }
                    }
                }
                Section {
                    if AddonStore.enabled {
                        row("Add-ons", "puzzlepiece.extension.fill", .purple,
                            value: prefs.settings.addons.isEmpty ? nil : "\(prefs.settings.addons.count)") {
                            AddonsManageView(inSettings: true)
                        }
                        if !prefs.settings.addons.isEmpty {
                            Button {
                                prefs.settingsOpen = false
                                // (Once Settings has slid away: one screen at a time.)
                                Task {
                                    try? await Task.sleep(for: .milliseconds(600))
                                    prefs.addonsOpen = true
                                }
                            } label: {
                                HStack(spacing: 12) {
                                    IconTile(symbol: "play.square.stack.fill", color: .purple)
                                    Text("Open Add-ons").foregroundStyle(.primary)
                                }
                            }
                        }
                    }
                    row("Downloads and Recordings", "arrow.down.circle.fill", .blue,
                        value: DownloadCenter.shared.usedSpace > 0 ? Offline.sizeText(DownloadCenter.shared.usedSpace) : nil) {
                        page("Downloads and Recordings") { downloadsSection }
                    }
                }
                Section {
                    row("Player and Subtitles", "play.rectangle.fill", .gray) {
                        page("Player and Subtitles") { playerSection }
                    }
                    row("Channel Lists", "list.bullet.rectangle.fill", .green) {
                        page("Channel Lists") { listsSection }
                    }
                    row("Prayer Times", "moon.stars.fill", .teal,
                        value: ["remind": "Remind me", "pause": "Remind and pause"][prefs.settings.prayerMode] ?? "Off") {
                        PrayerSettingsView()
                    }
                }
                Section {
                    row("Copy to or from Another Device", "arrow.left.arrow.right", .cyan) { DevicesView() }
                    row("TV Remote", "appletvremote.gen4.fill", .indigo,
                        value: TVRemoteLink.shared.paired ? "Paired" : nil) { TVRemoteView() }
                    row("Backup", "externaldrive.fill", .gray) { BackupView() }
                } footer: {
                    Text("Copy over Wi-Fi with The Player on an Android phone or TV, use this iPhone as the TV's remote, or keep everything in a backup file.")
                }
                Section {
                    Button {
                        AppTips.showAgain()
                        tipsBack = true
                    } label: {
                        HStack(spacing: 12) {
                            IconTile(symbol: "lightbulb.fill", color: .yellow)
                            Text("Show Tips Again").foregroundStyle(.primary)
                        }
                    }
                    .alert("Tips come back next time", isPresented: $tipsBack) {
                        Button("OK") {}
                    } message: {
                        Text("They show again the next time you open The Player.")
                    }
                    row("Update", "arrow.down.app.fill", .green,
                        value: AppUpdate.shared.waiting.map { "New: \($0.version)" } ?? "Version \(AppUpdate.shared.installed)") { UpdateView() }
                }
            }
            .navigationTitle("Settings")
            .task { await AppUpdate.shared.check() }
            .searchable(text: $query, prompt: "Search settings")
            .overlay {
                if !query.isBlank {
                    List { searchResults }
                        .overlay {
                            if !searchHits { ContentUnavailableView.search(text: query) }
                        }
                }
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { prefs.settingsOpen = false } }
            }
            .navigationDestination(isPresented: $showDevices) { DevicesView() }
            .navigationDestination(isPresented: $showRemote) { TVRemoteView() }
            .navigationDestination(isPresented: $showPrayer) { PrayerSettingsView() }
            .navigationDestination(isPresented: $showTabBar) { TabBarSettings() }
            .navigationDestination(isPresented: $showUpdate) { UpdateView() }
            .navigationDestination(isPresented: $showProfiles) { ProfilesView() }
            .sheet(isPresented: $adding) {
                NavigationStack { AddPlaylistView() }
            }
            .sheet(isPresented: $settingPin) { PinSetup() }
            .sheet(item: $combining) { ask in CombineView(editing: ask.editing) }
            .sheet(item: $editingPlaylist) { p in EditPlaylistView(p) }
            #if DEBUG
            .task {
                if UserDefaults.standard.bool(forKey: "editPlaylist"), editingPlaylist == nil {
                    try? await Task.sleep(for: .milliseconds(600))
                    editingPlaylist = library.current
                }
            }
            #endif
            .onChange(of: prefs.settings.cleanNames) { library.retidy() }
            .onChange(of: prefs.settings.mergeDuplicates) { library.retidy() }
            .confirmationDialog("Remove \(removing?.name ?? "")?", isPresented: Binding(
                get: { removing != nil }, set: { if !$0 { removing = nil } }
            ), titleVisibility: .visible) {
                Button("Remove", role: .destructive) {
                    if let p = removing { library.remove(p) }
                    removing = nil
                }
            } message: {
                Text("Its saved channels are deleted from this iPhone.")
            }
        }
    }

    /// A row as the iPhone's Settings has them: a coloured picture, the name, what it's set to, and a page behind it.
    private func row<D: View>(_ title: String, _ symbol: String, _ color: Color, value: String? = nil,
                              @ViewBuilder _ destination: @escaping () -> D) -> some View {
        NavigationLink {
            destination()
        } label: {
            HStack(spacing: 12) {
                IconTile(symbol: symbol, color: color)
                Text(title).lineLimit(2)
                Spacer(minLength: 4)
                if let value { Text(value).foregroundStyle(.secondary).lineLimit(1) }
            }
        }
    }

    /// One part of Settings on a page of its own.
    private func page<C: View>(_ title: String, @ViewBuilder _ content: () -> C) -> some View {
        Form { content() }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
    }

    private var settings: Binding<AppSettings> {
        Binding(get: { prefs.settings }, set: { prefs.settings = $0 })
    }

    private var playerSection: some View {
        Section {
            Picker("Player", selection: settings.player) {
                Text("Automatic").tag("auto")
                Text("Apple's player").tag("apple")
                Text("VLC").tag("vlc")
            }
            Picker("Picture", selection: settings.aspect) {
                Text("Fit the screen").tag(0)
                Text("Fill (stretched)").tag(1)
                Text("Zoom (edges cut)").tag(2)
            }
            Picker("Audio language", selection: settings.audioLang) {
                Text("As the stream sends it").tag("")
                ForEach(PLAYER_LANGUAGES, id: \.code) { l in Text(l.name).tag(l.code) }
            }
            Toggle("Subtitles", isOn: settings.subtitlesOn)
            if prefs.settings.subtitlesOn {
                Picker("Subtitle language", selection: settings.subtitleLang) {
                    ForEach(PLAYER_LANGUAGES, id: \.code) { l in Text(l.name).tag(l.code) }
                }
            }
            NavigationLink {
                OnlineSubtitlesView()
            } label: {
                HStack {
                    Text("Online subtitles")
                    Spacer()
                    Text(prefs.settings.osApiKey.isEmpty ? "Off" : "On").foregroundStyle(.secondary)
                }
            }
            NavigationLink {
                PrayerSettingsView()
            } label: {
                HStack {
                    Text("Prayer times")
                    Spacer()
                    Text(["remind": "Remind me", "pause": "Remind and pause"][prefs.settings.prayerMode] ?? "Off")
                        .foregroundStyle(.secondary)
                }
            }
            Picker("Pause and rewind live TV", selection: Binding(
                get: { prefs.settings.liveBuffer == "off" ? 0 : prefs.settings.liveBufferMinutes },
                set: { m in
                    prefs.settings.liveBuffer = m == 0 ? "off" : "on"
                    if m > 0 { prefs.settings.liveBufferMinutes = m }
                })) {
                Text("Off").tag(0)
                ForEach([15, 30, 60, 120], id: \.self) { m in Text(m < 60 ? "\(m) minutes" : "\(m / 60) h").tag(m) }
            }
            Picker("Night sound", selection: settings.nightSound) {
                Text("In the evening").tag("auto")
                Text("Always").tag("on")
                Text("Off").tag("off")
            }
            NavigationLink("Check the Connection") { ConnectionView() }
            NavigationLink {
                AlertWordsView()
            } label: {
                LabeledContent("Alerts for words", value: prefs.settings.alertWords.isEmpty ? "Off" : "\(prefs.settings.alertWords.count)")
            }
            Toggle("Live picture at the top of Live TV", isOn: $livePreview)
            if livePreview {
                Toggle("Live picture on mobile data too", isOn: $livePreviewMobile)
            }
            Toggle("Bigger buffer", isOn: settings.bigBuffer)
            Toggle("Next episode by itself", isOn: settings.autoNextEpisode)
            Picker("Still watching?", selection: settings.stillWatchingHours) {
                Text("Never").tag(0)
                ForEach([1, 2, 3, 4, 6], id: \.self) { h in Text(h == 1 ? "After 1 hour" : "After \(h) hours").tag(h) }
            }
        } header: {
            Text("Player")
        } footer: {
            Text("Automatic plays with Apple's player (picture in picture, AirPlay) and switches to VLC for links Apple's can't open. A bigger buffer means fewer pauses on a slow line and a slower start. \"Still watching?\" asks after that long without a touch, and stops a minute later with no answer.")
        }
    }

    private var listsSection: some View {
        Section {
            Toggle("Tidy channel names", isOn: settings.cleanNames)
            Toggle("One entry per channel", isOn: settings.mergeDuplicates)
            Toggle(isOn: settings.hideDead) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Hide channels that don't work")
                    let now = library.deadNow().count
                    Text(now > 0 ? "Left out of Live TV for a week · hidden now: \(now)" : "Left out of Live TV for a week")
                        .font(.caption).foregroundStyle(.secondary)
                }
            }
            if prefs.settings.hideDead && !library.deadNow().isEmpty {
                Button("Show them all again") { library.forgetDead() }
            }
            if !HabitBook.seen.isEmpty {
                Button("Forget the channels I usually watch") { HabitBook.forget() }
            }
            Picker("Reload the playlist", selection: settings.autoRefreshHours) {
                Text("Only when I ask").tag(0)
                ForEach([3, 6, 12, 24], id: \.self) { h in Text("Every \(h) hours").tag(h) }
            }
            let hidden = Kind.allCases.reduce(0) { $0 + library.groups($1, hidden: true).count }
            NavigationLink {
                HiddenGroupsView()
            } label: {
                HStack {
                    Text("Hidden groups")
                    Spacer()
                    Text(hidden == 0 ? "None" : "\(hidden)").foregroundStyle(.secondary)
                }
            }
        } header: {
            Text("Channel lists")
        } footer: {
            Text("Tidy names shows \"AR: MBC 1 FHD\" as \"MBC 1\" with a small FHD mark. One entry per channel shows a channel a group lists in several qualities once, and plays the best. To hide a group, swipe it to the left in the list; hold it to move it or arrange your groups. A channel that can't be opened leaves the lists once another one plays, and shows again a week later; Favourites and the search still have it.")
        }
    }

    private var downloadsSection: some View {
        Section {
            NavigationLink {
                RecordingsView()
            } label: {
                Label("Recordings", systemImage: "record.circle")
            }
            NavigationLink {
                DownloadsView()
            } label: {
                HStack {
                    Label("Downloads", systemImage: "arrow.down.circle")
                    Spacer()
                    if DownloadCenter.shared.usedSpace > 0 {
                        Text(Offline.sizeText(DownloadCenter.shared.usedSpace)).foregroundStyle(.secondary)
                    }
                }
            }
            Toggle("Download on Wi-Fi only", isOn: Binding(get: { prefs.settings.downloadWifiOnly }, set: {
                prefs.settings.downloadWifiOnly = $0
                DownloadCenter.shared.networkRuleChanged()
            }))
            if !DownloadCenter.shared.items.isEmpty {
                Button("Delete all downloads", role: .destructive) { deletingDownloads = true }
            }
        } footer: {
            Text("Recordings and downloads play without internet. Downloads wait while you watch, so your provider sees one stream at a time.")
        }
        .confirmationDialog("Delete all downloads?", isPresented: $deletingDownloads, titleVisibility: .visible) {
            Button("Delete all", role: .destructive) { DownloadCenter.shared.deleteAll() }
        }
    }

    private var lockSection: some View {
        Section {
            Button(prefs.settings.pin.isEmpty ? "Set a PIN" : "Change or remove the PIN") { settingPin = true }
            if !prefs.settings.pin.isEmpty {
                Toggle("Lock adult groups", isOn: settings.lockAdult)
                if let face = Biometrics.name {
                    Toggle("Open with \(face)", isOn: settings.unlockWithFaceID)
                }
                if prefs.unlocked {
                    Button("Lock the groups again") { prefs.unlocked = false }
                }
            }
            NavigationLink {
                KidsSettingsView()
            } label: {
                HStack {
                    Text("Kids mode")
                    Spacer()
                    Text(prefs.settings.kidsMode ? "On" : "Off").foregroundStyle(.secondary)
                }
            }
        } header: {
            Text("PIN lock and kids")
        } footer: {
            Text(lockNote)
        }
    }

    private var lockNote: String {
        if prefs.settings.pin.isEmpty {
            return "With a PIN, adult groups and any group you lock open only after it. To lock a group, touch and hold it in the list."
        }
        var note = "To lock a group, touch and hold it in the list. Locked groups stay open until the app is closed. After five wrong PINs, each try waits 30 seconds."
        if prefs.settings.unlockWithFaceID, let face = Biometrics.name {
            note += " Anyone whose \(face == "Touch ID" ? "finger" : "face") opens this iPhone can open them too."
        }
        return note
    }

    /// What a search finds: each page and the words that lead to it.
    private static let index: [(String, String)] = [
        ("Appearance", "appearance light dark mode theme colour color tab bar opens on start home live"),
        ("PIN Lock and Kids", "pin lock password kids children adult face id touch id groups bedtime time limit"),
        ("Player and Subtitles", "player vlc apple subtitles subtitle audio language sound picture zoom fill buffer pause rewind live timeshift connection speed internet test night sound compressor still watching next episode speed opensubtitles prayer"),
        ("Downloads and Recordings", "downloads download recordings record offline wifi space storage"),
        ("Channel Lists", "channel lists tidy names clean hidden groups hide dead channels duplicates one entry"),
        ("Prayer Times", "prayer times adhan ramadan suhoor"),
        ("Copy to or from Another Device", "copy sync device android tv wifi pair link"),
        ("Update", "update version new newest feather install what's new"),
        ("Backup", "backup restore file save"),
        ("Add-ons", "addons add-ons stremio sources"),
    ]

    private var matches: [String] {
        let words = query.lowercased().split(separator: " ")
        return Self.index.filter { title, keys in
            words.allSatisfy { w in title.lowercased().contains(w) || keys.contains(w) }
        }.map(\.0).filter { $0 != "Add-ons" || AddonStore.enabled }
    }

    private var searchHits: Bool { !matches.isEmpty }

    @ViewBuilder private var searchResults: some View {
        ForEach(matches, id: \.self) { title in
            switch title {
            case "Appearance": row(title, "paintpalette.fill", .orange) { page(title) { lookSection } }
            case "PIN Lock and Kids": row(title, "lock.fill", .red) { page(title) { lockSection } }
            case "Player and Subtitles": row(title, "play.rectangle.fill", .gray) { page(title) { playerSection } }
            case "Downloads and Recordings": row(title, "arrow.down.circle.fill", .blue) { page(title) { downloadsSection } }
            case "Channel Lists": row(title, "list.bullet.rectangle.fill", .green) { page(title) { listsSection } }
            case "Prayer Times": row(title, "moon.stars.fill", .teal) { PrayerSettingsView() }
            case "Copy to or from Another Device": row(title, "arrow.left.arrow.right", .cyan) { DevicesView() }
            case "Update": row(title, "arrow.down.app.fill", .green) { UpdateView() }
            case "Backup": row(title, "externaldrive.fill", .gray) { BackupView() }
            default: row(title, "puzzlepiece.extension.fill", .purple) { AddonsManageView(inSettings: true) }
            }
        }
    }

    private var themeName: String {
        switch prefs.settings.themeMode {
        case "light": "Light"
        case "dark": "Dark"
        default: "As the iPhone"
        }
    }

    private var lookSection: some View {
        Section {
            Picker("Light or Dark", selection: settings.themeMode) {
                Text("As the iPhone").tag("auto")
                Text("Light").tag("light")
                Text("Dark").tag("dark")
            }
            Picker("Colour", selection: settings.accent) {
                ForEach(Accents.all, id: \.key) { a in
                    Label {
                        Text(a.name)
                    } icon: {
                        Image(systemName: "circle.fill").foregroundStyle(Accents.color(a.key))
                    }
                    .tag(a.key)
                }
            }
            .pickerStyle(.navigationLink)
            Picker("Opens on", selection: settings.startOn) {
                Text("Home").tag("home")
                Text("Live TV").tag("live")
            }
            NavigationLink {
                TabBarSettings()
            } label: {
                Text("Tab bar")
            }
        }
    }

    private func combinedLine(_ p: Playlist) -> String {
        let names = Combined.sourcesOf(p, library.playlists).map(\.0.name)
        return names.isEmpty ? "Combined · none of its playlists are here" : "Combined · " + names.joined(separator: " + ")
    }

    private func kindName(_ p: Playlist) -> String {
        if p.isPortal { return "MAC portal" }
        switch p.type {
        case .xtream: return "Xtream"
        case .m3uURL: return "M3U link"
        case .m3uFile: return "M3U file"
        }
    }
}

/// Groups hidden from the lists, to bring back.
struct HiddenGroupsView: View {
    @Environment(Library.self) private var library

    var body: some View {
        let parts: [(Kind, String)] = [(.live, "Live TV"), (.movie, "Films"), (.series, "Series")]
        List {
            ForEach(parts, id: \.0) { kind, title in
                let groups = library.groups(kind, hidden: true)
                if !groups.isEmpty {
                    Section(title) {
                        ForEach(groups, id: \.self) { g in
                            HStack {
                                Text(g)
                                Spacer()
                                Button("Show") { library.setHidden(g, false) }.buttonStyle(.borderless)
                            }
                        }
                    }
                }
            }
        }
        .overlay {
            if Kind.allCases.allSatisfy({ library.groups($0, hidden: true).isEmpty }) {
                ContentUnavailableView("No hidden groups", systemImage: "eye",
                                       description: Text("Swipe a group to the left in the list to hide it."))
            }
        }
        .navigationTitle("Hidden groups")
        .navigationBarTitleDisplayMode(.inline)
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
