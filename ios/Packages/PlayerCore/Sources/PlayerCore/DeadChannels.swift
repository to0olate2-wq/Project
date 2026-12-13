import Foundation

/// Channels that don't work (as Android's DeadChannels). A live channel that couldn't be opened after everything
/// was tried is left out of the lists once another channel plays within ten minutes: that shows it was the channel,
/// not the internet or the provider being away. It comes back by itself after a week, to be tried again, and at
/// once when it plays (from Favourites or the search). Kept on this device only.
public enum DeadChannels {
    /// A hidden channel is shown again after this long.
    public static let keep: Int64 = 7 * 24 * 3_600_000
    /// Another channel has to play within this long of the failure.
    public static let confirm: Int64 = 10 * 60_000
    /// A channel that played this lately has only hiccupped.
    public static let worked: Int64 = 30 * 60_000
    /// More failures than this waiting at once is the provider or the network, not the channels.
    public static let tooMany = 5
    static let most = 4000

    /// The channels hidden now.
    public static func hidden(_ marks: [String: Int64]?, now: Int64) -> Set<String> {
        guard let marks, !marks.isEmpty else { return [] }
        return Set(marks.filter { now - $0.value < keep }.keys)
    }

    public static func mark(_ marks: [String: Int64], _ ids: [String], now: Int64) -> [String: Int64] {
        guard !ids.isEmpty else { return marks }
        var out = marks.filter { now - $0.value < keep }
        for id in ids { out[id] = now }
        guard out.count > most else { return out }
        return Dictionary(uniqueKeysWithValues: out.sorted { $0.value > $1.value }.prefix(most).map { ($0.key, $0.value) })
    }

    /// What happened lately, in memory: which failures wait for another channel to play.
    public final class Tracker {
        private var waiting: [String: Int64] = [:]
        private var workedAt: [String: Int64] = [:]
        private var lastOk: Int64?
        private var lastOkId = ""

        public init() {}

        /// [id] couldn't be opened. The channels to hide now: itself when another channel played a moment ago,
        /// none otherwise (it waits for one to play).
        public func failed(_ id: String, now: Int64) -> [String] {
            if let w = workedAt[id], now - w < DeadChannels.worked { return [] }
            if lastOkId != id, let ok = lastOk, now - ok < DeadChannels.confirm / 3 { return [id] }
            waiting[id] = now
            return []
        }

        /// [id] plays. The channels that failed lately, now known to be the ones at fault.
        public func played(_ id: String, now: Int64) -> [String] {
            workedAt[id] = now
            lastOk = now
            lastOkId = id
            waiting[id] = nil
            let fresh = waiting.filter { now - $0.value < DeadChannels.confirm }.map(\.key).sorted()
            waiting.removeAll()
            return fresh.count > DeadChannels.tooMany ? [] : fresh
        }
    }
}
