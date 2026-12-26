import Foundation
import AVFoundation

/// Pitch-locked WAV/audio take player using `AVAudioEngine` + `AVAudioPlayerNode` + `AVAudioUnitTimePitch`.
/// Supports practice speed (`0.5x–2.0x`), scrubbing/seeking, and A–B loop regions.
@MainActor
public final class TakePlayer: ObservableObject {
    public static let shared = TakePlayer()

    @Published public private(set) var currentId: String? = nil
    @Published public private(set) var isPlaying: Bool = false
    @Published public private(set) var positionMs: Int64 = 0
    @Published public private(set) var durationMs: Int64 = 0
    /// Why the last take can't be heard.
    @Published public private(set) var problem: String? = nil
    @Published public var rate: Float = 1.0 {
        didSet { timePitch.rate = max(0.5, min(2.0, rate)) }
    }
    @Published public private(set) var loopStartMs: Int64? = nil
    @Published public private(set) var loopEndMs: Int64? = nil

    private let engine = AVAudioEngine()
    private let playerNode = AVAudioPlayerNode()
    private let timePitch = AVAudioUnitTimePitch()
    private var audioFile: AVAudioFile?
    private var sampleRate: Double = 48000
    private var totalFrames: AVAudioFramePosition = 0
    private var startFrameOffset: AVAudioFramePosition = 0
    private var progressTimer: Timer?
    private var observers: [NSObjectProtocol] = []

    public init() {
        engine.attach(playerNode)
        engine.attach(timePitch)
        watchPhone()
    }

    deinit {
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
    }

    /// A phone call, or headphones that are pulled out: the sound has stopped, so it shows that, and can go on from there.
    private func watchPhone() {
        let center = NotificationCenter.default
        let stopNow: @Sendable (Notification) -> Void = { [weak self] _ in
            Task { @MainActor [weak self] in
                guard let self, self.isPlaying else { return }
                self.pause()
            }
        }
        #if os(iOS)
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main, using: stopNow))
        #endif
        observers.append(center.addObserver(forName: .AVAudioEngineConfigurationChange, object: engine, queue: .main, using: stopNow))
    }

    public func toggle(id: String, url: URL) {
        if currentId == id && isPlaying {
            pause()
        } else if currentId == id && audioFile != nil {
            play()
        } else if load(id: id, url: url) {
            play()
        }
    }

    @discardableResult
    public func load(id: String, url: URL) -> Bool {
        stop()
        loopStartMs = nil
        loopEndMs = nil
        guard let file = try? AVAudioFile(forReading: url), file.length > 0, file.processingFormat.sampleRate > 0 else {
            audioFile = nil
            currentId = nil
            durationMs = 0
            problem = FileManager.default.fileExists(atPath: url.path) ? "This take can't be played." : "The sound of this take is not on this phone."
            return false
        }
        problem = nil
        audioFile = file
        currentId = id
        sampleRate = file.processingFormat.sampleRate
        totalFrames = file.length
        durationMs = Int64(Double(totalFrames) * 1000.0 / sampleRate)
        // Takes are mono or stereo, and not all of the same rate.
        engine.stop()
        engine.connect(playerNode, to: timePitch, format: file.processingFormat)
        engine.connect(timePitch, to: engine.mainMixerNode, format: file.processingFormat)
        timePitch.rate = max(0.5, min(2.0, rate))
        return true
    }

    public func play() {
        guard let file = audioFile else { return }
        let start = max(0, startFrameOffset)
        scheduleAndPlay(file: file, from: start >= totalFrames ? 0 : start)
    }

    private func scheduleAndPlay(file: AVAudioFile, from frame: AVAudioFramePosition) {
        StudioAudioSession.prepareToPlay()
        if !engine.isRunning {
            engine.prepare()
            do {
                try engine.start()
            } catch {
                isPlaying = false
                stopTimer()
                problem = "The sound could not be started: \(error.localizedDescription)"
                return
            }
        }
        problem = nil
        playerNode.stop()
        startFrameOffset = frame
        timePitch.rate = max(0.5, min(2.0, rate))
        playerNode.scheduleSegment(file, startingFrame: frame, frameCount: AVAudioFrameCount(max(1, totalFrames - frame)), at: nil, completionHandler: nil)
        playerNode.play()
        isPlaying = true
        startTimer()
    }

    public func pause() {
        updatePosition()
        playerNode.stop()
        startFrameOffset = frame(at: positionMs)
        isPlaying = false
        stopTimer()
        engine.pause()
    }

    public func stop() {
        playerNode.stop()
        if engine.isRunning { engine.pause() }
        stopTimer()
        isPlaying = false
        startFrameOffset = 0
        positionMs = 0
    }

    /// Stops, and forgets the take, the speed and the loop, so that the next screen starts afresh.
    public func reset() {
        stop()
        audioFile = nil
        currentId = nil
        durationMs = 0
        loopStartMs = nil
        loopEndMs = nil
        problem = nil
        rate = 1
    }

    private func frame(at ms: Int64) -> AVAudioFramePosition {
        min(totalFrames, max(0, AVAudioFramePosition(Double(ms) * sampleRate / 1000.0)))
    }

    public func seek(ms: Int64) {
        let clamped = max(0, min(durationMs, ms))
        positionMs = clamped
        startFrameOffset = frame(at: clamped)
        if isPlaying, let file = audioFile {
            if startFrameOffset >= totalFrames { stop() } else { scheduleAndPlay(file: file, from: startFrameOffset) }
        }
    }

    public func setLoop(startMs: Int64?, endMs: Int64?) {
        if let s = startMs, let e = endMs, e > s + 100 {
            loopStartMs = max(0, s)
            loopEndMs = e
        } else {
            loopStartMs = nil
            loopEndMs = nil
        }
    }

    private func startTimer() {
        stopTimer()
        let timer = Timer(timeInterval: 0.05, repeats: true) { [weak self] _ in
            Task { @MainActor [weak self] in self?.updatePosition() }
        }
        RunLoop.main.add(timer, forMode: .common)
        progressTimer = timer
    }

    private func stopTimer() {
        progressTimer?.invalidate()
        progressTimer = nil
    }

    private func updatePosition() {
        guard isPlaying,
              let nodeTime = playerNode.lastRenderTime,
              let playerTime = playerNode.playerTime(forNodeTime: nodeTime) else { return }
        let currentFrame = startFrameOffset + max(0, playerTime.sampleTime)
        let ms = Int64(Double(currentFrame) * 1000.0 / sampleRate)

        if let start = loopStartMs, let end = loopEndMs, ms >= min(end, durationMs) {
            seek(ms: start)
        } else if ms >= durationMs {
            stop()
        } else {
            positionMs = ms
        }
    }
}
