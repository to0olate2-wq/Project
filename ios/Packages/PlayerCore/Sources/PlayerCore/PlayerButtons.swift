import Foundation

/// The player's buttons: which stand on the picture and in what order, and which wait under More. Channels and films each
/// have their own; both can be arranged by the person.
public enum PlayerButton: String, CaseIterable, Sendable {
    case subtitles, channels, sound, picture, record, multiview, speed, episodes, sleep, comeBack, about

    /// At most this many beside More.
    public static let most = 5

    public static func all(live: Bool) -> [PlayerButton] {
        live ? [.subtitles, .channels, .sound, .picture, .record, .multiview, .sleep, .comeBack, .about]
            : [.subtitles, .sound, .speed, .episodes, .picture, .sleep, .about]
    }

    public static func standard(live: Bool) -> [PlayerButton] {
        live ? [.subtitles, .channels, .sound, .picture] : [.subtitles, .sound, .speed, .episodes]
    }

    /// The ones on the picture, from what was saved (nil: as it comes; what isn't known any more is left out).
    public static func bar(_ saved: [String]?, live: Bool) -> [PlayerButton] {
        guard let saved else { return standard(live: live) }
        let may = Set(all(live: live))
        var out: [PlayerButton] = []
        for s in saved { if let b = PlayerButton(rawValue: s), may.contains(b), !out.contains(b), out.count < most { out.append(b) } }
        return out
    }

    /// The rest, under More.
    public static func rest(_ bar: [PlayerButton], live: Bool) -> [PlayerButton] { all(live: live).filter { !bar.contains($0) } }

    /// Held upright there is less room and the channels are listed below already: the first four that can be used now.
    public static func upright(_ bar: [PlayerButton], live: Bool, usable: (PlayerButton) -> Bool) -> [PlayerButton] {
        Array((bar + rest(bar, live: live)).filter { $0 != .channels && $0 != .about && $0 != .comeBack && usable($0) }.prefix(4))
    }
}
