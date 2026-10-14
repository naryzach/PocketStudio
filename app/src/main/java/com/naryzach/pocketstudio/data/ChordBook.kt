package com.naryzach.pocketstudio.data

import com.naryzach.pocketstudio.data.db.ChordDao
import com.naryzach.pocketstudio.data.db.CustomChordEntity
import com.naryzach.pocketstudio.music.ChordShape
import com.naryzach.pocketstudio.music.ChordShapes
import com.naryzach.pocketstudio.music.ChordVoicings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.util.UUID

/** One way to finger a chord. [customId] is set when the person made or changed it, and tells the screen it can be edited or deleted. */
class Voicing(val shape: ChordShape, val customId: String?, val name: String)

/** The built-in fingerings plus the person's own, so every screen that shows a chord shows the same diagram. */
class ChordBook(private val dao: ChordDao, scope: CoroutineScope, private val onChanged: () -> Unit) {
    val custom: StateFlow<List<CustomChordEntity>> = dao.observeAll().stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The person's own fingerings of [chord] first, then the generated ones (open position, then up the neck). */
    fun voicings(chord: String): List<Voicing> {
        val key = ChordShapes.canonicalName(chord)
        val mine = custom.value.filter { key != null && ChordShapes.canonicalName(it.name) == key }.mapNotNull { e ->
            ChordShape.fromText(e.frets)?.let { Voicing(ChordShape(it.frets, e.baseFret.coerceIn(1, 15)), e.id, e.name) }
        }
        val built = ChordVoicings.of(chord).filterNot { s -> mine.any { it.shape == s } }.map { Voicing(it, null, chord) }
        return mine + built
    }

    /** The diagram to show for [chord]: the person's own if there is one. */
    fun best(chord: String): ChordShape? = voicings(chord).firstOrNull()?.shape

    /** Saves a fingering under [name]; passing [replaceId] changes an existing custom chord instead of adding another. */
    suspend fun save(name: String, shape: ChordShape, replaceId: String? = null): String {
        val id = replaceId ?: UUID.randomUUID().toString()
        dao.insert(CustomChordEntity(id, name.trim(), shape.toText(), shape.baseFret, System.currentTimeMillis()))
        onChanged()
        return id
    }

    suspend fun delete(id: String) { dao.delete(id); onChanged() }
}
