#if canImport(CryptoKit) && canImport(Compression)
import XCTest
@testable import PlayerCore

final class LinkSealTests: XCTestCase {
    func testThereAndBack() throws {
        let seal = try XCTUnwrap(LinkSeal(Data((0 ..< 32).map { UInt8($0) }).base64EncodedString()))
        // SHA-256 of the bytes 0…31 begins 630dcd29, as Android works it out.
        XCTAssertEqual(seal.tag, "630dcd29")
        var s = SyncSnapshot()
        s.device = "iPhone"
        s.parts["fav|1"] = SyncPart(at: 5, ids: ["a", "قناة"])
        let box = try seal.pack(s)
        XCTAssertEqual(try seal.unpack(box).parts["fav|1"]?.ids, ["a", "قناة"])
        XCTAssertThrowsError(try LinkSeal(Data(repeating: 7, count: 32).base64EncodedString())!.unpack(box))
        XCTAssertNil(LinkSeal("short"))
    }

    func testGzipIsAsOthersMakeIt() throws {
        let text = Data(String(repeating: "The Player ", count: 400).utf8)
        let z = try GZip.compress(text)
        XCTAssertLessThan(z.count, 200)
        XCTAssertEqual(try GZip.decompress(z), text)
    }
}
#endif
