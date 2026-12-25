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
    @Published public var rate: Float = 1.0 {
        didSet {
            timePitch.rate = max(0.5, min(2.0, rate))
        }
    }
    @Published public var loopStartMs: Int64? = nil
    @Published public var loopEndMs: Int64? = nil

    private let engine = AVAudioEngine()
    private let playerNode = AVAudioPlayerNode()
    private let timePitch = AVAudioUnitTimePitch()
    private var audioFile: AVAudioFile?
    private var sampleRate: Double = 48000
    private var totalFrames: AVAudioFramePosition = 0
    private var startFrameOffset: AVAudioFramePosition = 0
    private var progressTimer: Timer?
    private var isEngineConfigured = false

    public init() {
        configureEngine()
    }

    private func configureEngine() {
        guard !isEngineConfigured else { return }
        engine.attach(playerNode)
        engine.attach(timePitch)
        engine.connect(playerNode, to: timePitch, format: nil)
        engine.connect(timePitch, to: engine.mainMixerNode, format: nil)
        timePitch.rate = rate
        isEngineConfigured = true
    }

    public func toggle(id: String, url: URL) {
        if currentId == id && isPlaying {
            pause()
        } else if currentId == id && audioFile != nil {
            play()
        } else {
            load(id: id, url: url)
            play()
        }
    }

    public func load(id: String, url: URL) {
        stop()
        guard let file = try? AVAudioFile(forReading: url) else { return }
        self.audioFile = file
        self.currentId = id
        self.sampleRate = file.processingFormat.sampleRate
        self.totalFrames = file.length
        self.startFrameOffset = 0
        self.positionMs = 0
        self.durationMs = Int64(Double(totalFrames) * 1000.0 / max(1.0, sampleRate))
        self.loopStartMs = nil
        self.loopEndMs = nil
    }

    public func play() {
        guard let file = audioFile else { return }
        #if os(iOS)
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.mixWithOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        #endif

        if !engine.isRunning {
            engine.prepare()
            try? engine.start()
        }

        let startFrame = min(totalFrames, max(0, startFrameOffset))
        let remaining = AVAudioFrameCount(max(0, totalFrames - startFrame))
        if remaining == 0 {
            startFrameOffset = 0
            scheduleAndPlay(file: file, from: 0)
        } else {
            scheduleAndPlay(file: file, from: startFrame)
        }
    }

    private func scheduleAndPlay(file: AVAudioFile, from frame: AVAudioFramePosition) {
        playerNode.stop()
        let count = AVAudioFrameCount(max(1, totalFrames - frame))
        startFrameOffset = frame
        timePitch.rate = max(0.5, min(2.0, rate))
        playerNode.scheduleSegment(file, startingFrame: frame, frameCount: count, at: nil, completionHandler: nil)
        playerNode.play()
        isPlaying = true
        startTimer()
    }

    public func pause() {
        updatePosition()
        playerNode.stop()
        startFrameOffset = AVAudioFramePosition(Double(positionMs) * sampleRate / 1000.0)
        isPlaying = false
        stopTimer()
    }

    public func stop() {
        playerNode.stop()
        stopTimer()
        isPlaying = false
        startFrameOffset = 0
        positionMs = 0
    }

    public func seek(ms: Int64) {
        let clamped = max(0, min(durationMs, ms))
        positionMs = clamped
        startFrameOffset = AVAudioFramePosition(Double(clamped) * sampleRate / 1000.0)
        if isPlaying, let file = audioFile {
            scheduleAndPlay(file: file, from: startFrameOffset)
        }
    }

    public func setLoop(startMs: Int64?, endMs: Int64?) {
        if let s = startMs, let e = endMs, e > s + 100 {
            loopStartMs = s
            loopEndMs = e
        } else {
            loopStartMs = nil
            loopEndMs = nil
        }
    }

    private func startTimer() {
        stopTimer()
        progressTimer = Timer.scheduledTimer(withTimeInterval: 0.04, repeats: true) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.updatePosition()
            }
        }
    }

    private func stopTimer() {
        progressTimer?.invalidate()
        progressTimer = nil
    }

    private func updatePosition() {
        guard isPlaying,
              let nodeTime = playerNode.lastRenderTime,
              let playerTime = playerNode.playerTime(forNodeTime: nodeTime) else {
            return
        }
        let currentFrame = startFrameOffset + playerTime.sampleTime
        let ms = Int64(Double(max(0, currentFrame)) * 1000.0 / max(1.0, sampleRate))

        if let ls = loopStartMs, let le = loopEndMs, ms >= le {
            seek(ms: ls)
            return
        }

        if ms >= durationMs {
            if let ls = loopStartMs {
                seek(ms: ls)
            } else {
                stop()
            }
        } else {
            positionMs = ms
        }
    }
}
