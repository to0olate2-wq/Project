import Foundation
#if canImport(Compression)
import Compression
#endif

/// Gzip files (guides are often ".xml.gz"): the header is read here, the rest is plain DEFLATE,
/// which Apple's Compression library unpacks piece by piece.
enum GZip {
    static func isGzip(_ data: Data) -> Bool {
        data.count >= 2 && data[data.startIndex] == 0x1f && data[data.startIndex + 1] == 0x8b
    }

    static func isGzip(_ file: URL) throws -> Bool {
        let h = try FileHandle(forReadingFrom: file)
        defer { try? h.close() }
        return isGzip(try h.read(upToCount: 2) ?? Data())
    }

    /// Length of the gzip header at the start of [d], or nil when it isn't one (or is cut short).
    static func headerLength(_ d: Data) -> Int? {
        let b = [UInt8](d.prefix(64 * 1024))
        guard b.count >= 10, b[0] == 0x1f, b[1] == 0x8b, b[2] == 8 else { return nil }
        let flags = b[3]
        var i = 10
        if flags & 0x04 != 0 { // extra field
            guard i + 2 <= b.count else { return nil }
            i += 2 + Int(b[i]) + Int(b[i + 1]) << 8
        }
        if flags & 0x08 != 0 { // file name
            while i < b.count && b[i] != 0 { i += 1 }
            i += 1
        }
        if flags & 0x10 != 0 { // comment
            while i < b.count && b[i] != 0 { i += 1 }
            i += 1
        }
        if flags & 0x02 != 0 { i += 2 } // header checksum
        return i <= b.count ? i : nil
    }

    #if canImport(Compression)
    /// [data] packed as a gzip file.
    static func compress(_ data: Data) throws -> Data {
        var out = Data([0x1f, 0x8b, 8, 0, 0, 0, 0, 0, 0, 0x13])
        out.append(data.isEmpty ? Data([3, 0]) : try (data as NSData).compressed(using: .zlib) as Data)
        var crc: UInt32 = 0xFFFF_FFFF
        for b in data {
            crc ^= UInt32(b)
            for _ in 0 ..< 8 { crc = (crc >> 1) ^ (crc & 1 == 1 ? 0xEDB8_8320 : 0) }
        }
        for v in [~crc, UInt32(truncatingIfNeeded: data.count)] { withUnsafeBytes(of: v.littleEndian) { out.append(contentsOf: $0) } }
        return out
    }
    #endif

    static func decompress(_ data: Data) throws -> Data {
        var out = Data()
        try inflate(chunks: { first in first ? data : nil }) { out.append($0) }
        return out
    }

    static func decompress(_ file: URL, to target: URL) throws {
        let input = try FileHandle(forReadingFrom: file)
        defer { try? input.close() }
        FileManager.default.createFile(atPath: target.path, contents: nil)
        let output = try FileHandle(forWritingTo: target)
        defer { try? output.close() }
        try inflate(chunks: { _ in
            let d = try input.read(upToCount: 256 * 1024) ?? Data()
            return d.isEmpty ? nil : d
        }) { try output.write(contentsOf: $0) }
    }

    /// Unpacks the gzip stream that [chunks] hands over piece by piece (nil at the end); [emit] gets the output.
    static func inflate(chunks: (_ first: Bool) throws -> Data?, emit: (Data) throws -> Void) throws {
        #if canImport(Compression)
        guard var first = try chunks(true), let skip = headerLength(first) else {
            throw LoadError.empty("The guide file is not a valid gzip file")
        }
        first = first.subdata(in: (first.startIndex + skip)..<first.endIndex)

        let stream = UnsafeMutablePointer<compression_stream>.allocate(capacity: 1)
        defer { stream.deallocate() }
        guard compression_stream_init(stream, COMPRESSION_STREAM_DECODE, COMPRESSION_ZLIB) == COMPRESSION_STATUS_OK else {
            throw LoadError.empty("The guide file can't be unpacked")
        }
        defer { compression_stream_destroy(stream) }

        let outSize = 256 * 1024
        let outBuf = UnsafeMutablePointer<UInt8>.allocate(capacity: outSize)
        defer { outBuf.deallocate() }
        let dummy = UnsafeMutablePointer<UInt8>.allocate(capacity: 1)
        defer { dummy.deallocate() }

        var pending: Data? = first
        var done = false
        while !done {
            let chunk = pending ?? Data()
            let last = pending == nil
            try chunk.withUnsafeBytes { (raw: UnsafeRawBufferPointer) in
                if let base = raw.bindMemory(to: UInt8.self).baseAddress, raw.count > 0 {
                    stream.pointee.src_ptr = base
                    stream.pointee.src_size = raw.count
                } else {
                    stream.pointee.src_ptr = UnsafePointer(dummy)
                    stream.pointee.src_size = 0
                }
                let flags = last ? Int32(bitPattern: COMPRESSION_STREAM_FINALIZE.rawValue) : 0
                while true {
                    stream.pointee.dst_ptr = outBuf
                    stream.pointee.dst_size = outSize
                    let before = stream.pointee.src_size
                    let status = compression_stream_process(stream, flags)
                    let produced = outSize - stream.pointee.dst_size
                    if produced > 0 { try emit(Data(bytes: outBuf, count: produced)) }
                    if status == COMPRESSION_STATUS_ERROR { throw LoadError.empty("The guide file is damaged") }
                    if status == COMPRESSION_STATUS_END { done = true; return }
                    // More to read when this piece is used up and the output wasn't full.
                    if stream.pointee.src_size == 0 && stream.pointee.dst_size > 0 { break }
                    if produced == 0 && stream.pointee.src_size == before { break } // no progress: stop, don't spin
                }
            }
            if last { break }
            pending = try chunks(false)
        }
        #else
        throw LoadError.empty("Gzip guides aren't supported on this system")
        #endif
    }
}
