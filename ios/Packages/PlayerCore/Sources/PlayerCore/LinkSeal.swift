#if canImport(CryptoKit) && canImport(Compression)
import CryptoKit
import Foundation

/// What linked devices send each other, closed with the key they share (Android's SyncCrypto): AES-256-GCM over gzipped
/// JSON.
public struct LinkSeal: Sendable {
    private let key: SymmetricKey
    /// A short public mark of the group: its devices find each other on the Wi-Fi by it.
    public let tag: String

    public init?(_ text: String) {
        guard let raw = Data(base64Encoded: text), raw.count == 32 else { return nil }
        key = SymmetricKey(data: raw)
        tag = SHA256.hash(data: raw).prefix(4).map { String(format: "%02x", $0) }.joined()
    }

    public func pack(_ s: SyncSnapshot) throws -> Data {
        try close(JSONEncoder().encode(s))
    }

    func close(_ plain: Data) throws -> Data {
        guard let out = try AES.GCM.seal(GZip.compress(plain), using: key).combined else { throw SyncError("Couldn't close it") }
        return out
    }

    func opened(_ data: Data) throws -> Data {
        try GZip.decompress(AES.GCM.open(AES.GCM.SealedBox(combined: data), using: key))
    }

    public func unpack(_ data: Data) throws -> SyncSnapshot {
        try JSONDecoder().decode(SyncSnapshot.self, from: opened(data))
    }
}
#endif
