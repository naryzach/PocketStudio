import Foundation
import AVFoundation

@MainActor
public final class SoundPreview: NSObject, AVAudioPlayerDelegate, @unchecked Sendable {
    public static let shared = SoundPreview()
    private var players: [AVAudioPlayer] = []
    private var loopPlayer: AVAudioPlayer?
    /// The chord or tune that plays now. The next one takes its place.
    private var tune: AVAudioPlayer?
    private var isMakingTune = false
    /// Goes up with every tune, so that whoever started one can tell when another took its place.
    public private(set) var tuneNumber = 0
    /// Keys that were made before, so that playing them again takes no time.
    private var madeKeys: [String: [Int16]] = [:]
    public private(set) var loopingId: String? = nil

    public override init() {
        super.init()
    }

    public func playMidi(_ midi: Int, sound: KeySound = .grand, velocity: Float = 0.8) {
        if sound == .drums {
            playDrum(midi, velocity: velocity)
            return
        }
        let key = "\(sound.rawValue) \(midi) \(velocity)"
        if let made = madeKeys[key] { return playPcm(made, sampleRate: Synth.rate) }
        let event = NoteEvent(at: 0.0, len: 0.9, midi: midi, vel: velocity, timbre: .piano)
        let pcm = Synth.render(events: [event], rate: Synth.rate, tailSec: 0.7, sound: sound, liveGain: MidiRender.liveGain)
        if madeKeys.count >= 48 { madeKeys.removeAll() }
        madeKeys[key] = pcm
        playPcm(pcm, sampleRate: Synth.rate)
    }

    public func playMidi(_ midi: Int, instrument: String, velocity: Float = 0.8) {
        playMidi(midi, sound: KeySound.byName(instrument), velocity: velocity)
    }

    public func playDrum(_ midi: Int, velocity: Float = 0.9) {
        let rate = Synth.rate
        let voice = DrumVoice(midi: midi, velocity: velocity, rate: rate)
        let sampleCount = Int(Double(rate) * 1.5)
        var samples = [Float](repeating: 0, count: sampleCount)
        var used = 0
        for i in 0..<sampleCount {
            if voice.isDone { break }
            samples[i] = voice.next()
            used = i + 1
        }
        playSamples(Array(samples.prefix(used)), sampleRate: rate)
    }

    public func playDrum(midi: Int, velocity: Float = 0.9) {
        playDrum(midi, velocity: velocity)
    }

    public func playClick(accent: Bool = false) {
        let blip = RecordClock.blip(rate: Synth.rate, hz: accent ? 1760.0 : 1175.0)
        playSamples(blip, sampleRate: Synth.rate)
    }

    public func playChord(midis: [Int], sound: KeySound = .grand, strumDelayMs: Int = 24) {
        guard !midis.isEmpty else { return }
        let events = midis.enumerated().map { (idx, midi) in
            NoteEvent(
                at: Double(idx * strumDelayMs) / 1000.0,
                len: 1.4,
                midi: midi,
                vel: idx == 0 ? 0.82 : 0.72,
                timbre: .piano
            )
        }
        playEvents(events, sound: sound, tailSec: 0.9)
    }

    public enum TuneState: Equatable, Sendable {
        case making
        /// The seconds since the start.
        case playing(Double)
        case done
    }

    public var tuneState: TuneState {
        if isMakingTune { return .making }
        guard let tune, tune.isPlaying else { return .done }
        return .playing(tune.currentTime)
    }

    /// Returns the number of the tune.
    @discardableResult
    public func playEvents(_ events: [NoteEvent], sound: KeySound = .grand, tailSec: Double = 1.0) -> Int {
        stopTune()
        guard !events.isEmpty else { return tuneNumber }
        let number = tuneNumber
        isMakingTune = true
        // A long tune takes a moment to make.
        Task.detached(priority: .userInitiated) {
            let pcm = Synth.render(events: events, rate: Synth.rate, tailSec: tailSec, sound: sound)
            await MainActor.run {
                guard number == self.tuneNumber else { return }
                self.isMakingTune = false
                self.tune = self.play(pcm, sampleRate: Synth.rate)
            }
        }
        return number
    }

    public func stopTune() {
        tuneNumber += 1
        isMakingTune = false
        tune?.stop()
        tune = nil
    }

    public func startLoop(pcm: [Int16], sampleRate: Int = Synth.rate, id: String) {
        stopLoop()
        guard !pcm.isEmpty else { return }
        StudioAudioSession.prepareToPlay()
        let wavData = wavDataFromPcm(pcm, sampleRate: sampleRate)
        if let player = try? AVAudioPlayer(data: wavData) {
            player.numberOfLoops = -1
            player.prepareToPlay()
            player.play()
            loopPlayer = player
            loopingId = id
        }
    }

    public func stopLoop() {
        loopPlayer?.stop()
        loopPlayer = nil
        loopingId = nil
    }

    public func stopAll() {
        stopLoop()
        stopTune()
        for p in players { p.stop() }
        players.removeAll()
    }

    public func playPcm(_ pcm: [Int16], sampleRate: Int = Synth.rate) {
        _ = play(pcm, sampleRate: sampleRate)
    }

    private func play(_ pcm: [Int16], sampleRate: Int) -> AVAudioPlayer? {
        guard !pcm.isEmpty, let player = try? AVAudioPlayer(data: wavDataFromPcm(pcm, sampleRate: sampleRate)) else { return nil }
        StudioAudioSession.prepareToPlay()
        player.delegate = self
        player.prepareToPlay()
        player.play()
        cleanDonePlayers()
        players.append(player)
        return player
    }

    private func playSamples(_ samples: [Float], sampleRate: Int) {
        guard !samples.isEmpty else { return }
        let pcm = samples.map { Int16(clamping: Int(max(-1.0, min(1.0, $0)) * 32767.0)) }
        playPcm(pcm, sampleRate: sampleRate)
    }

    private func wavDataFromPcm(_ pcm: [Int16], sampleRate: Int) -> Data {
        let pcmData = pcm.map(\.littleEndian).withUnsafeBufferPointer { Data(buffer: $0) }
        let header = Wav.header(sampleRate: sampleRate, channels: 1, dataBytes: Int64(pcmData.count))
        return header + pcmData
    }

    private func cleanDonePlayers() {
        players.removeAll(where: { !$0.isPlaying })
    }

    public func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        cleanDonePlayers()
    }
}
