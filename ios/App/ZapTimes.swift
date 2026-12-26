import Foundation

/// What each step of opening a live channel takes, for the checks on GitHub ("-zapTest YES", Documents/zap.txt).
/// Nothing in release builds.
enum ZapTimes {
    #if DEBUG
    private static let lock = NSLock()
    nonisolated(unsafe) private static var began = Date()
    nonisolated(unsafe) private static var steps: [(String, Int)] = []

    static func begin() { lock.lock(); began = Date(); steps = []; lock.unlock() }

    /// The first time each step is reached.
    static func mark(_ what: String) {
        lock.lock(); defer { lock.unlock() }
        guard !steps.contains(where: { $0.0 == what }) else { return }
        steps.append((what, Int(Date().timeIntervalSince(began) * 1000)))
    }

    static func at(_ what: String) -> Int? { lock.lock(); defer { lock.unlock() }; return steps.first { $0.0 == what }?.1 }
    static func line() -> String { lock.lock(); defer { lock.unlock() }; return steps.map { "\($0.0) \($0.1)" }.joined(separator: " | ") }
    #else
    @inline(__always) static func begin() {}
    @inline(__always) static func mark(_ what: @autoclosure () -> String) {}
    #endif
}
