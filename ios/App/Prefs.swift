import Foundation
import Observation
import PlayerCore
import SwiftUI
import UIKit

/// The app's settings, saved on this iPhone (Application Support/ThePlayer/settings.json).
@Observable
@MainActor
final class Prefs {
    static let shared = Prefs()

    var settings: AppSettings {
        didSet {
            if settings != oldValue {
                if settings.listsDiffer(oldValue) { settingsVersion &+= 1 }
                if settings.cleanNames != oldValue.cleanNames { Channel.tidiesTitles = settings.cleanNames; tidiesNames = settings.cleanNames }
                save()
            }
        }
    }
    /// Settings → Live TV → Tidy names: the pages are made again when it changes.
    private(set) var tidiesNames = true
    /// Goes up with each change that shows or hides groups: the lists are made again then. (Any change did it before:
    /// a subtitle size or a learned intro made every list of 100,000 titles again while the screen waited.)
    private(set) var settingsVersion = 0
    /// Locked groups opened with the PIN since the app was last opened.
    var unlocked = false
    /// The profile watching: "" = the main one.
    var activeProfile = UserDefaults.standard.string(forKey: "activeProfile") ?? "" {
        didSet { UserDefaults.standard.set(activeProfile, forKey: "activeProfile") }
    }
    /// "Who's watching?" is asked when the app opens and profiles or kids mode are on.
    var askWho = false
    /// Kids mode: Settings opened with the PIN, until Settings is closed.
    var kidsSettingsOpen = false
    /// Settings is open (from the button at the top right of each tab).
    var settingsOpen = false {
        didSet { if !settingsOpen { kidsSettingsOpen = false } }
    }

    /// The Kids profile is the one watching.
    var kidsActive: Bool { settings.kidsMode && activeProfile == KIDS_PROFILE }

    /// The name of the profile watching.
    var activeName: String {
        if kidsActive { return "Kids" }
        return settings.profiles.first { $0.id == activeProfile }?.name ?? settings.mainProfileName
    }

    /// [id]: "" the main profile, [KIDS_PROFILE], or one of the other profiles.
    func choose(_ id: String) {
        KidsClock.shared.dismiss()
        if id == KIDS_PROFILE {
            // Groups opened with the PIN close again for the children.
            unlocked = false
        }
        kidsSettingsOpen = false
        activeProfile = id
        askWho = false
    }

    /// Kids mode on adds the Kids profile; off takes it away (back to the main profile if it was on).
    func setKidsMode(_ on: Bool) {
        settings.kidsMode = on
        if !on {
            if activeProfile == KIDS_PROFILE { activeProfile = "" }
            KidsClock.shared.dismiss()
        }
    }

    @ObservationIgnored private let file: URL

    private init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let dir = base.appendingPathComponent("ThePlayer", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        file = dir.appendingPathComponent("settings.json")
        if let s = Disk.read(AppSettings.self, file) {
            settings = s
        } else {
            settings = AppSettings()
        }
        // Tidy names and one entry per channel are on, as on Android (on since 9.3 there): turned on once for a
        // phone that saved them off before they were the default; a later switch-off stays.
        if !UserDefaults.standard.bool(forKey: "tidyOnOnce") {
            UserDefaults.standard.set(true, forKey: "tidyOnOnce")
            settings.cleanNames = true
            settings.mergeDuplicates = true
        }
        // Subtitles are on from the start: turned on once for a phone that saved them off before that; a later
        // switch-off stays.
        if !UserDefaults.standard.bool(forKey: "subtitlesOnOnce") {
            UserDefaults.standard.set(true, forKey: "subtitlesOnOnce")
            settings.subtitlesOn = true
            if settings.subtitleLang == "en" {
                settings.subtitleLang = firstSubtitleLanguage(Locale.preferredLanguages, region: Locale.current.region?.identifier)
            }
        }
        Channel.tidiesTitles = settings.cleanNames
        tidiesNames = settings.cleanNames
        let known = settings.profiles.contains { $0.id == activeProfile } || (settings.kidsMode && activeProfile == KIDS_PROFILE)
        if !known { activeProfile = "" }
        askWho = settings.kidsMode || (settings.profilesOn && !settings.profiles.isEmpty)
        #if DEBUG
        if DemoData.on {
            settings = AppSettings()
            askWho = false
            activeProfile = ""
            if UserDefaults.standard.bool(forKey: "demoProfiles") {
                settings.profilesOn = true
                settings.mainProfileName = "Ahmed"
                settings.profiles = [Profile(id: "p1", name: "Sara", color: 0), Profile(id: "p2", name: "Omar", color: 1), Profile(id: "p3", name: "Mona", color: 2)]
                askWho = !UserDefaults.standard.bool(forKey: "pickAvatar")
            }
            if UserDefaults.standard.bool(forKey: "demoKids") {
                settings.pin = "1234"
                settings.kidsMode = true
                settings.kidsDailyMinutes = 60
                settings.kidsBedtime = 20 * 60
                settings.kidsGroups[DemoData.playlist.id] = ["Kids"]
                activeProfile = KIDS_PROFILE
                askWho = UserDefaults.standard.bool(forKey: "demoProfiles")
            }
            if let mode = UserDefaults.standard.string(forKey: "themeMode") { settings.themeMode = mode }
            if UserDefaults.standard.bool(forKey: "demoPin") {
                settings.pin = "1234"
                settings.setLocked("Sports", in: DemoData.playlist.id, true)
            }
        }
        #endif
    }

    private func save() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        let now = settings, file = self.file
        Disk.write("settings") {
            if let data = try? JSONEncoder().encode(now) {
                try? data.write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
            }
        }
    }

    var style: UIUserInterfaceStyle {
        switch settings.themeMode {
        case "light": .light
        case "dark": .dark
        default: .unspecified
        }
    }
}

/// Settings → Look → Light or Dark, asked of the app's window itself. SwiftUI's own preferredColorScheme could keep the
/// mode it began with: on Automatic the iPhone went dark in the evening and the app stayed white (Ahmed, Dec 29).
struct LightOrDark: ViewModifier {
    let style: UIUserInterfaceStyle

    func body(content: Content) -> some View {
        content.background(Setter(style: style).allowsHitTesting(false).accessibilityHidden(true))
    }

    private struct Setter: UIViewRepresentable {
        let style: UIUserInterfaceStyle
        func makeUIView(context: Context) -> Holder { Holder() }
        func updateUIView(_ view: Holder, context: Context) { view.style = style }
    }

    private final class Holder: UIView {
        var style = UIUserInterfaceStyle.unspecified { didSet { apply() } }
        override func didMoveToWindow() { super.didMoveToWindow(); apply() }
        private func apply() {
            guard let window, window.overrideUserInterfaceStyle != style else { return }
            window.overrideUserInterfaceStyle = style
        }
    }
}

/// The accent colours, as Android's (a brighter one on dark, a deeper one on light).
enum Accents {
    static let all: [(key: String, name: String, dark: UInt32, light: UInt32)] = [
        ("orange", "Orange", 0xFF5A3C, 0xDC3A1C),
        ("red", "Red", 0xFF4D5E, 0xD01F35),
        ("pink", "Pink", 0xFF5FA2, 0xCC2A72),
        ("purple", "Purple", 0xB384FF, 0x7446D1),
        ("blue", "Blue", 0x4FA3FF, 0x1B68CF),
        ("teal", "Teal", 0x2CCBC0, 0x0B857D),
        ("green", "Green", 0x4CD787, 0x168A4C),
    ]

    static func color(_ key: String) -> Color {
        let a = all.first { $0.key == key } ?? all[0]
        return Color(UIColor { t in t.userInterfaceStyle == .light ? rgb(a.light) : rgb(a.dark) })
    }

    private static func rgb(_ v: UInt32) -> UIColor {
        UIColor(red: CGFloat((v >> 16) & 0xFF) / 255, green: CGFloat((v >> 8) & 0xFF) / 255,
                blue: CGFloat(v & 0xFF) / 255, alpha: 1)
    }
}

extension AppSettings {
    /// Whether the lists show other groups than with [old].
    func listsDiffer(_ old: AppSettings) -> Bool {
        hiddenGroups != old.hiddenGroups || lockedGroups != old.lockedGroups || pin != old.pin || lockAdult != old.lockAdult
            || kidsGroups != old.kidsGroups || kidsMode != old.kidsMode
    }
}

/// Small files written one after another away from the screen; of several waiting for the same file only the last is
/// written. The app leaving the screen waits for them ([flush]).
enum Disk {
    private static let queue = DispatchQueue(label: "app.falak.player.disk", qos: .utility)
    private static let lock = NSLock()
    nonisolated(unsafe) private static var waiting: [String: @Sendable () -> Void] = [:]

    static func write(_ name: String, _ work: @escaping @Sendable () -> Void) {
        lock.lock()
        let first = waiting[name] == nil
        waiting[name] = work
        lock.unlock()
        guard first else { return }
        queue.asyncAfter(deadline: .now() + 0.25) { run(name) }
    }

    private static func run(_ name: String) {
        lock.lock()
        let work = waiting.removeValue(forKey: name)
        lock.unlock()
        work?()
    }

    /// [file] as it was saved; when it can't be understood, the copy of the last one that could. (Reading it as empty and
    /// saving that would lose every playlist and favourite.)
    static func read<T: Decodable>(_ type: T.Type, _ file: URL) -> T? {
        let spare = file.appendingPathExtension("last")
        if let data = try? Data(contentsOf: file), let v = try? JSONDecoder().decode(type, from: data) {
            queue.async { try? data.write(to: spare, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]) }
            return v
        }
        return (try? Data(contentsOf: spare)).flatMap { try? JSONDecoder().decode(type, from: $0) }
    }

    /// Everything waiting is written now.
    static func flush() {
        lock.lock()
        let names = Array(waiting.keys)
        lock.unlock()
        queue.sync { for n in names { run(n) } }
    }
}
