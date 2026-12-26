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
///
/// Call it on the main thread. What was recorded is never thrown away without `cancel()`: when the phone takes the
/// microphone, the recording pauses, and when it can't be written any more, it ends and `onEndedByItself` gets it.
public final class AudioRecorder: ObservableObject, @unchecked Sendable {
    public static let ownerId = "recorder"
    public static let interruptedMessage = "The phone needed the microphone, for a call perhaps. What you recorded is kept. Tap Resume to go on."

    @Published public private(set) var isRecording: Bool = false
    @Published public private(set) var isPaused: Bool = false
    @Published public private(set) var countInLeft: Int = 0
    @Published public private(set) var elapsedMs: Int64 = 0
    @Published public private(set) var level: Float = 0.0
    @Published public private(set) var clipped: Bool = false
    @Published public private(set) var recentPeaks: [Float] = []
    @Published public private(set) var errorMessage: String? = nil

    /// The recording had to end, because the phone is full for example. It gets what there is, and the reason.
    public var onEndedByItself: ((CapturedAudio?, String) -> Void)?

    private let hub: AudioMicHub
    private let lock = NSLock()

    private var writer: WavWriter?
    private var targetURL: URL?
    private var capturedSampleRate: Int = 0
    private var resampler: LinearResampler?
    private var framesWritten: Int64 = 0
    private var framesAtLastHeader: Int64 = 0
    private var isCapturing: Bool = false
    private var clippedFlag: Bool = false
    private var slicePeaks: [Float] = []
    private var sliceMax: Float = 0.0
    private var sliceFrames: Int = 0
    private var recentWindow: [Float] = []

    private var backingPlayer: AVAudioPlayer?
    private var countInTask: Task<Void, Never>?
    private var clickTimer: Timer?
    private var clickBeatIndex: Int = 0
    private var clickBpm: Int = 0
    private var lostMicrophone = false

    public init(hub: AudioMicHub = .shared) {
        self.hub = hub
    }

    /// The file that is being recorded right now.
    public var currentFile: URL? {
        lock.lock()
        defer { lock.unlock() }
        return targetURL
    }

    // MARK: - Recording

    public func start(
        to url: URL,
        countInBeats: Int = 0,
        bpm: Int = 100,
        clickWhileRecording: Bool = false,
        backingURL: URL? = nil
    ) {
        guard !isRecording else { return }
        errorMessage = nil
        elapsedMs = 0
        level = 0
        clipped = false
        recentPeaks = []
        isPaused = false
        countInLeft = 0
        lostMicrophone = false
        clickBpm = clickWhileRecording ? bpm : 0

        lock.lock()
        targetURL = url
        writer = nil
        capturedSampleRate = 0
        resampler = nil
        framesWritten = 0
        framesAtLastHeader = 0
        isCapturing = false
        clippedFlag = false
        slicePeaks = []
        sliceMax = 0
        sliceFrames = 0
        recentWindow = []
        lock.unlock()

        // The microphone takes a moment to come on, so it is on before the count-in ends.
        if let problem = turnMicrophoneOn() {
            lock.lock()
            targetURL = nil
            lock.unlock()
            errorMessage = problem
            return
        }
        isRecording = true
        if let backingURL, let player = try? AVAudioPlayer(contentsOf: backingURL) {
            player.prepareToPlay()
            backingPlayer = player
        }

        guard countInBeats > 0, bpm > 0 else { return beginCapture() }
        let pause = UInt64(60.0 / Double(Self.usable(bpm)) * 1_000_000_000)
        countInLeft = countInBeats
        countInTask = Task { @MainActor [weak self] in
            for beat in stride(from: countInBeats, through: 1, by: -1) {
                guard let self, !Task.isCancelled else { return }
                self.countInLeft = beat
                SoundPreview.shared.playClick(accent: (countInBeats - beat) % 4 == 0)
                try? await Task.sleep(nanoseconds: pause)
            }
            guard let self, !Task.isCancelled else { return }
            self.countInTask = nil
            self.countInLeft = 0
            self.beginCapture()
        }
    }

    private static func usable(_ bpm: Int) -> Int { max(RecordClock.minBpm, min(RecordClock.maxBpm, bpm)) }

    private func turnMicrophoneOn() -> String? {
        hub.start(
            owner: Self.ownerId,
            onPreempted: { [weak self] in
                DispatchQueue.main.async { self?.microphoneWasTaken() }
            },
            onSamples: { [weak self] samples, rate in
                self?.processBuffer(samples: samples, sampleRate: rate)
            }
        )
    }

    private func beginCapture() {
        setCapturing(true)
        backingPlayer?.play()
        startClick()
    }

    private func setCapturing(_ on: Bool) {
        lock.lock()
        isCapturing = on
        lock.unlock()
    }

    private func microphoneWasTaken() {
        guard isRecording else { return }
        lostMicrophone = true
        if countInTask != nil {
            // Nothing was recorded yet.
            cancel()
            errorMessage = "The phone needed the microphone. Start again."
            return
        }
        pause()
        errorMessage = Self.interruptedMessage
    }

    private func processBuffer(samples incoming: [Float], sampleRate: Int) {
        lock.lock()
        guard isCapturing, let url = targetURL, sampleRate > 0, !incoming.isEmpty else {
            lock.unlock()
            return
        }
        if capturedSampleRate == 0 { capturedSampleRate = sampleRate }
        var samples = incoming
        if sampleRate != capturedSampleRate {
            if resampler?.from != sampleRate { resampler = LinearResampler(from: sampleRate, to: capturedSampleRate) }
            samples = resampler?.process(incoming) ?? incoming
        }

        var pcm = [Int16](repeating: 0, count: samples.count)
        var chunkMax: Float = 0.0
        var hotCount = 0
        let sliceLen = max(1, capturedSampleRate / 20)
        for i in 0..<samples.count {
            let s = samples[i].isFinite ? samples[i] : 0
            let a = abs(s)
            if a > chunkMax { chunkMax = a }
            if a > sliceMax { sliceMax = a }
            if a >= 0.995 { hotCount += 1 }
            pcm[i] = Int16(clamping: Int(max(-1.0, min(1.0, s)) * 32767.0))
            sliceFrames += 1
            if sliceFrames >= sliceLen {
                slicePeaks.append(sliceMax)
                recentWindow.append(sliceMax)
                sliceFrames = 0
                sliceMax = 0
            }
        }
        if recentWindow.count > 80 { recentWindow.removeFirst(recentWindow.count - 80) }
        if hotCount >= 3 { clippedFlag = true }

        do {
            let writer = try self.writer ?? WavWriter(url: url, sampleRate: capturedSampleRate, channels: 1)
            self.writer = writer
            try writer.write(samples: pcm)
            framesWritten += Int64(pcm.count)
            // So that the file is good even if the app is closed in the middle of it.
            if framesWritten - framesAtLastHeader >= Int64(capturedSampleRate) * 2 {
                try writer.flushHeader()
                framesAtLastHeader = framesWritten
            }
        } catch {
            isCapturing = false
            lock.unlock()
            DispatchQueue.main.async { self.endBecause("The recording had to end, because it could not be saved any more. Is the phone full?") }
            return
        }

        let elapsed = framesWritten * 1000 / Int64(max(1, capturedSampleRate))
        let isClip = clippedFlag
        let recentCopy = recentWindow
        lock.unlock()

        DispatchQueue.main.async {
            guard self.isRecording, !self.isPaused else { return }
            self.level = min(1.0, chunkMax)
            self.elapsedMs = elapsed
            self.clipped = isClip
            self.recentPeaks = recentCopy
        }
    }

    private func endBecause(_ reason: String) {
        guard isRecording else { return }
        let captured = stop()
        errorMessage = reason
        onEndedByItself?(captured, reason)
    }

    public func pause() {
        guard isRecording, !isPaused else { return }
        setCapturing(false)
        backingPlayer?.pause()
        stopClick()
        lock.lock()
        try? writer?.flushHeader()
        lock.unlock()
        isPaused = true
        level = 0
    }

    public func resume() {
        guard isRecording, isPaused else { return }
        if lostMicrophone {
            if let problem = turnMicrophoneOn() {
                errorMessage = problem
                return
            }
            lostMicrophone = false
        }
        errorMessage = nil
        isPaused = false
        beginCapture()
    }

    public func stop() -> CapturedAudio? {
        guard let file = endSession() else { return nil }
        guard file.frames > 0 else {
            try? FileManager.default.removeItem(at: file.url)
            return nil
        }
        return CapturedAudio(
            url: file.url,
            durationMs: file.frames * 1000 / Int64(max(1, file.rate)),
            sampleRate: file.rate,
            channels: 1,
            peaks: Self.downsamplePeaks(file.peaks, buckets: 128),
            clipped: file.clipped
        )
    }

    public func cancel() {
        if let url = endSession()?.url { try? FileManager.default.removeItem(at: url) }
        elapsedMs = 0
        recentPeaks = []
        clipped = false
    }

    private struct Session {
        let url: URL
        let frames: Int64
        let rate: Int
        let clipped: Bool
        let peaks: [Float]
    }

    private func endSession() -> Session? {
        countInTask?.cancel()
        countInTask = nil
        stopClick()
        backingPlayer?.stop()
        backingPlayer = nil
        hub.stop(owner: Self.ownerId)

        lock.lock()
        isCapturing = false
        if sliceFrames > 0 { slicePeaks.append(sliceMax) }
        try? writer?.close()
        let session = targetURL.map {
            Session(url: $0, frames: framesWritten, rate: capturedSampleRate, clipped: clippedFlag, peaks: slicePeaks)
        }
        writer = nil
        targetURL = nil
        framesWritten = 0
        lock.unlock()

        isRecording = false
        isPaused = false
        countInLeft = 0
        level = 0
        errorMessage = nil
        lostMicrophone = false
        return session
    }

    // MARK: - Click

    private func startClick() {
        stopClick()
        guard clickBpm > 0 else { return }
        clickBeatIndex = 0
        let click: () -> Void = { [weak self] in
            guard let self else { return }
            let accent = self.clickBeatIndex % 4 == 0
            self.clickBeatIndex += 1
            Task { @MainActor in SoundPreview.shared.playClick(accent: accent) }
        }
        click()
        let timer = Timer(timeInterval: 60.0 / Double(Self.usable(clickBpm)), repeats: true) { _ in click() }
        timer.tolerance = 0
        // Also while the user scrolls.
        RunLoop.main.add(timer, forMode: .common)
        clickTimer = timer
    }

    private func stopClick() {
        clickTimer?.invalidate()
        clickTimer = nil
    }

    static func downsamplePeaks(_ peaks: [Float], buckets: Int) -> [UInt8] {
        if peaks.isEmpty { return [] }
        let count = min(buckets, peaks.count)
        return (0..<count).map { i in
            let start = i * peaks.count / count
            let end = max(start + 1, (i + 1) * peaks.count / count)
            let loudest = peaks[start..<min(end, peaks.count)].max() ?? 0
            return UInt8(max(0, min(255, Int(loudest * 255.0))))
        }
    }

    // MARK: - Import

    /// Converts an imported audio file (M4A, MP3, WAV, CAF, AIFF) to 16-bit PCM WAV at `destinationURL`.
    /// It is all of the file or nothing. Takes a while for a long one, so not on the main thread.
    public static func importAudioFile(from sourceURL: URL, to destinationURL: URL) -> CapturedAudio? {
        let accessed = sourceURL.startAccessingSecurityScopedResource()
        defer { if accessed { sourceURL.stopAccessingSecurityScopedResource() } }

        guard let audioFile = try? AVAudioFile(forReading: sourceURL) else { return nil }
        let inFormat = audioFile.processingFormat
        let rate = Int(inFormat.sampleRate)
        let channels = min(2, max(1, Int(inFormat.channelCount)))
        let chunkFrames: AVAudioFrameCount = 8192
        guard rate > 0, let buffer = AVAudioPCMBuffer(pcmFormat: inFormat, frameCapacity: chunkFrames) else { return nil }

        var totalFrames: Int64 = 0
        var clipped = false
        do {
            let writer = try WavWriter(url: destinationURL, sampleRate: rate, channels: channels)
            while audioFile.framePosition < audioFile.length {
                try Task.checkCancellation()
                try audioFile.read(into: buffer, frameCount: chunkFrames)
                let frames = Int(buffer.frameLength)
                guard frames > 0, let data = buffer.floatChannelData else { break }
                var pcm = [Int16](repeating: 0, count: frames * channels)
                for ch in 0..<channels {
                    for i in 0..<frames {
                        let s = data[ch][i].isFinite ? data[ch][i] : 0
                        if abs(s) >= 0.995 { clipped = true }
                        pcm[i * channels + ch] = Int16(clamping: Int(max(-1.0, min(1.0, s)) * 32767.0))
                    }
                }
                try writer.write(samples: pcm)
                totalFrames += Int64(frames)
            }
            try writer.close()
        } catch {
            totalFrames = 0
        }
        guard totalFrames > 0 else {
            try? FileManager.default.removeItem(at: destinationURL)
            return nil
        }
        return CapturedAudio(
            url: destinationURL,
            durationMs: totalFrames * 1000 / Int64(rate),
            sampleRate: rate,
            channels: channels,
            peaks: Wav.peaks(url: destinationURL, buckets: 128),
            clipped: clipped
        )
    }
}
