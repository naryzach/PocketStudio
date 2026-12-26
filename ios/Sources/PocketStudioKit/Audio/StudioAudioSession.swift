import Foundation
import AVFoundation

/// The one place that sets up the phone's audio. Playing a sound must never take the microphone away from a recording.
public enum StudioAudioSession {
    private static let lock = NSLock()
    private static var microphoneIsOn = false

    public static var isMicrophoneOn: Bool {
        lock.lock()
        defer { lock.unlock() }
        return microphoneIsOn
    }

    private static func setMicrophone(_ on: Bool) {
        lock.lock()
        microphoneIsOn = on
        lock.unlock()
    }

    static func turnMicrophoneOn() throws {
        #if os(iOS)
        let session = AVAudioSession.sharedInstance()
        // Headphones over Bluetooth stay an output only: as a microphone they would record in telephone quality.
        try session.setCategory(.playAndRecord, mode: .measurement, options: [.defaultToSpeaker, .allowBluetoothA2DP])
        try session.setActive(true)
        #endif
        setMicrophone(true)
    }

    static func microphoneIsOff() { setMicrophone(false) }

    /// Call it before anything is played.
    public static func prepareToPlay() {
        #if os(iOS)
        guard !isMicrophoneOn else { return }
        let session = AVAudioSession.sharedInstance()
        if session.category != .playback {
            try? session.setCategory(.playback, mode: .default, options: [.mixWithOthers])
        }
        try? session.setActive(true)
        #endif
    }
}
