import PlayerCore
import SwiftUI

struct RootView: View {
    @Environment(Library.self) private var library
    @Environment(Prefs.self) private var prefs
    /// The tab open at start: Home, or the one the screenshots pick with the launch argument "-tab" (3 = Settings,
    /// which opens over Home).
    @State private var tab = RootView.startTab
    @State private var startedSettings = false

    private static var startTab: Int {
        let d = UserDefaults.standard
        let t = d.object(forKey: "tab") == nil ? 5 : d.integer(forKey: "tab")
        return [0, 1, 2, 4, 5].contains(t) ? t : 5
    }

    var body: some View {
        @Bindable var library = library
        content
            .fullScreenCover(item: $library.requested) { ch in PlayerScreen(channel: ch) }
            .sheet(isPresented: Binding(get: { library.openedFile != nil }, set: { if !$0 { library.openedFile = nil } })) {
                NavigationStack { AddPlaylistView(initialFile: library.openedFile) }
            }
            .fullScreenCover(isPresented: Binding(get: { prefs.askWho && !library.playlists.isEmpty && library.openedFile == nil },
                                                  set: { if !$0 { prefs.askWho = false } })) {
                WhoView()
            }
            .onChange(of: library.wantedTab) { _, t in
                if let t { tab = t; library.wantedTab = nil }
            }
            .onChange(of: prefs.kidsActive) { _, on in if on { prefs.settingsOpen = false } }
            .sheet(isPresented: Binding(get: { prefs.settingsOpen && !library.playlists.isEmpty }, set: { prefs.settingsOpen = $0 })) {
                Group {
                    if prefs.kidsActive && !prefs.kidsSettingsOpen { KidsLockView() } else { SettingsView() }
                }
            }
            .fullScreenCover(isPresented: Binding(get: { prefs.addonsOpen && !prefs.kidsActive }, set: { prefs.addonsOpen = $0 })) {
                AddonsPortal()
            }
            .task {
                guard !startedSettings else { return }
                startedSettings = true
                let d = UserDefaults.standard
                if d.object(forKey: "tab") != nil && d.integer(forKey: "tab") == 3 { prefs.settingsOpen = true }
                #if DEBUG
                if d.bool(forKey: "addons") { prefs.addonsOpen = true }
                #endif
            }
            // Kids screen time is up, or it's bedtime: a friendly page over everything.
            .fullScreenCover(isPresented: Binding(get: { KidsClock.shared.blocked != nil && prefs.kidsActive && library.requested == nil },
                                                  set: { if !$0 { KidsClock.shared.dismiss() } })) {
                KidsTimePage()
            }
    }

    @ViewBuilder private var content: some View {
        if library.playlists.isEmpty {
            NavigationStack { AddPlaylistView(firstRun: true) }
        } else {
            TabView(selection: $tab) {
                HomeView()
                    .tabItem { Label("Home", systemImage: "house") }.tag(5)
                BrowseView(kind: .live, title: "Live TV")
                    .tabItem { Label("Live TV", systemImage: "tv") }.tag(0)
                BrowseView(kind: .movie, title: "Films")
                    .tabItem { Label("Films", systemImage: "film") }.tag(1)
                BrowseView(kind: .series, title: "Series")
                    .tabItem { Label("Series", systemImage: "play.rectangle.on.rectangle") }.tag(2)
                SearchView()
                    .tabItem { Label("Search", systemImage: "magnifyingglass") }.tag(4)
            }
        }
    }
}
