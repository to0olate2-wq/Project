import Foundation
import LocalAuthentication
import Observation
import PlayerCore

/// Today's kids screen time on this iPhone (Android's `KidsClock`): minutes watched, minutes a grown-up
/// added, "no limit today" and bedtime lifted for tonight. A new day starts afresh.
@Observable
@MainActor
final class KidsClock {
    static let shared = KidsClock()

    /// Why the Kids profile was just stopped (the main screen shows its page); nil when it's closed.
    var blocked: KidsTime.Block?

    @ObservationIgnored private let store = UserDefaults.standard
    /// Watched but not yet written down (written every 15 seconds).
    @ObservationIgnored private var pendingMs: Int64 = 0

    private init() {
        #if DEBUG
        if DemoData.on, let b = UserDefaults.standard.string(forKey: "demoKidsBlock") { blocked = KidsTime.Block(rawValue: b) }
        #endif
    }

    nonisolated static func nowMs() -> Int64 { Int64((Date().timeIntervalSince1970 * 1000).rounded()) }

    /// "yyyyMMdd:value" kept only for today.
    private func todays(_ key: String, _ now: Int64) -> Int64 {
        guard let v = store.string(forKey: "kids." + key) else { return 0 }
        let bits = v.split(separator: ":", maxSplits: 1)
        guard bits.count == 2, bits[0] == KidsTime.day(now) else { return 0 }
        return Int64(bits[1]) ?? 0
    }

    private func putToday(_ key: String, _ value: Int64, _ now: Int64) {
        store.set("\(KidsTime.day(now)):\(value)", forKey: "kids." + key)
    }

    func usedMs(_ now: Int64 = KidsClock.nowMs()) -> Int64 { todays("used", now) + pendingMs }

    /// [ms] more watched in the Kids profile.
    func watched(_ ms: Int64) {
        pendingMs += ms
        if pendingMs >= 15_000 { flush() }
    }

    func flush(_ now: Int64 = KidsClock.nowMs()) {
        guard pendingMs > 0 else { return }
        putToday("used", todays("used", now) + pendingMs, now)
        pendingMs = 0
    }

    func state(_ s: AppSettings, _ now: Int64 = KidsClock.nowMs()) -> KidsTime.State {
        KidsTime.state(
            usedMs: usedMs(now), dailyMinutes: s.kidsDailyMinutes, extraMinutes: Int(todays("extra", now)),
            unlimitedToday: store.string(forKey: "kids.unlimited") == KidsTime.day(now),
            minute: KidsTime.minuteOfDay(now), bedtime: s.kidsBedtime, wake: s.kidsWakeUp,
            bedtimeLifted: now < Int64(store.double(forKey: "kids.bedtimeLiftedUntil")))
    }

    /// Kids watching now, and something stops them: show why.
    func stop(_ block: KidsTime.Block) {
        flush()
        blocked = block
    }

    func dismiss() { blocked = nil }

    /// A grown-up added [minutes] for today.
    func addTime(_ minutes: Int) {
        let now = Self.nowMs()
        putToday("extra", todays("extra", now) + Int64(minutes), now)
        blocked = nil
    }

    func unlimitedToday() {
        store.set(KidsTime.day(Self.nowMs()), forKey: "kids.unlimited")
        blocked = nil
    }

    /// Bedtime off until the next wake-up time.
    func liftBedtime(_ s: AppSettings) {
        store.set(Double(KidsTime.nextWake(after: Self.nowMs(), wake: s.kidsWakeUp)), forKey: "kids.bedtimeLiftedUntil")
        blocked = nil
    }

    /// Today's count back to nothing (Settings).
    func resetToday() {
        pendingMs = 0
        for k in ["used", "extra", "unlimited", "bedtimeLiftedUntil"] { store.removeObject(forKey: "kids." + k) }
        blocked = nil
    }
}

/// What the open player is doing, for the Kids profile's clock: each player says so while it is on screen.
@MainActor
enum PlayState {
    static var playing: () -> Bool = { false }
    /// Milliseconds left in the film or episode (nil: live, or not known yet).
    static var left: () -> Int64? = { nil }
    /// Where it is, in ms (nil: not known yet).
    static var position: () -> Int64? = { nil }
    /// Go to a point, in ms (Skip intro).
    static var seek: (Int64) -> Void = { _ in }
    /// Told when the person jumps ahead or back in a film or episode (from, to, in ms): the player screen
    /// learns a show's intro from it.
    static var jumped: (Int64, Int64) -> Void = { _, _ in }
    /// The player gave up on what it was opening (everything was tried).
    static var failed: () -> Bool = { false }
    /// Pauses what's playing (a prayer time).
    static var pause: () -> Void = {}
    /// Carries on after a pause (the pause page's Resume).
    static var resume: () -> Void = {}
    /// Stream info: the picture's size, its kind, the rate and the player in use (lines of label and value).
    static var info: () -> [(String, String)] = { [] }
    /// How long what's playing took to start, in ms (Stream info).
    static var startedIn: Int?
    /// The player that set these, so one closing after the next one opened leaves them be.
    private static var owner: ObjectIdentifier?

    static func set(_ by: AnyObject, playing: @escaping () -> Bool, left: @escaping () -> Int64?,
                    position: @escaping () -> Int64? = { nil }, seek: @escaping (Int64) -> Void = { _ in },
                    failed: @escaping () -> Bool = { false }, pause: @escaping () -> Void = {},
                    resume: @escaping () -> Void = {}) {
        owner = ObjectIdentifier(by)
        Self.failed = failed
        Self.pause = pause
        Self.resume = resume
        Self.playing = playing
        Self.left = left
        Self.position = position
        Self.seek = seek
        Self.info = { [] }
    }

    static func clear(_ by: AnyObject) {
        guard owner == ObjectIdentifier(by) else { return }
        owner = nil
        playing = { false }
        left = { nil }
        position = { nil }
        seek = { _ in }
        failed = { false }
        pause = {}
        resume = {}
        info = { [] }
    }
}

/// Face ID (or Touch ID) in place of the PIN, when it's switched on in Settings.
enum Biometrics {
    /// "Face ID", "Touch ID" or nil when this iPhone has neither set up.
    static var name: String? {
        let c = LAContext()
        guard c.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil) else { return nil }
        switch c.biometryType {
        case .faceID: return "Face ID"
        case .touchID: return "Touch ID"
        case .opticID: return "Optic ID"
        default: return nil
        }
    }

    /// Asks for the face (or finger); true when it matched. Never falls back to the iPhone's passcode,
    /// which children often know.
    static func check(_ reason: String) async -> Bool {
        let c = LAContext()
        c.localizedFallbackTitle = ""
        guard c.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: nil) else { return false }
        return (try? await c.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, localizedReason: reason)) ?? false
    }
}
