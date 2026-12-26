import Foundation

public struct WavInfo: Equatable, Sendable {
    public let sampleRate: Int
    public let channels: Int
    public let bitsPerSample: Int
    public let dataOffset: Int64
    public let dataBytes: Int64

    public init(sampleRate: Int, channels: Int, bitsPerSample: Int, dataOffset: Int64, dataBytes: Int64) {
        self.sampleRate = sampleRate
        self.channels = channels
        self.bitsPerSample = bitsPerSample
        self.dataOffset = dataOffset
        self.dataBytes = dataBytes
    }

    public var frameCount: Int64 {
        if channels <= 0 || bitsPerSample <= 0 { return 0 }
        return dataBytes / Int64(channels * (bitsPerSample / 8))
    }

    public var durationMs: Int64 {
        if sampleRate <= 0 { return 0 }
        return frameCount * 1000 / Int64(sampleRate)
    }
}

public enum Wav {
    public static let headerSize = 44

    public static func header(sampleRate: Int, channels: Int, dataBytes: Int64) -> Data {
        let bitsPerSample: Int16 = 16
        let byteRate = Int32(sampleRate * channels * Int(bitsPerSample) / 8)
        let blockAlign = Int16(channels * Int(bitsPerSample) / 8)
        var data = Data(capacity: headerSize)

        data.append(contentsOf: "RIFF".utf8)
        let chunkSize = UInt32(truncatingIfNeeded: min(Int64(UInt32.max), 36 + dataBytes))
        var cs = chunkSize.littleEndian
        data.append(Data(bytes: &cs, count: 4))

        data.append(contentsOf: "WAVEfmt ".utf8)
        var subchunk1Size = UInt32(16).littleEndian
        data.append(Data(bytes: &subchunk1Size, count: 4))

        var audioFormat = UInt16(1).littleEndian // PCM
        data.append(Data(bytes: &audioFormat, count: 2))

        var numChannels = UInt16(channels).littleEndian
        data.append(Data(bytes: &numChannels, count: 2))

        var sr = UInt32(sampleRate).littleEndian
        data.append(Data(bytes: &sr, count: 4))

        var br = byteRate.littleEndian
        data.append(Data(bytes: &br, count: 4))

        var ba = blockAlign.littleEndian
        data.append(Data(bytes: &ba, count: 2))

        var bps = bitsPerSample.littleEndian
        data.append(Data(bytes: &bps, count: 2))

        data.append(contentsOf: "data".utf8)
        let subchunk2Size = UInt32(truncatingIfNeeded: min(Int64(UInt32.max), dataBytes))
        var sc2 = subchunk2Size.littleEndian
        data.append(Data(bytes: &sc2, count: 4))

        return data
    }

    public static func info(url: URL) -> WavInfo? {
        guard let handle = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? handle.close() }

        guard let headData = try? handle.read(upToCount: 4096), headData.count >= headerSize else { return nil }
        let riff = String(decoding: headData[0..<4], as: UTF8.self)
        let wave = String(decoding: headData[8..<12], as: UTF8.self)
        guard riff == "RIFF", wave == "WAVE" else { return nil }

        var pos = 12
        var sampleRate = 0
        var channels = 0
        var bits = 0

        let fileLen: Int64
        if let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
           let size = attrs[.size] as? NSNumber {
            fileLen = size.int64Value
        } else {
            fileLen = Int64(headData.count)
        }

        while pos + 8 <= headData.count {
            let id = String(decoding: headData[pos..<pos+4], as: UTF8.self)
            let chunkSize = headData.withUnsafeBytes { ptr in
                ptr.loadUnaligned(fromByteOffset: pos + 4, as: UInt32.self).littleEndian
            }
            let size = Int64(chunkSize)
            let body = pos + 8

            if id == "fmt " {
                if body + 16 <= headData.count {
                    channels = Int(headData.withUnsafeBytes { $0.loadUnaligned(fromByteOffset: body + 2, as: UInt16.self).littleEndian })
                    sampleRate = Int(headData.withUnsafeBytes { $0.loadUnaligned(fromByteOffset: body + 4, as: UInt32.self).littleEndian })
                    bits = Int(headData.withUnsafeBytes { $0.loadUnaligned(fromByteOffset: body + 14, as: UInt16.self).littleEndian })
                }
            } else if id == "data" {
                let available = fileLen - Int64(body)
                let bytes = (size == 0 || size > available) ? available : size
                if sampleRate <= 0 || channels <= 0 || bits != 16 { return nil }
                let frameBytes = Int64(channels * 2)
                return WavInfo(
                    sampleRate: sampleRate,
                    channels: channels,
                    bitsPerSample: bits,
                    dataOffset: Int64(body),
                    dataBytes: bytes - (bytes % frameBytes)
                )
            }
            pos = body + Int(size) + (Int(size) & 1)
        }
        return nil
    }

    /// Brings the header of a recording that was broken off in line with what is in the file.
    public static func repair(url: URL) {
        guard let info = info(url: url), info.dataOffset == Int64(headerSize),
              let size = (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value,
              let handle = try? FileHandle(forWritingTo: url) else { return }
        defer { try? handle.close() }
        let frameBytes = Int64(info.channels * 2)
        let bytes = (size - Int64(headerSize)) / frameBytes * frameBytes
        guard bytes != info.dataBytes || bytes > 0 else { return }
        try? handle.write(contentsOf: header(sampleRate: info.sampleRate, channels: info.channels, dataBytes: bytes))
    }

    public static func peaks(url: URL, buckets: Int = 128) -> [UInt8] {
        guard let info = info(url: url) else { return [] }
        guard let handle = try? FileHandle(forReadingFrom: url) else { return [] }
        defer { try? handle.close() }

        let frames = info.frameCount
        if frames <= 0 { return [] }

        var result = [UInt8](repeating: 0, count: buckets)
        let frameBytes = info.channels * 2

        // Looks at a few places in every part, which is enough to draw it, also for an hour of music.
        let looks: Int64 = 8
        let lookFrames: Int64 = 256
        for b in 0..<buckets {
            let startFrame = Int64(b) * frames / Int64(buckets)
            let endFrame = max(startFrame + 1, Int64(b + 1) * frames / Int64(buckets))
            guard startFrame < frames else { break }
            let length = min(frames, endFrame) - startFrame
            var loudest = 0
            for look in 0..<(length <= looks * lookFrames ? 1 : looks) {
                let isWhole = length <= looks * lookFrames
                let from = startFrame + (isWhole ? 0 : look * length / looks)
                let count = isWhole ? length : lookFrames
                guard (try? handle.seek(toOffset: UInt64(info.dataOffset + from * Int64(frameBytes)))) != nil,
                      let chunk = try? handle.read(upToCount: Int(count) * frameBytes) else { continue }
                chunk.withUnsafeBytes { raw in
                    for at in stride(from: 0, to: raw.count - 1, by: 2) {
                        let sample = Int16(littleEndian: raw.loadUnaligned(fromByteOffset: at, as: Int16.self))
                        loudest = max(loudest, abs(Int(sample)))
                    }
                }
            }
            result[b] = UInt8(min(255, loudest * 255 / 32767))
        }
        return result
    }
}

public final class WavWriter {
    private let url: URL
    private let sampleRate: Int
    private let channels: Int
    private var fileHandle: FileHandle
    private var dataBytes: Int64 = 0

    public init(url: URL, sampleRate: Int, channels: Int) throws {
        self.url = url
        self.sampleRate = sampleRate
        self.channels = channels
        // The header is good from the start: a length of 0 means "to the end of the file".
        try Wav.header(sampleRate: sampleRate, channels: channels, dataBytes: 0).write(to: url)
        fileHandle = try FileHandle(forWritingTo: url)
        try fileHandle.seekToEnd()
    }

    public func write(samples: [Int16]) throws {
        guard !samples.isEmpty else { return }
        try write(bytes: samples.map(\.littleEndian).withUnsafeBufferPointer { Data(buffer: $0) })
    }

    public func write(bytes: Data) throws {
        try fileHandle.write(contentsOf: bytes)
        dataBytes += Int64(bytes.count)
    }

    public func flushHeader() throws {
        let currentPos = try fileHandle.offset()
        try fileHandle.seek(toOffset: 0)
        let header = Wav.header(sampleRate: sampleRate, channels: channels, dataBytes: dataBytes)
        try fileHandle.write(contentsOf: header)
        try fileHandle.seek(toOffset: currentPos)
    }

    public func close() throws {
        defer { try? fileHandle.close() }
        try flushHeader()
    }

    deinit {
        try? fileHandle.close()
    }
}

public final class PcmReader {
    public let info: WavInfo
    private let handle: FileHandle
    private let frameBytes: Int
    private let blockFrames = 8192
    private var buffer: Data
    private var blockStart: Int64 = -1
    private var blockCount: Int = 0

    public init(url: URL) throws {
        guard let info = Wav.info(url: url) else {
            throw NSError(domain: "PcmReader", code: 1, userInfo: [NSLocalizedDescriptionKey: "\(url.lastPathComponent) is not a 16-bit WAV file"])
        }
        self.info = info
        self.handle = try FileHandle(forReadingFrom: url)
        self.frameBytes = info.channels * 2
        self.buffer = Data(count: blockFrames * frameBytes)
    }

    public var channels: Int { info.channels }

    public func sample(frame: Int64, channel: Int) -> Float {
        if frame < 0 || frame >= info.frameCount { return 0.0 }
        if blockStart < 0 || frame < blockStart || frame >= blockStart + Int64(blockCount) {
            load(frame: frame)
        }
        let localFrame = Int(frame - blockStart)
        let ch = min(channel, info.channels - 1)
        let offset = localFrame * frameBytes + ch * 2
        if offset + 2 <= buffer.count {
            let sampleVal = buffer.withUnsafeBytes { ptr in
                ptr.loadUnaligned(fromByteOffset: offset, as: Int16.self).littleEndian
            }
            return Float(sampleVal) / 32768.0
        }
        return 0.0
    }

    private func load(frame: Int64) {
        blockStart = (frame / Int64(blockFrames)) * Int64(blockFrames)
        let want = Int(min(Int64(blockFrames), info.frameCount - blockStart))
        let byteOffset = UInt64(info.dataOffset + blockStart * Int64(frameBytes))
        try? handle.seek(toOffset: byteOffset)
        if let data = try? handle.read(upToCount: want * frameBytes) {
            self.buffer = data
            self.blockCount = data.count / frameBytes
        } else {
            self.blockCount = 0
        }
    }

    public func close() {
        try? handle.close()
    }

    deinit {
        close()
    }
}
