import Foundation

public enum Snap: String, CaseIterable, Sendable {
    case bar = "Bar"
    case beat = "Beat"
    case segment = "Segment End"
    case free = "Free"

    public var label: String { rawValue }
}

public enum SongLogic {
    public static let minClipMs: Int64 = 50

    public static func beatMs(_ bpm: Int) -> Double {
        let effectiveBpm = bpm > 0 ? bpm : 100
        let clamped = max(30, min(300, effectiveBpm))
        return 60_000.0 / Double(clamped)
    }

    public static func barMs(_ bpm: Int) -> Double {
        return 4.0 * beatMs(bpm)
    }

    public static func snap(
        ms: Int64,
        bpm: Int,
        mode: Snap,
        snapPoints: [Int64] = [],
        thresholdMs: Int64 = 2_000
    ) -> Int64 {
        let v = max(0, ms)
        switch mode {
        case .bar:
            let b = barMs(bpm)
            let n = round(Double(v) / b)
            return Int64(round(n * b))
        case .beat:
            let b = beatMs(bpm)
            let n = round(Double(v) / b)
            return Int64(round(n * b))
        case .segment:
            if !snapPoints.isEmpty {
                if let closest = snapPoints.min(by: { abs($0 - v) < abs($1 - v) }) {
                    if abs(closest - v) <= thresholdMs {
                        return closest
                    }
                }
            }
            let b = beatMs(bpm)
            let n = round(Double(v) / b)
            return Int64(round(n * b))
        case .free:
            return Int64(round(Double(v) / 10.0)) * 10
        }
    }

    public static func segmentEndPoints(
        clips: [SongClip],
        durations: [String: Int64],
        excludeClipId: String? = nil
    ) -> [Int64] {
        var ends = Set<Int64>([0])
        for c in clips {
            if c.id == excludeClipId { continue }
            let dur = durations[c.takeId] ?? (c.srcEndMs > 0 ? c.srcEndMs : 0)
            ends.insert(endMs(clip: c, takeDurationMs: dur))
        }
        return ends.sorted()
    }

    public static func findTargetSegmentEnd(
        clip: SongClip,
        allClips: [SongClip],
        durations: [String: Int64]
    ) -> Int64? {
        let otherClips = allClips.filter { $0.id != clip.id }
        if otherClips.isEmpty { return 0 }

        let sameTrackBefore = otherClips
            .filter { $0.trackId == clip.trackId && endMs(clip: $0, takeDurationMs: durations[$0.takeId] ?? 0) <= clip.startMs }
            .max(by: { endMs(clip: $0, takeDurationMs: durations[$0.takeId] ?? 0) < endMs(clip: $1, takeDurationMs: durations[$1.takeId] ?? 0) })
        if let sameTrackBefore = sameTrackBefore {
            let end = endMs(clip: sameTrackBefore, takeDurationMs: durations[sameTrackBefore.takeId] ?? 0)
            if end != clip.startMs { return end }
        }

        let anyBefore = otherClips
            .map { endMs(clip: $0, takeDurationMs: durations[$0.takeId] ?? 0) }
            .filter { $0 <= clip.startMs && $0 != clip.startMs }
            .max()
        if let anyBefore = anyBefore { return anyBefore }

        let allEnds = otherClips.map { endMs(clip: $0, takeDurationMs: durations[$0.takeId] ?? 0) } + [0]
        let candidateEnds = allEnds.filter { $0 != clip.startMs }
        return candidateEnds.min(by: { abs($0 - clip.startMs) < abs($1 - clip.startMs) }) ?? 0
    }

    public static func playedMs(clip: SongClip, takeDurationMs: Int64) -> Int64 {
        let total = takeDurationMs > 0 ? takeDurationMs : clip.srcEndMs
        let end = (clip.srcEndMs > 0 && total > 0) ? min(clip.srcEndMs, total) : total
        return max(minClipMs, end - clip.srcStartMs)
    }

    public static func endMs(clip: SongClip, takeDurationMs: Int64) -> Int64 {
        return clip.startMs + playedMs(clip: clip, takeDurationMs: takeDurationMs)
    }

    public static func lengthMs(clips: [SongClip], durations: [String: Int64]) -> Int64 {
        return clips.map { endMs(clip: $0, takeDurationMs: durations[$0.takeId] ?? 0) }.max() ?? 0
    }

    public static func split(
        clip: SongClip,
        atMs: Int64,
        takeDurationMs: Int64,
        newId: String
    ) -> (SongClip, SongClip)? {
        let cut = atMs - clip.startMs
        let played = playedMs(clip: clip, takeDurationMs: takeDurationMs)
        if cut < minClipMs || (played - cut) < minClipMs { return nil }
        let at = clip.srcStartMs + cut
        var first = clip
        first.srcEndMs = at
        var second = clip
        second.id = newId
        second.startMs = atMs
        second.srcStartMs = at
        return (first, second)
    }

    public static func trimStart(
        clip: SongClip,
        newSrcStartMs: Int64,
        takeDurationMs: Int64
    ) -> SongClip {
        let end = clip.srcEndMs > 0 ? min(clip.srcEndMs, takeDurationMs) : takeDurationMs
        let maxStart = max(0, end - minClipMs)
        let s = max(0, min(newSrcStartMs, maxStart))
        var updated = clip
        updated.srcStartMs = s
        updated.startMs = max(0, clip.startMs + (s - clip.srcStartMs))
        return updated
    }

    public static func trimEnd(
        clip: SongClip,
        newSrcEndMs: Int64,
        takeDurationMs: Int64
    ) -> SongClip {
        let minEnd = min(clip.srcStartMs + minClipMs, takeDurationMs)
        let e = max(minEnd, min(newSrcEndMs, takeDurationMs))
        var updated = clip
        updated.srcEndMs = (e >= takeDurationMs) ? 0 : e
        return updated
    }

    public static func srcEnd(clip: SongClip, takeDurationMs: Int64) -> Int64 {
        let total = takeDurationMs > 0 ? takeDurationMs : clip.srcEndMs
        return (clip.srcEndMs > 0 && total > 0) ? min(clip.srcEndMs, total) : total
    }
}
