package com.naryzach.pocketstudio.data

import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.audio.AudioToWav
import com.naryzach.pocketstudio.audio.MixSource
import com.naryzach.pocketstudio.audio.MixTone
import com.naryzach.pocketstudio.audio.Mixdown
import com.naryzach.pocketstudio.audio.Wav
import com.naryzach.pocketstudio.audio.WavEdit
import com.naryzach.pocketstudio.data.db.AppDatabase
import com.naryzach.pocketstudio.data.db.TakeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Play the written music along with the layers: which, how loud, and at what tempo. */
class NotationRequest(val kind: NotationKind, val volume: Float, val bpm: Int)

/** A rendered mix. [changed] is false when nothing differs from the last render of the same name, so a player already holding it can carry on. */
class RenderedMix(val file: File, val durationMs: Long, val changed: Boolean)

/**
 * Turns an idea's layers into one stereo file: the mix you listen to and export, and the backing track that plays while you record
 * another layer. Renders are cached by what went into them, so pressing play again on an unchanged mix is instant.
 */
class MixManager(private val db: AppDatabase, private val files: AudioFiles, private val notation: NotationAudio) {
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
     * @param withSettings apply the idea's mix settings: reverb, level, bass and treble (off for a backing track, which should be plain).
     * @param name "mix" or "backing": the cache file for this idea
     * @param withNotation the sheet music or tab to play along with the layers, if any
     */
    suspend fun render(
        ideaId: String,
        takeIds: List<String>?,
        withSettings: Boolean,
        name: String,
        withNotation: NotationRequest? = null,
        onProgress: (Float) -> Unit = {},
    ): RenderedMix? =
        withContext(Dispatchers.IO) {
            val all = db.takes().listFor(ideaId)
            val chosen = (if (takeIds == null) all.filter { it.inMix } else all.filter { it.id in takeIds }).sortedBy { it.createdAt }
            val idea = db.ideas().get(ideaId)
            val written = withNotation?.let { r -> idea?.let { notation.render(it, r.kind, r.bpm) } }
            if (chosen.isEmpty() && written == null) return@withContext null
            val reverb = if (withSettings) idea?.reverb ?: 0 else 0
            val tone = if (withSettings && idea != null) MixTone(idea.mixMaster, idea.mixBass, idea.mixTreble) else MixTone()

            val sources = ArrayList<MixSource>()
            val keyParts = ArrayList<String>()
            for (t in chosen) {
                val wav = pcmWav(t) ?: continue
                sources.add(MixSource(wav, t.volume, t.pan, t.offsetMs, t.bass, t.treble, t.reverb))
                keyParts.add("${t.id}:${t.volume}:${t.pan}:${t.offsetMs}:${t.bass},${t.treble},${t.reverb}:${wav.length()}")
            }
            if (written != null && withNotation != null) {
                sources.add(MixSource(written, withNotation.volume, 0f, 0))
                keyParts.add("score:${written.name}:${withNotation.volume}")
            }
            if (sources.isEmpty()) return@withContext null

            val out = File(files.mixDir, "$name-$ideaId.wav")
            val key = keyParts.joinToString("|") + "|r$reverb|t${tone.masterPercent},${tone.bassDb},${tone.trebleDb}"
            if (out.isFile && lastKey[out.name] == key) {
                return@withContext Wav.info(out)?.let { RenderedMix(out, it.durationMs, changed = false) }
            }
            if (!Mixdown.render(sources, out, reverb, tone, onProgress)) return@withContext null
            lastKey[out.name] = key
            Wav.info(out)?.let { RenderedMix(out, it.durationMs, changed = true) }
        }

    /**
     * The whole arranged song: every clip of every layer that is not muted, placed where it was put, with the layer's and the clip's level,
     * the take's own pan, bass, treble and reverb, and the session's mix settings on top. Null when nothing is on the timeline.
     */
    suspend fun renderSong(ideaId: String, onProgress: (Float) -> Unit = {}): RenderedMix? = withContext(Dispatchers.IO) {
        val tracks = db.song().tracksNow(ideaId).associateBy { it.id }
        val clips = db.song().clipsNow(ideaId)
        val takes = db.takes().listFor(ideaId).associateBy { it.id }
        val idea = db.ideas().get(ideaId)
        val sources = ArrayList<MixSource>()
        val keyParts = ArrayList<String>()
        for (clip in clips) {
            val track = tracks[clip.trackId] ?: continue
            if (track.muted) continue
            val take = takes[clip.takeId] ?: continue
            val wav = pcmWav(take) ?: continue
            // the take's timing nudge keeps layers recorded over each other lined up; a start before zero cuts into the clip instead
            var start = clip.startMs + take.offsetMs
            var from = clip.srcStartMs
            if (start < 0) { from += -start; start = 0 }
            val level = track.volume * clip.volume * take.volume
            sources.add(MixSource(wav, level, take.pan, start.toInt(), take.bass, take.treble, take.reverb, from, clip.srcEndMs, edgeFadeMs = 8))
            keyParts.add("${clip.id}:${take.id}:$start:$from:${clip.srcEndMs}:$level:${take.pan}:${take.bass},${take.treble},${take.reverb}:${wav.length()}")
        }
        if (sources.isEmpty()) return@withContext null
        val reverb = idea?.reverb ?: 0
        val tone = if (idea != null) MixTone(idea.mixMaster, idea.mixBass, idea.mixTreble) else MixTone()
        val out = File(files.mixDir, "song-$ideaId.wav")
        val key = keyParts.joinToString("|") + "|r$reverb|t${tone.masterPercent},${tone.bassDb},${tone.trebleDb}"
        if (out.isFile && lastKey[out.name] == key) return@withContext Wav.info(out)?.let { RenderedMix(out, it.durationMs, changed = false) }
        if (!Mixdown.render(sources, out, reverb, tone, onProgress)) return@withContext null
        lastKey[out.name] = key
        Wav.info(out)?.let { RenderedMix(out, it.durationMs, changed = true) }
    }

    /**
     * The take on its own with its bass, treble and reverb, for playing it by itself. Null when it has none of them (play the file as it is).
     * Level, pan and timing belong to the mix and are left out, so the picture of the waveform still lines up.
     */
    suspend fun renderTakeFx(take: TakeEntity): RenderedMix? = withContext(Dispatchers.IO) {
        if (take.bass == 0 && take.treble == 0 && take.reverb == 0) return@withContext null
        val wav = pcmWav(take) ?: return@withContext null
        val out = File(files.mixDir, "takefx-${take.id}.wav")
        val key = "${take.bass},${take.treble},${take.reverb}:${wav.length()}"
        if (out.isFile && lastKey[out.name] == key) return@withContext Wav.info(out)?.let { RenderedMix(out, it.durationMs, changed = false) }
        // a mono layer is placed with a constant-power pan, which is 3 dB down in the middle; make that up so the take is as loud as it was
        val level = if ((Wav.info(wav)?.channels ?: 1) == 1) 1.4142f else 1f
        if (!Mixdown.render(listOf(MixSource(wav, level, 0f, 0, take.bass, take.treble, take.reverb)), out)) return@withContext null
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
