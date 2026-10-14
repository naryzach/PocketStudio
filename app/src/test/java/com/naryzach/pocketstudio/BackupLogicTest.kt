package com.naryzach.pocketstudio

import com.naryzach.pocketstudio.data.backup.IdeaDto
import com.naryzach.pocketstudio.data.backup.ManifestCodec
import com.naryzach.pocketstudio.data.backup.SyncPlanner
import com.naryzach.pocketstudio.data.backup.TakeDto
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupLogicTest {
    private fun take(file: String) = TakeDto(
        id = file, fileName = file, durationMs = 1000, sizeBytes = 10, sampleRate = 48000, channels = 1, createdAt = 1,
    )

    @Test
    fun onlyFilesTheDestinationLacksOrHoldsAtTheWrongSizeAreSent() {
        val takes = listOf(take("new.wav"), take("same.wav"), take("grew.wav"), take("lost.wav"))
        val local = mapOf("new.wav" to 100L, "same.wav" to 200L, "grew.wav" to 350L)
        val remote = mapOf("same.wav" to 200L, "grew.wav" to 300L) // grew.wav was only partly uploaded, or edited

        val plan = SyncPlanner.plan(takes, remote) { local[it] }

        assertEquals(listOf("new.wav", "grew.wav"), plan.toSend.map { it.fileName })
        assertEquals(1, plan.alreadyThere)
        assertEquals("a take whose audio is gone from the phone is reported, not uploaded", 1, plan.missingLocally)
    }

    @Test
    fun aSecondBackupWithNothingNewSendsNothing() {
        val takes = listOf(take("a.wav"), take("b.wav"))
        val sizes = mapOf("a.wav" to 5L, "b.wav" to 6L)
        val plan = SyncPlanner.plan(takes, sizes) { sizes[it] }
        assertTrue(plan.toSend.isEmpty())
        assertEquals(2, plan.alreadyThere)
    }

    @Test
    fun theSameFileListedTwiceIsOnlyCountedOnce() {
        val plan = SyncPlanner.plan(listOf(take("a.wav"), take("a.wav")), emptyMap()) { 5L }
        assertEquals(1, plan.toSend.size)
    }

    @Test
    fun theLibraryListSurvivesAWriteAndRead() {
        val idea = IdeaEntity("i1", "Chorus riff", "line one\nline two", "capo 2", 96, "Am", true, 1000, 2000, null)
        val take = TakeEntity("t1", "i1", "t1.wav", "Take 1", "good one", 12000, 1152000, 48000, 1, "AAEC", false, 1500)
        val marker = MarkerEntity("m1", "t1", 4200, "Verse")
        val manifest = ManifestCodec.build(listOf(idea), listOf(take), listOf(marker), mapOf("i1" to listOf("demo", "folk")), now = 9)

        val back = ManifestCodec.decode(ManifestCodec.encode(manifest))

        assertEquals(1, back.ideas.size)
        val i: IdeaDto = back.ideas.single()
        assertEquals("Chorus riff", i.title)
        assertEquals("line one\nline two", i.lyrics)
        assertEquals(96, i.bpm)
        assertEquals(listOf("demo", "folk"), i.tags)
        assertEquals("t1.wav", i.takes.single().fileName)
        assertEquals("AAEC", i.takes.single().peaks)
        assertEquals("Verse", i.takes.single().markers.single().label)
        assertEquals(4200L, i.takes.single().markers.single().positionMs)
    }

    @Test
    fun customChordsChosenChordsAndSheetMusicAreBackedUpAndComeBack() {
        val idea = IdeaEntity("i1", "Song", "", "", 0, "", false, 1, 2, null).copy(chordSet = "Am F C G", scoreJson = """{"fifths":2}""")
        val mine = com.naryzach.pocketstudio.data.db.CustomChordEntity("c1", "Am (my way)", "-1,0,2,2,1,0", 1, 50)
        val manifest = ManifestCodec.build(listOf(idea), emptyList(), emptyList(), emptyMap(), now = 9, customChords = listOf(mine))

        val back = ManifestCodec.decode(ManifestCodec.encode(manifest))

        assertEquals("Am F C G", back.ideas.single().chordSet)
        assertEquals("""{"fifths":2}""", back.ideas.single().score)
        val c = back.customChords.single()
        assertEquals("c1", c.id)
        assertEquals("Am (my way)", c.name)
        assertEquals("-1,0,2,2,1,0", c.frets)
    }

    @Test
    fun aBackupMadeBeforeChordsAndSheetMusicExistedStillOpens() {
        val json = """{"format":2,"exportedAt":1,"ideas":[{"id":"x","title":"T","createdAt":1,"updatedAt":2}]}"""
        val back = ManifestCodec.decode(json)
        assertEquals("", back.ideas.single().chordSet)
        assertEquals("", back.ideas.single().score)
        assertTrue(back.customChords.isEmpty())
    }

    @Test
    fun aLibraryListFromANewerVersionStillOpens() {
        // unknown fields are ignored and optional ones default, so an old app can read a newer backup
        val json = """{"format":7,"exportedAt":1,"somethingNew":true,"ideas":[{"id":"x","title":"T","createdAt":1,"updatedAt":2,"colour":"red"}]}"""
        val back = ManifestCodec.decode(json)
        assertEquals("T", back.ideas.single().title)
        assertEquals("", back.ideas.single().lyrics)
        assertTrue(back.ideas.single().takes.isEmpty())
    }
}
