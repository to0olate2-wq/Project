import AppIntents
import PlayerCore

/// A live channel of the open playlist, as Siri and the Shortcuts app see it.
struct ChannelEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Channel"
    static let defaultQuery = ChannelQuery()

    let id: String
    let name: String
    let group: String

    var displayRepresentation: DisplayRepresentation {
        DisplayRepresentation(title: "\(name)", subtitle: "\(group)")
    }

    init(_ ch: Channel) {
        id = ch.id
        name = ch.name
        group = ch.group
    }
}

struct ChannelQuery: EntityStringQuery {
    func entities(for identifiers: [String]) async throws -> [ChannelEntity] {
        await Library.shared.ready()
        return await MainActor.run { identifiers.compactMap { Library.shared.channel(id: $0).map(ChannelEntity.init) } }
    }

    func entities(matching string: String) async throws -> [ChannelEntity] {
        await Library.shared.ready()
        return await MainActor.run { Library.shared.findLive(string).map(ChannelEntity.init) }
    }

    /// Favourites first, then what was watched lately.
    func suggestedEntities() async throws -> [ChannelEntity] {
        await Library.shared.ready()
        return await MainActor.run {
            var seen = Set<String>()
            let list = (Library.shared.favorites(.live) + Library.shared.recents(.live)).filter { seen.insert($0.id).inserted }
            return list.prefix(30).map(ChannelEntity.init)
        }
    }
}

/// "Play BBC One in The Player".
struct PlayChannelIntent: AppIntent {
    static let title: LocalizedStringResource = "Play a channel"
    static let description = IntentDescription("Opens The Player on a live channel.")
    static let openAppWhenRun = true

    @Parameter(title: "Channel")
    var channel: ChannelEntity

    @MainActor
    func perform() async throws -> some IntentResult {
        await Library.shared.ready()
        guard let ch = Library.shared.channel(id: channel.id) else {
            throw LoadError.empty("That channel isn't in the playlist that's open.")
        }
        Library.shared.requested = ch
        return .result()
    }
}

/// "Play the last channel in The Player".
struct PlayLastChannelIntent: AppIntent {
    static let title: LocalizedStringResource = "Play the last channel"
    static let description = IntentDescription("Opens The Player on the live channel you watched last.")
    static let openAppWhenRun = true

    @MainActor
    func perform() async throws -> some IntentResult {
        await Library.shared.ready()
        guard let ch = Library.shared.recents(.live).first else {
            throw LoadError.empty("You haven't watched a channel yet.")
        }
        Library.shared.requested = ch
        return .result()
    }
}

struct PlayerShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: PlayChannelIntent(), phrases: [
            "Play \(\.$channel) in \(.applicationName)",
            "Watch \(\.$channel) on \(.applicationName)",
            "Open \(\.$channel) in \(.applicationName)",
        ], shortTitle: "Play a channel", systemImageName: "play.tv")
        AppShortcut(intent: PlayLastChannelIntent(), phrases: [
            "Play the last channel in \(.applicationName)",
            "Resume \(.applicationName)",
        ], shortTitle: "Last channel", systemImageName: "clock.arrow.circlepath")
    }
}

/// Tells Siri which channel names to listen for, after the lists change.
enum ShortcutsDonation {
    @MainActor static func update() {
        PlayerShortcuts.updateAppShortcutParameters()
    }
}
