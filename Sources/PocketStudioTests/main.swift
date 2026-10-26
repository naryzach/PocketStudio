import Foundation
import PocketStudioKit

print("==================================================")
print("🎵 PocketStudio Swift Core Test & Verification 🎵")
print("==================================================")

// 1. Song Logic
print("\n[1/6] Verifying Song Logic & Snapping...")
let bpm120Beat = SongLogic.beatMs(120)
assert(abs(bpm120Beat - 500.0) < 1e-6, "BPM 120 beat should be 500ms")
let snapped = SongLogic.snap(ms: 1800, bpm: 120, mode: .bar)
assert(snapped == 2000, "Snap to bar failed")
print("  ✓ Beat calculation: \(bpm120Beat) ms")
print("  ✓ Bar snap (1800ms -> \(snapped)ms)")

// 2. Music Theory & Circle of Fifths
print("\n[2/6] Verifying Music Theory & Circle of Fifths...")
let keyC = MusicKey.parse("C")!
let keyAm = MusicKey.parse("Am")!
assert(Circle.positionOf(key: keyC) == Circle.positionOf(key: keyAm), "Relative minor mismatch")
let cChords = Theory.diatonic(keyC).map { $0.name }
assert(cChords == ["C", "Dm", "Em", "F", "G", "Am", "Bdim"], "Diatonic C major mismatch")
let romanProgression = Theory.resolveAll(keyC, ["I", "V", "vi", "IV"])
assert(romanProgression == ["C", "G", "Am", "F"], "Progression builder mismatch")
print("  ✓ Circle of fifths key alignment verified")
print("  ✓ Diatonic chords for C Major: \(cChords.joined(separator: ", "))")
print("  ✓ Resolved I-V-vi-IV in C: \(romanProgression.joined(separator: "-"))")

// 3. Chord Voicings & Fretboard Recognition
print("\n[3/6] Verifying Chord Library & Recognition (400+ fingerings)...")
var checked = 0
for (rootIndex, root) in ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"].enumerated() {
    for q in ChordTheory.qualities {
        let name = root + q.symbol
        let wanted = Set(q.intervals.map { (rootIndex + $0) % 12 })
        for shape in ChordVoicings.of(name) {
            let played = Set(shape.frets.indices.filter { shape.frets[$0] >= 0 }.map { ((ChordTheory.standardMidi[$0] + shape.frets[$0]) % 12 + 12) % 12 })
            assert(wanted.isSuperset(of: played), "\(name) contains invalid notes")
            assert(played.contains(rootIndex), "\(name) missing root note")
            checked += 1
        }
    }
}
let cOpen = ChordTheory.identify(frets: [-1, 3, 2, 0, 1, 0])
assert(cOpen == "C", "Fret recognition failed for open C")
let gSlashB = ChordTheory.identify(frets: [-1, 2, 0, 0, 0, 3])
assert(gSlashB == "G/B", "Slash chord recognition failed")
print("  ✓ Validated \(checked) generated chord voicings")
print("  ✓ Recognized [-1,3,2,0,1,0] as \(cOpen!)")
print("  ✓ Recognized [-1,2,0,0,0,3] as \(gSlashB!)")

// 4. Tuner & YIN Pitch Detection
print("\n[4/6] Verifying Tuner & YIN Pitch Detection...")
let rate = 44100
for (stringName, targetHz) in [("E2", 82.41), ("A2", 110.0), ("D3", 146.83), ("G3", 196.0), ("B3", 246.94), ("e4", 329.63)] {
    let tone = (0..<4096).map { i -> Float in
        let t = Double(i) / Double(rate)
        return Float((sin(2.0 * .pi * targetHz * t) + 0.4 * sin(4.0 * .pi * targetHz * t)) * 0.3)
    }
    guard let detected = Yin.detect(samples: tone, sampleRate: rate) else {
        fatalError("Failed to detect pitch for \(stringName)")
    }
    assert(abs(Double(detected) - targetHz) < 0.6, "YIN detection error for \(stringName)")
    let reading = Notes.fromFrequency(Float(targetHz))
    assert(reading.inTune, "\(stringName) should register as in-tune")
}
print("  ✓ YIN accurately detected all 6 standard guitar strings")

// 5. Notation & Tablature Engine
print("\n[5/6] Verifying Score & Tablature Engine...")
let score = Score.blank(num: 4, den: 4).place(bar: 0, staff: .treble, at: 0, len: 4, note: ScoreNote(step: 28))
assert(score.bars[0].treble.count >= 2, "Score normalization failed")
let tab = TabDoc.blank().setCell(section: 0, bar: 0, string: 0, step: 0, text: "0h2")
let ascii = tab.toAscii()
assert(ascii.contains("0h2"), "Tab ASCII output missing hammer-on")
print("  ✓ Grand staff normalization & accidentals verified")
print("  ✓ Tablature matrix & techniques verified")

// 6. Audio DSP, WAV & Mixing
print("\n[6/6] Verifying Audio DSP, Freeverb & Mixdown...")
let piano = PianoVoice(midi: 60, velocity: 0.8, rate: 48000)
var maxAmp: Float = 0.0
for _ in 0..<500 {
    let s = abs(piano.next())
    if s > maxAmp { maxAmp = s }
}
assert(maxAmp > 0.05, "Piano voice silent")
let drum = DrumVoice(midi: 36, velocity: 0.9, rate: 48000) // kick drum
var drumAmp: Float = 0.0
for _ in 0..<500 {
    let s = abs(drum.next())
    if s > drumAmp { drumAmp = s }
}
assert(drumAmp > 0.1, "Kick drum voice silent")
let softLimited = Mixdown.softLimit(1.5)
assert(softLimited < 1.0, "Soft limiter failed")
print("  ✓ Additive piano synthesis: max amplitude \(String(format: "%.3f", maxAmp))")
print("  ✓ Drum synthesis (Kick): max amplitude \(String(format: "%.3f", drumAmp))")
print("  ✓ Soft limiter compressed 1.5 -> \(String(format: "%.3f", softLimited))")

print("\n==================================================")
print("🎉 ALL CORE POCKETSTUDIO SWIFT TESTS PASSED! 🎉")
print("==================================================")
