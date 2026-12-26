import Foundation

/// What a playlist being added is doing now, for the page that shows it coming in.
public enum LoadStep: Sendable, Equatable {
    /// The provider let us in; when the subscription ends, if it says.
    case connected(ends: Int64?)
    /// Items of one kind arriving, so far.
    case coming(Kind, Int)
    /// One kind is all here.
    case done(Kind, count: Int, groups: Int)
    /// One file that holds everything (an M3U playlist): items read so far.
    case reading(Int)
}

/// The page's rows, brought up to date by the steps.
public struct LoadStory: Sendable, Equatable {
    public enum State: Sendable, Equatable { case waiting, now, done }
    public struct Row: Sendable, Equatable {
        public var state = State.waiting
        public var count = 0
        public var groups = 0

        public init(state: State = .waiting, count: Int = 0, groups: Int = 0) {
            (self.state, self.count, self.groups) = (state, count, groups)
        }
    }

    public var connected = false
    public var ends: Int64?
    public var rows: [Kind: Row] = [.live: Row(), .movie: Row(), .series: Row()]
    /// An M3U file comes as one: everything read so far (nil: the lists come one by one).
    public var together: Int?
    /// Everything is here and is being put in order.
    public var opening = false

    public init() {}

    public static let order: [Kind] = [.live, .movie, .series]

    public mutating func take(_ step: LoadStep) {
        switch step {
        case .connected(let e):
            connected = true
            ends = e
            rows[.live]?.state = .now
        case .coming(let k, let n):
            connected = true
            // (One heard late, after its list was all in, says nothing new.)
            guard var row = rows[k], row.state != .done else { return }
            row.state = .now
            row.count = max(row.count, n)
            rows[k] = row
        case .done(let k, let n, let g):
            rows[k] = Row(state: .done, count: n, groups: g)
            if let next = Self.order.first(where: { rows[$0]?.state == .waiting }), together == nil { rows[next]?.state = .now }
            if Self.order.allSatisfy({ rows[$0]?.state == .done }) { opening = true }
        case .reading(let n):
            connected = true
            together = n
        }
    }

    /// How far along, 0 to 1: lists don't say how long they are, so a list coming in creeps towards its share's end.
    public var fraction: Double {
        if opening { return 0.96 }
        var f = connected ? 0.08 : 0.02
        if let n = together { return f + 0.8 * Self.creep(n) }
        for (k, share) in [(Kind.live, 0.22), (.movie, 0.42), (.series, 0.22)] {
            switch rows[k]?.state {
            case .done: f += share
            case .now: f += share * 0.9 * Self.creep(rows[k]?.count ?? 0)
            default: break
            }
        }
        return f
    }

    static func creep(_ n: Int) -> Double { 1 - 1 / (1 + Double(n) / 12_000) }
}

/// Counts how many times [mark] passes by in data that comes in pieces.
struct MarkCounter {
    private let mark: Data
    private var tail = Data()
    private(set) var count = 0

    init(_ mark: String) { self.mark = Data(mark.utf8) }

    mutating func feed(_ piece: Data) {
        var d = tail
        d.append(piece)
        var from = d.startIndex
        while let r = d.range(of: mark, in: from ..< d.endIndex) {
            count += 1
            from = r.upperBound
        }
        // What could be the beginning of one cut in two.
        let keep = min(mark.count - 1, d.distance(from: from, to: d.endIndex))
        tail = Data(d.suffix(keep))
    }
}
