import Testing
import Foundation
@testable import PocketStudioKit

@Suite("Score Tests")
struct ScoreTests {
    private let c4 = ScoreNote(step: 28)
    private let e4 = ScoreNote(step: 30)
    private let g4 = ScoreNote(step: 32)

    private func shape(_ events: [ScoreEvent]) -> [String] {
        return events.map { "\($0.at):\($0.len)\($0.isRest ? "r" : "")" }
    }

    @Test("A blank bar is one whole rest in four four")
    func blankBarIsOneWholeRest() {
        let s = Score.blank()
        #expect(s.bars.count == 4)
        #expect(shape(s.bars[0].treble) == ["0:16r"])
        #expect(shape(s.bars[0].bass) == ["0:16r"])
        #expect(s.isEmpty)
    }

    @Test("A note gets rests around it so the bar is always full")
    func noteGetsRestsAroundIt() {
        let s = Score.blank().place(bar: 0, staff: .treble, at: 4, len: 4, note: c4)
        #expect(shape(s.bars[0].treble) == ["0:4r", "4:4", "8:8r"])
        for b in [s.bars[0].treble, s.bars[0].bass] {
            #expect(b.reduce(0) { $0 + $1.len } == 16)
        }
        #expect(!s.isEmpty)
    }

    @Test("Odd gaps are filled with rests on the beats")
    func oddGapsFilledWithRests() {
        let s = Score.blank().place(bar: 0, staff: .treble, at: 6, len: 2, note: c4)
        #expect(shape(s.bars[0].treble) == ["0:4r", "4:2r", "6:2", "8:8r"])
    }

    @Test("A long note that would run past the bar is shortened")
    func longNoteShortenedToFit() {
        let s = Score.blank().place(bar: 0, staff: .treble, at: 12, len: 16, note: c4)
        #expect(shape(s.bars[0].treble) == ["0:8r", "8:4r", "12:4"])
        let dotted = Score.blank().place(bar: 0, staff: .treble, at: 4, len: 16, note: c4)
        #expect(shape(dotted.bars[0].treble)[1] == "4:12")
    }

    @Test("Same spot and length makes a chord and again takes the note out")
    func chordPlacementAndRemoval() {
        let s = Score.blank()
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: c4)
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: g4)
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: e4)
        #expect(s.bars[0].treble[0].notes.map { $0.step } == [28, 30, 32])

        let less = s.place(bar: 0, staff: .treble, at: 0, len: 4, note: e4)
        #expect(less.bars[0].treble[0].notes.map { $0.step } == [28, 32])

        let gone = less
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: c4)
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: g4)
        #expect(gone.bars[0].treble[0].isRest)
        #expect(shape(gone.bars[0].treble) == ["0:16r"])
    }

    @Test("Accidental alteration on same step replaces note in chord")
    func accidentalReplacesNote() {
        let s = Score.blank()
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: c4)
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: ScoreNote(step: 28, alter: 1))
        #expect(s.bars[0].treble[0].notes == [ScoreNote(step: 28, alter: 1)])
    }

    @Test("A new note cuts short or replaces what was there")
    func newNoteCutsOrReplaces() {
        let half = Score.blank().place(bar: 0, staff: .treble, at: 0, len: 8, note: c4)
        let cut = half.place(bar: 0, staff: .treble, at: 4, len: 4, note: e4)
        #expect(shape(cut.bars[0].treble) == ["0:4", "4:4", "8:8r"])
        #expect(cut.bars[0].treble[0].notes[0].step == 28)

        let over = half.place(bar: 0, staff: .treble, at: 0, len: 4, note: e4)
        #expect(shape(over.bars[0].treble) == ["0:4", "4:4r", "8:8r"])
        #expect(over.bars[0].treble[0].notes[0].step == 30)
    }

    @Test("Erasing turns note into rest and hands are separate")
    func erasingSeparatesHands() {
        let s = Score.blank()
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: c4)
            .place(bar: 0, staff: .bass, at: 0, len: 8, note: ScoreNote(step: 21))
        let e = s.erase(bar: 0, staff: .treble, at: 2)
        #expect(e.bars[0].treble.allSatisfy { $0.isRest })
        #expect(e.bars[0].bass.filter { !$0.isRest }.count == 1)
        #expect(s == s.erase(bar: 0, staff: .treble, at: 12))
    }

    @Test("Changing time signature keeps what still fits")
    func changingTimeSignature() {
        let s = Score.blank()
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: c4)
            .place(bar: 0, staff: .treble, at: 12, len: 4, note: e4)
        let three = s.withTime(num: 3, den: 4)
        #expect(three.barLen == 12)
        #expect(three.bars[0].treble.reduce(0) { $0 + $1.len } == 12)
        #expect(shape(three.bars[0].treble) == ["0:4", "4:4r", "8:4r"])

        let six8 = Score.blank(num: 6, den: 8)
        #expect(shape(six8.bars[0].treble) == ["0:12r"])
        #expect(six8.compound)
    }

    @Test("Key signature alterations")
    func keySignatureAlterations() {
        #expect(Score.keyAlter(letter: 3, fifths: 1) == 1)
        #expect(Score.keyAlter(letter: 0, fifths: 1) == 0)
        #expect(Score.keyAlter(letter: 0, fifths: 2) == 1)
        #expect(Score.keyAlter(letter: 4, fifths: 2) == 0)
        #expect(Score.keyAlter(letter: 6, fifths: -1) == -1)
        #expect(Score.keyAlter(letter: 2, fifths: -1) == 0)
        #expect([6, 2, 5].map { Score.keyAlter(letter: $0, fifths: -3) } == [-1, -1, -1])
        #expect(Score.keySignatureSteps(fifths: 2) == [38, 35])
        #expect(Score.keySignatureSteps(fifths: -2) == [34, 37])
    }

    @Test("Midi numbers follow key and accidentals")
    func midiNumbers() {
        #expect(ScoreNote(step: 28).midi(fifths: 0) == 60)
        #expect(ScoreNote(step: 33).midi(fifths: 0) == 69)
        #expect(ScoreNote(step: 31).midi(fifths: 1) == 66)
        #expect(ScoreNote(step: 31, alter: 0).midi(fifths: 1) == 65)
        #expect(ScoreNote(step: 28, alter: 1).midi(fifths: 0) == 61)
        #expect(ScoreNote(step: 32, alter: -1).midi(fifths: 0) == 66)
        #expect(ScoreNote(step: 34).midi(fifths: -1) == 70)
        #expect(ScoreNote(step: 18).midi(fifths: 0) == 43)
    }

    @Test("Score encoding round trip")
    func scoreEncodingRoundTrip() {
        let s = Score.blank(num: 3, den: 4, fifths: -2)
            .place(bar: 0, staff: .treble, at: 0, len: 4, note: c4)
            .place(bar: 1, staff: .bass, at: 4, len: 8, note: ScoreNote(step: 21, alter: 1))
        let back = ScoreCodec.decode(ScoreCodec.encode(s))
        #expect(s == back)
    }

    @Test("Garbage and empty text give no score")
    func invalidScoreJson() {
        #expect(ScoreCodec.decode("") == nil)
        #expect(ScoreCodec.decode("not json") == nil)
        #expect(ScoreCodec.decode(#"{"num":99,"bars":[{}]}"#) == nil)
        #expect(ScoreCodec.decode(#"{"num":4,"den":4,"bars":[]}"#) == nil)
    }

    @Test("Tapping layout hit testing")
    func tappingLayoutHitTesting() {
        let score = Score.blank(bars: 4)
        let systems = ScoreLayout.systems(score: score, barsPerLine: 2, width: 400.0, g: 10.0)
        #expect(systems.count == 2)
        #expect(systems[1].firstBar == 2)
        let sys = systems[1]
        for staff in Staff.allCases {
            for local in 0..<sys.barCount {
                for at in [0, 4, 8, 12] {
                    for step in (staff.bottomStep - 4)...(staff.bottomStep + 12) {
                        let hit = sys.hit(x: sys.xOf(local: local, at: at), y: sys.yOf(staff: staff, step: step), grid: 4)
                        #expect(hit != nil)
                        #expect(hit?.bar == sys.firstBar + local)
                        #expect(hit?.staff == staff)
                        #expect(hit?.at == at)
                        #expect(hit?.step == step)
                    }
                }
            }
        }
    }

    @Test("Stems direction")
    func stemsDirection() {
        #expect(ScoreLayout.stemUp(staff: .treble, notes: [c4]))
        #expect(!ScoreLayout.stemUp(staff: .treble, notes: [ScoreNote(step: 36)]))
        #expect(ScoreLayout.stemUp(staff: .treble, notes: [ScoreNote(step: 28), ScoreNote(step: 35)]))
        #expect(!ScoreLayout.stemUp(staff: .treble, notes: [ScoreNote(step: 33), ScoreNote(step: 41)]))
    }
}
