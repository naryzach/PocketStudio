package com.naryzach.pocketstudio.music

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/**
 * An instrument's open strings as MIDI note numbers, in string order (low to high, except for instruments like the ukulele and banjo
 * where one string is higher than the next). An empty list is the chromatic tuner: no target, just the nearest note.
 */
data class Tuning(
    val id: String,
    val name: String,
    val group: String,
    val notes: List<Int>,
    val flats: Boolean = false,
    val custom: Boolean = false,
) {
    val isChromatic get() = notes.isEmpty()

    /** "E A D G B E" for a short summary on a button. */
    val summary get() = if (isChromatic) "any note" else notes.joinToString(" ") { Tunings.noteName(it, flats) }

    /** "E2 A2 D3 G3 B3 E4": the same with octaves, to tell apart tunings that share note names (a ukulele with and without a low G). */
    val detail get() = if (isChromatic) "any note" else notes.joinToString(" ") { Tunings.label(it, flats) }
}

/** A tuning the person made, as it is kept in the settings. */
@Serializable
data class CustomTuning(val id: String, val name: String, val notes: List<Int>, val flats: Boolean = false) {
    fun toTuning() = Tuning(id, name, Tunings.CUSTOM_GROUP, notes, flats, custom = true)
}

object Tunings {
    const val CUSTOM_GROUP = "Mine"
    const val DEFAULT_ID = "guitar-standard"
    const val LOWEST = 12   // C0
    const val HIGHEST = 96  // C7

    private val SHARP = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLAT = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    /** "E", "F#" (or "Gb" with [flats]). */
    fun noteName(midi: Int, flats: Boolean = false): String = (if (flats) FLAT else SHARP)[Math.floorMod(midi, 12)]

    /** "E2", "F#3": middle C (MIDI 60) is C4. */
    fun label(midi: Int, flats: Boolean = false): String = noteName(midi, flats) + (Math.floorDiv(midi, 12) - 1)

    /** The pitch of a MIDI note in Hz, with A4 (69) at 440. */
    fun frequency(midi: Int): Float = (440.0 * 2.0.pow((midi - 69) / 12.0)).toFloat()

    /** Reads "E2", "f#3", "Bb1" into a MIDI number; null when it isn't a note with an octave. */
    fun parseNote(text: String): Int? {
        val m = Regex("([A-Ga-g])([#b♯♭]?)(-?\\d)").matchEntire(text.trim()) ?: return null
        val base = when (m.groupValues[1].uppercase()) { "C" -> 0; "D" -> 2; "E" -> 4; "F" -> 5; "G" -> 7; "A" -> 9; else -> 11 }
        val shift = when (m.groupValues[2]) { "#", "♯" -> 1; "b", "♭" -> -1; else -> 0 }
        return (m.groupValues[3].toInt() + 1) * 12 + base + shift
    }

    private fun notes(text: String): List<Int> = text.split(' ').filter { it.isNotBlank() }.map { parseNote(it) ?: error("bad note $it") }

    private fun t(id: String, name: String, group: String, notes: String, flats: Boolean = false) = Tuning(id, name, group, notes(notes), flats)

    val CHROMATIC = Tuning("chromatic", "Chromatic (any note)", "Other", emptyList())

    val PRESETS: List<Tuning> = listOf(
        t("guitar-standard", "Standard", "Guitar", "E2 A2 D3 G3 B3 E4"),
        t("guitar-drop-d", "Drop D", "Guitar", "D2 A2 D3 G3 B3 E4"),
        t("guitar-double-drop-d", "Double drop D", "Guitar", "D2 A2 D3 G3 B3 D4"),
        t("guitar-half-down", "Half step down (E♭)", "Guitar", "D#2 G#2 C#3 F#3 A#3 D#4", flats = true),
        t("guitar-full-down", "Whole step down (D)", "Guitar", "D2 G2 C3 F3 A3 D4"),
        t("guitar-c", "Two steps down (C)", "Guitar", "C2 F2 A#2 D#3 G3 C4", flats = true),
        t("guitar-dadgad", "DADGAD", "Guitar", "D2 A2 D3 G3 A3 D4"),
        t("guitar-open-g", "Open G", "Guitar", "D2 G2 D3 G3 B3 D4"),
        t("guitar-open-d", "Open D", "Guitar", "D2 A2 D3 F#3 A3 D4"),
        t("guitar-open-e", "Open E", "Guitar", "E2 B2 E3 G#3 B3 E4"),
        t("guitar-open-a", "Open A", "Guitar", "E2 A2 E3 A3 C#4 E4"),
        t("guitar-open-c", "Open C", "Guitar", "C2 G2 C3 G3 C4 E4"),
        t("guitar-baritone", "Baritone (B)", "Guitar", "B1 F#2 B2 E3 G#3 C#4"),
        t("guitar-7", "7-string", "Guitar", "B1 E2 A2 D3 G3 B3 E4"),
        t("bass-4", "4-string", "Bass", "E1 A1 D2 G2"),
        t("bass-5", "5-string", "Bass", "B0 E1 A1 D2 G2"),
        t("bass-6", "6-string", "Bass", "B0 E1 A1 D2 G2 C3"),
        t("bass-drop-d", "Drop D", "Bass", "D1 A1 D2 G2"),
        t("uke-standard", "Soprano / concert (GCEA)", "Ukulele", "G4 C4 E4 A4"),
        t("uke-low-g", "Low G", "Ukulele", "G3 C4 E4 A4"),
        t("uke-baritone", "Baritone (DGBE)", "Ukulele", "D3 G3 B3 E4"),
        t("violin", "Violin", "Other", "G3 D4 A4 E5"),
        t("viola", "Viola", "Other", "C3 G3 D4 A4"),
        t("cello", "Cello", "Other", "C2 G2 D3 A3"),
        t("mandolin", "Mandolin", "Other", "G3 D4 A4 E5"),
        t("banjo", "Banjo (open G)", "Other", "G4 D3 G3 B3 D4"),
        CHROMATIC,
    )

    val GROUPS = listOf("Guitar", "Bass", "Ukulele", "Other")

    /** The tuning with [id], looking at the person's own first. Falls back to standard guitar tuning. */
    fun find(id: String, custom: List<CustomTuning>): Tuning =
        custom.firstOrNull { it.id == id }?.toTuning() ?: PRESETS.firstOrNull { it.id == id } ?: PRESETS.first()

    /** The index of the string whose pitch is closest to [hz] (compared as musical distance, not raw Hz). */
    fun nearestString(tuning: Tuning, hz: Float): Int {
        require(!tuning.isChromatic) { "the chromatic tuner has no strings" }
        return tuning.notes.indices.minBy { abs(ln(hz / frequency(tuning.notes[it]))) }
    }

    /** How far [hz] is from the pitch of [midi], in cents: positive is sharp. */
    fun cents(hz: Float, midi: Int): Float = (1200.0 * ln(hz / frequency(midi).toDouble()) / ln(2.0)).toFloat()

    /** A name for a tuning made of [notes] that has none yet, e.g. "D A D G B E". */
    fun describe(notes: List<Int>, flats: Boolean): String = notes.joinToString(" ") { noteName(it, flats) }
}

/** Decides when a string counts as tuned: it has to stay in tune for [needed] readings in a row, not just pass through on its way. */
class TuneStreak(private val needed: Int = 4) {
    private var index = -1
    private var count = 0

    /** @return true once string [index] has been in tune for long enough (and on every reading after that while it stays so). */
    fun hear(index: Int?, inTune: Boolean): Boolean {
        if (index == null || !inTune) { this.index = -1; count = 0; return false }
        if (index == this.index) count++ else { this.index = index; count = 1 }
        return count >= needed
    }
}
