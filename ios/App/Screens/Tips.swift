import SwiftUI
import TipKit

// Short tips, the iPhone's own way (TipKit): each points at its button the first times you're near it, and
// goes once you've used the button or closed the tip. "Show Tips Again" in Settings brings them all back.

enum AppTips {
    /// The tips were started (the screenshots run without them).
    @MainActor static var active = false

    /// Starts the tips (once, at launch). A reset asked for in Settings is done first, as iOS requires.
    static func setUp() {
        let d = UserDefaults.standard
        #if DEBUG
        // Screenshots: no tips unless asked ("-tipsOn YES" starts them as for a real user, to time them).
        if d.bool(forKey: "demo") && !d.bool(forKey: "tour") && !d.bool(forKey: "tipsOn") { return }
        if d.bool(forKey: "tour") { try? Tips.resetDatastore() }
        #endif
        let reset = d.bool(forKey: "resetTips")
        if reset { d.removeObject(forKey: "resetTips") }
        // Opening the tips' store can hold the screen for seconds the first time (measured on the simulator with
        // 120,000 items: 5 to 10 s at start), so it's done off the main thread; the tips show once it's open.
        Task.detached(priority: .utility) {
            if reset { try? Tips.resetDatastore() }
            try? Tips.configure([.displayFrequency(.immediate)])
            await MainActor.run { active = true }
        }
    }

    /// Asked from Settings: the tips come back the next time the app opens.
    static func showAgain() { UserDefaults.standard.set(true, forKey: "resetTips") }
}

/// A tip's place: nothing at all when the tips weren't started.
struct TipSlot<T: Tip>: View {
    let tip: T
    var body: some View {
        if AppTips.active { TipView(tip) }
    }
}

struct SettingsTip: Tip {
    var title: Text { Text("Your playlists and settings") }
    var message: Text? { Text("Add a playlist, lock groups with a PIN, set up kids mode and see downloads here.") }
    var image: Image? { Image(systemName: "gearshape") }
}

struct LiveTip: Tip {
    var title: Text { Text("Favourites and the TV guide") }
    var message: Text? { Text("Swipe a channel to the right to add it to Favourites. Touch and hold it for the TV guide.") }
    var image: Image? { Image(systemName: "star") }
}

struct PosterTip: Tip {
    var title: Text { Text("More on each title") }
    var message: Text? { Text("Touch and hold a poster to download it, add it to Favourites or pick another version.") }
    var image: Image? { Image(systemName: "hand.tap") }
}

struct ChannelsTip: Tip {
    var title: Text { Text("Change channel") }
    var message: Text? { Text("Use the arrows for the next channel in the group, or open the list to jump to any of them.") }
    var image: Image? { Image(systemName: "list.bullet") }
}
