package com.naryzach.pocketstudio.data

import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.music.ChordVoicing
import com.naryzach.pocketstudio.music.Chords
import com.naryzach.pocketstudio.music.MusicKey
import com.naryzach.pocketstudio.music.Theory

/** A set of chords the loops and the chord pads can follow, with where it came from ("From the lyrics", "Pop in C"). */
class ChordOption(val label: String, val chords: List<String>, val fromSong: Boolean = false)

object ChordSources {
    /** The chord sets a session offers (at most [most] chords from its lyrics): the chords in its lyrics, the set chosen for it, and every progression of its key (and mode). */
    fun options(i: IdeaEntity, key: MusicKey, most: Int = 8): List<ChordOption> = buildList {
        val fromLyrics = Chords.chordsIn(i.lyrics).filter { ChordVoicing.parts(it) != null }.take(most)
        if (fromLyrics.isNotEmpty()) add(ChordOption("From the lyrics", fromLyrics, fromSong = true))
        val chosen = i.chordSet.split(' ').filter { it.isNotBlank() && ChordVoicing.parts(it) != null }
        if (chosen.isNotEmpty() && chosen != fromLyrics) add(ChordOption("Chosen for this session", chosen, fromSong = true))
        Theory.PROGRESSIONS.filter { it.minor == key.minor }.forEach { p -> add(ChordOption("${p.name} in ${key.name}", Theory.resolveAll(key, p.steps))) }
    }

    /** The chords typed in: split on spaces, commas and bars; anything that is not a chord is left out. */
    fun parseTyped(text: String): List<String> = text.split(Regex("[\\s,|]+")).filter { it.isNotBlank() && ChordVoicing.parts(it) != null }
}
