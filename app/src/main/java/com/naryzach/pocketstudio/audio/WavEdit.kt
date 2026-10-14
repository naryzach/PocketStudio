package com.naryzach.pocketstudio.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object WavEdit {
    /**
     * Copies the part of a 16-bit WAV from [startMs] to [endMs] into [dst], fading in and out so the cut doesn't click. The original is
     * never touched. Returns the new length in milliseconds, or null when the range is empty or [src] isn't a WAV.
     */
    fun trim(src: File, dst: File, startMs: Long, endMs: Long, fadeInMs: Int = 0, fadeOutMs: Int = 0): Long? {
        val info = Wav.info(src) ?: return null
        val startFrame = (startMs * info.sampleRate / 1000).coerceIn(0, info.frameCount)
        val endFrame = (endMs * info.sampleRate / 1000).coerceIn(startFrame, info.frameCount)
        val frames = endFrame - startFrame
        if (frames <= 0) return null
        val fadeIn = (fadeInMs.toLong() * info.sampleRate / 1000).coerceIn(0, frames)
        val fadeOut = (fadeOutMs.toLong() * info.sampleRate / 1000).coerceIn(0, frames)

        val ch = info.channels
        val frameBytes = ch * 2
        val chunkFrames = 8192
        val bytes = ByteArray(chunkFrames * frameBytes)
        val samples = ShortArray(chunkFrames * ch)
        RandomAccessFile(src, "r").use { raf ->
            raf.seek(info.dataOffset + startFrame * frameBytes)
            WavWriter(dst, info.sampleRate, ch).use { writer ->
                var done = 0L
                while (done < frames) {
                    val n = minOf(chunkFrames.toLong(), frames - done).toInt()
                    raf.readFully(bytes, 0, n * frameBytes)
                    val bb = ByteBuffer.wrap(bytes, 0, n * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
                    for (f in 0 until n) {
                        val gain = fadeGain(done + f, frames, fadeIn, fadeOut)
                        for (c in 0 until ch) samples[f * ch + c] = (bb.short * gain).toInt().coerceIn(-32768, 32767).toShort()
                    }
                    writer.write(samples, n * ch)
                    done += n
                }
            }
        }
        return frames * 1000L / info.sampleRate
    }

    /** 0..1: how loud frame [i] of [frames] is with a fade-in and a fade-out (both in frames). */
    fun fadeGain(i: Long, frames: Long, fadeIn: Long, fadeOut: Long): Float {
        var g = 1f
        if (fadeIn > 0 && i < fadeIn) g *= i.toFloat() / fadeIn
        val fromEnd = frames - 1 - i
        if (fadeOut > 0 && fromEnd < fadeOut) g *= fromEnd.toFloat() / fadeOut
        return g.coerceIn(0f, 1f)
    }
}
