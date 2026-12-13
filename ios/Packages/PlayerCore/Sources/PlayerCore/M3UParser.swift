import Foundation

public struct M3UResult: Sendable {
    public var channels: [Channel]
    /// The guide link the playlist's header names ("url-tvg"), or "".
    public var epgUrl: String
}

/// Reads M3U / M3U8 (extended) playlists line by line, so a big file is never held twice.
/// The same rules as Android's M3uParser, so both phones read a playlist the same way.
public struct M3UParser {
    private static let attrRegex = Pattern(#"([\w-]+)\s*=\s*"([^"]*)""#)

    private var out: [Channel] = []
    private var ids = Set<String>()
    /// Groups, user agents and catch-up types repeat on thousands of lines: keep one copy of each.
    private var pool: [String: String] = [:]
    private var epgUrl = ""
    private var headerCatchup: [String: String] = [:]
    private var attrs: [String: String] = [:]
    private var title = ""
    private var extGroup = ""
    private var ua = ""
    private var ref = ""

    public init() {}

    /// Parses a whole playlist held as text.
    public static func parse(_ text: String) -> M3UResult {
        var p = M3UParser()
        text.enumerateLines { line, _ in p.feed(line) }
        return p.finish()
    }

    /// Parses a playlist file without reading it all into memory. [progress] hears the count every 1,000.
    public static func parse(file: URL, progress: ((Int) -> Void)? = nil) throws -> M3UResult {
        var p = M3UParser()
        try LineReader.forEachLine(of: file) { line in
            p.feed(line)
            if let progress, p.out.count % 1000 == 0, p.out.count > 0 { progress(p.out.count) }
        }
        return p.finish()
    }

    private mutating func shared(_ s: String) -> String {
        if s.isEmpty { return "" }
        if let v = pool[s] { return v }
        pool[s] = s
        return s
    }

    public mutating func feed(_ raw: String) {
        var line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if line.hasPrefix("\u{FEFF}") { // some files start with a byte-order mark
            line = String(line.dropFirst()).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if line.isEmpty { return }
        if line.startsCI("#EXTM3U") {
            let a = Self.attributes(line)
            let link = a["url-tvg"] ?? a["x-tvg-url"] ?? a["tvg-url"] ?? ""
            epgUrl = (link.split(separator: ",", omittingEmptySubsequences: false).first.map(String.init) ?? "")
                .trimmingCharacters(in: .whitespaces)
            headerCatchup = a.filter { $0.key.hasPrefix("catchup") || $0.key == "timeshift" }
        } else if line.startsCI("#EXTINF") {
            if let comma = Self.titleComma(line) {
                attrs = Self.attributes(String(line[..<comma]))
                title = String(line[line.index(after: comma)...]).trimmingCharacters(in: .whitespaces)
            } else {
                attrs = Self.attributes(line)
                title = ""
            }
            extGroup = ""; ua = ""; ref = ""
        } else if line.startsCI("#EXTGRP:") {
            extGroup = String(line.dropFirst(8)).trimmingCharacters(in: .whitespaces)
        } else if line.startsCI("#EXTVLCOPT:") {
            let opt = String(line.dropFirst(11)).trimmingCharacters(in: .whitespaces)
            let value = opt.firstIndex(of: "=").map { String(opt[opt.index(after: $0)...]).trimmingCharacters(in: .whitespaces) } ?? ""
            if opt.startsCI("http-user-agent=") {
                ua = value
            } else if opt.startsCI("http-referrer=") || opt.startsCI("http-referer=") {
                ref = value
            }
        } else if line.hasPrefix("#") {
            return
        } else {
            addEntry(url: line)
        }
    }

    private mutating func addEntry(url line: String) {
        var name = title
        if name.trimmingCharacters(in: .whitespaces).isEmpty { name = attrs["tvg-name"] ?? "" }
        if name.trimmingCharacters(in: .whitespaces).isEmpty {
            name = line.lastIndex(of: "/").map { String(line[line.index(after: $0)...]) } ?? line
        }
        var g = attrs["group-title"] ?? ""
        if g.trimmingCharacters(in: .whitespaces).isEmpty { g = extGroup }
        if g.trimmingCharacters(in: .whitespaces).isEmpty { g = "Uncategorized" }
        let group = shared(g)
        let kind: Kind
        if line.range(of: "/movie/", options: .caseInsensitive) != nil {
            kind = .movie
        } else if line.range(of: "/series/", options: .caseInsensitive) != nil {
            kind = .series
        } else {
            kind = .live
        }
        let baseId = stableId("\(name)|\(line)")
        var id = baseId
        var n = 1
        while !ids.insert(id).inserted {
            id = "\(baseId)_\(n)"
            n += 1
        }
        var cu = headerCatchup
        for (k, v) in attrs where k.hasPrefix("catchup") || k == "timeshift" || k == "tvg-rec" { cu[k] = v }
        let cuType = shared((cu["catchup"] ?? cu["catchup-type"] ?? "").lowercased())
        let cuDays = (cu["catchup-days"] ?? cu["timeshift"] ?? cu["tvg-rec"]).flatMap { Int($0) }
            ?? (cuType.isEmpty ? 0 : 1)
        let replay = kind == .live && (!cuType.isEmpty || cuDays > 0)
        out.append(Channel(
            id: id, name: name, group: group, url: line,
            logo: attrs["tvg-logo"] ?? "", tvgId: attrs["tvg-id"] ?? "",
            kind: kind, userAgent: shared(ua), referrer: shared(ref),
            catchupDays: replay ? max(cuDays, 1) : 0,
            catchupType: cuType,
            catchupSource: cu["catchup-source"] ?? ""
        ))
        attrs = [:]; title = ""; extGroup = ""; ua = ""; ref = ""
    }

    public func finish() -> M3UResult { M3UResult(channels: out, epgUrl: epgUrl) }

    /// The title starts after the first comma that is not inside a quoted attribute.
    static func titleComma(_ line: String) -> String.Index? {
        var inQuotes = false
        var i = line.startIndex
        while i < line.endIndex {
            switch line[i] {
            case "\"": inQuotes.toggle()
            case ",": if !inQuotes { return i }
            default: break
            }
            i = line.index(after: i)
        }
        return nil
    }

    static func attributes(_ s: String) -> [String: String] {
        var out: [String: String] = [:]
        for m in attrRegex.matches(in: s) { out[m.group(1).lowercased()] = m.group(2) }
        return out
    }
}

extension String {
    /// Starts with [prefix], ignoring case.
    func startsCI(_ prefix: String) -> Bool {
        range(of: prefix, options: [.caseInsensitive, .anchored]) != nil
    }
}

/// Reads a text file line by line in pieces (UTF-8; "\n", "\r\n" or "\r" line ends).
enum LineReader {
    static func forEachLine(of file: URL, _ body: (String) -> Void) throws {
        let handle = try FileHandle(forReadingFrom: file)
        defer { try? handle.close() }
        var pending = Data()
        func emit(_ bytes: Data) {
            body(String(decoding: bytes, as: UTF8.self))
        }
        while true {
            let chunk = try handle.read(upToCount: 256 * 1024) ?? Data()
            if chunk.isEmpty { break }
            pending.append(chunk)
            var start = pending.startIndex
            var i = start
            while i < pending.endIndex {
                let b = pending[i]
                if b == 0x0A || b == 0x0D {
                    emit(pending[start..<i])
                    // "\r\n" is one line end.
                    if b == 0x0D, pending.index(after: i) < pending.endIndex, pending[pending.index(after: i)] == 0x0A {
                        i = pending.index(after: i)
                    }
                    start = pending.index(after: i)
                }
                i = pending.index(after: i)
            }
            pending = Data(pending[start...])
        }
        if !pending.isEmpty { emit(pending) }
    }
}
