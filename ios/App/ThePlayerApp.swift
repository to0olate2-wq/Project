import AVFoundation
import SwiftUI

@main
struct ThePlayerApp: App {
    @State private var library = Library.shared
    @State private var prefs = Prefs.shared

    init() {
        // Plays with the ring/silent switch on, in the background and in picture in picture.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(library)
                .environment(prefs)
                .preferredColorScheme(prefs.colorScheme)
                .tint(Theme.accent)
        }
    }
}

enum Theme {
    /// The accent colour picked in Settings.
    @MainActor static var accent: Color { Accents.color(Prefs.shared.settings.accent) }
    static let ink = Color(red: 0x14 / 255, green: 0x12 / 255, blue: 0x11 / 255)
}
