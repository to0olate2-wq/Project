import Foundation
import PlayerCore

/// Fit, Stretch or Zoom, kept for each channel, film or series (Zoom on one used to change them all). What isn't picked
/// for one follows Settings.
@MainActor
enum PictureSize {
    static let names = ["Fit", "Stretch", "Zoom"]
    private static let store = "pictureSizes"
    private static var own: [String: Int] = UserDefaults.standard.dictionary(forKey: store) as? [String: Int] ?? [:]
    /// The order they were picked in, so the oldest go first.
    private static var order: [String] = UserDefaults.standard.stringArray(forKey: store + "Order") ?? []

    static func of(_ key: String) -> Int { own[key] ?? Prefs.shared.settings.aspect }

    static func set(_ key: String, _ size: Int) {
        guard !key.isEmpty else { Prefs.shared.settings.aspect = size; return }
        order.removeAll { $0 == key }
        if size == Prefs.shared.settings.aspect {
            own[key] = nil
        } else {
            own[key] = size
            order.append(key)
        }
        if order.count > 400 { own[order.removeFirst()] = nil }
        save()
    }

    /// "Use Zoom for everything".
    static func everywhere(_ size: Int) {
        Prefs.shared.settings.aspect = size
        own = [:]
        order = []
        save()
    }

    private static func save() {
        UserDefaults.standard.set(own, forKey: store)
        UserDefaults.standard.set(order, forKey: store + "Order")
    }
}
