import Foundation
import AVFoundation

@MainActor
public final class SoundPreview: NSObject, AVAudioPlayerDelegate, @unchecked Sendable {
    public static let shared = SoundPreview()
    private var players: [AVAudioPlayer] = []
    private var loopPlayer: AVAudioPlayer?
    public private(set) var loopingId: String? = nil

    public override init() {
        super.init()
    }

    public func playMidi(_ midi: Int, sound: KeySound = .grand, velocity: Float = 0.8) {
        if sound == .drums {
            playDrum(midi, velocity: velocity)
            return
        }
        let event = NoteEvent(at: 0.0, len: 0.9, midi: midi, vel: velocity, timbre: .piano)
        let pcm = Synth.render(events: [event], rate: Synth.rate, tailSec: 0.7, sound: sound, liveGain: MidiRender.liveGain)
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
        let pcm = Synth.render(events: events, rate: Synth.rate, tailSec: 0.9, sound: sound)
        playPcm(pcm, sampleRate: Synth.rate)
    }

    public func playEvents(_ events: [NoteEvent], sound: KeySound = .grand, tailSec: Double = 1.0) {
        guard !events.isEmpty else { return }
        let pcm = Synth.render(events: events, rate: Synth.rate, tailSec: tailSec, sound: sound)
        playPcm(pcm, sampleRate: Synth.rate)
    }

    public func startLoop(pcm: [Int16], sampleRate: Int = Synth.rate, id: String) {
        stopLoop()
        guard !pcm.isEmpty else { return }
        configurePlaybackSession()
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
        for p in players { p.stop() }
        players.removeAll()
    }

    public func playPcm(_ pcm: [Int16], sampleRate: Int = Synth.rate) {
        guard !pcm.isEmpty else { return }
        configurePlaybackSession()
        let wavData = wavDataFromPcm(pcm, sampleRate: sampleRate)
        if let player = try? AVAudioPlayer(data: wavData) {
            player.delegate = self
            player.prepareToPlay()
            player.play()
            players.append(player)
            cleanDonePlayers()
        }
    }

    private func playSamples(_ samples: [Float], sampleRate: Int) {
        guard !samples.isEmpty else { return }
        let pcm = samples.map { Int16(clamping: Int(max(-1.0, min(1.0, $0)) * 32767.0)) }
        playPcm(pcm, sampleRate: sampleRate)
    }

    private func wavDataFromPcm(_ pcm: [Int16], sampleRate: Int) -> Data {
        var pcmData = Data(count: pcm.count * 2)
        pcmData.withUnsafeMutableBytes { ptr in
            let dest = ptr.bindMemory(to: Int16.self)
            for (i, s) in pcm.enumerated() {
                dest[i] = s.littleEndian
            }
        }
        let header = Wav.header(sampleRate: sampleRate, channels: 1, dataBytes: Int64(pcmData.count))
        return header + pcmData
    }

    private func configurePlaybackSession() {
        #if os(iOS)
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .default, options: [.mixWithOthers])
        try? AVAudioSession.sharedInstance().setActive(true)
        #endif
    }

    private func cleanDonePlayers() {
        players.removeAll(where: { !$0.isPlaying })
    }

    public func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        cleanDonePlayers()
    }
}
