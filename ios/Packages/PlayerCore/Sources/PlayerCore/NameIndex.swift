import Foundation

/// A list's names ready to be searched: folded once (`Search.fold`), one after another in one block of memory. A search
/// over 200,000 names then takes a few milliseconds instead of folding every name again at each letter typed.
public struct NameIndex: Sendable {
    private let bytes: [UInt8]
    /// Where each name begins; one more at the end.
    private let starts: [Int32]
    public var count: Int { starts.count - 1 }

    public init(_ names: [String], cores: Int = 4) {
        // Folding spreads over the cores: it's the slow part, once for each list.
        let parts = max(1, min(ProcessInfo.processInfo.activeProcessorCount, names.count / 5_000 + 1, cores))
        let size = (names.count + parts - 1) / parts
        let made = Made(parts)
        DispatchQueue.concurrentPerform(iterations: parts) { n in
            let from = min(n * size, names.count), to = min(from + size, names.count)
            var b: [UInt8] = []
            var s: [Int32] = []
            b.reserveCapacity((to - from) * 28)
            s.reserveCapacity(to - from)
            for i in from ..< to {
                s.append(Int32(b.count))
                Search.appendFolded(names[i], to: &b)
                b.append(0)
            }
            made.put(n, b, s)
        }
        var all: [UInt8] = [], at: [Int32] = []
        all.reserveCapacity(made.bytes.reduce(0) { $0 + $1.count })
        at.reserveCapacity(names.count + 1)
        for n in 0 ..< parts {
            let base = Int32(all.count)
            at.append(contentsOf: made.starts[n].map { $0 + base })
            all.append(contentsOf: made.bytes[n])
        }
        at.append(Int32(all.count))
        bytes = all
        starts = at
    }

    private final class Made: @unchecked Sendable {
        private let lock = NSLock()
        var bytes: [[UInt8]]
        var starts: [[Int32]]
        init(_ n: Int) { bytes = Array(repeating: [], count: n); starts = Array(repeating: [], count: n) }
        func put(_ n: Int, _ b: [UInt8], _ s: [Int32]) {
            lock.lock(); bytes[n] = b; starts[n] = s; lock.unlock()
        }
    }

    /// The places in the list of the names that have every word of [query], best first, then in the list's own order.
    /// [stop] is asked now and then: true ends the search (another letter was typed).
    public func find(_ query: String, limit: Int = .max, stop: () -> Bool = { false }) -> [Int] {
        let words = Search.words(query).map { Array($0.utf8) }
        guard let longest = words.max(by: { $0.count < $1.count }), count > 0 else { return [] }
        var hits: [[Int32]] = [[], [], []]
        bytes.withUnsafeBufferPointer { b in
            guard let base = b.baseAddress else { return }
            var at = 0, row = 0, turns = 0
            // The rarest-looking word finds the names; the others are only looked for in those.
            while at < b.count, let p = memmem(base + at, b.count - at, longest, longest.count) {
                turns += 1
                if turns & 1023 == 0, stop() { return }
                let hit = UnsafeRawPointer(base).distance(to: UnsafeRawPointer(p))
                row = rowOf(hit, from: row)
                let from = Int(starts[row]), to = Int(starts[row + 1]) - 1
                if let s = Self.score(base + from, to - from, words) { hits[s].append(Int32(row)) }
                at = to + 1
            }
        }
        return hits.joined().prefix(limit).map(Int.init)
    }

    /// The name that holds the byte at [place], looked for from [row] on.
    private func rowOf(_ place: Int, from row: Int) -> Int {
        var low = row, high = starts.count - 1
        while high - low > 1 {
            let mid = (low + high) / 2
            if Int(starts[mid]) <= place { low = mid } else { high = mid }
        }
        return low
    }

    /// As `Search.score`, over folded bytes.
    static func score(_ name: UnsafePointer<UInt8>, _ length: Int, _ words: [[UInt8]]) -> Int? {
        var rank = 0
        for w in words {
            guard length >= w.count, let p = memmem(name, length, w, w.count) else { return nil }
            let at = UnsafeRawPointer(name).distance(to: UnsafeRawPointer(p))
            if at == 0 { continue }
            let before = name[at - 1]
            let inWord = before >= 0x80 || (before >= 0x30 && before <= 0x39) || (before >= 0x61 && before <= 0x7A)
            rank = inWord ? 2 : max(rank, 1)
        }
        if rank == 0, let first = words.first, length < first.count || memcmp(name, first, first.count) != 0 { rank = 1 }
        return rank
    }
}

extension Search {
    /// [s] folded, onto the end of [out]; plain English names without asking Foundation.
    static func appendFolded(_ s: String, to out: inout [UInt8]) {
        let from = out.count
        for u in s.utf8 {
            if u >= 0x80 || u == 0 {
                out.removeSubrange(from...)
                out.append(contentsOf: fold(s).utf8.lazy.map { $0 == 0 ? 32 : $0 })
                return
            }
            out.append(u >= 0x41 && u <= 0x5A ? u + 32 : u)
        }
    }

    /// `score` for many titles in a row: [words] are the query's as bytes, [room] is used again for each title.
    public static func quickScore(_ name: String, _ words: [[UInt8]], _ room: inout [UInt8]) -> Int? {
        room.removeAll(keepingCapacity: true)
        appendFolded(name, to: &room)
        return room.withUnsafeBufferPointer { b in b.baseAddress.flatMap { NameIndex.score($0, b.count, words) } }
    }

    public static func byteWords(_ query: String) -> [[UInt8]] { words(query).map { Array($0.utf8) } }
}
