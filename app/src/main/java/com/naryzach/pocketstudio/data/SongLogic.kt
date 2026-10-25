package com.naryzach.pocketstudio.data

import com.naryzach.pocketstudio.data.db.SongClipEntity
import kotlin.math.roundToLong

/** How far a clip being moved or a line being placed snaps along the timeline. */
enum class Snap(val label: String) { BAR("Bar"), BEAT("Beat"), SEGMENT("Segment End"), FREE("Free") }

/** The arithmetic of the song builder: where things snap to, how long a clip plays, cutting a clip in two, trimming its ends. Pure, so it is tested. */
object SongLogic {
    /** The shortest a clip is allowed to be. */
    const val MIN_CLIP_MS = 50L

    /** A beat is a quarter note; a bar is four of them, whatever the time signature (the same rule the written music is played by). */
    fun beatMs(bpm: Int): Double = 60_000.0 / (if (bpm > 0) bpm else 100).coerceIn(30, 300)

    fun barMs(bpm: Int): Double = 4 * beatMs(bpm)

    fun snap(
        ms: Long,
        bpm: Int,
        mode: Snap,
        snapPoints: List<Long> = emptyList(),
        thresholdMs: Long = 2_000L,
    ): Long {
        val v = ms.coerceAtLeast(0)
        return when (mode) {
            Snap.BAR -> (v / barMs(bpm)).roundToLong().let { (it * barMs(bpm)).roundToLong() }
            Snap.BEAT -> (v / beatMs(bpm)).roundToLong().let { (it * beatMs(bpm)).roundToLong() }
            Snap.SEGMENT -> {
                if (snapPoints.isNotEmpty()) {
                    val closest = snapPoints.minByOrNull { kotlin.math.abs(it - v) }
                    if (closest != null && kotlin.math.abs(closest - v) <= thresholdMs) {
                        return closest
                    }
                }
                (v / beatMs(bpm)).roundToLong().let { (it * beatMs(bpm)).roundToLong() }
            }
            Snap.FREE -> (v / 10.0).roundToLong() * 10
        }
    }

    /** All segment end points (and start of timeline 0) that clips or playhead can snap to. */
    fun segmentEndPoints(clips: List<SongClipEntity>, durations: Map<String, Long>, excludeClipId: String? = null): List<Long> {
        val ends = mutableSetOf(0L)
        for (c in clips) {
            if (c.id == excludeClipId) continue
            val dur = durations[c.takeId] ?: if (c.srcEndMs > 0) c.srcEndMs else 0L
            ends.add(endMs(c, dur))
        }
        return ends.sorted()
    }

    /**
     * Finds the nearest segment end to snap [clip] to (prioritizing the segment right before it on the same track,
     * or the closest segment end across all tracks).
     */
    fun findTargetSegmentEnd(clip: SongClipEntity, allClips: List<SongClipEntity>, durations: Map<String, Long>): Long? {
        val otherClips = allClips.filter { it.id != clip.id }
        if (otherClips.isEmpty()) return 0L

        // 1. Check if there's a clip ending right before this clip on the same track
        val sameTrackBefore = otherClips
            .filter { it.trackId == clip.trackId && endMs(it, durations[it.takeId] ?: 0L) <= clip.startMs }
            .maxByOrNull { endMs(it, durations[it.takeId] ?: 0L) }
        if (sameTrackBefore != null) {
            val end = endMs(sameTrackBefore, durations[sameTrackBefore.takeId] ?: 0L)
            if (end != clip.startMs) return end
        }

        // 2. Check if there's any clip ending before this clip across all tracks
        val anyBefore = otherClips
            .map { endMs(it, durations[it.takeId] ?: 0L) }
            .filter { it <= clip.startMs && it != clip.startMs }
            .maxOrNull()
        if (anyBefore != null) return anyBefore

        // 3. Otherwise find the closest segment end anywhere (or 0L)
        val allEnds = (otherClips.map { endMs(it, durations[it.takeId] ?: 0L) } + listOf(0L)).filter { it != clip.startMs }
        return allEnds.minByOrNull { kotlin.math.abs(it - clip.startMs) } ?: 0L
    }

    /** How long [clip] plays, given how long its take is. */
    fun playedMs(clip: SongClipEntity, takeDurationMs: Long): Long {
        val total = if (takeDurationMs > 0) takeDurationMs else clip.srcEndMs
        val end = if (clip.srcEndMs > 0 && total > 0) minOf(clip.srcEndMs, total) else total
        return (end - clip.srcStartMs).coerceAtLeast(MIN_CLIP_MS)
    }

    fun endMs(clip: SongClipEntity, takeDurationMs: Long): Long = clip.startMs + playedMs(clip, takeDurationMs)

    /** Where the last clip ends. [durations] maps a take's id to its length. */
    fun lengthMs(clips: List<SongClipEntity>, durations: Map<String, Long>): Long =
        clips.maxOfOrNull { endMs(it, durations[it.takeId] ?: 0L) } ?: 0L

    /** Cuts [clip] in two at [atMs] on the song's timeline: the first part keeps the id. Null when a piece would be shorter than [MIN_CLIP_MS]. */
    fun split(clip: SongClipEntity, atMs: Long, takeDurationMs: Long, newId: String): Pair<SongClipEntity, SongClipEntity>? {
        val cut = atMs - clip.startMs
        if (cut < MIN_CLIP_MS || playedMs(clip, takeDurationMs) - cut < MIN_CLIP_MS) return null
        val at = clip.srcStartMs + cut
        return clip.copy(srcEndMs = at) to clip.copy(id = newId, startMs = atMs, srcStartMs = at)
    }

    /** Moves the left edge of the clip to [newSrcStartMs] of its take; the part that stays keeps its place on the timeline. */
    fun trimStart(clip: SongClipEntity, newSrcStartMs: Long, takeDurationMs: Long): SongClipEntity {
        val end = if (clip.srcEndMs > 0) minOf(clip.srcEndMs, takeDurationMs) else takeDurationMs
        val s = newSrcStartMs.coerceIn(0, (end - MIN_CLIP_MS).coerceAtLeast(0))
        return clip.copy(srcStartMs = s, startMs = (clip.startMs + (s - clip.srcStartMs)).coerceAtLeast(0))
    }

    /** Moves the right edge of the clip to [newSrcEndMs] of its take (the very end of the take is stored as 0, "to the end"). */
    fun trimEnd(clip: SongClipEntity, newSrcEndMs: Long, takeDurationMs: Long): SongClipEntity {
        val e = newSrcEndMs.coerceIn((clip.srcStartMs + MIN_CLIP_MS).coerceAtMost(takeDurationMs), takeDurationMs)
        return clip.copy(srcEndMs = if (e >= takeDurationMs) 0 else e)
    }

    /** The clip's right edge, in the take's own time. */
    fun srcEnd(clip: SongClipEntity, takeDurationMs: Long): Long {
        val total = if (takeDurationMs > 0) takeDurationMs else clip.srcEndMs
        return if (clip.srcEndMs > 0 && total > 0) minOf(clip.srcEndMs, total) else total
    }

    /** Formats a position in bars and beats, e.g. "1.1", "4.3". 1-based. */
    fun formatBarBeat(ms: Long, bpm: Int): String {
        val bMs = barMs(bpm)
        val btMs = beatMs(bpm)
        val safe = ms.coerceAtLeast(0)
        val bar = (safe / bMs).toInt() + 1
        val beat = ((safe % bMs) / btMs).toInt() + 1
        return "$bar.$beat"
    }

    /** Formats total length in bars, e.g. "0 bars", "1 bar", "16 bars". */
    fun formatTotalBars(ms: Long, bpm: Int): String {
        if (ms <= 0L) return "0 bars"
        val bMs = barMs(bpm)
        val bars = kotlin.math.ceil(ms.coerceAtLeast(0) / bMs).toInt().coerceAtLeast(1)
        return if (bars == 1) "1 bar" else "$bars bars"
    }

    /**
     * Shifts all clips starting at or after [atMs] forward by [durationMs].
     * Clips spanning across [atMs] are split at [atMs] and the second piece is shifted.
     * Returns the list of new/updated clips.
     */
    fun insertSilence(
        clips: List<SongClipEntity>,
        atMs: Long,
        durationMs: Long,
        durations: Map<String, Long>,
        newId: () -> String,
    ): List<SongClipEntity> {
        if (durationMs <= 0 || atMs < 0) return emptyList()
        val changed = ArrayList<SongClipEntity>()
        for (clip in clips) {
            val knownDur = durations[clip.takeId] ?: 0L
            val dur = if (knownDur > 0) knownDur else if (clip.srcEndMs > 0) clip.srcEndMs else maxOf(atMs - clip.startMs + 60_000L, 60_000L)
            val clipEnd = endMs(clip, dur)
            if (clip.startMs >= atMs) {
                changed.add(clip.copy(startMs = clip.startMs + durationMs))
            } else if (clipEnd > atMs) {
                val parts = split(clip, atMs, dur, newId())
                if (parts != null) {
                    changed.add(parts.first)
                    changed.add(parts.second.copy(startMs = parts.second.startMs + durationMs))
                } else if (atMs - clip.startMs < MIN_CLIP_MS) {
                    changed.add(clip.copy(startMs = clip.startMs + durationMs))
                }
            }
        }
        return changed
    }

    /**
     * Finds an adjacent split segment of the same take on the same track that [clip] can be fused with,
     * or null if [clip] is not part of a split take on its track.
     */
    fun findFusePartner(
        clip: SongClipEntity,
        allClips: List<SongClipEntity>,
        durations: Map<String, Long>,
    ): SongClipEntity? {
        val dur = durations[clip.takeId] ?: 0L
        val sameTakeOnTrack = allClips
            .filter { it.trackId == clip.trackId && it.takeId == clip.takeId && it.id != clip.id }
            .sortedBy { it.startMs }
        if (sameTakeOnTrack.isEmpty()) return null

        val clipSrcEnd = srcEnd(clip, dur)
        val before = sameTakeOnTrack
            .filter { it.startMs <= clip.startMs && srcEnd(it, dur) <= clip.srcStartMs + 50L }
            .maxByOrNull { it.startMs }

        val after = sameTakeOnTrack
            .filter { it.startMs >= clip.startMs && it.srcStartMs >= clipSrcEnd - 50L }
            .minByOrNull { it.startMs }

        return when {
            before != null && after != null -> {
                val gapBefore = kotlin.math.abs(clip.startMs - endMs(before, dur)) + kotlin.math.abs(clip.srcStartMs - srcEnd(before, dur))
                val gapAfter = kotlin.math.abs(after.startMs - endMs(clip, dur)) + kotlin.math.abs(after.srcStartMs - clipSrcEnd)
                if (gapBefore <= gapAfter) before else after
            }
            before != null -> before
            else -> after
        }
    }

    /**
     * Fuses [a] and [b] (two segments of the same take on the same track) into a single clip.
     * Returns a pair of (fusedClipToSave, clipIdToDelete).
     */
    fun fuse(
        a: SongClipEntity,
        b: SongClipEntity,
        takeDurationMs: Long,
    ): Pair<SongClipEntity, String> {
        val first = if (a.startMs <= b.startMs) a else b
        val second = if (first.id == a.id) b else a
        val newSrcStart = minOf(first.srcStartMs, second.srcStartMs)
        val endA = srcEnd(first, takeDurationMs)
        val endB = srcEnd(second, takeDurationMs)
        val maxEnd = maxOf(endA, endB)
        val newSrcEnd = if (first.srcEndMs == 0L || second.srcEndMs == 0L || (takeDurationMs > 0 && maxEnd >= takeDurationMs)) {
            0L
        } else {
            maxEnd
        }
        val merged = first.copy(
            startMs = first.startMs,
            srcStartMs = newSrcStart,
            srcEndMs = newSrcEnd,
        )
        return merged to second.id
    }
}
