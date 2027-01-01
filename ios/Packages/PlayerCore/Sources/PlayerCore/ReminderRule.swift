import Foundation

/// What a reminder does when its programme starts while the app is on the screen (Ahmed picked it from a list, Jan 2027).
public enum ReminderRule: Equatable, Sendable {
    /// That channel plays already.
    case nothing
    /// Something that shouldn't be cut off by itself (a film, a recording, several screens): only asked.
    case ask
    /// Ten seconds are counted, then it changes to the channel.
    case count

    public static let seconds = 10

    public static func of(channel: String, playing: Channel?, recording: Bool, several: Bool) -> ReminderRule {
        if recording || several { return .ask }
        guard let playing else { return .count }
        if playing.kind != .live { return .ask }
        return playing.id == channel ? .nothing : .count
    }
}
