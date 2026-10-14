package com.naryzach.pocketstudio.data

import com.naryzach.pocketstudio.data.db.SongClipEntity
import kotlin.math.roundToLong

/** How far a clip being moved or a line being placed snaps along the timeline. */
enum class Snap(val label: String) { BAR("Bar"), BEAT("Beat"), FREE("Free") }

/** The arithmetic of the song builder: where things snap to, how long a clip plays, cutting a clip in two, trimming its ends. Pure, so it is tested. */
object SongLogic {
    /** The shortest a clip is allowed to be. */
    const val MIN_CLIP_MS = 50L

    /** A beat is a quarter note; a bar is four of them, whatever the time signature (the same rule the written music is played by). */
    fun beatMs(bpm: Int): Double = 60_000.0 / (if (bpm > 0) bpm else 100).coerceIn(30, 300)

    fun barMs(bpm: Int): Double = 4 * beatMs(bpm)

    fun snap(ms: Long, bpm: Int, mode: Snap): Long {
        val v = ms.coerceAtLeast(0)
        return when (mode) {
            Snap.BAR -> (v / barMs(bpm)).roundToLong().let { (it * barMs(bpm)).roundToLong() }
            Snap.BEAT -> (v / beatMs(bpm)).roundToLong().let { (it * beatMs(bpm)).roundToLong() }
            Snap.FREE -> (v / 10.0).roundToLong() * 10
        }
    }

    /** How long [clip] plays, given how long its take is. */
    fun playedMs(clip: SongClipEntity, takeDurationMs: Long): Long {
        val end = if (clip.srcEndMs > 0) minOf(clip.srcEndMs, takeDurationMs) else takeDurationMs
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
    fun srcEnd(clip: SongClipEntity, takeDurationMs: Long): Long = if (clip.srcEndMs > 0) minOf(clip.srcEndMs, takeDurationMs) else takeDurationMs
}
