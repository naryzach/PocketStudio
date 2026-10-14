package com.naryzach.pocketstudio.data

import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.audio.AudioToWav
import com.naryzach.pocketstudio.audio.MixSource
import com.naryzach.pocketstudio.audio.Mixdown
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.audio.WavEdit
import com.naryzach.pocketstudio.data.db.AppDatabase
import com.naryzach.pocketstudio.data.db.TakeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A rendered mix. [changed] is false when nothing differs from the last render of the same name, so a player already holding it can carry on. */
class RenderedMix(val file: File, val durationMs: Long, val changed: Boolean)

/**
 * Turns an idea's layers into one stereo file: the mix you listen to and export, and the backing track that plays while you record
 * another layer. Renders are cached by what went into them, so pressing play again on an unchanged mix is instant.
 */
class MixManager(private val db: AppDatabase, private val files: AudioFiles) {
    private val lastKey = HashMap<String, String>()

    /** The take as a plain 16-bit WAV: itself when it is one, otherwise a copy decoded once and kept. Null when it can't be read. */
    suspend fun pcmWav(take: TakeEntity): File? = withContext(Dispatchers.IO) {
        val source = files.file(take.fileName)
        if (!source.isFile) return@withContext null
        if (Wav.info(source) != null) return@withContext source
        val decoded = File(files.decodedDir, take.id + ".wav")
        if (decoded.isFile && decoded.length() > Wav.HEADER_SIZE) return@withContext decoded
        if (AudioToWav.decode(source, decoded)) decoded else { decoded.delete(); null }
    }

    /**
     * @param takeIds which layers to mix; null means the ones switched on as "in mix".
     * @param withReverb apply the idea's reverb setting (off for a backing track, which should be plain).
     * @param name "mix" or "backing": the cache file for this idea
     */
    suspend fun render(ideaId: String, takeIds: List<String>?, withReverb: Boolean, name: String, onProgress: (Float) -> Unit = {}): RenderedMix? =
        withContext(Dispatchers.IO) {
            val all = db.takes().listFor(ideaId)
            val chosen = (if (takeIds == null) all.filter { it.inMix } else all.filter { it.id in takeIds }).sortedBy { it.createdAt }
            if (chosen.isEmpty()) return@withContext null
            val reverb = if (withReverb) db.ideas().get(ideaId)?.reverb ?: 0 else 0

            val sources = ArrayList<MixSource>()
            val keyParts = ArrayList<String>()
            for (t in chosen) {
                val wav = pcmWav(t) ?: continue
                sources.add(MixSource(wav, t.volume, t.pan, t.offsetMs))
                keyParts.add("${t.id}:${t.volume}:${t.pan}:${t.offsetMs}:${wav.length()}")
            }
            if (sources.isEmpty()) return@withContext null

            val out = File(files.mixDir, "$name-$ideaId.wav")
            val key = keyParts.joinToString("|") + "|r$reverb"
            if (out.isFile && lastKey[out.name] == key) {
                return@withContext Wav.info(out)?.let { RenderedMix(out, it.durationMs, changed = false) }
            }
            if (!Mixdown.render(sources, out, reverb, onProgress)) return@withContext null
            lastKey[out.name] = key
            Wav.info(out)?.let { RenderedMix(out, it.durationMs, changed = true) }
        }

    /** A trimmed copy of [take] with fades, as a temporary WAV. Null when the range is empty or the audio can't be read. */
    suspend fun trimmedCopy(take: TakeEntity, startMs: Long, endMs: Long, fadeInMs: Int, fadeOutMs: Int): File? = withContext(Dispatchers.IO) {
        val src = pcmWav(take) ?: return@withContext null
        val out = File(files.mixDir, "trim-${take.id}.wav")
        if (WavEdit.trim(src, out, startMs, endMs, fadeInMs, fadeOutMs) == null) { out.delete(); null } else out
    }
}
