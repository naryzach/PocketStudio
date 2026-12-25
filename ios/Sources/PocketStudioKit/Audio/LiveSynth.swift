import Foundation
import AVFoundation

/// Real-time polyphonic synthesizer powered by `AVAudioEngine` + `AVAudioSourceNode`,
/// supporting backing WAV playback, count-in `RecordClock`, pad repeat rolls, and sample-accurate
/// WAV + `MidiNote` capture.
public final class LiveSynth: ObservableObject, @unchecked Sendable {
    public static let rate = Mixdown.rate
    private static let maxVoices = 24
    private static let preRollFrames = Int64(LiveSynth.rate * 14 / 100) // 140ms

    private static let normalBlip = RecordClock.blip(rate: LiveSynth.rate, hz: 1175.0)
    private static let accentBlip = RecordClock.blip(rate: LiveSynth.rate, hz: 1760.0)

    private struct KeyEvent {
        let on: Bool
        let midi: Int
        let velocity: Float
        let repeatMs: Int
    }

    private final class Repeater {
        let midi: Int
        let velocity: Float
        let period: Double
        var untilNext: Double

        init(midi: Int, velocity: Float, period: Double) {
            self.midi = midi
            self.velocity = velocity
            self.period = period
            self.untilNext = period
        }
    }

    private let lock = NSLock()
    private var engine: AVAudioEngine?
    private var sourceNode: AVAudioSourceNode?
    private var running = false

    private var currentSound: KeySound = .grand
    private var pendingEvents: [KeyEvent] = []
    private var voices: [Voice] = []
    private var byKey: [Int: Voice] = [:]
    private var repeaters: [Repeater] = []

    // Backing mix
    private var backing: PcmReader?
    private var backingFrame: Int64 = 0
    private var backingActive: Bool = false

    // Recording
    private var writer: WavWriter?
    private var recordURL: URL?
    private var clock: RecordClock?
    private var takeLive: Bool = false
    private var clickBlip: [Float]?
    private var clickPos: Int = 0
    private var marks: [KeyMark] = []
    private var framesRecorded: Int64 = 0
    private var renderTicks: Int = 0

    public private(set) var lastNotes: [MidiNote] = []

    @Published public private(set) var recording: Bool = false
    @Published public private(set) var countIn: Int = 0
    @Published public private(set) var backingPlaying: Bool = false
    @Published public private(set) var backingMs: Int64 = 0
    @Published public private(set) var recordedMs: Int64 = 0
    @Published public private(set) var hasBacking: Bool = false
    @Published public private(set) var failed: String? = nil

    public var sound: KeySound {
        get {
            lock.lock()
            defer { lock.unlock() }
            return currentSound
        }
        set {
            lock.lock()
            currentSound = newValue
            lock.unlock()
        }
    }

    public var backingDurationMs: Int64 {
        lock.lock()
        defer { lock.unlock() }
        return backing?.info.durationMs ?? 0
    }

    public init() {}

    public func start() {
        lock.lock()
        if running {
            lock.unlock()
            return
        }
        running = true
        lock.unlock()

        #if os(iOS)
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
            try session.setActive(true)
        } catch {
            // Continue anyway; engine may still run
        }
        #endif

        let eng = AVAudioEngine()
        guard let format = AVAudioFormat(standardFormatWithSampleRate: Double(Self.rate), channels: 2) else {
            DispatchQueue.main.async { self.failed = "Could not create stereo 48 kHz audio format." }
            return
        }

        let node = AVAudioSourceNode(format: format) { [weak self] _, _, frameCount, audioBufferList -> OSStatus in
            guard let self = self else { return noErr }
            let abl = UnsafeMutableAudioBufferListPointer(audioBufferList)
            let frames = Int(frameCount)
            guard abl.count >= 2,
                  let outL = abl[0].mData?.assumingMemoryBound(to: Float.self),
                  let outR = abl[1].mData?.assumingMemoryBound(to: Float.self) else {
                return noErr
            }
            self.render(frames: frames, outL: outL, outR: outR)
            return noErr
        }

        eng.attach(node)
        eng.connect(node, to: eng.mainMixerNode, format: format)

        do {
            eng.prepare()
            try eng.start()
            lock.lock()
            self.engine = eng
            self.sourceNode = node
            lock.unlock()
            DispatchQueue.main.async { self.failed = nil }
        } catch {
            lock.lock()
            self.running = false
            lock.unlock()
            DispatchQueue.main.async { self.failed = "Couldn't start synth audio: \(error.localizedDescription)" }
        }
    }

    public func stop() {
        lock.lock()
        running = false
        if let eng = engine {
            eng.stop()
            if let node = sourceNode {
                eng.detach(node)
            }
        }
        engine = nil
        sourceNode = nil
        pendingEvents.removeAll()
        voices.removeAll()
        byKey.removeAll()
        repeaters.removeAll()
        backingActive = false
        backing?.close()
        backing = nil
        backingFrame = 0
        clock = nil
        clickBlip = nil
        lock.unlock()

        DispatchQueue.main.async {
            self.countIn = 0
            self.backingPlaying = false
            self.hasBacking = false
            self.backingMs = 0
        }
    }

    public func noteOn(midi: Int, velocity: Float = 0.8, repeatMs: Int = 0) {
        lock.lock()
        pendingEvents.append(KeyEvent(on: true, midi: midi, velocity: velocity, repeatMs: repeatMs))
        lock.unlock()
    }

    public func noteOff(midi: Int) {
        lock.lock()
        pendingEvents.append(KeyEvent(on: false, midi: midi, velocity: 0, repeatMs: 0))
        lock.unlock()
    }

    public func releaseAll() {
        lock.lock()
        repeaters.removeAll()
        for (_, v) in byKey { v.release() }
        byKey.removeAll()
        lock.unlock()
    }

    public func loadBacking(url: URL?) {
        lock.lock()
        backingActive = false
        backing?.close()
        if let url = url, let reader = try? PcmReader(url: url), reader.info.sampleRate == Self.rate {
            backing = reader
        } else {
            backing = nil
        }
        backingFrame = 0
        let has = backing != nil
        lock.unlock()

        DispatchQueue.main.async {
            self.hasBacking = has
            self.backingPlaying = false
            self.backingMs = 0
        }
    }

    public func playBacking(fromStart: Bool = false) {
        lock.lock()
        guard let b = backing else {
            lock.unlock()
            return
        }
        if fromStart || backingFrame >= b.info.frameCount {
            backingFrame = 0
        }
        backingActive = true
        lock.unlock()
        DispatchQueue.main.async { self.backingPlaying = true }
    }

    public func pauseBacking() {
        lock.lock()
        backingActive = false
        lock.unlock()
        DispatchQueue.main.async { self.backingPlaying = false }
    }

    public func seekBacking(ms: Int64) {
        lock.lock()
        guard let b = backing else {
            lock.unlock()
            return
        }
        backingFrame = min(b.info.frameCount, max(0, ms) * Int64(Self.rate) / 1000)
        let currentMs = backingFrame * 1000 / Int64(Self.rate)
        lock.unlock()
        DispatchQueue.main.async { self.backingMs = currentMs }
    }

    @discardableResult
    public func startRecording(url: URL, clickBpm: Int = 0, countInBeats: Int = 0) -> Bool {
        guard let w = try? WavWriter(url: url, sampleRate: Self.rate, channels: 1) else {
            return false
        }
        lock.lock()
        writer = w
        recordURL = url
        marks.removeAll()
        framesRecorded = 0
        lastNotes = []
        let initialCountIn: Int
        let startBackingNow: Bool
        if clickBpm > 0 {
            clock = RecordClock(rate: Self.rate, bpm: clickBpm, countInBeats: max(0, countInBeats))
            takeLive = false
            clickBlip = nil
            clickPos = 0
            initialCountIn = max(0, countInBeats)
            startBackingNow = false
        } else {
            clock = nil
            takeLive = true
            initialCountIn = 0
            if backing != nil {
                backingFrame = 0
                backingActive = true
                startBackingNow = true
            } else {
                startBackingNow = false
            }
        }
        lock.unlock()

        DispatchQueue.main.async {
            self.recordedMs = 0
            self.countIn = initialCountIn
            if startBackingNow { self.backingPlaying = true }
            self.recording = true
        }
        return true
    }

    public func stopRecording() -> URL? {
        lock.lock()
        guard let w = writer else {
            lock.unlock()
            return nil
        }
        writer = nil
        try? w.close()
        let recordedNotes = takeLive ? MidiTools.fromKeyMarks(marks: marks, totalFrames: framesRecorded, rate: Self.rate) : []
        lastNotes = recordedNotes
        marks.removeAll()
        clock = nil
        takeLive = false
        clickBlip = nil
        backingActive = false
        let url = recordURL
        recordURL = nil
        lock.unlock()

        DispatchQueue.main.async {
            self.countIn = 0
            self.backingPlaying = false
            self.recording = false
        }
        return url
    }

    private func render(frames: Int, outL: UnsafeMutablePointer<Float>, outR: UnsafeMutablePointer<Float>) {
        lock.lock()
        let events = pendingEvents
        pendingEvents.removeAll(keepingCapacity: true)

        func strike(_ midi: Int, _ velocity: Float) {
            if let f = markFrameLocked() {
                marks.append(KeyMark(on: true, midi: midi, velocity: velocity, frame: f))
            }
            byKey.removeValue(forKey: midi)?.release()
            if voices.count >= Self.maxVoices {
                voices.removeFirst().release()
            }
            let v = currentSound.voice(midi: midi, velocity: velocity, rate: Self.rate)
            voices.append(v)
            byKey[midi] = v
        }

        for e in events {
            if e.on {
                repeaters.removeAll { $0.midi == e.midi }
                strike(e.midi, e.velocity)
                if e.repeatMs > 0 {
                    let period = Double(e.repeatMs) * Double(Self.rate) / 1000.0
                    repeaters.append(Repeater(midi: e.midi, velocity: e.velocity, period: period))
                }
            } else {
                repeaters.removeAll { $0.midi == e.midi }
                if let f = markFrameLocked() {
                    marks.append(KeyMark(on: false, midi: e.midi, velocity: 0, frame: f))
                }
                byKey.removeValue(forKey: e.midi)?.release()
            }
        }

        for r in repeaters {
            r.untilNext -= Double(frames)
            while r.untilNext <= 0.0 {
                strike(r.midi, r.velocity)
                r.untilNext += r.period
            }
        }

        var mono = writer != nil ? [Int16](repeating: 0, count: frames) : []
        var takeFrom = 0
        var newCountIn: Int? = nil
        var backingStarted = false
        var backingEnded = false

        for i in 0..<frames {
            var click: Float = 0.0
            if let c = clock {
                let f = c.next()
                if (f & RecordClock.click) != 0 {
                    clickBlip = (f & RecordClock.accent) != 0 ? Self.accentBlip : Self.normalBlip
                    clickPos = 0
                    newCountIn = c.countInLeft
                }
                if (f & RecordClock.start) != 0 && !takeLive {
                    takeLive = true
                    takeFrom = i
                    if backing != nil {
                        backingFrame = 0
                        backingActive = true
                        backingStarted = true
                    }
                }
            }
            if let blip = clickBlip {
                if clickPos < blip.count {
                    click = blip[clickPos]
                    clickPos += 1
                } else {
                    clickBlip = nil
                }
            }

            var played: Float = 0.0
            for v in voices {
                played += v.next()
            }

            var bl: Float = 0.0
            var br: Float = 0.0
            if backingActive, let b = backing {
                if backingFrame < b.info.frameCount {
                    bl = b.sample(frame: backingFrame, channel: 0)
                    br = b.sample(frame: backingFrame, channel: 1)
                    backingFrame += 1
                } else {
                    backingActive = false
                    backingEnded = true
                }
            }

            let center = Float(tanh(Double(played * 1.6)))
            outL[i] = Mixdown.softLimit(center + bl + click)
            outR[i] = Mixdown.softLimit(center + br + click)
            if !mono.isEmpty {
                mono[i] = Mixdown.toPcm(center)
            }
        }

        voices.removeAll { $0.isDone }

        var reportBackingMs: Int64? = nil
        var reportRecordedMs: Int64? = nil
        renderTicks += 1
        let shouldReport = (renderTicks % 4 == 0)

        if let w = writer, takeLive {
            let count = frames - takeFrom
            if count > 0 {
                let slice = takeFrom == 0 ? mono : Array(mono[takeFrom..<frames])
                try? w.write(samples: slice)
                framesRecorded += Int64(count)
                if shouldReport {
                    reportRecordedMs = framesRecorded * 1000 / Int64(Self.rate)
                }
            }
        }

        if backing != nil && shouldReport {
            reportBackingMs = backingFrame * 1000 / Int64(Self.rate)
        }
        lock.unlock()

        if newCountIn != nil || backingStarted || backingEnded || reportBackingMs != nil || reportRecordedMs != nil {
            DispatchQueue.main.async {
                if let ci = newCountIn { self.countIn = ci }
                if backingStarted { self.backingPlaying = true }
                if backingEnded { self.backingPlaying = false }
                if let bm = reportBackingMs { self.backingMs = bm }
                if let rm = reportRecordedMs { self.recordedMs = rm }
            }
        }
    }

    private func markFrameLocked() -> Int64? {
        guard writer != nil else { return nil }
        if takeLive { return framesRecorded }
        guard let toStart = clock?.framesToStart() else { return nil }
        return toStart <= Double(Self.preRollFrames) ? -Int64(toStart) : nil
    }
}
