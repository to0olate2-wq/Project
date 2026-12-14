import Foundation

/// Profile pictures: Android's original cartoon characters (drawn for the app from shapes; the same pictures, as
/// "avatar_<key>" in the app's images). A new profile gets one at random that no other profile has; one without a
/// pick gets a steady one from its id, worked out as Android does, so a profile shows the same picture on both.
public enum Avatars {
    public static let keys = [
        "fox", "bear", "cat", "owl", "frog", "robot", "alien", "penguin", "bunny", "monster", "lion", "octopus", "ghost",
        "astronaut", "pirate", "wizard", "ninja", "viking", "chef", "dragon", "unicorn", "tiger", "koala", "shark", "dino",
    ]

    /// The steady pick counts only the first 13 (Android's first set), so it stays the same as more are added.
    private static let first = 13

    /// The Kids profile's picture when none was picked.
    public static let kidsDefault = "octopus"

    /// Your own photo: "photo:<file>" in [photoDir] (set at start). The file stays on the iPhone it was picked on;
    /// other devices show the profile's cartoon (as on Android).
    public static let photo = "photo:"
    nonisolated(unsafe) public static var photoDir: URL?

    public static func photoFile(_ key: String) -> URL? {
        guard key.hasPrefix(photo), let dir = photoDir else { return nil }
        let name = String(key.dropFirst(photo.count))
        guard !name.isEmpty, !name.contains("/"), !name.hasPrefix(".") else { return nil }
        let url = dir.appendingPathComponent(name)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    /// One of ours, or a photo that is on this iPhone.
    public static func usable(_ key: String) -> Bool { keys.contains(key) || photoFile(key) != nil }

    /// [chosen] when it is one of ours, else a steady pick from [id].
    public static func of(_ id: String, chosen: String = "") -> String {
        if usable(chosen) { return chosen }
        let h = javaHash("avatar:" + id)
        let i = ((Int(h) % first) + first) % first
        return keys[i]
    }

    /// A random one, not among [taken] while any is left.
    public static func random(taken: [String]) -> String {
        let free = keys.filter { !taken.contains($0) }
        return (free.isEmpty ? keys : free).randomElement() ?? keys[0]
    }

    /// Every profile's picture: id ("" = main, KIDS_PROFILE) -> key. Picked ones as picked; the others a steady one
    /// from their id, moved on to the next free one when another profile has it (as Android's Avatars.all).
    public static func all(_ s: AppSettings) -> [String: String] {
        var picked: [(String, String)] = [("", s.mainAvatar)]
        picked += s.profiles.map { ($0.id, $0.avatar) }
        picked.append((KIDS_PROFILE, s.kidsAvatar.isEmpty ? kidsDefault : s.kidsAvatar))
        var out: [String: String] = [:]
        var used: [String] = []
        for (id, key) in picked where usable(key) && out[id] == nil {
            out[id] = key
            used.append(key)
        }
        for (id, _) in picked where out[id] == nil {
            let start = keys.firstIndex(of: of(id)) ?? 0
            let free = keys.indices.map { keys[(start + $0) % keys.count] }.first { !used.contains($0) } ?? keys[start]
            out[id] = free
            used.append(free)
        }
        return out
    }

    /// Java's String.hashCode (UTF-16, wrapping), which Android's steady pick uses.
    static func javaHash(_ s: String) -> Int32 {
        var h: Int32 = 0
        for u in s.utf16 { h = h &* 31 &+ Int32(u) }
        return h
    }
}
