import PlayerCore
import SwiftUI

struct RootView: View {
    @Environment(Library.self) private var library

    var body: some View {
        if library.playlists.isEmpty {
            NavigationStack { AddPlaylistView(firstRun: true) }
        } else {
            TabView {
                BrowseView(kind: .live, title: "Live TV")
                    .tabItem { Label("Live TV", systemImage: "tv") }
                BrowseView(kind: .movie, title: "Films")
                    .tabItem { Label("Films", systemImage: "film") }
                BrowseView(kind: .series, title: "Series")
                    .tabItem { Label("Series", systemImage: "play.rectangle.on.rectangle") }
                SettingsView()
                    .tabItem { Label("Settings", systemImage: "gearshape") }
            }
        }
    }
}
