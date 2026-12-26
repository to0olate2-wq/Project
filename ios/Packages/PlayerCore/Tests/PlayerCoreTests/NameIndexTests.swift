import XCTest
@testable import PlayerCore

final class NameIndexTests: XCTestCase {
    private var names: [String] {
        let bits = ["Bein", "SPORTS", "الجزيرة", "أفلام", "Café", "HD", "4K", "the", "Matrix", "| UK:", "قناة", "News24", "(2024)", "é", "Ünal", "-", "ـمصر", ""]
        var seed: UInt64 = 7
        func next(_ n: Int) -> Int { seed = seed &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407; return Int(seed >> 33) % n }
        return (0 ..< 12_000).map { _ in (0 ..< (1 + next(4))).map { _ in bits[next(bits.count)] }.joined(separator: next(5) == 0 ? "" : " ") }
    }

    func testFindsWhatRankFinds() {
        let list = names
        let index = NameIndex(list)
        XCTAssertEqual(index.count, list.count)
        for q in ["bein", "bein hd", "الجزيره", "افلام", "cafe", "mat", "ews", "مصر hd", "2024", "nothing here", "", "e", "4k the matrix"] {
            let found = index.find(q).map { list[$0] }
            XCTAssertEqual(found, Search.rank(list, q) { $0 }, q)
        }
        XCTAssertEqual(index.find("bein", limit: 5).count, 5)
    }

    func testStopsWhenAsked() {
        let index = NameIndex(names)
        XCTAssertLessThan(index.find("e", stop: { true }).count, index.find("e").count)
    }

    func testEmptyList() {
        XCTAssertEqual(NameIndex([]).find("a"), [])
    }

    func testBigListIsQuick() {
        let list = (0 ..< 20).flatMap { _ in names }
        let t0 = Date()
        let index = NameIndex(list)
        let t1 = Date()
        let n = index.find("matrix 4k", limit: 500).count
        let t2 = Date()
        print("NAMEINDEX \(list.count) names: ready in \(Int(t1.timeIntervalSince(t0) * 1000)) ms, searched in \(Int(t2.timeIntervalSince(t1) * 1000)) ms, \(n)")
        XCTAssertEqual(n, 500)
    }
}
