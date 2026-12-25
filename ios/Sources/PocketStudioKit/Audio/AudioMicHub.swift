import Foundation
import AVFoundation
import Combine

/// Shared microphone manager with owner-scoped exclusivity (matching Android commit `0a3ae33`).
/// Starting a new owner automatically stops and notifies the previous owner.
/// Stopping is owner-checked: `stop(owner:)` only stops if `owner` currently holds the microphone.
public final class AudioMicHub: ObservableObject, @unchecked Sendable {
    public static let shared = AudioMicHub(useHardware: true)

    public typealias SampleHandler = @Sendable (_ samples: [Float], _ sampleRate: Int) -> Void
    public typealias PreemptHandler = @Sendable () -> Void

    private let lock = NSLock()
    private let useHardware: Bool

    private var engine: AVAudioEngine?
    private var currentOwner: String?
    private var sampleHandler: SampleHandler?
    private var preemptHandler: PreemptHandler?

    @Published public private(set) var activeOwner: String? = nil
    @Published public private(set) var isListening: Bool = false
    @Published public private(set) var permissionDenied: Bool = false
    @Published public private(set) var lastError: String? = nil

    public init(useHardware: Bool = true) {
        self.useHardware = useHardware
    }

    public func isOwnedBy(_ owner: String) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return currentOwner == owner
    }

    /// Acquire the shared microphone for `owner`. Stops any previous owner first.
    /// Returns an error message on failure, or `nil` when started successfully.
    @discardableResult
    public func start(
        owner: String,
        bufferSize: AVAudioFrameCount = 2048,
        onPreempted: PreemptHandler? = nil,
        onSamples: @escaping SampleHandler
    ) -> String? {
        var previousPreempt: PreemptHandler? = nil

        lock.lock()
        if currentOwner != nil && currentOwner != owner {
            previousPreempt = preemptHandler
            teardownEngineLocked()
            currentOwner = nil
            sampleHandler = nil
            preemptHandler = nil
        } else if currentOwner == owner {
            // Re-attaching handler for the same owner
            sampleHandler = onSamples
            preemptHandler = onPreempted
            lock.unlock()
            publishState(owner: owner, listening: true, error: nil)
            return nil
        }
        lock.unlock()

        previousPreempt?()

        if !useHardware {
            lock.lock()
            currentOwner = owner
            sampleHandler = onSamples
            preemptHandler = onPreempted
            lock.unlock()
            publishState(owner: owner, listening: true, error: nil)
            return nil
        }

        #if os(iOS)
        let session = AVAudioSession.sharedInstance()
        if session.recordPermission == .denied {
            DispatchQueue.main.async { self.permissionDenied = true }
            let err = "Microphone permission is needed. Enable it in Settings."
            publishState(owner: nil, listening: false, error: err)
            return err
        }
        if session.recordPermission == .undetermined {
            let sem = DispatchSemaphore(value: 0)
            var granted = false
            session.requestRecordPermission { ok in
                granted = ok
                sem.signal()
            }
            _ = sem.wait(timeout: .now() + 15)
            if !granted {
                DispatchQueue.main.async { self.permissionDenied = true }
                let err = "Microphone permission was denied."
                publishState(owner: nil, listening: false, error: err)
                return err
            }
        }
        do {
            try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetooth])
            try session.setActive(true)
        } catch {
            let err = "Couldn't configure audio session: \(error.localizedDescription)"
            publishState(owner: nil, listening: false, error: err)
            return err
        }
        #endif

        let audioEngine = AVAudioEngine()
        let inputNode = audioEngine.inputNode
        let format = inputNode.outputFormat(forBus: 0)
        let rate = Int(format.sampleRate)
        guard rate > 0, format.channelCount > 0 else {
            let err = "Microphone input format is unavailable."
            publishState(owner: nil, listening: false, error: err)
            return err
        }

        lock.lock()
        currentOwner = owner
        sampleHandler = onSamples
        preemptHandler = onPreempted
        engine = audioEngine
        lock.unlock()

        inputNode.installTap(onBus: 0, bufferSize: bufferSize, format: format) { [weak self] buffer, _ in
            guard let self = self else { return }
            let frameLength = Int(buffer.frameLength)
            guard frameLength > 0, let channelData = buffer.floatChannelData else { return }
            let ptr = channelData[0]
            var samples = [Float](repeating: 0.0, count: frameLength)
            for i in 0..<frameLength {
                samples[i] = ptr[i]
            }
            self.lock.lock()
            let handler = self.sampleHandler
            let active = self.currentOwner == owner
            self.lock.unlock()
            if active {
                handler?(samples, rate)
            }
        }

        do {
            audioEngine.prepare()
            try audioEngine.start()
            publishState(owner: owner, listening: true, error: nil)
            return nil
        } catch {
            lock.lock()
            teardownEngineLocked()
            currentOwner = nil
            sampleHandler = nil
            preemptHandler = nil
            lock.unlock()
            let err = "Couldn't start microphone: \(error.localizedDescription)"
            publishState(owner: nil, listening: false, error: err)
            return err
        }
    }

    /// Release the microphone only if `owner` is the current owner (or if `owner == nil`, force stop).
    public func stop(owner: String? = nil) {
        lock.lock()
        if let owner = owner, currentOwner != owner {
            lock.unlock()
            return
        }
        teardownEngineLocked()
        currentOwner = nil
        sampleHandler = nil
        preemptHandler = nil
        lock.unlock()
        publishState(owner: nil, listening: false, error: nil)
    }

    /// For unit tests: feeds synthetic PCM buffers to the active owner when `useHardware == false`.
    public func injectSamples(_ samples: [Float], sampleRate: Int = 44100) {
        lock.lock()
        let handler = sampleHandler
        lock.unlock()
        handler?(samples, sampleRate)
    }

    private func teardownEngineLocked() {
        if let eng = engine {
            eng.inputNode.removeTap(onBus: 0)
            eng.stop()
            engine = nil
        }
    }

    private func publishState(owner: String?, listening: Bool, error: String?) {
        DispatchQueue.main.async {
            self.activeOwner = owner
            self.isListening = listening
            self.lastError = error
        }
    }
}
