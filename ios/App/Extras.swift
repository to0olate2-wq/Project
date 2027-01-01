@preconcurrency import CoreSpotlight
import PlayerCore
import SwiftUI
import UIKit
import UniformTypeIdentifiers
import UserNotifications

/// Things only an iPhone has: the menu on the app's icon, and channels in the iPhone's own search.

/// Hands the app's icon menu and Spotlight taps to the app.
final class AppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        UNUserNotificationCenter.current().delegate = NotificationTaps.shared
        return true
    }

    func application(_ application: UIApplication, configurationForConnecting session: UISceneSession,
                     options: UIScene.ConnectionOptions) -> UISceneConfiguration {
        if let item = options.shortcutItem {
            // Opened from the icon's menu: once the lists are read.
            Task { @MainActor in QuickActions.handle(item) }
        }
        let c = UISceneConfiguration(name: nil, sessionRole: session.role)
        c.delegateClass = SceneDelegate.self
        return c
    }

    /// iOS woke the app because downloads finished while it was closed.
    func application(_ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
                     completionHandler: @escaping () -> Void) {
        guard identifier == DownloadCenter.sessionId else { return completionHandler() }
        Task { @MainActor in
            DownloadCenter.shared.backgroundDone = completionHandler
        }
    }
}

final class SceneDelegate: NSObject, UIWindowSceneDelegate {
    func windowScene(_ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem,
                     completionHandler: @escaping (Bool) -> Void) {
        Task { @MainActor in
            QuickActions.handle(shortcutItem)
            completionHandler(true)
        }
    }
}

/// The menu when the app's icon is held: the last channel, two favourites and Search.
enum QuickActions {
    static let play = "app.falak.player.play"
    static let search = "app.falak.player.search"

    @MainActor static func update() {
        let lib = Library.shared
        var items: [UIApplicationShortcutItem] = []
        var seen = Set<String>()
        func add(_ ch: Channel, _ subtitle: String, _ icon: String) {
            guard seen.insert(ch.id).inserted else { return }
            items.append(UIApplicationShortcutItem(
                type: play, localizedTitle: ch.shownName, localizedSubtitle: subtitle,
                icon: UIApplicationShortcutIcon(systemImageName: icon), userInfo: ["id": ch.id as NSString]))
        }
        if let last = lib.recents(.live).first { add(last, "Last channel", "clock.arrow.circlepath") }
        for ch in lib.favorites(.live).prefix(2) { add(ch, "Favourite", "star") }
        items.append(UIApplicationShortcutItem(type: search, localizedTitle: "Search", localizedSubtitle: nil,
                                               icon: UIApplicationShortcutIcon(systemImageName: "magnifyingglass"), userInfo: nil))
        UIApplication.shared.shortcutItems = items
    }

    @MainActor static func handle(_ item: UIApplicationShortcutItem) {
        switch item.type {
        case play:
            if let id = item.userInfo?["id"] as? String { Library.shared.play(id: id) }
        case search:
            Library.shared.wantedTab = 4
        default:
            break
        }
    }
}

/// Favourite and lately watched channels in the iPhone's own search: type "BBC" on the home screen.
enum Spotlight {
    static let domain = "app.falak.player.channels"

    @MainActor static func update() {
        #if DEBUG
        if DemoData.on { return }
        #endif
        let lib = Library.shared
        var seen = Set<String>()
        let list = (lib.favorites(.live) + lib.recents(.live)).filter { seen.insert($0.id).inserted }.prefix(60)
        let items = list.map { ch -> CSSearchableItem in
            let a = CSSearchableItemAttributeSet(contentType: .content)
            a.title = ch.shownName
            a.contentDescription = ch.group.isEmpty ? "Live channel" : "Live channel · \(ch.group)"
            a.keywords = [ch.group, "TV", "live"].filter { !$0.isEmpty }
            return CSSearchableItem(uniqueIdentifier: ch.id, domainIdentifier: domain, attributeSet: a)
        }
        let index = CSSearchableIndex.default()
        index.deleteSearchableItems(withDomainIdentifiers: [domain]) { _ in
            if !items.isEmpty { index.indexSearchableItems(Array(items)) }
        }
    }

    @MainActor static func handle(_ activity: NSUserActivity) {
        if let id = activity.userInfo?[CSSearchableItemActivityIdentifier] as? String { Library.shared.play(id: id) }
    }
}
