import Foundation
import AVFoundation
import Combine

/// Shared microphone manager with owner-scoped exclusivity (matching Android commit `0a3ae33`).
/// Starting a new owner automatically stops and notifies the previous owner, except that nobody takes the microphone
/// from a recording. Stopping is owner-checked: `stop(owner:)` only stops if `owner` currently holds the microphone.
public final class AudioMicHub: ObservableObject, @unchecked Sendable {
    public static let shared: AudioMicHub = {
        #if DEBUG
        // For the screen tests, so that they don't listen to the computer they run on.
        if ProcessInfo.processInfo.environment["PRETEND_MICROPHONE"] != nil { return pretend() }
        #endif
        return AudioMicHub(useHardware: true)
    }()

    public typealias SampleHandler = @Sendable (_ samples: [Float], _ sampleRate: Int) -> Void
    public typealias PreemptHandler = @Sendable () -> Void

    public static let busyMessage = "The microphone is busy with your recording."
    public static let deniedMessage = "Pocket Studio may not use the microphone. You can allow it in the Settings app."

    private let lock = NSLock()
    private let useHardware: Bool

    private var engine: AVAudioEngine?
    private var currentOwner: String?
    private var bufferSize: AVAudioFrameCount = 2048
    private var sampleHandler: SampleHandler?
    private var preemptHandler: PreemptHandler?
    private var observers: [NSObjectProtocol] = []

    @Published public private(set) var activeOwner: String? = nil
    @Published public private(set) var isListening: Bool = false
    @Published public private(set) var permissionDenied: Bool = false
    @Published public private(set) var lastError: String? = nil

    public init(useHardware: Bool = true) {
        self.useHardware = useHardware
        if useHardware { watchPhone() }
    }

    deinit {
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
    }

    public func isOwnedBy(_ owner: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return currentOwner == owner
    }

    // MARK: - Permission

    /// Asks the user once, without holding up the app. The answer comes on the main thread.
    public func askPermission(_ answer: @escaping (Bool) -> Void) {
        #if os(iOS)
        guard useHardware else { return answer(true) }
        let session = AVAudioSession.sharedInstance()
        switch session.recordPermission {
        case .granted:
            permissionDenied = false
            answer(true)
        case .denied:
            permissionDenied = true
            answer(false)
        default:
            session.requestRecordPermission { granted in
                DispatchQueue.main.async {
                    self.permissionDenied = !granted
                    answer(granted)
                }
            }
        }
        #else
        answer(true)
        #endif
    }

    // MARK: - Starting and stopping

    /// Acquire the shared microphone for `owner`. Stops any previous owner first.
    /// Returns an error message on failure, or `nil` when started successfully. Call `askPermission` before.
    @discardableResult
    public func start(
        owner: String,
        bufferSize: AVAudioFrameCount = 2048,
        onPreempted: PreemptHandler? = nil,
        onSamples: @escaping SampleHandler
    ) -> String? {
        lock.lock()
        if currentOwner == owner {
            // Re-attaching handler for the same owner
            sampleHandler = onSamples
            preemptHandler = onPreempted
            lock.unlock()
            publishState(owner: owner, listening: true, error: nil)
            return nil
        }
        if currentOwner == AudioRecorder.ownerId {
            lock.unlock()
            return Self.busyMessage
        }
        let previousPreempt = currentOwner == nil ? nil : preemptHandler
        let previousEngine = releaseLocked()
        lock.unlock()
        Self.shutDown(previousEngine)
        previousPreempt?()

        if useHardware, let problem = prepareHardware() { return fail(problem) }

        lock.lock()
        currentOwner = owner
        self.bufferSize = bufferSize
        sampleHandler = onSamples
        preemptHandler = onPreempted
        lock.unlock()

        if useHardware, let problem = startEngine() {
            lock.lock()
            let engine = releaseLocked()
            lock.unlock()
            Self.shutDown(engine)
            return fail(problem)
        }
        publishState(owner: owner, listening: true, error: nil)
        return nil
    }

    private func fail(_ problem: String) -> String {
        if useHardware { StudioAudioSession.microphoneIsOff() }
        publishState(owner: nil, listening: false, error: problem)
        return problem
    }

    private func prepareHardware() -> String? {
        #if os(iOS)
        guard AVAudioSession.sharedInstance().recordPermission == .granted else {
            DispatchQueue.main.async { self.permissionDenied = true }
            return Self.deniedMessage
        }
        #endif
        do {
            try StudioAudioSession.turnMicrophoneOn()
            return nil
        } catch {
            return "The microphone could not be turned on: \(error.localizedDescription)"
        }
    }

    /// Starts listening for the current owner.
    private func startEngine() -> String? {
        let audioEngine = AVAudioEngine()
        let inputNode = audioEngine.inputNode
        let format = inputNode.outputFormat(forBus: 0)
        let rate = Int(format.sampleRate)
        guard rate > 0, format.channelCount > 0 else { return "There is no microphone." }

        inputNode.installTap(onBus: 0, bufferSize: bufferSize, format: format) { [weak self, weak audioEngine] buffer, _ in
            guard let self, let audioEngine else { return }
            let frameLength = Int(buffer.frameLength)
            guard frameLength > 0, let channelData = buffer.floatChannelData else { return }
            let samples = Array(UnsafeBufferPointer(start: channelData[0], count: frameLength))
            self.lock.lock()
            let handler = self.engine === audioEngine ? self.sampleHandler : nil
            self.lock.unlock()
            handler?(samples, rate)
        }

        lock.lock()
        engine = audioEngine
        lock.unlock()
        do {
            audioEngine.prepare()
            try audioEngine.start()
            return nil
        } catch {
            return "The microphone could not be started: \(error.localizedDescription)"
        }
    }

    /// Release the microphone only if `owner` is the current owner (or if `owner == nil`, force stop).
    public func stop(owner: String? = nil) {
        lock.lock()
        if let owner = owner, currentOwner != owner {
            lock.unlock()
            return
        }
        let old = releaseLocked()
        lock.unlock()
        Self.shutDown(old)
        if useHardware { StudioAudioSession.microphoneIsOff() }
        publishState(owner: nil, listening: false, error: nil)
    }

    /// Takes the microphone away from its owner and tells it so, as a phone call does.
    public func interrupt() {
        lock.lock()
        let handler = currentOwner == nil ? nil : preemptHandler
        let hadOwner = currentOwner != nil
        let old = releaseLocked()
        lock.unlock()
        guard hadOwner else { return }
        Self.shutDown(old)
        if useHardware { StudioAudioSession.microphoneIsOff() }
        publishState(owner: nil, listening: false, error: nil)
        handler?()
    }

    #if DEBUG
    private var pretendTimer: DispatchSourceTimer?

    /// A microphone that hears a plucked A string, again and again.
    private static func pretend() -> AudioMicHub {
        let hub = AudioMicHub(useHardware: false)
        let rate = 44_100, size = 2_048
        var at = 0
        let timer = DispatchSource.makeTimerSource(queue: DispatchQueue(label: "AudioMicHub.pretend"))
        timer.schedule(deadline: .now(), repeating: Double(size) / Double(rate))
        timer.setEventHandler { [weak hub] in
            let samples = (at..<(at + size)).map { i -> Float in
                let time = Double(i % (rate * 2)) / Double(rate)
                let wave = sin(2 * .pi * 110 * Double(i) / Double(rate)) + 0.4 * sin(2 * .pi * 220 * Double(i) / Double(rate))
                return Float(0.4 * exp(-1.2 * time) * wave)
            }
            at += size
            hub?.injectSamples(samples, sampleRate: rate)
        }
        timer.resume()
        hub.pretendTimer = timer
        return hub
    }
    #endif

    /// For unit tests: feeds synthetic PCM buffers to the active owner when `useHardware == false`.
    public func injectSamples(_ samples: [Float], sampleRate: Int = 44100) {
        lock.lock()
        let handler = sampleHandler
        lock.unlock()
        handler?(samples, sampleRate)
    }

    private func releaseLocked() -> AVAudioEngine? {
        let old = engine
        engine = nil
        currentOwner = nil
        sampleHandler = nil
        preemptHandler = nil
        return old
    }

    private static func shutDown(_ engine: AVAudioEngine?) {
        guard let engine else { return }
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
    }

    // MARK: - What the phone does

    private func watchPhone() {
        let center = NotificationCenter.default
        #if os(iOS)
        observers.append(center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { [weak self] note in
            guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt,
                  AVAudioSession.InterruptionType(rawValue: raw) == .began else { return }
            self?.interrupt()
        })
        observers.append(center.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification, object: nil, queue: .main) { [weak self] _ in
            self?.interrupt()
        })
        #endif
        // Headphones were plugged in or pulled out, for example: the engine has stopped, and the new microphone may have another rate.
        observers.append(center.addObserver(forName: .AVAudioEngineConfigurationChange, object: nil, queue: .main) { [weak self] note in
            self?.restart(after: note.object as? AVAudioEngine)
        })
    }

    private func restart(after changed: AVAudioEngine?) {
        lock.lock()
        guard let changed, engine === changed, currentOwner != nil else {
            lock.unlock()
            return
        }
        engine = nil
        lock.unlock()
        Self.shutDown(changed)
        if startEngine() != nil { interrupt() }
    }

    private func publishState(owner: String?, listening: Bool, error: String?) {
        let change = {
            self.activeOwner = owner
            self.isListening = listening
            self.lastError = error
        }
        if Thread.isMainThread { change() } else { DispatchQueue.main.async(execute: change) }
    }
}
