import Testing
import Foundation
@testable import PocketStudioKit

@Suite("Chord Library Tests")
struct ChordLibraryTests {
    private func notesPlayed(_ shape: ChordShape) -> Set<Int> {
        let indices = shape.frets.indices.filter { shape.frets[$0] >= 0 }
        let notes = indices.map { ((ChordTheory.standardMidi[$0] + shape.frets[$0]) % 12 + 12) % 12 }
        return Set(notes)
    }

    private let sharpRoots = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]

    @Test("Every generated fingering really plays the chord it is named after")
    func allFingeringsPlayExpectedNotes() {
        var checked = 0
        for (rootIndex, root) in sharpRoots.enumerated() {
            for q in ChordTheory.qualities {
                let name = root + q.symbol
                let wanted = Set(q.intervals.map { (rootIndex + $0) % 12 })
                for shape in ChordVoicings.of(name) {
                    let played = notesPlayed(shape)
                    #expect(wanted.isSuperset(of: played), "\(name) \(shape.toText()) plays \(played), outside \(wanted)")
                    #expect(played.contains(rootIndex), "\(name) \(shape.toText()) has no root")
                    let missing = wanted.subtracting(played)
                    let fifth = (rootIndex + 7) % 12
                    #expect(missing.isEmpty || missing == Set([fifth]), "\(name) \(shape.toText()) misses \(missing)")
                    checked += 1
                }
            }
        }
        #expect(checked > 400, "checked \(checked) fingerings")
    }

    @Test("Common chords have several fingerings and the open one comes first")
    func commonChordsHaveMultipleFingerings() {
        let c = ChordVoicings.of("C")
        #expect(c.count >= 3)
        #expect(c.first?.frets == [-1, 3, 2, 0, 1, 0])
        let f = ChordVoicings.of("F")
        #expect(f.count >= 3)
        #expect(f.first?.frets == [1, 3, 3, 2, 1, 1])
    }

    @Test("A minor seventh and a suspended chord exist on any root")
    func minorSevenAndSusOnAnyRoot() {
        for root in ChordTheory.roots {
            #expect(!ChordVoicings.of("\(root)m7").isEmpty, "\(root)m7")
            #expect(!ChordVoicings.of("\(root)sus4").isEmpty, "\(root)sus4")
            #expect(!ChordVoicings.of("\(root)7").isEmpty, "\(root)7")
        }
    }

    @Test("A chord's notes are spelled out")
    func chordsNotesSpelling() {
        #expect(ChordTheory.notes("C") == ["C", "E", "G"])
        #expect(ChordTheory.notes("Am7") == ["A", "C", "E", "G"])
        #expect(ChordTheory.notes("Bb") == ["Bb", "D", "F"])
        #expect(ChordTheory.notes("F#m") == ["F#", "A", "C#"])
        #expect(ChordTheory.notes("C13").isEmpty)
    }

    @Test("A fingering is named from where the fingers are")
    func identifyFingering() {
        func name(_ text: String) -> String? {
            guard let shape = ChordShape.fromText(text) else { return nil }
            return ChordTheory.identify(frets: shape.frets)
        }
        #expect(name("-1,3,2,0,1,0") == "C")
        #expect(name("3,2,0,0,0,3") == "G")
        #expect(name("0,2,2,0,0,0") == "Em")
        #expect(name("-1,0,2,2,1,0") == "Am")
        #expect(name("1,3,3,2,1,1") == "F")
        #expect(name("-1,0,2,0,1,0") == "Am7")
        #expect(name("-1,3,2,3,1,0") == "C7")
        #expect(name("-1,-1,0,2,3,2") == "D")
        #expect(name("0,2,2,-1,-1,-1") == "E5")
        #expect(name("-1,1,3,3,3,1") == "Bb")
    }

    @Test("A different bass note makes it a slash chord")
    func slashChordIdentification() {
        #expect(ChordTheory.identify(frets: ChordShape.fromText("-1,2,0,0,0,3")!.frets) == "G/B")
        #expect(ChordTheory.identify(frets: ChordShape.fromText("0,3,2,0,1,0")!.frets) == "C/E")
    }

    @Test("Custom chord text round trips and rejects garbage")
    func customChordTextRoundTrip() {
        let shape = ChordShape.of([-1, 3, 2, 0, 1, 0])
        #expect(shape.toText() == "-1,3,2,0,1,0")
        #expect(shape == ChordShape.fromText(shape.toText()))
        #expect(ChordShape.fromText("1,2,3") == nil)
        #expect(ChordShape.fromText("a,b,c,d,e,f") == nil)
        #expect(ChordShape.fromText("0,0,0,0,0,99") == nil)
        #expect(ChordShape.fromText("0,0,0,0,0,0") != nil)
        #expect(ChordShape.fromText("-1,-1,-1,-1,-1,-1") != nil)
    }

    @Test("A barre is found only where one finger lies across four or more strings")
    func barreDetection() {
        func barre(_ text: String) -> ChordShape.Barre? {
            return ChordShape.fromText(text)?.barre()
        }
        let f = barre("1,3,3,2,1,1")
        #expect(f != nil)
        #expect(f?.fret == 1)
        #expect(f?.from == 0)
        #expect(f?.to == 5)

        let bm = barre("-1,2,4,4,3,2")
        #expect(bm != nil)
        #expect(bm?.fret == 2)
        #expect(bm?.from == 1)
        #expect(bm?.to == 5)

        #expect(barre("-1,0,2,2,2,0") == nil)
        #expect(barre("-1,3,2,0,1,0") == nil)
        #expect(barre("3,2,0,0,0,3") == nil)
        #expect(barre("0,2,2,0,0,0") == nil)
        #expect(barre("-1,-1,0,2,3,2") == nil)
        #expect(barre("1,3,3,0,1,1") == nil)
    }
}
