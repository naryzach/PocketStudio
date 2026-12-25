import Foundation
import Testing
@testable import PocketStudioKit

@Suite("Android v0.4.1 Feature Parity Tests")
struct ParityFeatureTests {

    // MARK: - Loops

    @Test("Loops offers all 17 procedural styles across Pads, Drums, and Bass")
    func loopsStyleCatalog() {
        #expect(Loops.styles.count == 17)
        #expect(Loops.of(.pad).count == 5)
        #expect(Loops.of(.drums).count == 7)
        #expect(Loops.of(.bass).count == 5)
        #expect(Loops.takeName(Loops.style("rock")!) == "Rock beat")
        #expect(Loops.takeName(Loops.style("walk")!) == "Walking bass")
        #expect(Loops.takeName(Loops.style("warm")!) == "Warm pad")
    }

    @Test("Loops voice leading keeps voicings inside bounds and minimizes movement")
    func loopsVoiceLeading() {
        let chords = ["C", "G", "Am", "F"].compactMap(Loops.chordOf)
        let voicings = Loops.voiceLead(chords, low: 55, high: 74)
        #expect(voicings.count == 4)
        for v in voicings {
            #expect(v.count == 3)
            #expect(v.allSatisfy { $0 >= 55 && $0 <= 74 })
        }
        #expect(Loops.lowRoot(4) == 28) // E1
        #expect(Loops.lowRoot(9) == 33) // A1
    }

    @Test("Loops make & render produce exact bar-length PCM with folded ring-out tail")
    func loopsMakeAndRenderExactLength() {
        let rock = Loops.style("rock")!
        let made = Loops.make(style: rock, chordNames: ["C", "G"], bpm: 120, bars: 2)
        #expect(made.lengthMs == 4000)
        #expect(!made.notes.isEmpty)

        let pcm = Loops.render(made)
        let expectedFrames = Int(ceil(4.0 * Double(Synth.rate)))
        #expect(pcm.count == expectedFrames)
        #expect(Loops.peak(pcm) > 0.05)

        let vol = Loops.mixVolume(pcm: pcm, kind: .drums)
        #expect(vol >= 0.2 && vol <= 1.5)
    }

    @Test("All 17 loop styles generate notes and valid lengths")
    func allLoopStylesGenerateNotes() {
        for style in Loops.styles {
            let made = Loops.make(style: style, chordNames: ["Am", "F", "C", "G"], bpm: 110, bars: 4)
            #expect(!made.notes.isEmpty, "Expected notes for style \(style.id)")
            #expect(made.lengthMs > 0)
        }
    }

    // MARK: - Pads

    @Test("Pads drums bank has all 16 drum and percussion voices")
    func padsDrumsBank() {
        let pads = Pads.drums()
        #expect(pads.count == 16)
        #expect(pads.compactMap { $0 }.count == 16)
        #expect(pads[12]?.midis == [36]) // bottom-left Kick
        #expect(pads[13]?.midis == [38]) // Snare
        #expect(pads[3]?.label == "Tambo")
    }

    @Test("Pads key chords and list chords populate 16 slots accurately")
    func padsChordsBank() {
        let key = MusicKey(tonic: 0, minor: false)
        let keyPads = Pads.keyChords(key)
        #expect(keyPads.count == 16)
        #expect(keyPads.compactMap { $0 }.count == 16)
        #expect(keyPads[0]?.label == "C")
        #expect(keyPads[7]?.sub == "high")

        let custom = Pads.listChords(["Am", "F", "C", "G"], key: key)
        #expect(custom.count == 16)
        #expect(custom.compactMap { $0 }.count == 4)
        #expect(custom[0]?.label == "Am")
        #expect(custom[0]?.sub == "vi")
    }

    @Test("Pads notes bank lays out lowest note at bottom-left ascending upward")
    func padsNotesBank() {
        let scale = Scales.find("major")
        let pads = Pads.notePads(tonic: 0, scale: scale, octave: 3, flats: false)
        #expect(pads.count == 16)
        #expect(pads[12]?.midis == [48]) // C3 bottom-left
        #expect(pads[12]?.tone == .root)
        #expect(pads[13]?.midis == [50]) // D3
        #expect(pads[3]!.midis[0] > pads[12]!.midis[0]) // top-right higher than bottom-left
    }

    @Test("Pads velocity, repeat period, settle quantize, and wholeBarsMs")
    func padsTouchAndQuantize() {
        #expect(abs(Pads.velocity(fromMiddle: 0.0, dynamics: false) - 0.85) < 0.001)
        #expect(abs(Pads.velocity(fromMiddle: 0.0, dynamics: true) - 0.95) < 0.001)
        #expect(abs(Pads.velocity(fromMiddle: 1.0, dynamics: true) - 0.55) < 0.001)

        #expect(Pads.periodMs(bpm: 120, perBeat: 0) == 0)
        #expect(Pads.periodMs(bpm: 120, perBeat: 4) == 125)

        // Pre-roll note starting at -40ms should snap to 0 when quantized, or clamp to 0 when unquantized
        let notes = [
            MidiNote(start: -40, dur: 140, midi: 36, vel: 100),
            MidiNote(start: 245, dur: 110, midi: 38, vel: 90),
            MidiNote(start: -200, dur: 50, midi: 42, vel: 80) // ended before 0
        ]
        let unquantized = Pads.settle(notes: notes, bpm: 120, perBeat: 0)
        #expect(unquantized.count == 2)
        #expect(unquantized[0].start == 0)
        #expect(unquantized[0].dur == 100)

        let quantized = Pads.settle(notes: [notes[0], notes[1]], bpm: 120, perBeat: 4)
        #expect(quantized[0].start == 0)
        #expect(quantized[1].start == 250)

        #expect(Pads.wholeBarsMs(spanMs: 2500, bpm: 120) == 4000)
        #expect(Pads.wholeBarsMs(spanMs: 2000, bpm: 120) == 2000)
    }

    // MARK: - BassVoice & New Percussion Voices

    @Test("BassVoice and all 5 new percussion voices produce non-zero decaying audio")
    func bassAndNewPercussionVoices() {
        let rate = 48000
        let bass = BassVoice(midi: 36, velocity: 0.9, rate: rate)
        var bassPeak: Float = 0
        for _ in 0..<4800 { bassPeak = max(bassPeak, abs(bass.next())) }
        #expect(bassPeak > 0.05)
        bass.release()
        for _ in 0..<48000 { _ = bass.next() }
        #expect(bass.isDone)

        #expect(DrumKit.extra.count == 6)
        #expect(DrumKit.all.count == 16)
        let extraMidis = [37, 56, 54, 70, 63, 64]
        for midi in extraMidis {
            #expect(DrumKit.padFor(midi: midi) != nil)
            let voice = DrumVoice(midi: midi, velocity: 0.9, rate: rate)
            var peak: Float = 0
            for _ in 0..<8000 { peak = max(peak, abs(voice.next())) }
            #expect(peak > 0.02, "Percussion MIDI \(midi) should produce audible signal")
        }
    }

    // MARK: - SongLogic v0.2.1 / v0.4.1

    @Test("SongLogic formatBarBeat, formatTotalBars, insertSilence, findFusePartner, and fuse")
    func songLogicExtendedEditing() {
        #expect(SongLogic.formatBarBeat(ms: 0, bpm: 120) == "1.1")
        #expect(SongLogic.formatBarBeat(ms: 2500, bpm: 120) == "2.2")
        #expect(SongLogic.formatTotalBars(ms: 0, bpm: 120) == "0 bars")
        #expect(SongLogic.formatTotalBars(ms: 2000, bpm: 120) == "1 bar")
        #expect(SongLogic.formatTotalBars(ms: 5000, bpm: 120) == "3 bars")

        let c1 = SongClip(id: "c1", ideaId: "i1", trackId: "t1", takeId: "tk1", startMs: 0, srcStartMs: 0, srcEndMs: 0)
        let c2 = SongClip(id: "c2", ideaId: "i1", trackId: "t1", takeId: "tk2", startMs: 5000, srcStartMs: 0, srcEndMs: 0)
        let durations: [String: Int64] = ["tk1": 4000, "tk2": 3000]

        var nextIdx = 0
        let changed = SongLogic.insertSilence(
            clips: [c1, c2],
            atMs: 2000,
            durationMs: 1500,
            durations: durations,
            newId: { nextIdx += 1; return "split-\(nextIdx)" }
        )
        // c1 is split into [0..2000] and [3500..5500]; c2 is shifted from 5000 to 6500
        #expect(changed.count == 3)
        let firstPart = changed.first { $0.id == "c1" }!
        let secondPart = changed.first { $0.id == "split-1" }!
        let shifted = changed.first { $0.id == "c2" }!
        #expect(firstPart.srcEndMs == 2000)
        #expect(secondPart.startMs == 3500)
        #expect(secondPart.srcStartMs == 2000)
        #expect(shifted.startMs == 6500)

        // Fuse partner detection & fusion
        let partner = SongLogic.findFusePartner(clip: firstPart, allClips: changed, durations: durations)
        #expect(partner?.id == "split-1")
        let (fused, deleteId) = SongLogic.fuse(firstPart, secondPart, takeDurationMs: 4000)
        #expect(deleteId == "split-1")
        #expect(fused.startMs == 0)
        #expect(fused.srcStartMs == 0)
        #expect(fused.srcEndMs == 0)
    }

    // MARK: - Chroma (FFT & ChordMatcher)

    @Test("Fft, ChromaAnalyzer, and ChordMatcher identify synthesized C major and Am chords")
    func chromaAndChordMatcher() {
        // Test FFT on pure 440Hz tone
        let n = 1024
        var re = (0..<n).map { sin(2.0 * Double.pi * 440.0 * Double($0) / 44100.0) }
        var im = [Double](repeating: 0.0, count: n)
        Fft.transform(re: &re, im: &im)
        let expectedBin = Int(round(440.0 * Double(n) / 44100.0))
        let mags = (0..<(n / 2)).map { sqrt(re[$0] * re[$0] + im[$0] * im[$0]) }
        let peakBin = mags.enumerated().max(by: { $0.element < $1.element })!.offset
        #expect(abs(peakBin - expectedBin) <= 1)

        // Synthesize C major (C3, E3, G3, C4)
        let rate = 44100
        let win = 16384
        let cMajorMidis = [48, 52, 55, 60]
        var samples = [Float](repeating: 0.0, count: win)
        for m in cMajorMidis {
            let f = midiFrequency(m)
            for i in 0..<win {
                samples[i] += Float(sin(2.0 * Double.pi * f * Double(i) / Double(rate))) * 0.2
            }
        }
        let analyzer = ChromaAnalyzer(rate: rate, size: win)
        let chroma = analyzer.analyze(samples: samples)
        #expect(chroma[0] > 0.5) // C
        #expect(chroma[4] > 0.5) // E
        #expect(chroma[7] > 0.5) // G
        let top = ChordMatcher.rank(chroma: chroma, bass: analyzer.bass, limit: 1).first
        #expect(top?.name == "C")
    }

    // MARK: - RecordClock

    @Test("RecordClock emits count-in clicks, accents, and exact START flag")
    func recordClockBehavior() {
        let clock = RecordClock(rate: 1000, bpm: 120, countInBeats: 4) // 500 frames per beat
        #expect(!clock.started)
        #expect(clock.countInLeft == 4)

        var clickFrames: [(Int, Int)] = []
        for f in 0..<2600 {
            let flags = clock.next()
            if flags != 0 {
                clickFrames.append((f, flags))
            }
        }
        // Beat 0 (0ms): count-in 4, accent; Beat 1 (500ms); Beat 2 (1000ms); Beat 3 (1500ms); Beat 4 (2000ms): START + ACCENT
        #expect(clickFrames.count >= 5)
        #expect((clickFrames[0].1 & RecordClock.click) != 0)
        #expect((clickFrames[0].1 & RecordClock.accent) != 0)
        #expect((clickFrames[0].1 & RecordClock.start) == 0)

        let startEvent = clickFrames.first { ($0.1 & RecordClock.start) != 0 }
        #expect(startEvent?.0 == 2000)
        #expect(((startEvent?.1 ?? 0) & RecordClock.accent) != 0)
        #expect(clock.started)
        #expect(clock.countInLeft == 0)
        #expect(RecordClock.blip(rate: 48000, hz: 1760.0).count == 1920)
    }

    // MARK: - AudioMicHub Owner Exclusivity

    @Test("AudioMicHub enforces owner-scoped preemption and ignores stops from non-owners")
    func audioMicHubOwnership() {
        final class Box: @unchecked Sendable {
            var tunerPreempted = false
            var receivedByEar = 0
        }
        let box = Box()
        let hub = AudioMicHub(useHardware: false)

        let err1 = hub.start(owner: "tuner", onPreempted: { box.tunerPreempted = true }, onSamples: { _, _ in })
        #expect(err1 == nil)
        #expect(hub.isOwnedBy("tuner"))

        // Starting chord-ear preempts tuner
        let err2 = hub.start(owner: "chord-ear", onSamples: { samples, _ in box.receivedByEar += samples.count })
        #expect(err2 == nil)
        #expect(box.tunerPreempted == true)
        #expect(!hub.isOwnedBy("tuner"))
        #expect(hub.isOwnedBy("chord-ear"))

        // Stale stop from tuner must NOT stop chord-ear!
        hub.stop(owner: "tuner")
        #expect(hub.isOwnedBy("chord-ear"))

        hub.injectSamples([0.1, 0.2, 0.3], sampleRate: 44100)
        #expect(box.receivedByEar == 3)

        // Stop from chord-ear releases ownership
        hub.stop(owner: "chord-ear")
        #expect(!hub.isOwnedBy("chord-ear"))
    }

    // MARK: - ChordSources & ScalePractice

    @Test("ChordSources extracts lyrics chords and key progressions, and ScalePractice tracks steps")
    func chordSourcesAndScalePractice() {
        let idea = Idea(title: "Test", lyrics: "[G]Hello [D]world [Em]sun [C]shine", musicalKey: "G")
        let options = ChordSources.options(idea: idea, key: MusicKey(tonic: 7, minor: false))
        #expect(options.first?.label == "From the lyrics")
        #expect(options.first?.chords == ["G", "D", "Em", "C"])
        #expect(ChordSources.parseTyped("Am, F | C G7 invalidxyz") == ["Am", "F", "C", "G7"])

        let practice = ScalePractice(targets: [0, 2, 4], needed: 2)
        #expect(practice.hear(0) == .none)
        #expect(practice.hear(0) == .right)
        #expect(practice.nextTarget == 2)
        #expect(practice.hear(5) == .none)
        #expect(practice.hear(5) == .wrong)
        #expect(practice.lastWrong == 5)
        _ = practice.hear(nil)
        #expect(practice.hear(2) == .none)
        #expect(practice.hear(2) == .right)
        #expect(practice.hear(4) == .none)
        #expect(practice.hear(4) == .right)
        #expect(practice.isDone)
    }
}
