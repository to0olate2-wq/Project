import PlayerCore
import SwiftUI

// What Settings' pages are built from: boxes with a name, a few words and the setting itself, choices shown as pictures
// where a picture says it quicker.

struct SettingBox<Content: View>: View {
    var title = ""
    var note = ""
    @ViewBuilder var content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if !title.isEmpty {
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.headline)
                    if !note.isEmpty { Text(note).font(.footnote).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
                }
            }
            content
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

private struct SettingWords: View {
    let title: String
    var note = ""

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
            if !note.isEmpty { Text(note).font(.footnote).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true) }
        }
    }
}

private struct SettingToggle: View {
    let title: String
    var note = ""
    @Binding var on: Bool

    var body: some View {
        Toggle(isOn: $on) { SettingWords(title: title, note: note) }.tint(Theme.accent).frame(minHeight: 44)
    }
}

private struct SettingMenu<V: Hashable>: View {
    let title: String
    var note = ""
    @Binding var value: V
    let choices: [(V, String)]

    var body: some View {
        HStack(spacing: 8) {
            SettingWords(title: title, note: note)
            Spacer(minLength: 8)
            Picker(title, selection: $value) { ForEach(choices, id: \.0) { v, name in Text(name).tag(v) } }
                .labelsHidden()
                .pickerStyle(.menu)
                .fixedSize()
        }
        .frame(minHeight: 44)
    }
}

private struct SettingLink<D: View>: View {
    let title: String
    var note = ""
    var value = ""
    var symbol = ""
    var color = Color.gray
    @ViewBuilder var page: () -> D

    var body: some View {
        NavigationLink {
            page()
        } label: {
            HStack(spacing: 12) {
                if !symbol.isEmpty { IconTile(symbol: symbol, color: color) }
                SettingWords(title: title, note: note).multilineTextAlignment(.leading)
                Spacer(minLength: 6)
                if !value.isEmpty { Text(value).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7) }
                Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .frame(minHeight: 46)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Choices drawn small: the one in use has the app's colour round it.
private struct PictureChoice<V: Hashable, Art: View>: View {
    @Binding var value: V
    let choices: [(V, String)]
    @ViewBuilder var art: (V) -> Art

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            ForEach(choices, id: \.0) { v, name in
                Button { value = v } label: {
                    VStack(spacing: 7) {
                        art(v)
                            .frame(maxWidth: .infinity)
                            .frame(height: 62)
                            .background(.black)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(v == value ? Theme.accent : Color(.separator), lineWidth: v == value ? 2.5 : 1))
                        Text(name).font(.footnote.weight(.semibold)).foregroundStyle(v == value ? .primary : .secondary)
                            .lineLimit(1).minimumScaleFactor(0.8)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(v == value ? .isSelected : [])
            }
        }
    }
}

/// A small landscape for the drawings.
private struct Scene: View {
    var body: some View {
        Canvas { c, s in
            c.fill(Path(CGRect(origin: .zero, size: s)), with: .color(Color(red: 0.16, green: 0.13, blue: 0.25)))
            c.fill(Path(CGRect(x: 0, y: s.height * 0.24, width: s.width, height: s.height * 0.5)), with: .color(Color(red: 0.79, green: 0.44, blue: 0.23)))
            let r = s.height * 0.12
            c.fill(Path(ellipseIn: CGRect(x: s.width * 0.62, y: s.height * 0.27, width: r * 2, height: r * 2)), with: .color(Color(red: 1, green: 0.82, blue: 0.48)))
            func hills(_ p: [(Double, Double)], _ col: Color) {
                var h = Path()
                h.move(to: CGPoint(x: 0, y: s.height))
                for (x, y) in p { h.addLine(to: CGPoint(x: s.width * x, y: s.height * y)) }
                h.addLine(to: CGPoint(x: s.width, y: s.height))
                c.fill(h, with: .color(col))
            }
            hills([(0, 0.62), (0.25, 0.48), (0.45, 0.58), (0.7, 0.42), (1, 0.56)], Color(red: 0.42, green: 0.23, blue: 0.18))
            hills([(0, 0.8), (0.4, 0.68), (1, 0.82)], Color(red: 0.16, green: 0.13, blue: 0.25))
        }
        .accessibilityHidden(true)
    }
}

struct SettingsPageView: View {
    @Environment(\.colorScheme) private var scheme
    let page: SettingsPage
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    /// Live TV's muted picture of the channel you stop on (it uses the subscription's connection and data).
    @AppStorage("sameTracks") private var sameTracks = true
    @AppStorage("livePreview") private var livePreview = true
    @AppStorage("miniLook") private var miniLook = "bar"
    @AppStorage("livePreviewMobile") private var livePreviewMobile = false
    @State private var secure = SecureDns.mode
    @State private var settingPin = false
    @State private var deletingDownloads = false
    @State private var forgotten = false
    @State private var tipsBack = false

    var body: some View {
        if page == .playlists {
            PlaylistsPage()
        } else {
            ScrollView {
                VStack(spacing: 14) { boxes }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle(page.title)
            .navigationBarTitleDisplayMode(.inline)
            .sheet(isPresented: $settingPin) { PinSetup() }
        }
    }

    private var settings: Binding<AppSettings> {
        Binding(get: { prefs.settings }, set: { prefs.settings = $0 })
    }

    @ViewBuilder private var boxes: some View {
        switch page {
        case .player: player
        case .subtitles: subtitles
        case .live: live
        case .downloads: downloads
        case .look: look
        case .lock: lock
        case .alerts: alerts
        case .devices: devices
        case .connection: connection
        case .help: help
        case .playlists: EmptyView()
        }
    }

    // MARK: Player

    @ViewBuilder private var player: some View {
        SettingBox(title: "Plays with", note: "Automatic moves to VLC when Apple's player can't open a link.") {
            Picker("Plays with", selection: settings.player) {
                Text("Automatic").tag("auto")
                Text("Apple's").tag("apple")
                Text("VLC").tag("vlc")
            }
            .pickerStyle(.segmented)
        }
        SettingBox(title: "Picture", note: "How a picture that isn't the screen's shape is shown. In the player you can pick another for one channel or film.") {
            PictureChoice(value: Binding(get: { prefs.settings.aspect }, set: { PictureSize.everywhere($0) }), choices: [(0, "Fit"), (1, "Stretch"), (2, "Zoom")]) { v in
                switch v {
                case 0: Scene().frame(width: 62)
                case 1: Scene()
                default: Scene().scaleEffect(1.4)
                }
            }
        }
        SettingBox(title: "When you close a channel", note: "It can go on while you look around the app.") {
            PictureChoice(value: $miniLook, choices: [("bar", "In a bar"), ("window", "In a window"), ("off", "It stops")]) { v in
                Scene().opacity(0.75).overlay(alignment: v == "bar" ? .bottom : .bottomTrailing) {
                    if v == "bar" {
                        RoundedRectangle(cornerRadius: 4).fill(.white).frame(height: 14).padding(7)
                    } else if v == "window" {
                        RoundedRectangle(cornerRadius: 4).fill(.white).frame(width: 42, height: 25).padding(8)
                    }
                }
            }
        }
        SettingBox {
            SettingLink(title: "Player buttons", note: "Which show on the picture, and in what order.") { PlayerButtonsPage() }
        }
        SettingBox {
            SettingToggle(title: "Next episode by itself", note: "Starts when one ends.", on: settings.autoNextEpisode)
            Divider()
            SettingMenu(title: "Still watching?", note: "Asks after that long without a touch, then stops.", value: settings.stillWatchingHours,
                        choices: [(0, "Never")] + [1, 2, 3, 4, 6].map { ($0, $0 == 1 ? "1 hour" : "\($0) hours") })
        }
    }

    // MARK: Subtitles and sound

    @ViewBuilder private var subtitles: some View {
        SettingBox(title: "Subtitles") {
            SettingToggle(title: "Show subtitles", note: "When a channel or film has them.", on: settings.subtitlesOn)
            if prefs.settings.subtitlesOn {
                Divider()
                SettingMenu(title: "Language", value: settings.subtitleLang, choices: PLAYER_LANGUAGES.map { ($0.code, $0.name) })
            }
            Divider()
            SettingToggle(title: "Same choice everywhere", note: "Subtitles or sound picked in the player go for every channel, or for every film and series.", on: $sameTracks)
            Divider()
            SettingLink(title: "Online subtitles", note: "From OpenSubtitles.com, with your own free key.",
                        value: prefs.settings.osApiKey.isEmpty ? "Off" : "On") { OnlineSubtitlesView() }
        }
        SettingBox(title: "How subtitles look") {
            ZStack(alignment: .bottom) {
                Scene()
                sample.padding(.bottom, 10)
            }
            .frame(height: 110)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            Picker("Size", selection: settings.subSize) {
                Text("Small").tag(0); Text("Normal").tag(1); Text("Large").tag(2); Text("Largest").tag(3)
            }
            .pickerStyle(.segmented)
            HStack(spacing: 10) {
                Picker("Colour", selection: settings.subColor) {
                    Text("White").tag("white"); Text("Yellow").tag("yellow")
                }
                .pickerStyle(.segmented)
                Picker("Edge", selection: Binding(get: { prefs.settings.subEdge == "box" ? "box" : "outline" }, set: { prefs.settings.subEdge = $0 })) {
                    Text("Outline").tag("outline"); Text("Box").tag("box")
                }
                .pickerStyle(.segmented)
            }
        }
        SettingBox(title: "Sound") {
            SettingMenu(title: "Audio language", value: settings.audioLang,
                        choices: [("", "As it's sent")] + PLAYER_LANGUAGES.map { ($0.code, $0.name) })
            Divider()
            SettingMenu(title: "Night sound", note: "Voices clearer, loud parts softer.", value: settings.nightSound,
                        choices: [("auto", "In the evening"), ("on", "Always"), ("off", "Off")])
        }
    }

    private var sample: some View {
        let s = prefs.settings
        let size: CGFloat = [16, 20, 25, 31][min(max(s.subSize, 0), 3)]
        return Text("أهلًا · Hello")
            .font(.system(size: size, weight: .semibold))
            .foregroundStyle(s.subColor == "yellow" ? Color(red: 1, green: 0.9, blue: 0.25) : .white)
            .shadow(color: .black, radius: s.subEdge == "box" ? 0 : 2)
            .padding(.horizontal, 8).padding(.vertical, 2)
            .background(.black.opacity(s.subEdge == "box" ? 0.63 : 0), in: RoundedRectangle(cornerRadius: 5))
    }

    // MARK: Live TV

    @ViewBuilder private var live: some View {
        SettingBox(title: "While you look around") {
            SettingToggle(title: "Live picture on top", note: "The channel you stop on plays small, without sound.", on: $livePreview)
            if livePreview {
                Divider()
                SettingToggle(title: "On mobile data too", on: $livePreviewMobile)
            }
        }
        SettingBox {
            SettingMenu(title: "Pause and rewind live TV", note: "How far back you can go.",
                        value: Binding(get: { prefs.settings.liveBuffer == "off" ? 0 : prefs.settings.liveBufferMinutes }, set: { m in
                            prefs.settings.liveBuffer = m == 0 ? "off" : "on"
                            if m > 0 { prefs.settings.liveBufferMinutes = m }
                        }),
                        choices: [(0, "Off"), (15, "15 minutes"), (30, "30 minutes"), (60, "1 hour"), (120, "2 hours")])
        }
        SettingBox(title: "The lists") {
            SettingToggle(title: "Tidy names", note: "\"AR: MBC 1 FHD\" shows as \"MBC 1\". Films and series too.", on: settings.cleanNames)
            Divider()
            SettingToggle(title: "One entry per channel", note: "Several qualities show once, and the best plays.", on: settings.mergeDuplicates)
            Divider()
            let now = library.deadNow().count
            SettingToggle(title: "Hide channels that don't work", note: now > 0 ? "For a week. Hidden now: \(now)." : "For a week, then they're tried again.",
                          on: settings.hideDead)
            if prefs.settings.hideDead && now > 0 {
                Button("Show them all again") { library.forgetDead() }.frame(minHeight: 36)
            }
        }
        SettingBox {
            let hidden = Kind.allCases.reduce(0) { $0 + library.groups($1, hidden: true).count }
            SettingLink(title: "Choose what to see", note: "Hide the live channels, films, series or countries you don't want.", value: hidden == 0 ? "All" : "\(hidden) hidden") { ChooseGroupsView() }
            if !HabitBook.seen.isEmpty && !forgotten {
                Divider()
                Button("Forget what I usually watch") { HabitBook.forget(); forgotten = true }.frame(minHeight: 44)
            }
        }
    }

    // MARK: Downloads

    @ViewBuilder private var downloads: some View {
        let d = DownloadCenter.shared
        SettingBox {
            SettingLink(title: "Downloads", value: d.usedSpace > 0 ? Offline.sizeText(d.usedSpace) : "None",
                        symbol: "arrow.down", color: .indigo) { DownloadsView() }
            Divider()
            SettingLink(title: "Recordings", symbol: "record.circle", color: .red) { RecordingsView() }
        }
        SettingBox {
            SettingToggle(title: "Download on Wi-Fi only", note: "Downloads wait while you watch, so your provider sees one stream.",
                          on: Binding(get: { prefs.settings.downloadWifiOnly }, set: {
                              prefs.settings.downloadWifiOnly = $0
                              d.networkRuleChanged()
                          }))
            if !d.items.isEmpty {
                Divider()
                Button("Delete all downloads", role: .destructive) { deletingDownloads = true }.frame(minHeight: 44)
            }
        }
        .confirmationDialog("Delete all downloads?", isPresented: $deletingDownloads, titleVisibility: .visible) {
            Button("Delete all", role: .destructive) { d.deleteAll() }
        }
    }

    // MARK: Look

    /// What Automatic goes by. A signing tool can mark the copy it installs "always light" (or dark): iOS then tells
    /// the app that whatever the iPhone is set to, and nothing in the app can see past it.
    private var automatic: String {
        let marked = (Bundle.main.object(forInfoDictionaryKey: "UIUserInterfaceStyle") as? String ?? "").lowercased()
        if marked == "light" || marked == "dark" {
            return "This copy was installed marked always \(marked), so Automatic stays \(marked). Pick one here, or install it again with its Appearance on Default."
        }
        return "Light or dark as your \(Device.word) is: \(scheme == .dark ? "dark" : "light") now."
    }

    @ViewBuilder private var look: some View {
        SettingBox(title: "Light or Dark") {
            Picker("Light or Dark", selection: settings.themeMode) {
                Text("Automatic").tag("auto"); Text("Light").tag("light"); Text("Dark").tag("dark")
            }
            .pickerStyle(.segmented)
            if prefs.settings.themeMode == "auto" {
                Text(automatic).font(.footnote).foregroundStyle(.secondary).fixedSize(horizontal: false, vertical: true)
            }
        }
        SettingBox(title: "Colour") {
            HStack(spacing: 0) {
                ForEach(Accents.all, id: \.key) { a in
                    let on = prefs.settings.accent == a.key
                    Button { prefs.settings.accent = a.key } label: {
                        Circle().fill(Accents.color(a.key)).padding(5)
                            .overlay(Circle().strokeBorder(on ? Color.primary : .clear, lineWidth: 2.5))
                            .overlay { if on { Image(systemName: "checkmark").font(.footnote.weight(.black)).foregroundStyle(.white) } }
                            .frame(maxWidth: 44).frame(height: 44)
                            .frame(maxWidth: .infinity)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(a.name)
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
        }
        SettingBox(title: "Opens on") {
            Picker("Opens on", selection: settings.startOn) { Text("Home").tag("home"); Text("Live TV").tag("live") }
                .pickerStyle(.segmented)
        }
        SettingBox {
            SettingLink(title: "Home rows", note: "Put them in your order, and hide the ones you don't want.") { HomeRowsPage() }
            Divider()
            SettingLink(title: "Tab bar", note: "Put the buttons at the bottom in your order.") { TabBarSettings() }
        }
    }

    // MARK: PIN and Kids

    @ViewBuilder private var lock: some View {
        SettingBox(title: "PIN", note: lockNote) {
            Button(prefs.settings.pin.isEmpty ? "Set a PIN" : "Change or remove the PIN") { settingPin = true }.frame(minHeight: 40)
            if !prefs.settings.pin.isEmpty {
                Divider()
                SettingToggle(title: "Lock adult groups", on: settings.lockAdult)
                if let face = Biometrics.name {
                    Divider()
                    SettingToggle(title: "Open with \(face)", on: settings.unlockWithFaceID)
                }
                if prefs.unlocked {
                    Divider()
                    Button("Lock the groups again") { prefs.unlocked = false }.frame(minHeight: 40)
                }
            }
        }
        SettingBox {
            SettingLink(title: "Kids mode", note: "What they see, how long, and bedtime.", value: prefs.settings.kidsMode ? "On" : "Off") { KidsSettingsView() }
        }
    }

    private var lockNote: String {
        if prefs.settings.pin.isEmpty {
            return "With a PIN, adult groups and any group you lock open only after it. To lock a group, touch and hold it in the list."
        }
        var note = "To lock a group, touch and hold it in the list. Locked groups stay open until the app is closed. After five wrong PINs, each try waits 30 seconds."
        if prefs.settings.unlockWithFaceID, let face = Biometrics.name {
            note += " Anyone whose \(face == "Touch ID" ? "finger" : "face") opens this \(Device.word) can open them too."
        }
        return note
    }

    // MARK: The rest

    @ViewBuilder private var alerts: some View {
        SettingBox {
            SettingLink(title: "Prayer times", note: "A reminder over what you watch, or a pause.",
                        value: ["remind": "Remind me", "pause": "And pause"][prefs.settings.prayerMode] ?? "Off",
                        symbol: "moon.stars.fill", color: .teal) { PrayerSettingsView() }
            Divider()
            SettingLink(title: "Alerts for words", note: "Told when your team or show is on the guide.",
                        value: prefs.settings.alertWords.isEmpty ? "Off" : "\(prefs.settings.alertWords.count)",
                        symbol: "text.magnifyingglass", color: .orange) { AlertWordsView() }
        }
    }

    @ViewBuilder private var devices: some View {
        SettingBox {
            SettingLink(title: "iCloud", note: "The same everywhere on your iPhones and iPads.",
                        value: CloudSync.shared.on ? "On" : "Off", symbol: "icloud.fill", color: .blue) { CloudView() }
            Divider()
            SettingLink(title: "Your devices", note: "Keep in step with an Android phone or TV, or copy once.",
                        value: AutoSync.shared.linked ? "In step" : "", symbol: "arrow.left.arrow.right", color: .mint) { DevicesView() }
            Divider()
            SettingLink(title: "TV Remote", note: "This \(Device.word) as the TV's remote.", value: TVRemoteLink.shared.paired ? "Paired" : "",
                        symbol: "appletvremote.gen4.fill", color: .indigo) { TVRemoteView() }
            Divider()
            SettingLink(title: "Backup", note: "Everything in one file.", symbol: "externaldrive.fill", color: .gray) { BackupView() }
        }
    }

    @ViewBuilder private var connection: some View {
        SettingBox {
            SettingLink(title: "Check the connection", note: "Your internet, your provider, or the channel: which is slow?",
                        symbol: "speedometer", color: .green) { ConnectionView() }
        }
        SettingBox {
            SettingToggle(title: "Bigger buffer", note: "Fewer stops on a slow line; channels open slower.", on: settings.bigBuffer)
        }
        SettingBox(title: "Blocked servers", note: "When your internet company blocks your provider's name, it's asked for privately instead.") {
            Picker("Blocked servers", selection: $secure) {
                Text("When needed").tag("auto"); Text("Always").tag("on"); Text("Off").tag("off")
            }
            .pickerStyle(.segmented)
            .onChange(of: secure) { _, v in SecureDns.mode = v }
            if SecureDns.on && secure == "auto" {
                Label("In use now", systemImage: "checkmark.shield.fill").font(.footnote).foregroundStyle(.green)
            }
        }
    }

    @ViewBuilder private var help: some View {
        SettingBox {
            SettingLink(title: "Update", value: AppUpdate.shared.waiting.map { "New: \($0.version)" } ?? "Version \(AppUpdate.shared.installed)",
                        symbol: "arrow.down.app.fill", color: .green) { UpdateView() }
            Divider()
            Button {
                AppTips.showAgain()
                tipsBack = true
            } label: {
                HStack(spacing: 12) {
                    IconTile(symbol: "lightbulb.fill", color: .yellow)
                    SettingWords(title: "Show tips again", note: tipsBack ? "They come back the next time you open The Player." : "")
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 46)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }
}

/// Every playlist: tap one to use it, the ⓘ for its page, and when they load again.
struct PlaylistsPage: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    @State private var adding = false
    @State private var combining: CombineAsk?
    @State private var editingPlaylist: Playlist?
    @State private var removing: Playlist?

    var body: some View {
        List {
            Section {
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
            }
            if library.current != nil {
                Section {
                    NavigationLink { ChooseGroupsView() } label: { Label("Choose what to see", systemImage: "eye") }
                } footer: {
                    Text("Hide the countries, lists or kinds you don't want.")
                }
            }
            Section {
                Button { adding = true } label: { Label("Add playlist", systemImage: "plus") }
                if library.playlists.filter({ !$0.isCombined }).count >= 2 {
                    Button { combining = CombineAsk(editing: nil) } label: { Label("Combine my playlists", systemImage: "square.stack.3d.up") }
                }
            }
            Section {
                if let p = library.current {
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
                }
                Picker("Reload by itself", selection: Binding(get: { prefs.settings.autoRefreshHours }, set: { prefs.settings.autoRefreshHours = $0 })) {
                    Text("Only when I ask").tag(0)
                    ForEach([3, 6, 12, 24], id: \.self) { h in Text("Every \(h) hours").tag(h) }
                }
            } footer: {
                if library.savedAt > 0 {
                    Text("Loaded \(Date(timeIntervalSince1970: Double(library.savedAt) / 1000).formatted(.relative(presentation: .named))).")
                }
            }
        }
        .navigationTitle("Playlists")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $adding) { NavigationStack { AddPlaylistView() } }
        .sheet(item: $combining) { ask in CombineView(editing: ask.editing) }
        .sheet(item: $editingPlaylist) { p in EditPlaylistView(p) }
        .confirmationDialog("Remove \(removing?.name ?? "")?", isPresented: Binding(
            get: { removing != nil }, set: { if !$0 { removing = nil } }
        ), titleVisibility: .visible) {
            Button("Remove", role: .destructive) {
                if let p = removing { library.remove(p) }
                removing = nil
            }
        } message: {
            Text("Its saved channels are deleted from this \(Device.word).")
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
