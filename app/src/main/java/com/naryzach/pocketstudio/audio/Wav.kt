package com.naryzach.pocketstudio.audio

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Streams 16-bit PCM into a RIFF/WAVE file. The sizes in the header are filled in when the file is closed. */
class WavWriter(private val file: File, private val sampleRate: Int, private val channels: Int) : Closeable {
    private val raf = RandomAccessFile(file, "rw")
    private var dataBytes = 0L

    init {
        raf.setLength(0)
        raf.write(ByteArray(Wav.HEADER_SIZE)) // placeholder, patched in close()
    }

    fun write(samples: ShortArray, count: Int) {
        val buf = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) buf.putShort(samples[i])
        raf.write(buf.array(), 0, count * 2)
        dataBytes += count * 2L
    }

    fun write(bytes: ByteArray, count: Int) {
        raf.write(bytes, 0, count)
        dataBytes += count
    }

    /** Writes the real header now, so the file is playable even if the app is killed before [close]. */
    fun flushHeader() {
        val end = raf.filePointer
        raf.seek(0)
        raf.write(Wav.header(sampleRate, channels, dataBytes))
        raf.seek(end)
    }

    val bytesWritten get() = dataBytes

    override fun close() {
        try {
            flushHeader()
        } finally {
            raf.close()
        }
    }
}

data class WavInfo(val sampleRate: Int, val channels: Int, val bitsPerSample: Int, val dataOffset: Long, val dataBytes: Long) {
    val frameCount get() = if (channels <= 0 || bitsPerSample <= 0) 0L else dataBytes / (channels * (bitsPerSample / 8))
    val durationMs get() = if (sampleRate <= 0) 0L else frameCount * 1000L / sampleRate
}

object Wav {
    const val HEADER_SIZE = 44

    fun header(sampleRate: Int, channels: Int, dataBytes: Long): ByteArray {
        val bitsPerSample = 16
        val byteRate = sampleRate * channels * bitsPerSample / 8
        return ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36 + dataBytes).coerceAtMost(0xFFFFFFFFL).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort((channels * bitsPerSample / 8).toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes.coerceAtMost(0xFFFFFFFFL).toInt())
        }.array()
    }

    /**
     * Reads the header of a 16-bit PCM WAV file. A file whose header was never finished (the app died mid-recording) reports
     * zero data bytes: in that case the data is taken to run to the end of the file, so the recording is still recoverable.
     */
    fun info(file: File): WavInfo? {
        if (!file.isFile || file.length() < HEADER_SIZE) return null
        RandomAccessFile(file, "r").use { raf ->
            val head = ByteArray(minOf(file.length(), 4096L).toInt())
            raf.readFully(head)
            val bb = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" || String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return null
            var pos = 12
            var sampleRate = 0
            var channels = 0
            var bits = 0
            while (pos + 8 <= head.size) {
                val id = String(head, pos, 4, Charsets.US_ASCII)
                val size = bb.getInt(pos + 4).toLong() and 0xFFFFFFFFL
                val body = pos + 8
                when (id) {
                    "fmt " -> {
                        channels = bb.getShort(body + 2).toInt()
                        sampleRate = bb.getInt(body + 4)
                        bits = bb.getShort(body + 14).toInt()
                    }
                    "data" -> {
                        val available = file.length() - body
                        val bytes = if (size == 0L || size > available) available else size
                        if (sampleRate <= 0 || channels <= 0 || bits != 16) return null
                        return WavInfo(sampleRate, channels, bits, body.toLong(), bytes - (bytes % (channels * 2)))
                    }
                }
                pos = body + size.toInt() + (size.toInt() and 1)
            }
        }
        return null
    }

    /** Waveform overview: [buckets] values 0..255, each the loudest sample in its slice of the file. */
    fun peaks(file: File, buckets: Int = Peaks.BUCKETS): ByteArray {
        val info = info(file) ?: return ByteArray(0)
        val frames = info.frameCount
        if (frames <= 0) return ByteArray(0)
        val out = IntArray(buckets)
        val framesPerBucket = maxOf(1L, frames / buckets)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(info.dataOffset)
            val chunk = ByteArray(64 * 1024 - (64 * 1024 % (info.channels * 2)))
            var frame = 0L
            var remaining = info.dataBytes
            while (remaining > 0) {
                val n = raf.read(chunk, 0, minOf(chunk.size.toLong(), remaining).toInt())
                if (n <= 0) break
                val bb = ByteBuffer.wrap(chunk, 0, n).order(ByteOrder.LITTLE_ENDIAN)
                var i = 0
                while (i + 2 <= n) {
                    val sample = Math.abs(bb.getShort(i).toInt())
                    val bucket = minOf(buckets - 1, (frame / framesPerBucket).toInt())
                    if (sample > out[bucket]) out[bucket] = sample
                    i += 2
                    if ((i / 2) % info.channels == 0) frame++
                }
                remaining -= n
            }
        }
        return Peaks.fromAmplitudes(out)
    }
}

/** Compact waveform storage: one byte per bucket, kept as base64 text in the database and the backup manifest. */
object Peaks {
    const val BUCKETS = 240

    /** Scales 16-bit amplitudes (0..32768) to 0..255 on a square-root curve, so quiet passages still show up. */
    fun fromAmplitudes(amplitudes: IntArray): ByteArray = ByteArray(amplitudes.size) {
        val v = (amplitudes[it].coerceIn(0, 32768) / 32768.0)
        (Math.sqrt(v) * 255.0).toInt().coerceIn(0, 255).toByte()
    }

    /** Shrinks a longer series of per-slice peaks (0..32768) to [buckets] by taking the max of each group. */
    fun downsample(values: IntArray, size: Int, buckets: Int = BUCKETS): IntArray {
        if (size == 0) return IntArray(buckets)
        val out = IntArray(buckets)
        for (i in 0 until size) {
            val b = minOf(buckets - 1, (i.toLong() * buckets / size).toInt())
            if (values[i] > out[b]) out[b] = values[i]
        }
        return out
    }

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun decode(text: String): ByteArray = if (text.isEmpty()) ByteArray(0) else runCatching { Base64.getDecoder().decode(text) }.getOrDefault(ByteArray(0))

    /** 0f..1f heights. */
    fun heights(text: String): FloatArray = heights(decode(text))

    fun heights(bytes: ByteArray): FloatArray = FloatArray(bytes.size) { (bytes[it].toInt() and 0xFF) / 255f }
}
