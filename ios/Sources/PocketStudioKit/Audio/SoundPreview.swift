import Foundation
import AVFoundation

@MainActor
public final class SoundPreview: NSObject, AVAudioPlayerDelegate, @unchecked Sendable {
    public static let shared = SoundPreview()
    private var players: [AVAudioPlayer] = []

    public override init() {
        super.init()
    }

    public func playMidi(_ midi: Int, instrument: String = "Grand Piano", velocity: Float = 0.8) {
        let rate = 44100
        let voice = PianoVoice(midi: midi, velocity: velocity, rate: rate)
        let sampleCount = Int(Double(rate) * 1.4)
        var samples = [Float](repeating: 0, count: sampleCount)
        for i in 0..<sampleCount {
            if voice.isDone { break }
            samples[i] = voice.next()
        }
        playSamples(samples, sampleRate: rate)
    }

    public func playDrum(_ midi: Int, velocity: Float = 0.9) {
        let rate = 44100
        let voice = DrumVoice(midi: midi, velocity: velocity, rate: rate)
        let sampleCount = Int(Double(rate) * 1.5)
        var samples = [Float](repeating: 0, count: sampleCount)
        for i in 0..<sampleCount {
            if voice.isDone { break }
            samples[i] = voice.next()
        }
        playSamples(samples, sampleRate: rate)
    }

    public func playDrum(midi: Int, velocity: Float = 0.9) {
        playDrum(midi, velocity: velocity)
    }

    public func playChord(midis: [Int], strumDelayMs: Int = 30) {
        let rate = 44100
        let durationSec = 2.2
        let totalSamples = Int(Double(rate) * durationSec)
        var buffer = [Float](repeating: 0, count: totalSamples)

        for (idx, midi) in midis.enumerated() {
            let offsetSamples = min(totalSamples - 1, Int(Double(idx * strumDelayMs) / 1000.0 * Double(rate)))
            let voice = PianoVoice(midi: midi, velocity: 0.75, rate: rate)
            for i in offsetSamples..<totalSamples {
                if voice.isDone { break }
                buffer[i] += voice.next() * 0.45
            }
        }
        playSamples(buffer, sampleRate: rate)
    }

    private func playSamples(_ samples: [Float], sampleRate: Int) {
        var pcmData = Data()
        pcmData.reserveCapacity(samples.count * 2)
        for sample in samples {
            let clamped = max(-1.0, min(1.0, sample))
            let int16 = Int16(clamped * 32767.0)
            var little = int16.littleEndian
            pcmData.append(Data(bytes: &little, count: 2))
        }

        let header = Wav.header(sampleRate: sampleRate, channels: 1, dataBytes: Int64(pcmData.count))
        let wavData = header + pcmData

        if let player = try? AVAudioPlayer(data: wavData) {
            player.delegate = self
            player.prepareToPlay()
            player.play()
            players.append(player)
            cleanDonePlayers()
        }
    }

    private func cleanDonePlayers() {
        players.removeAll(where: { !$0.isPlaying })
    }

    public func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        cleanDonePlayers()
    }
}
