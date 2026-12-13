import CryptoKit
import Foundation

/// Linking with The Player on another device by its 6-digit code: the same exchange, byte for byte, as
/// Android's sync/Pairing.kt (9.0). Both sides prove they know the code without sending it, and agree a key
/// nobody else can work out (SPAKE2, RFC 9382, on P-256 with SHA-256); everything after is sealed with
/// AES-GCM under that key. CryptoKit has no point arithmetic, so the curve is done here on 64-bit words.
public enum Pairing {
    /// What "/api/info" says ("pairing": 2) on devices that speak this exchange.
    public static let version = 2

    public struct WrongCode: LocalizedError {
        public var errorDescription: String? { "That's not the code the other device shows. Check it and try again." }
    }

    public struct Garbled: LocalizedError {
        public var errorDescription: String? { "The other device sent an answer this iPhone can't read." }
    }

    // MARK: The exchange

    /// What both sides end with: the key for the messages that follow, and the proofs of the code.
    public struct Keys: Sendable {
        public let ke: Data
        let clientProof: Data
        let serverProof: Data

        /// [plain] sealed for the other side; [label] binds it to its session, direction and number.
        public func seal(_ plain: Data, label: String, iv: Data? = nil) throws -> Data {
            let nonce = try AES.GCM.Nonce(data: iv ?? Data((0..<12).map { _ in UInt8.random(in: 0...255) }))
            let box = try AES.GCM.seal(plain, using: SymmetricKey(data: ke), nonce: nonce, authenticating: Data(label.utf8))
            guard let combined = box.combined else { throw Garbled() }
            return combined
        }

        /// Throws when it wasn't sealed with this key and [label] (wrong code, or changed on the way).
        public func open(_ sealed: Data, label: String) throws -> Data {
            guard sealed.count >= 12 + 16 else { throw Garbled() }
            do {
                let box = try AES.GCM.SealedBox(combined: sealed)
                return try AES.GCM.open(box, using: SymmetricKey(data: ke), authenticating: Data(label.utf8))
            } catch {
                throw Garbled()
            }
        }

        public var clientProofHex: String { hex(clientProof) }
    }

    /// The device typing the code starts: send [message] (hex), keep this for [finish].
    public struct Start: Sendable {
        let code: String
        let x: U256
        public let message: String

        /// The other side's point and proof (hex). Throws [WrongCode] when its proof doesn't match.
        public func finish(_ theirs: String, proof theirProof: String) throws -> Keys {
            let w = Pairing.w(code)
            let theirBytes = try unhex(theirs)
            guard let s = decode(theirBytes) else { throw Garbled() }
            let shared = Curve.add(s, Curve.negate(Curve.multiply(NPoint, w)))
            guard let k = Curve.multiply(shared, x).affine else { throw Garbled() }
            let tBytes = try unhex(message), sBytes = try unhex(theirs), proof = try unhex(theirProof)
            let keys = Pairing.keys(t: tBytes, s: sBytes, k: k, w: w)
            guard keys.serverProof == proof else { throw WrongCode() }
            return keys
        }
    }

    public static func start(_ code: String) -> Start { start(code, x: scalar()) }

    static func start(_ code: String, x: U256) -> Start {
        let t = Curve.add(Curve.multiply(Curve.g, x), Curve.multiply(MPoint, w(code)))
        return Start(code: code, x: x, message: hex(encode(t.affine!)))
    }

    /// The device showing the code answers [theirs]: its point, its proof and the keys.
    public struct Answer: Sendable {
        public let message: String
        public let proof: String
        public let keys: Keys
    }

    public static func answer(_ code: String, _ theirs: String) throws -> Answer { try answer(code, theirs, y: scalar()) }

    static func answer(_ code: String, _ theirs: String, y: U256) throws -> Answer {
        let w = Pairing.w(code)
        let tBytes = try unhex(theirs)
        guard let t = decode(tBytes) else { throw Garbled() }
        let s = Curve.add(Curve.multiply(Curve.g, y), Curve.multiply(NPoint, w))
        guard let sa = s.affine,
              let k = Curve.multiply(Curve.add(t, Curve.negate(Curve.multiply(MPoint, w))), y).affine else { throw Garbled() }
        let sBytes = encode(sa)
        let keys = keys(t: tBytes, s: sBytes, k: k, w: w)
        return Answer(message: hex(sBytes), proof: hex(keys.serverProof), keys: keys)
    }

    public static func clientProofOk(_ keys: Keys, _ proof: String) -> Bool {
        (try? unhex(proof)) == keys.clientProof
    }

    /// A sealed request's label ([n] counts up per session, so an old message can't be played again).
    public static func requestLabel(_ session: String, _ n: Int64) -> String { "the-player|\(session)|ask|\(n)" }
    public static func answerLabel(_ session: String, _ n: Int64) -> String { "the-player|\(session)|answer|\(n)" }

    private static func keys(t: Data, s: Data, k: (U256, U256), w: U256) -> Keys {
        // RFC 9382's transcript: each part with its length (8 bytes, little-endian).
        var tt = Data()
        for part in [Data("client".utf8), Data("server".utf8), t, s, encode(k), w.bytes] {
            var n = UInt64(part.count)
            for _ in 0..<8 { tt.append(UInt8(n & 0xff)); n >>= 8 }
            tt.append(part)
        }
        let h = Data(SHA256.hash(data: tt))
        let ke = h.prefix(16)
        let kc = hkdf(h.subdata(in: 16..<32), info: Data("ConfirmationKeys".utf8), length: 32)
        return Keys(ke: Data(ke), clientProof: hmac(kc.prefix(16), tt), serverProof: hmac(kc.subdata(in: 16..<32), tt))
    }

    // MARK: Points and numbers

    /// SPAKE2's M and N: points nobody knows the discrete log of, from a fixed label.
    static let MPoint = Curve.Jacobian(affine: fixedPoint("The Player SPAKE2 P-256 M"))
    static let NPoint = Curve.Jacobian(affine: fixedPoint("The Player SPAKE2 P-256 N"))

    static func fixedPoint(_ label: String) -> (U256, U256) {
        var i = 0
        while true {
            let x = U256(bytes: Data(SHA256.hash(data: Data((label + "#\(i)").utf8))))
            i += 1
            if x >= Curve.p { continue }
            guard let y = Curve.sqrt(Curve.rhs(x)) else { continue }
            return (x, y.isOdd ? Curve.p.minus(y) : y)
        }
    }

    /// The code as a number on the curve's scale (never 0).
    static func w(_ code: String) -> U256 {
        let trimmed = code.trimmingCharacters(in: .whitespacesAndNewlines)
        var v = U256(bytes: Data(SHA256.hash(data: Data(("The Player pairing code\u{0}" + trimmed).utf8))))
        if v >= Curve.n { v = v.minus(Curve.n) }
        return v.isZero ? U256(1) : v
    }

    static func scalar() -> U256 {
        while true {
            let k = U256(bytes: Data((0..<32).map { _ in UInt8.random(in: 0...255) }))
            if !k.isZero && k < Curve.n { return k }
        }
    }

    static func encode(_ q: (U256, U256)) -> Data { Data([4]) + q.0.bytes + q.1.bytes }

    /// A point the other side sent: refused unless whole, on the curve and not infinity.
    static func decode(_ b: Data) -> Curve.Jacobian? {
        let b = Data(b)
        guard b.count == 65, b[0] == 4 else { return nil }
        let x = U256(bytes: b.subdata(in: 1..<33)), y = U256(bytes: b.subdata(in: 33..<65))
        guard x < Curve.p, y < Curve.p, Curve.onCurve(x, y) else { return nil }
        return Curve.Jacobian(affine: (x, y))
    }

    static func hmac(_ key: Data, _ data: Data) -> Data {
        Data(HMAC<SHA256>.authenticationCode(for: data, using: SymmetricKey(data: key)))
    }

    /// HKDF-SHA256 with no salt (RFC 5869).
    static func hkdf(_ ikm: Data, info: Data, length: Int) -> Data {
        let prk = hmac(Data(count: 32), ikm)
        var out = Data()
        var last = Data()
        var i: UInt8 = 1
        while out.count < length {
            last = hmac(prk, last + info + Data([i]))
            out.append(last)
            i += 1
        }
        return out.prefix(length)
    }

    public static func hex(_ b: Data) -> String { b.map { String(format: "%02x", $0) }.joined() }

    public static func unhex(_ s: String) throws -> Data {
        let chars = Array(s.utf8)
        guard chars.count % 2 == 0, chars.count <= 4096 else { throw Garbled() }
        func nib(_ c: UInt8) throws -> UInt8 {
            switch c {
            case 48...57: return c - 48
            case 97...102: return c - 87
            case 65...70: return c - 55
            default: throw Garbled()
            }
        }
        var out = Data(capacity: chars.count / 2)
        var i = 0
        while i < chars.count {
            out.append(try nib(chars[i]) << 4 | nib(chars[i + 1]))
            i += 2
        }
        return out
    }
}

// MARK: - 256-bit numbers

/// An unsigned 256-bit number, four 64-bit words, least significant first.
struct U256: Comparable, Sendable {
    var w: [UInt64]

    init(_ v: UInt64 = 0) { w = [v, 0, 0, 0] }
    init(words: [UInt64]) { w = words }

    /// From 32 big-endian bytes (fewer are padded in front).
    init(bytes: Data) {
        let b = [UInt8](repeating: 0, count: max(0, 32 - bytes.count)) + [UInt8](bytes.suffix(32))
        w = (0..<4).map { i in
            var v: UInt64 = 0
            for j in 0..<8 { v = v << 8 | UInt64(b[(3 - i) * 8 + j]) }
            return v
        }
    }

    init(hex: String) {
        self.init(bytes: (try? Pairing.unhex(String(repeating: "0", count: max(0, 64 - hex.count)) + hex)) ?? Data())
    }

    /// 32 big-endian bytes.
    var bytes: Data {
        var d = Data(capacity: 32)
        for i in (0..<4).reversed() { for j in (0..<8).reversed() { d.append(UInt8((w[i] >> (UInt64(j) * 8)) & 0xff)) } }
        return d
    }

    var isZero: Bool { w.allSatisfy { $0 == 0 } }
    var isOdd: Bool { w[0] & 1 == 1 }
    func bit(_ i: Int) -> Bool { (w[i / 64] >> UInt64(i % 64)) & 1 == 1 }
    var bitLength: Int {
        for i in (0..<4).reversed() where w[i] != 0 { return i * 64 + (64 - w[i].leadingZeroBitCount) }
        return 0
    }

    static func < (a: U256, b: U256) -> Bool {
        for i in (0..<4).reversed() where a.w[i] != b.w[i] { return a.w[i] < b.w[i] }
        return false
    }

    /// self + o, and whether it overflowed.
    func plus(_ o: U256) -> (U256, Bool) {
        var r = [UInt64](repeating: 0, count: 4)
        var carry: UInt64 = 0
        for i in 0..<4 {
            let (s1, c1) = w[i].addingReportingOverflow(o.w[i])
            let (s2, c2) = s1.addingReportingOverflow(carry)
            r[i] = s2
            carry = (c1 ? 1 : 0) + (c2 ? 1 : 0)
        }
        return (U256(words: r), carry != 0)
    }

    /// self - o, wrapping below zero.
    func minus(_ o: U256) -> U256 {
        var r = [UInt64](repeating: 0, count: 4)
        var borrow: UInt64 = 0
        for i in 0..<4 {
            let (s1, b1) = w[i].subtractingReportingOverflow(o.w[i])
            let (s2, b2) = s1.subtractingReportingOverflow(borrow)
            r[i] = s2
            borrow = (b1 ? 1 : 0) + (b2 ? 1 : 0)
        }
        return U256(words: r)
    }
}

// MARK: - P-256

enum Curve {
    static let p = U256(hex: "ffffffff00000001000000000000000000000000ffffffffffffffffffffffff")
    static let n = U256(hex: "ffffffff00000000ffffffffffffffffbce6faada7179e84f3b9cac2fc632551")
    static let b = U256(hex: "5ac635d8aa3a93e7b3ebbd55769886bc651d06b0cc53b0f63bce3c3e27d2604b")
    static let g = Jacobian(affine: (
        U256(hex: "6b17d1f2e12c4247f8bce6e563a440f277037d812deb33a0f4a13945d898c296"),
        U256(hex: "4fe342e2fe1a7f9b8ee7eb4a7c0f9e162bce33576b315ececbb6406837bf51f5")
    ))

    // Field arithmetic mod p, numbers kept in Montgomery form (a·2^256 mod p).

    /// -p⁻¹ mod 2^64.
    static let n0: UInt64 = {
        var inv: UInt64 = 1
        for _ in 0..<6 { inv = inv &* (2 &- p.w[0] &* inv) }
        return 0 &- inv
    }()

    /// 2^512 mod p, to bring numbers into Montgomery form.
    static let r2: U256 = {
        var r = U256(0).minus(p) // 2^256 mod p (p > 2^255)
        for _ in 0..<256 { r = add(r, r) }
        return r
    }()

    static func add(_ a: U256, _ b: U256) -> U256 {
        let (s, carry) = a.plus(b)
        return carry || s >= p ? s.minus(p) : s
    }

    static func sub(_ a: U256, _ b: U256) -> U256 {
        a >= b ? a.minus(b) : a.minus(b).plus(p).0
    }

    /// a·b·2^-256 mod p (CIOS Montgomery multiplication).
    static func mul(_ a: U256, _ b: U256) -> U256 {
        var t = [UInt64](repeating: 0, count: 6)
        let pw = p.w
        for i in 0..<4 {
            var c: UInt64 = 0
            for j in 0..<4 { (c, t[j]) = mac(t[j], a.w[j], b.w[i], c) }
            let (s4, o4) = t[4].addingReportingOverflow(c)
            t[4] = s4
            t[5] = o4 ? 1 : 0
            let m = t[0] &* n0
            (c, _) = mac(t[0], m, pw[0], 0)
            for j in 1..<4 { (c, t[j - 1]) = mac(t[j], m, pw[j], c) }
            let (s3, o3) = t[4].addingReportingOverflow(c)
            t[3] = s3
            t[4] = t[5] + (o3 ? 1 : 0)
        }
        let r = U256(words: Array(t[0..<4]))
        return t[4] != 0 || r >= p ? r.minus(p) : r
    }

    /// x + y·z + c as (high, low): never overflows 128 bits.
    @inline(__always) static func mac(_ x: UInt64, _ y: UInt64, _ z: UInt64, _ c: UInt64) -> (UInt64, UInt64) {
        let (hi, lo) = y.multipliedFullWidth(by: z)
        let (l1, o1) = lo.addingReportingOverflow(x)
        let (l2, o2) = l1.addingReportingOverflow(c)
        return (hi &+ (o1 ? 1 : 0) &+ (o2 ? 1 : 0), l2)
    }

    static func toMont(_ a: U256) -> U256 { mul(a, r2) }
    static func fromMont(_ a: U256) -> U256 { mul(a, U256(1)) }
    static let one = toMont(U256(1))

    static func pow(_ a: U256, _ e: U256) -> U256 {
        var r = one
        for i in (0..<e.bitLength).reversed() {
            r = mul(r, r)
            if e.bit(i) { r = mul(r, a) }
        }
        return r
    }

    static func inverse(_ a: U256) -> U256 { pow(a, p.minus(U256(2))) }

    /// y² = x³ - 3x + b, for a plain (not Montgomery) x; the answer is plain too.
    static func rhs(_ x: U256) -> U256 {
        let xm = toMont(x)
        let x3 = mul(mul(xm, xm), xm)
        let three = add(add(xm, xm), xm)
        return fromMont(add(sub(x3, three), toMont(b)))
    }

    /// A square root mod p (p ≡ 3 mod 4: one power), or nil when there is none. Plain in and out.
    static func sqrt(_ v: U256) -> U256? {
        let e = p.plus(U256(1)).0 // p + 1 fits: p < 2^256 - 1
        var quarter = e
        // (p + 1) / 4
        for i in 0..<4 {
            let next: UInt64 = i < 3 ? quarter.w[i + 1] : 0
            quarter.w[i] = quarter.w[i] >> 2 | next << 62
        }
        let vm = toMont(v)
        let y = pow(vm, quarter)
        return mul(y, y) == vm ? fromMont(y) : nil
    }

    static func onCurve(_ x: U256, _ y: U256) -> Bool {
        let ym = toMont(y)
        return fromMont(mul(ym, ym)) == rhs(x)
    }

    /// A point in Jacobian coordinates (Montgomery form); z = 0 is the point at infinity.
    struct Jacobian: Sendable {
        var x: U256, y: U256, z: U256

        static let infinity = Jacobian(x: one, y: one, z: U256(0))

        init(x: U256, y: U256, z: U256) { self.x = x; self.y = y; self.z = z }

        init(affine q: (U256, U256)) {
            x = toMont(q.0); y = toMont(q.1); z = one
        }

        var isInfinity: Bool { z.isZero }

        /// Plain (x, y), or nil at infinity.
        var affine: (U256, U256)? {
            if isInfinity { return nil }
            let zi = inverse(z)
            let zi2 = mul(zi, zi)
            return (fromMont(mul(x, zi2)), fromMont(mul(y, mul(zi2, zi))))
        }
    }

    static func negate(_ a: Jacobian) -> Jacobian {
        a.isInfinity ? a : Jacobian(x: a.x, y: sub(U256(0), a.y), z: a.z)
    }

    static func double(_ a: Jacobian) -> Jacobian {
        if a.isInfinity || a.y.isZero { return .infinity }
        let delta = mul(a.z, a.z)
        let gamma = mul(a.y, a.y)
        let beta = mul(a.x, gamma)
        let t = mul(sub(a.x, delta), add(a.x, delta))
        let alpha = add(add(t, t), t)
        let beta4 = add(add(beta, beta), add(beta, beta))
        let x3 = sub(mul(alpha, alpha), add(beta4, beta4))
        let yz = add(a.y, a.z)
        let z3 = sub(sub(mul(yz, yz), gamma), delta)
        let g2 = mul(gamma, gamma)
        let g8 = add(add(add(g2, g2), add(g2, g2)), add(add(g2, g2), add(g2, g2)))
        let y3 = sub(mul(alpha, sub(beta4, x3)), g8)
        return Jacobian(x: x3, y: y3, z: z3)
    }

    static func add(_ a: Jacobian, _ b: Jacobian) -> Jacobian {
        if a.isInfinity { return b }
        if b.isInfinity { return a }
        let z1z1 = mul(a.z, a.z), z2z2 = mul(b.z, b.z)
        let u1 = mul(a.x, z2z2), u2 = mul(b.x, z1z1)
        let s1 = mul(mul(a.y, b.z), z2z2), s2 = mul(mul(b.y, a.z), z1z1)
        let h = sub(u2, u1), r = sub(s2, s1)
        if h.isZero { return r.isZero ? double(a) : .infinity }
        let hh = mul(h, h)
        let hhh = mul(h, hh)
        let v = mul(u1, hh)
        let x3 = sub(sub(mul(r, r), hhh), add(v, v))
        let y3 = sub(mul(r, sub(v, x3)), mul(s1, hhh))
        let z3 = mul(mul(a.z, b.z), h)
        return Jacobian(x: x3, y: y3, z: z3)
    }

    /// k·q, with k taken mod n (as Android does).
    static func multiply(_ q: Jacobian, _ k: U256) -> Jacobian {
        var e = k
        while e >= n { e = e.minus(n) }
        var r = Jacobian.infinity
        for i in (0..<e.bitLength).reversed() {
            r = double(r)
            if e.bit(i) { r = add(r, q) }
        }
        return r
    }
}
