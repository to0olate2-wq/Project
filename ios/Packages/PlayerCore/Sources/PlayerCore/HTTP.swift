import Foundation

/// Problems reading from a provider, in words for the screen.
public enum LoadError: LocalizedError, Equatable {
    case status(Int)
    case notXtream
    case loginFailed
    case accountStatus(String)
    case empty(String)

    public var errorDescription: String? {
        switch self {
        case .status(let code):
            switch code {
            case 401, 403: return "The server refused the request (\(code)). Check the username and password."
            case 404: return "The server says this address doesn't exist (404). Check the address."
            case 429: return "The server is busy (429). Try again in a few minutes."
            case 500...599: return "Your provider's server has a problem (\(code)). Try again later."
            default: return "The server answered with error \(code)."
            }
        case .notXtream: return "Not an Xtream server, or the server URL is wrong"
        case .loginFailed: return "Login failed: check username and password"
        case .accountStatus(let s): return "Account status: \(s)"
        case .empty(let what): return what
        }
    }
}

/// What the app uses to download; a stand-in replaces it in tests.
public protocol HTTPClient: Sendable {
    func get(_ url: URL, userAgent: String) async throws -> Data
    /// A request with headers of its own (MAC portals want several). It has to be named here: left to the extension below,
    /// every portal was asked without its MAC and its session (Dec 29).
    func get(_ url: URL, headers: [String: String]) async throws -> Data
    /// Downloads to a file of its own (big playlists and guides never sit in memory whole).
    func download(_ url: URL, userAgent: String) async throws -> URL
    /// [get], telling as it arrives how many times [mark] has passed by.
    func get(_ url: URL, userAgent: String, counting mark: String, heard: @escaping @Sendable (Int) -> Void) async throws -> Data
}

extension HTTPClient {
    public func get(_ url: URL, userAgent: String, counting mark: String, heard: @escaping @Sendable (Int) -> Void) async throws -> Data {
        try await get(url, userAgent: userAgent)
    }

    /// A test's stand-in that doesn't look at headers answers as [get] does.
    public func get(_ url: URL, headers: [String: String]) async throws -> Data {
        try await get(url, userAgent: headers["User-Agent"] ?? "")
    }

    public func download(_ url: URL, userAgent: String) async throws -> URL {
        let data = try await get(url, userAgent: userAgent)
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("dl-\(UUID().uuidString)")
        try data.write(to: file)
        return file
    }
}

/// The default user agent, the same one Android sends (some providers only answer known players).
public let defaultUserAgent = "VLC/3.0.20 LibVLC/3.0.20"

public struct URLSessionHTTP: HTTPClient {
    let session: URLSession

    public init(session: URLSession = .shared) { self.session = session }

    public func get(_ url: URL, userAgent: String) async throws -> Data {
        var req = URLRequest(url: url, timeoutInterval: 60)
        req.setValue(userAgent.isEmpty ? defaultUserAgent : userAgent, forHTTPHeaderField: "User-Agent")
        let (data, res) = try await session.data(for: req)
        if let http = res as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            throw LoadError.status(http.statusCode)
        }
        return data
    }

    public func get(_ url: URL, headers: [String: String]) async throws -> Data {
        var req = URLRequest(url: url, timeoutInterval: 60)
        // The portal's cookie is sent as given, not mixed with ones the phone kept.
        req.httpShouldHandleCookies = false
        for (k, v) in headers { req.setValue(v, forHTTPHeaderField: k) }
        if headers["User-Agent"] == nil { req.setValue(defaultUserAgent, forHTTPHeaderField: "User-Agent") }
        let (data, res) = try await session.data(for: req)
        if let http = res as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            throw LoadError.status(http.statusCode)
        }
        return data
    }

    public func get(_ url: URL, userAgent: String, counting mark: String, heard: @escaping @Sendable (Int) -> Void) async throws -> Data {
        #if canImport(Darwin)
        var req = URLRequest(url: url, timeoutInterval: 60)
        req.setValue(userAgent.isEmpty ? defaultUserAgent : userAgent, forHTTPHeaderField: "User-Agent")
        let task = session.dataTask(with: req)
        let ear = Arriving(mark, heard)
        task.delegate = ear
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { ear.begin($0, task) }
        } onCancel: {
            task.cancel()
        }
        #else
        return try await get(url, userAgent: userAgent)
        #endif
    }

    public func download(_ url: URL, userAgent: String) async throws -> URL {
        var req = URLRequest(url: url, timeoutInterval: 120)
        req.setValue(userAgent.isEmpty ? defaultUserAgent : userAgent, forHTTPHeaderField: "User-Agent")
        let (tmp, res) = try await session.download(for: req)
        // Moved at once: the system may clear its own copy.
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("dl-\(UUID().uuidString)")
        try FileManager.default.moveItem(at: tmp, to: file)
        if let http = res as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            try? FileManager.default.removeItem(at: file)
            throw LoadError.status(http.statusCode)
        }
        return file
    }
}

#if canImport(Darwin)
/// Gathers an answer piece by piece and counts in it, a few times a second.
private final class Arriving: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    private var counter: MarkCounter
    private let heard: @Sendable (Int) -> Void
    private var data = Data()
    private var last = Date.distantPast
    private var waiting: CheckedContinuation<Data, Error>?

    init(_ mark: String, _ heard: @escaping @Sendable (Int) -> Void) {
        counter = MarkCounter(mark)
        self.heard = heard
    }

    func begin(_ c: CheckedContinuation<Data, Error>, _ task: URLSessionDataTask) {
        waiting = c
        task.resume()
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive piece: Data) {
        data.append(piece)
        counter.feed(piece)
        if Date().timeIntervalSince(last) > 0.12 {
            last = Date()
            heard(counter.count)
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        let c = waiting
        waiting = nil
        if let error {
            c?.resume(throwing: error)
        } else if let http = task.response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            c?.resume(throwing: LoadError.status(http.statusCode))
        } else {
            heard(counter.count)
            c?.resume(returning: data)
        }
    }
}
#endif

enum Downloads {
    static let tries = 3

    static func worthRetrying(_ e: Error) -> Bool {
        if let l = e as? LoadError, case .status(let code) = l { return (500...599).contains(code) || code == 429 }
        if let u = e as? URLError {
            switch u.code {
            case .cannotFindHost, .dnsLookupFailed, .cancelled, .badURL, .unsupportedURL: return false
            default: return true
            }
        }
        return false
    }

    /// [block], tried again when it fails with a passing problem; [onRetry] gets the try about to start.
    static func withRetries<T>(
        pause: Double = 3, onRetry: (Int) -> Void = { _ in }, _ block: () async throws -> T
    ) async throws -> T {
        var attempt = 1
        while true {
            do {
                return try await block()
            } catch {
                if attempt >= tries || !worthRetrying(error) || Task.isCancelled { throw error }
                attempt += 1
                onRetry(attempt)
                try await Task.sleep(nanoseconds: UInt64(pause * Double(attempt - 1) * 1_000_000_000))
            }
        }
    }
}
