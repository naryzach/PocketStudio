import Foundation
#if canImport(PocketStudioKit)
import PocketStudioKit
#endif

extension MixSource {
    init(_ take: Take, in repository: StudioRepository) {
        self.init(
            url: repository.audioFileURL(fileName: take.fileName),
            volume: take.volume, pan: take.pan, offsetMs: take.offsetMs,
            bassDb: take.bass, trebleDb: take.treble, reverbPercent: take.reverb
        )
    }
}

extension AppState {
    /// The takes of a session that are switched on in its mix.
    func mixSources(of ideaId: String) -> [MixSource] {
        repository.takes.filter { $0.ideaId == ideaId && $0.inMix }.map { MixSource($0, in: repository) }
    }

    /// The last mix of each kind, to be deleted when the next one is there.
    private static var lastMix: [String: URL] = [:]

    /// Mixes into a temporary file, beside the screens. Nil when nothing in it can be played, or when the task was cancelled.
    func render(_ sources: [MixSource], of idea: Idea, as name: String) async -> URL? {
        guard !sources.isEmpty else { return nil }
        // A file of its own each time: the one before may still be played, or even be written.
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("\(name)_\(UUID().uuidString).wav")
        let tone = MixTone(masterPercent: idea.mixMaster, bassDb: idea.mixBass, trebleDb: idea.mixTreble)
        let reverb = idea.reverb
        let ok = await Task.detached(priority: .userInitiated) {
            Mixdown.render(sources: sources, outURL: file, reverbPercent: reverb, tone: tone)
        }.value
        guard ok, !Task.isCancelled else {
            try? FileManager.default.removeItem(at: file)
            return nil
        }
        if let old = Self.lastMix.updateValue(file, forKey: name) { try? FileManager.default.removeItem(at: old) }
        return file
    }

    /// Makes a mix a take of its session. It only gets to the recordings once it is complete.
    func keep(_ mix: URL, in ideaId: String, label: String) async -> Bool {
        let target = repository.audioFileURL(fileName: "mixdown_\(UUID().uuidString).wav")
        let made: CapturedAudio? = await Task.detached(priority: .userInitiated) {
            guard let info = Wav.info(url: mix), info.durationMs > 0 else { return nil }
            let peaks = Wav.peaks(url: mix, buckets: 128)
            guard (try? FileManager.default.moveItem(at: mix, to: target)) != nil else { return nil }
            return CapturedAudio(url: target, durationMs: info.durationMs, sampleRate: info.sampleRate, channels: info.channels, peaks: peaks, clipped: false)
        }.value
        guard let made else { return false }
        // It already has everything in it, so in the mix it would be heard twice.
        addTake(made, to: ideaId, label: label, inMix: false)
        return true
    }

    /// Makes what was played on the keys or the pads a take of its session.
    func keepPlayed(_ file: URL, notes: [MidiNote], sound: KeySound, label: String, lengthMs: Int64? = nil, in ideaId: String) async {
        let repository = repository
        let take = await Task.detached(priority: .userInitiated) { () -> Take in
            let info = Wav.info(url: file)
            let size = (try? FileManager.default.attributesOfItem(atPath: file.path)[.size] as? NSNumber)?.int64Value ?? 0
            return Take(
                ideaId: ideaId,
                fileName: file.lastPathComponent,
                label: label,
                durationMs: lengthMs ?? info?.durationMs ?? Int64(MidiTools.lengthMs(notes)),
                sizeBytes: size,
                sampleRate: info?.sampleRate ?? Synth.rate,
                channels: info?.channels ?? 1,
                peaks: StudioRepository.encodePeaks(Wav.peaks(url: file, buckets: 128)),
                volume: 1.0,
                inMix: true,
                notesJson: MidiCodec.encode(notes),
                noteSound: sound.rawValue
            )
        }.value
        repository.addTake(take)
        repository.flush()
    }
}
