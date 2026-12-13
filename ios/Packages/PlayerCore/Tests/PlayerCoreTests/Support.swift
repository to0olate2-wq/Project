import Foundation
import XCTest
@testable import PlayerCore

func fixture(_ name: String) -> URL {
    Bundle.module.url(forResource: name, withExtension: nil, subdirectory: "Fixtures")!
}

func fixtureData(_ name: String) throws -> Data { try Data(contentsOf: fixture(name)) }

/// Answers requests from a table of address parts to replies, and records what was asked.
final class FakeHTTP: HTTPClient, @unchecked Sendable {
    var replies: [(String, Data)]
    private(set) var asked: [URL] = []
    private let lock = NSLock()

    init(_ replies: [(String, Data)]) { self.replies = replies }

    func get(_ url: URL, userAgent: String) async throws -> Data {
        lock.lock()
        asked.append(url)
        lock.unlock()
        for (part, data) in replies where url.absoluteString.contains(part) { return data }
        throw LoadError.status(404)
    }
}
