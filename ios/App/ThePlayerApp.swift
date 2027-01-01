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
        AppTips.setUp()
        Timeshift.clearLeftovers()
        SecureDns.begin()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(library)
                .environment(prefs)
                // (The first pages, before there is a playlist, are dark as the mark's own ground.)
                .modifier(LightOrDark(style: library.playlists.isEmpty ? .dark : prefs.style))
                .tint(Theme.accent)
                .onContinueUserActivity(CSSearchableItemActionType) { Spotlight.handle($0) }
                .task {
                    _ = DownloadCenter.shared // picks up downloads iOS carried on while the app was closed
                    _ = RecordCenter.shared // starts recordings that are due
                    #if canImport(MobileVLCKit)
                    try? await Task.sleep(for: .seconds(2))
                    VLCModel.warm()
                    #endif
                }
                .task {
                    // What's on now moves on by itself while a page stays open.
                    while !Task.isCancelled {
                        try? await Task.sleep(for: .seconds(10))
                        if UIApplication.shared.applicationState == .active { library.tick() }
                    }
                }
                .onOpenURL { url in
                    // A playlist file opened with The Player from Files, Mail or Safari.
                    if url.isFileURL { library.openedFile = url }
                }
        }
        .onChange(of: phase) { _, now in
            if now == .active {
                LocalStream.shared.wake()
                LastPlace.forget()
                SoundWatch.shared.back()
                MiniPlayer.shared.appBack()
                AutoSync.shared.start()
                CloudSync.shared.start()
                // What can wait does: coming back to the app shows the screen first.
                Task {
                    try? await Task.sleep(for: .seconds(4))
                    guard UIApplication.shared.applicationState == .active else { return }
                    PrayerCenter.plan()
                    RamadanNow.plan()
                    library.freshen()
                    await FollowCenter.check(library)
                }
            }
            if now == .background {
                LastPlace.save(library)
                MiniPlayer.shared.appLeft()
                AutoSync.shared.stop()
                CloudSync.shared.leave()
                Disk.flush()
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
}
