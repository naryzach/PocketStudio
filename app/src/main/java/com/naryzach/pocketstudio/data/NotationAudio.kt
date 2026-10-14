package com.naryzach.pocketstudio.data

import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.audio.KeySound
import com.naryzach.pocketstudio.audio.Synth
import com.naryzach.pocketstudio.audio.WavWriter
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.music.NotationPlayback
import com.naryzach.pocketstudio.music.ScoreCodec
import com.naryzach.pocketstudio.music.TabCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Which written music to hear. */
enum class NotationKind { OFF, SCORE, TAB }

/** The sheet music or guitar tab of a session turned into sound, for playing on its own or along with the recordings. */
class NotationAudio(private val files: AudioFiles, private val keySound: () -> KeySound = { KeySound.GRAND }) {
    private companion object {
        /** Goes up whenever the instrument or its levels change. */
        const val RENDER_VERSION = 3
    }

    /**
     * A mono WAV of [kind] for [idea] at [bpm] quarter notes a minute, made once for each version of the music and tempo and kept in the cache.
     * Null when there is nothing written down to play.
     */
    suspend fun render(idea: IdeaEntity, kind: NotationKind, bpm: Int): File? = withContext(Dispatchers.Default) {
        val source: String
        val sound = keySound()
        val events = when (kind) {
            NotationKind.OFF -> return@withContext null
            NotationKind.SCORE -> {
                val score = ScoreCodec.decode(idea.scoreJson)?.takeIf { !it.isEmpty } ?: return@withContext null
                source = idea.scoreJson
                NotationPlayback.score(score, bpm)
            }
            NotationKind.TAB -> {
                val tab = TabCodec.decode(idea.tabJson)?.takeIf { !it.isEmpty } ?: return@withContext null
                source = idea.tabJson
                NotationPlayback.tab(tab, bpm)
            }
        }
        if (events.isEmpty()) return@withContext null
        val prefix = "notation-${idea.id}-${kind.name.lowercase()}-"
        // RENDER_VERSION goes into the name, so sound made by an older version of the instrument is never reused
        val out = File(files.mixDir, prefix + Integer.toHexString((RENDER_VERSION.toString() + "|" + source + "|" + bpm + "|" + (if (kind == NotationKind.SCORE) sound.name else "")).hashCode()) + ".wav")
        if (!out.isFile) {
            files.mixDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() } // older versions of the same music
            val pcm = Synth.render(events, Synth.RATE, liftTo = 0.55f, sound = sound)
            WavWriter(out, Synth.RATE, 1).use { it.write(pcm, pcm.size) }
        }
        out
    }
}
