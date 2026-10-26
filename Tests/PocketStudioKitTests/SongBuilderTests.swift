import Testing
import Foundation
@testable import PocketStudioKit

@Suite("Song Builder Tests")
struct SongBuilderTests {
    private func clip(start: Int64 = 0, from: Int64 = 0, to: Int64 = 0, id: String = "c") -> SongClip {
        return SongClip(id: id, ideaId: "i", trackId: "t", takeId: "take", startMs: start, srcStartMs: from, srcEndMs: to, volume: 1.0)
    }

    @Test("The grid follows the tempo")
    func gridFollowsTempo() {
        #expect(abs(SongLogic.beatMs(120) - 500.0) < 1e-6)
        #expect(abs(SongLogic.barMs(120) - 2000.0) < 1e-6)
        #expect(SongLogic.snap(ms: 1800, bpm: 120, mode: .bar) == 2000)
        #expect(SongLogic.snap(ms: 900, bpm: 120, mode: .bar) == 0)
        #expect(SongLogic.snap(ms: 1620, bpm: 120, mode: .beat) == 1500)
        #expect(SongLogic.snap(ms: 1623, bpm: 120, mode: .free) == 1620)
        #expect(SongLogic.snap(ms: -500, bpm: 120, mode: .beat) == 0)
        #expect(abs(SongLogic.beatMs(0) - 600.0) < 1e-6)
    }

    @Test("A clip plays the whole take or the part chosen")
    func clipPlaysWholeTakeOrPartChosen() {
        #expect(SongLogic.playedMs(clip: clip(), takeDurationMs: 10_000) == 10_000)
        #expect(SongLogic.playedMs(clip: clip(from: 1_000, to: 7_000), takeDurationMs: 10_000) == 6_000)
        #expect(SongLogic.playedMs(clip: clip(from: 1_000), takeDurationMs: 10_000) == 9_000)
        #expect(SongLogic.endMs(clip: clip(start: 0), takeDurationMs: 10_000) == 10_000)
        #expect(SongLogic.endMs(clip: clip(start: 10_000, to: 5_000), takeDurationMs: 10_000) == 15_000)
    }

    @Test("The song is as long as its last clip")
    func songLengthMatchesLastClip() {
        var c1 = clip(start: 0, id: "a")
        c1.takeId = "x"
        var c2 = clip(start: 4_000, id: "b")
        c2.takeId = "y"
        let clips = [c1, c2]
        #expect(SongLogic.lengthMs(clips: clips, durations: ["x": 5_000, "y": 7_000]) == 11_000)
        #expect(SongLogic.lengthMs(clips: [], durations: [:]) == 0)
    }

    @Test("Cutting a clip makes two that play the same sound")
    func cuttingAClip() {
        let c = clip(start: 4_000, from: 1_000, to: 9_000)
        guard let (a, b) = SongLogic.split(clip: c, atMs: 7_000, takeDurationMs: 10_000, newId: "n") else {
            #expect(Bool(false), "split failed")
            return
        }
        #expect(a.startMs == 4_000)
        #expect(a.srcStartMs == 1_000)
        #expect(a.srcEndMs == 4_000)
        #expect(b.startMs == 7_000)
        #expect(b.srcStartMs == 4_000)
        #expect(b.srcEndMs == 9_000)
        #expect(b.id == "n")

        #expect(SongLogic.playedMs(clip: c, takeDurationMs: 10_000) ==
                SongLogic.playedMs(clip: a, takeDurationMs: 10_000) + SongLogic.playedMs(clip: b, takeDurationMs: 10_000))
        #expect(SongLogic.endMs(clip: a, takeDurationMs: 10_000) == b.startMs)

        #expect(SongLogic.split(clip: c, atMs: 4_010, takeDurationMs: 10_000, newId: "n") == nil)
        #expect(SongLogic.split(clip: c, atMs: 12_000, takeDurationMs: 10_000, newId: "n") == nil)
        #expect(SongLogic.split(clip: c, atMs: 2_000, takeDurationMs: 10_000, newId: "n") == nil)

        let whole = SongLogic.split(clip: clip(start: 0), atMs: 3_000, takeDurationMs: 10_000, newId: "n")!
        #expect(whole.1.srcEndMs == 0)
        #expect(whole.0.srcEndMs == 3_000)
    }

    @Test("Trimming start and end")
    func trimmingStartAndEnd() {
        let c = clip(start: 2_000)
        let t = SongLogic.trimStart(clip: c, newSrcStartMs: 1_500, takeDurationMs: 10_000)
        #expect(t.srcStartMs == 1_500)
        #expect(t.startMs == 3_500)
        #expect(SongLogic.trimStart(clip: c, newSrcStartMs: 20_000, takeDurationMs: 10_000).srcStartMs <= 10_000 - SongLogic.minClipMs)

        #expect(SongLogic.trimEnd(clip: clip(to: 6_000), newSrcEndMs: 10_000, takeDurationMs: 10_000).srcEndMs == 0)
        #expect(SongLogic.trimEnd(clip: clip(), newSrcEndMs: 6_000, takeDurationMs: 10_000).srcEndMs == 6_000)
        #expect(SongLogic.trimEnd(clip: clip(from: 2_000), newSrcEndMs: 100, takeDurationMs: 10_000).srcEndMs >= 2_000 + SongLogic.minClipMs)
    }

    @Test("The song is backed up and old backups still open")
    func backupAndOldBackups() throws {
        let idea = Idea(id: "i", title: "Song", createdAt: 1, updatedAt: 2)
        let take = Take(id: "take", ideaId: "i", fileName: "a.wav", label: "Take 1", durationMs: 5000, sizeBytes: 100, sampleRate: 48000, channels: 1, createdAt: 5)
        let track = SongTrack(id: "t", ideaId: "i", name: "Vocals", colorIndex: 2, volume: 0.8, muted: true, sortOrder: 1)
        let c = SongClip(id: "c", ideaId: "i", trackId: "t", takeId: "take", startMs: 4000, srcStartMs: 500, srcEndMs: 3000, volume: 1.2)

        let manifest = ManifestCodec.build(
            ideas: [idea],
            takes: [take],
            markers: [],
            tags: [:],
            now: 1,
            songTracks: [track],
            songClips: [c]
        )
        let encoded = try ManifestCodec.encode(manifest)
        let back = try ManifestCodec.decode(encoded)

        #expect(back.ideas.count == 1)
        let i = back.ideas[0]
        #expect(i.songTracks[0].name == "Vocals")
        #expect(i.songTracks[0].colorIndex == 2)
        #expect(i.songTracks[0].muted == true)
        #expect(abs(i.songTracks[0].volume - 0.8) < 1e-6)

        let sc = i.songClips[0]
        #expect(sc.takeId == "take")
        #expect(sc.startMs == 4000)
        #expect(sc.srcStartMs == 500)
        #expect(sc.srcEndMs == 3000)
        #expect(abs(sc.volume - 1.2) < 1e-6)

        let oldJson = """
        {"format":3,"exportedAt":1,"ideas":[{"id":"x","title":"T","createdAt":1,"updatedAt":2}],"customChords":[]}
        """
        let old = try ManifestCodec.decode(oldJson)
        #expect(old.ideas[0].songTracks.isEmpty)
        #expect(old.ideas[0].songClips.isEmpty)
    }
}
