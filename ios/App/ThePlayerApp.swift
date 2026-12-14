import PlayerCore
import AVFoundation
import CoreSpotlight
import SwiftUI

@main
struct ThePlayerApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var delegate
    @Environment(\.scenePhase) private var phase
    @State private var library = Library.shared
    @State private var prefs = Prefs.shared

    init() {
        // Plays with the ring/silent switch on, in the background and in picture in picture.
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
        Avatars.photoDir = ProfilePhotos.dir
        CastCenter.setUp()
        BrandFont.setUp()
        BrandFont.styleBars(Look.current)
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(library)
                .environment(prefs)
                // Aura is always dark (as on Android).
                .preferredColorScheme(prefs.settings.appLook == Look.aura.rawValue ? .dark : prefs.colorScheme)
                .tint(Theme.accent)
                .onContinueUserActivity(CSSearchableItemActionType) { Spotlight.handle($0) }
                .task {
                    _ = DownloadCenter.shared // picks up downloads iOS carried on while the app was closed
                    _ = RecordCenter.shared // starts recordings that are due
                }
                .onOpenURL { url in
                    // A playlist file opened with The Player from Files, Mail or Safari.
                    if url.isFileURL { library.openedFile = url }
                }
        }
        .onChange(of: phase) { _, now in
            if now == .active {
                Task { await FollowCenter.check(library) }
                PrayerCenter.plan()
                RamadanNow.plan()
            }
            if now == .background {
                QuickActions.update()
                Spotlight.update()
                BackgroundRefresh.ask()
            }
        }
        .backgroundTask(.appRefresh(BackgroundRefresh.id)) {
            await BackgroundRefresh.run()
        }
    }
}

enum Theme {
    /// The accent colour picked in Settings.
    @MainActor static var accent: Color { Accents.color(Prefs.shared.settings.accent) }
    static let ink = Color(red: 0x14 / 255, green: 0x12 / 255, blue: 0x11 / 255)
}
