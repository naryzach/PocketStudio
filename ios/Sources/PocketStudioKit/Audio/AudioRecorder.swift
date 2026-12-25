import Foundation
import AVFoundation

public struct CapturedAudio: Sendable {
    public let url: URL
    public let durationMs: Int64
    public let sampleRate: Int
    public let channels: Int
    public let peaks: [UInt8]
    public let clipped: Bool

    public init(url: URL, durationMs: Int64, sampleRate: Int, channels: Int, peaks: [UInt8], clipped: Bool) {
        self.url = url
        self.durationMs = durationMs
        self.sampleRate = sampleRate
        self.channels = channels
        self.peaks = peaks
        self.clipped = clipped
    }
}

/// Real WAV microphone recorder built on `AudioMicHub` + `WavWriter`, with live waveform peaks,
/// clipping detection, pause/resume, count-in click, backing-track overdub playback, and file import.
public final class AudioRecorder: ObservableObject, @unchecked Sendable {
    public static let ownerId = "recorder"

    @Published public private(set) var isRecording: Bool = false
    @Published public private(set) var isPaused: Bool = false
    @Published public private(set) var countInLeft: Int = 0
    @Published public private(set) var elapsedMs: Int64 = 0
    @Published public private(set) var level: Float = 0.0
    @Published public private(set) var clipped: Bool = false
    @Published public private(set) var recentPeaks: [Float] = []
    @Published public private(set) var errorMessage: String? = nil

    private let hub: AudioMicHub
    private let lock = NSLock()

    private var writer: WavWriter?
    private var targetURL: URL?
    private var capturedSampleRate: Int = 48000
    private var framesWritten: Int64 = 0
    private var pausedFlag: Bool = false
    private var clippedFlag: Bool = false
    private var slicePeaks: [Float] = []
    private var sliceMax: Float = 0.0
    private var sliceFrames: Int = 0
    private var recentWindow: [Float] = []
    private var backingPlayer: AVAudioPlayer?
    private var countInTask: Task<Void, Never>?
    private var clickTimer: Timer?
    private var clickBeatIndex: Int = 0

    public init(hub: AudioMicHub = .shared) {
        self.hub = hub
    }

    public func start(
        to url: URL,
        countInBeats: Int = 0,
        bpm: Int = 100,
        clickWhileRecording: Bool = false,
        backingURL: URL? = nil
    ) {
        stopClick()
        countInTask?.cancel()
        countInTask = nil

        DispatchQueue.main.async {
            self.errorMessage = nil
            self.elapsedMs = 0
            self.level = 0
            self.clipped = false
            self.recentPeaks = []
            self.isPaused = false
        }

        if countInBeats > 0 && bpm > 0 {
            let beatInterval = 60.0 / Double(max(30, min(300, bpm)))
            DispatchQueue.main.async {
                self.isRecording = true
                self.countInLeft = countInBeats
            }
            countInTask = Task { [weak self] in
                guard let self = self else { return }
                for beat in stride(from: countInBeats, through: 1, by: -1) {
                    if Task.isCancelled { return }
                    await MainActor.run {
                        self.countInLeft = beat
                        SoundPreview.shared.playClick(accent: beat == countInBeats)
                    }
                    try? await Task.sleep(nanoseconds: UInt64(beatInterval * 1_000_000_000))
                }
                if Task.isCancelled { return }
                await MainActor.run {
                    self.countInLeft = 0
                    self.beginCapture(to: url, bpm: bpm, clickWhileRecording: clickWhileRecording, backingURL: backingURL)
                }
            }
        } else {
            beginCapture(to: url, bpm: bpm, clickWhileRecording: clickWhileRecording, backingURL: backingURL)
        }
    }

    private func beginCapture(to url: URL, bpm: Int, clickWhileRecording: Bool, backingURL: URL?) {
        lock.lock()
        self.targetURL = url
        self.writer = nil
        self.framesWritten = 0
        self.pausedFlag = false
        self.clippedFlag = false
        self.slicePeaks = []
        self.sliceMax = 0
        self.sliceFrames = 0
        self.recentWindow = []
        lock.unlock()

        if let backingURL = backingURL, let player = try? AVAudioPlayer(contentsOf: backingURL) {
            player.prepareToPlay()
            player.play()
            self.backingPlayer = player
        }

        if clickWhileRecording && bpm > 0 {
            startClick(bpm: bpm)
        }

        let err = hub.start(
            owner: Self.ownerId,
            onPreempted: { [weak self] in
                _ = self?.stop()
            },
            onSamples: { [weak self] samples, rate in
                self?.processBuffer(samples: samples, sampleRate: rate)
            }
        )

        if let err = err {
            backingPlayer?.stop()
            backingPlayer = nil
            stopClick()
            DispatchQueue.main.async {
                self.isRecording = false
                self.errorMessage = err
            }
        } else {
            DispatchQueue.main.async {
                self.isRecording = true
                self.isPaused = false
            }
        }
    }

    private func processBuffer(samples: [Float], sampleRate: Int) {
        lock.lock()
        guard let url = targetURL else {
            lock.unlock()
            return
        }
        if pausedFlag {
            lock.unlock()
            DispatchQueue.main.async { self.level = 0 }
            return
        }
        if writer == nil {
            capturedSampleRate = sampleRate
            writer = try? WavWriter(url: url, sampleRate: sampleRate, channels: 1)
        }
        guard let w = writer else {
            lock.unlock()
            return
        }

        var pcm = [Int16](repeating: 0, count: samples.count)
        var chunkMax: Float = 0.0
        var hotCount = 0
        for i in 0..<samples.count {
            let s = samples[i]
            let a = abs(s)
            if a > chunkMax { chunkMax = a }
            if a >= 0.995 { hotCount += 1 }
            let clamped = max(-1.0, min(1.0, s))
            pcm[i] = Int16(clamping: Int(clamped * 32767.0))
        }
        if hotCount >= 3 && !clippedFlag {
            clippedFlag = true
        }
        try? w.write(samples: pcm)
        framesWritten += Int64(samples.count)

        let sliceLen = max(1, sampleRate / 20)
        sliceMax = max(sliceMax, chunkMax)
        sliceFrames += samples.count
        while sliceFrames >= sliceLen {
            slicePeaks.append(sliceMax)
            recentWindow.append(sliceMax)
            if recentWindow.count > 80 { recentWindow.removeFirst() }
            sliceFrames -= sliceLen
            sliceMax = 0
        }

        let elapsed = framesWritten * 1000 / Int64(max(1, sampleRate))
        let isClip = clippedFlag
        let recentCopy = recentWindow
        lock.unlock()

        DispatchQueue.main.async {
            self.level = min(1.0, chunkMax)
            self.elapsedMs = elapsed
            self.clipped = isClip
            self.recentPeaks = recentCopy
        }
    }

    public func pause() {
        lock.lock()
        pausedFlag = true
        lock.unlock()
        backingPlayer?.pause()
        stopClick()
        DispatchQueue.main.async {
            self.isPaused = true
            self.level = 0
        }
    }

    public func resume(bpm: Int = 100, clickWhileRecording: Bool = false) {
        lock.lock()
        pausedFlag = false
        lock.unlock()
        backingPlayer?.play()
        if clickWhileRecording && bpm > 0 {
            startClick(bpm: bpm)
        }
        DispatchQueue.main.async {
            self.isPaused = false
        }
    }

    public func stop() -> CapturedAudio? {
        countInTask?.cancel()
        countInTask = nil
        stopClick()
        backingPlayer?.stop()
        backingPlayer = nil
        hub.stop(owner: Self.ownerId)

        lock.lock()
        let w = writer
        let url = targetURL
        let frames = framesWritten
        let rate = capturedSampleRate
        let wasClipped = clippedFlag
        let rawPeaks = slicePeaks
        writer = nil
        targetURL = nil
        framesWritten = 0
        pausedFlag = false
        lock.unlock()

        try? w?.close()

        DispatchQueue.main.async {
            self.isRecording = false
            self.isPaused = false
            self.countInLeft = 0
            self.level = 0
        }

        guard let outURL = url, frames > 0 else {
            if let u = url { try? FileManager.default.removeItem(at: u) }
            return nil
        }

        let durationMs = frames * 1000 / Int64(max(1, rate))
        let peaks = downsamplePeaks(rawPeaks, buckets: 128)
        return CapturedAudio(
            url: outURL,
            durationMs: durationMs,
            sampleRate: rate,
            channels: 1,
            peaks: peaks,
            clipped: wasClipped
        )
    }

    public func cancel() {
        countInTask?.cancel()
        countInTask = nil
        stopClick()
        backingPlayer?.stop()
        backingPlayer = nil
        hub.stop(owner: Self.ownerId)

        lock.lock()
        let w = writer
        let url = targetURL
        writer = nil
        targetURL = nil
        framesWritten = 0
        pausedFlag = false
        lock.unlock()

        try? w?.close()
        if let u = url { try? FileManager.default.removeItem(at: u) }

        DispatchQueue.main.async {
            self.isRecording = false
            self.isPaused = false
            self.countInLeft = 0
            self.elapsedMs = 0
            self.level = 0
            self.recentPeaks = []
        }
    }

    private func startClick(bpm: Int) {
        stopClick()
        clickBeatIndex = 0
        let interval = 60.0 / Double(max(30, min(300, bpm)))
        DispatchQueue.main.async { [weak self] in
            guard let self = self else { return }
            self.clickTimer = Timer.scheduledTimer(withTimeInterval: interval, repeats: true) { [weak self] _ in
                guard let self = self else { return }
                let accent = self.clickBeatIndex % 4 == 0
                self.clickBeatIndex += 1
                Task { @MainActor in
                    SoundPreview.shared.playClick(accent: accent)
                }
            }
        }
    }

    private func stopClick() {
        clickTimer?.invalidate()
        clickTimer = nil
    }

    private func downsamplePeaks(_ peaks: [Float], buckets: Int) -> [UInt8] {
        if peaks.isEmpty { return [] }
        let count = min(buckets, peaks.count)
        var out = [UInt8](repeating: 0, count: count)
        for i in 0..<count {
            let start = i * peaks.count / count
            let end = max(start + 1, (i + 1) * peaks.count / count)
            var m: Float = 0
            for j in start..<min(end, peaks.count) {
                if peaks[j] > m { m = peaks[j] }
            }
            out[i] = UInt8(max(0, min(255, Int(m * 255.0))))
        }
        return out
    }

    /// Converts an imported audio file (M4A, MP3, WAV, CAF, AIFF) to 16-bit PCM WAV at `destinationURL`.
    public static func importAudioFile(from sourceURL: URL, to destinationURL: URL) -> CapturedAudio? {
        let accessed = sourceURL.startAccessingSecurityScopedResource()
        defer { if accessed { sourceURL.stopAccessingSecurityScopedResource() } }

        guard let audioFile = try? AVAudioFile(forReading: sourceURL) else { return nil }
        let inFormat = audioFile.processingFormat
        let rate = Int(inFormat.sampleRate)
        let channels = min(2, max(1, Int(inFormat.channelCount)))
        guard let writer = try? WavWriter(url: destinationURL, sampleRate: rate, channels: channels) else { return nil }

        let chunkFrames: AVAudioFrameCount = 8192
        guard let buffer = AVAudioPCMBuffer(pcmFormat: inFormat, frameCapacity: chunkFrames) else { return nil }

        var totalFrames: Int64 = 0
        var clipped = false

        while true {
            do {
                try audioFile.read(into: buffer, frameCount: chunkFrames)
            } catch {
                break
            }
            let frames = Int(buffer.frameLength)
            if frames == 0 { break }
            guard let data = buffer.floatChannelData else { break }

            var pcm = [Int16](repeating: 0, count: frames * channels)
            for i in 0..<frames {
                for ch in 0..<channels {
                    let s = data[ch][i]
                    if abs(s) >= 0.995 { clipped = true }
                    pcm[i * channels + ch] = Int16(clamping: Int(max(-1.0, min(1.0, s)) * 32767.0))
                }
            }
            try? writer.write(samples: pcm)
            totalFrames += Int64(frames)
        }

        try? writer.close()
        guard totalFrames > 0 else {
            try? FileManager.default.removeItem(at: destinationURL)
            return nil
        }

        let durationMs = totalFrames * 1000 / Int64(max(1, rate))
        let peaks = Wav.peaks(url: destinationURL, buckets: 128)
        return CapturedAudio(
            url: destinationURL,
            durationMs: durationMs,
            sampleRate: rate,
            channels: channels,
            peaks: peaks,
            clipped: clipped
        )
    }
}
