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

    /// Formats a position in bars and beats, e.g. "1.1", "4.3" (1-based).
    public static func formatBarBeat(ms: Int64, bpm: Int) -> String {
        let bMs = barMs(bpm)
        let btMs = beatMs(bpm)
        let safe = Double(max(0, ms))
        let bar = Int(safe / bMs) + 1
        let beat = Int(safe.truncatingRemainder(dividingBy: bMs) / btMs) + 1
        return "\(bar).\(beat)"
    }

    /// Formats total length in bars, e.g. "0 bars", "1 bar", "16 bars".
    public static func formatTotalBars(ms: Int64, bpm: Int) -> String {
        if ms <= 0 { return "0 bars" }
        let bMs = barMs(bpm)
        let bars = max(1, Int(ceil(Double(max(0, ms)) / bMs)))
        return bars == 1 ? "1 bar" : "\(bars) bars"
    }

    /// Shifts all clips starting at or after `atMs` forward by `durationMs`.
    /// Clips spanning across `atMs` are split at `atMs` and the second piece is shifted.
    public static func insertSilence(
        clips: [SongClip],
        atMs: Int64,
        durationMs: Int64,
        durations: [String: Int64],
        newId: () -> String
    ) -> [SongClip] {
        if durationMs <= 0 || atMs < 0 { return [] }
        var changed: [SongClip] = []
        for clip in clips {
            let knownDur = durations[clip.takeId] ?? 0
            let dur: Int64
            if knownDur > 0 {
                dur = knownDur
            } else if clip.srcEndMs > 0 {
                dur = clip.srcEndMs
            } else {
                dur = max(atMs - clip.startMs + 60_000, 60_000)
            }
            let clipEnd = endMs(clip: clip, takeDurationMs: dur)
            if clip.startMs >= atMs {
                var shifted = clip
                shifted.startMs += durationMs
                changed.append(shifted)
            } else if clipEnd > atMs {
                if let (first, secondOrig) = split(clip: clip, atMs: atMs, takeDurationMs: dur, newId: newId()) {
                    var second = secondOrig
                    second.startMs += durationMs
                    changed.append(first)
                    changed.append(second)
                } else if atMs - clip.startMs < minClipMs {
                    var shifted = clip
                    shifted.startMs += durationMs
                    changed.append(shifted)
                }
            }
        }
        return changed
    }

    /// Finds an adjacent split segment of the same take on the same track that `clip` can be fused with.
    public static func findFusePartner(
        clip: SongClip,
        allClips: [SongClip],
        durations: [String: Int64]
    ) -> SongClip? {
        let dur = durations[clip.takeId] ?? 0
        let sameTakeOnTrack = allClips
            .filter { $0.trackId == clip.trackId && $0.takeId == clip.takeId && $0.id != clip.id }
            .sorted { $0.startMs < $1.startMs }
        if sameTakeOnTrack.isEmpty { return nil }

        let clipSrcEnd = srcEnd(clip: clip, takeDurationMs: dur)
        let before = sameTakeOnTrack
            .filter { $0.startMs <= clip.startMs && srcEnd(clip: $0, takeDurationMs: dur) <= clip.srcStartMs + 50 }
            .max { $0.startMs < $1.startMs }

        let after = sameTakeOnTrack
            .filter { $0.startMs >= clip.startMs && $0.srcStartMs >= clipSrcEnd - 50 }
            .min { $0.startMs < $1.startMs }

        if let b = before, let a = after {
            let gapBefore = abs(clip.startMs - endMs(clip: b, takeDurationMs: dur)) + abs(clip.srcStartMs - srcEnd(clip: b, takeDurationMs: dur))
            let gapAfter = abs(a.startMs - endMs(clip: clip, takeDurationMs: dur)) + abs(a.srcStartMs - clipSrcEnd)
            return gapBefore <= gapAfter ? b : a
        }
        return before ?? after
    }

    /// Fuses two segments of the same take on the same track into a single clip.
    /// Returns `(fusedClipToSave, clipIdToDelete)`.
    public static func fuse(
        _ a: SongClip,
        _ b: SongClip,
        takeDurationMs: Int64
    ) -> (SongClip, String) {
        let first = a.startMs <= b.startMs ? a : b
        let second = first.id == a.id ? b : a
        let newSrcStart = min(first.srcStartMs, second.srcStartMs)
        let endA = srcEnd(clip: first, takeDurationMs: takeDurationMs)
        let endB = srcEnd(clip: second, takeDurationMs: takeDurationMs)
        let maxEnd = max(endA, endB)
        let newSrcEnd: Int64 = (first.srcEndMs == 0 || second.srcEndMs == 0 || (takeDurationMs > 0 && maxEnd >= takeDurationMs)) ? 0 : maxEnd
        var merged = first
        merged.srcStartMs = newSrcStart
        merged.srcEndMs = newSrcEnd
        return (merged, second.id)
    }
}
