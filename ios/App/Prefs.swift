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
        didSet { if settings != oldValue { save() } }
    }
    /// Locked groups opened with the PIN since the app was last opened.
    var unlocked = false
    /// The profile watching: "" = the main one.
    var activeProfile = UserDefaults.standard.string(forKey: "activeProfile") ?? "" {
        didSet { UserDefaults.standard.set(activeProfile, forKey: "activeProfile") }
    }
    /// "Who's watching?" is asked when the app opens and profiles are on.
    var askWho = false

    /// The name of the profile watching.
    var activeName: String {
        settings.profiles.first { $0.id == activeProfile }?.name ?? settings.mainProfileName
    }

    @ObservationIgnored private let file: URL

    private init() {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        let dir = base.appendingPathComponent("ThePlayer", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        file = dir.appendingPathComponent("settings.json")
        if let data = try? Data(contentsOf: file), let s = try? JSONDecoder().decode(AppSettings.self, from: data) {
            settings = s
        } else {
            settings = AppSettings()
        }
        if !settings.profiles.contains(where: { $0.id == activeProfile }) { activeProfile = "" }
        askWho = settings.profilesOn && !settings.profiles.isEmpty
        #if DEBUG
        if DemoData.on {
            settings = AppSettings()
            askWho = false
            activeProfile = ""
            if UserDefaults.standard.bool(forKey: "demoProfiles") {
                settings.profilesOn = true
                settings.mainProfileName = "Ahmed"
                settings.profiles = [Profile(id: "p1", name: "Sara", color: 0), Profile(id: "p2", name: "Omar", color: 1), Profile(id: "p3", name: "Mona", color: 2)]
                askWho = true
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
        if let data = try? JSONEncoder().encode(settings) {
            try? data.write(to: file, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        }
    }

    var colorScheme: ColorScheme? {
        switch settings.themeMode {
        case "light": .light
        case "dark": .dark
        default: nil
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
