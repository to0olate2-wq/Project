import AVFoundation
import SwiftUI

@main
struct ThePlayerApp: App {
    @State private var library = Library.shared

    init() {
        // Plays with the ring/silent switch on, in the background and in picture in picture.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(library)
                .preferredColorScheme(.dark)
                .tint(Theme.accent)
        }
    }
}

enum Theme {
    static let accent = Color(red: 1, green: 0x4F / 255, blue: 0x2E / 255)
    static let ink = Color(red: 0x14 / 255, green: 0x12 / 255, blue: 0x11 / 255)
}
