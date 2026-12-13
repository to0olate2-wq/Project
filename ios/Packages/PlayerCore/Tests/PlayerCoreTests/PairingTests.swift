import CryptoKit
import Foundation
@testable import PlayerCore
import XCTest

/// The numbers here came from Android's Pairing.kt run with the same code and secrets, so passing means
/// this iPhone and an Android phone with The Player 9.0 or later agree byte for byte.
final class PairingTests: XCTestCase {
    let code = "482915"
    let x = U256(bytes: Data(SHA256.hash(data: Data("x".utf8)))).reducedModN
    let y = U256(bytes: Data(SHA256.hash(data: Data("y".utf8)))).reducedModN

    func hex(_ q: (U256, U256)) -> String { Pairing.hex(Pairing.encode(q)) }

    func testFixedPoints() {
        XCTAssertEqual(hex(Pairing.MPoint.affine!), "04464530f974bb33440f20c5edb6ee41461d9f87ddd1fba7dbfe7545b1217cb5789daeba6b44b67fd71aa34b28ff059acb50a7e6628edd54a7e17b01db5726d206")
        XCTAssertEqual(hex(Pairing.NPoint.affine!), "04796a7afde5984262230cd7db13fb39c4d37325c8b1df0098c5d70dbb3df708ad9719e1b44a2aa81fedc31883e615a50a113270f5df835136bab3cc98c1056b22")
    }

    func testCurveAgreesWithCryptoKit() throws {
        // x·G from our arithmetic must equal the public key CryptoKit makes from the same secret.
        let key = try P256.KeyAgreement.PrivateKey(rawRepresentation: x.bytes)
        XCTAssertEqual(hex(Curve.multiply(Curve.g, x).affine!), Pairing.hex(key.publicKey.x963Representation))
    }

    func testScalars() {
        XCTAssertEqual(Pairing.hex(Pairing.w(code).bytes), "5982aaeced96dd097c3f4a6bfa8cac7f68a22a3ed518ce96fe303d82f9351a46")
        XCTAssertEqual(Pairing.hex(Pairing.w(" 482915\n").bytes), Pairing.hex(Pairing.w(code).bytes))
        XCTAssertEqual(Pairing.hex(x.bytes), "2d711642b726b04401627ca9fbac32f5c8530fb1903cc4db02258717921a4881")
        XCTAssertEqual(Pairing.hex(y.bytes), "a1fce4363854ff888cff4b8e7875d600c2682390412a8cf79b37d0b11148b0fa")
    }

    func testExchangeMatchesAndroid() throws {
        let start = Pairing.start(code, x: x)
        XCTAssertEqual(start.message, "04b479e4f2da6d61658c97caf73c8018afa4a9de506d8de406142a814db7765dbc6a62b259d3812a6323e119c03d55cdc08e2611db21f23d075d82cf56883d6a31")
        let answer = try Pairing.answer(code, start.message, y: y)
        XCTAssertEqual(answer.message, "041db11924fbd636de8bf6ada320e74bd6e012c9de83dd1faf8e41873138e0adcac2a9d40658f66c5eeb168155df5082cfeeeec7a292877524216b421b8d6598bb")
        XCTAssertEqual(answer.proof, "2d6e1d658744e8067c3ed61c2092fafccf75c079f40d4256ef02c74b450e09b9")
        let keys = try start.finish(answer.message, proof: answer.proof)
        XCTAssertEqual(Pairing.hex(keys.ke), "1e698aa6797b69c9d311ffa95b2cccda")
        XCTAssertEqual(keys.clientProofHex, "597bd88301c22e5d263ae7894d0ae9eb1365e4983c178530e55a972b270f15ff")
        XCTAssertTrue(Pairing.clientProofOk(answer.keys, keys.clientProofHex))

        let iv = Data(0..<12)
        let sealed = try keys.seal(Data(#"{"op":"get"}"#.utf8), label: Pairing.requestLabel("abc", 1), iv: iv)
        XCTAssertEqual(Pairing.hex(sealed), "000102030405060708090a0b184d6ecd8a98ca5aaafe0fce4a1935ed38003966af59041436caaf0f")
        XCTAssertEqual(String(data: try answer.keys.open(sealed, label: "the-player|abc|ask|1"), encoding: .utf8), #"{"op":"get"}"#)
        XCTAssertThrowsError(try answer.keys.open(sealed, label: Pairing.requestLabel("abc", 2)))
    }

    func testWrongCodeIsCaught() throws {
        let start = Pairing.start("111111")
        let answer = try Pairing.answer("222222", start.message)
        XCTAssertThrowsError(try start.finish(answer.message, proof: answer.proof)) { XCTAssertTrue($0 is Pairing.WrongCode) }
    }

    func testRandomRunsAgree() throws {
        for _ in 0..<3 {
            let start = Pairing.start(code)
            let answer = try Pairing.answer(code, start.message)
            let keys = try start.finish(answer.message, proof: answer.proof)
            XCTAssertEqual(keys.ke, answer.keys.ke)
        }
    }

    func testBadPointsRefused() {
        XCTAssertThrowsError(try Pairing.answer(code, "04" + String(repeating: "00", count: 64)))
        XCTAssertThrowsError(try Pairing.answer(code, "zz"))
        XCTAssertThrowsError(try Pairing.answer(code, ""))
    }
}

extension U256 {
    var reducedModN: U256 { self >= Curve.n ? minus(Curve.n) : self }
}
