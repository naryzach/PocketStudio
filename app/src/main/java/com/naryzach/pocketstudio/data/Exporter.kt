package com.naryzach.pocketstudio.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.audio.M4aEncoder
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.music.TabCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** A file ready to be handed to the share sheet or saved somewhere. */
class Exported(val file: File, val mime: String, val displayName: String)

class Exporter(private val context: Context, private val files: AudioFiles) {

    /**
     * The take as a file with a human name ("Chorus idea - Take 2.wav"). [asM4a] squeezes a WAV to AAC first (about a tenth of
     * the size); anything that isn't a WAV is already compressed and goes out unchanged.
     */
    suspend fun exportTake(take: TakeEntity, ideaTitle: String, asM4a: Boolean, onProgress: (Float) -> Unit = {}): Result<Exported> {
        val source = files.file(take.fileName)
        if (!source.isFile) return Result.failure(IllegalStateException("The audio file for this take is missing from the phone."))
        return exportAudio(source, AudioFiles.safeName("$ideaTitle - ${take.label}"), asM4a, onProgress)
    }

    /** Any audio file as [baseName].wav/.m4a (or its own extension when it isn't a WAV): the one place a copy for sharing is made. */
    suspend fun exportAudio(source: File, baseName: String, asM4a: Boolean, onProgress: (Float) -> Unit = {}): Result<Exported> =
        withContext(Dispatchers.IO) {
            val base = AudioFiles.safeName(baseName)
            val ext = source.extension.ifEmpty { "wav" }
            if (asM4a && ext.equals("wav", true)) {
                val out = files.newExportFile("$base.m4a")
                if (!M4aEncoder.encode(source, out, onProgress)) return@withContext Result.failure(IllegalStateException("Couldn't convert the recording to M4A."))
                Result.success(Exported(out, "audio/mp4", out.name))
            } else {
                val out = files.newExportFile("$base.$ext")
                source.copyTo(out, overwrite = true)
                Result.success(Exported(out, AudioFiles.mimeFor(out.name), out.name))
            }
        }

    /** One zip with every take plus the lyrics and notes as plain text: a complete hand-off of an idea. */
    suspend fun exportIdea(idea: IdeaEntity, takes: List<TakeEntity>): Result<Exported> = withContext(Dispatchers.IO) {
        try {
            val out = files.newExportFile(AudioFiles.safeName(idea.title) + ".zip")
            ZipOutputStream(out.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("lyrics.txt")); zip.write(idea.lyrics.toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("notes.txt")); zip.write(notesText(idea).toByteArray()); zip.closeEntry()
                TabCodec.decode(idea.tabJson)?.takeIf { !it.isEmpty }?.let { tab ->
                    zip.putNextEntry(ZipEntry("tab.txt")); zip.write(tab.toAscii().toByteArray()); zip.closeEntry()
                }
                val used = HashSet<String>()
                for (t in takes.sortedBy { it.createdAt }) {
                    val source = files.file(t.fileName)
                    if (!source.isFile) continue
                    val stem = AudioFiles.safeName(t.label)
                    val ext = source.extension.ifEmpty { "wav" }
                    var name = "$stem.$ext"
                    var n = 2
                    while (!used.add(name)) { name = "$stem ($n).$ext"; n++ }
                    zip.putNextEntry(ZipEntry("takes/$name"))
                    source.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            Result.success(Exported(out, "application/zip", out.name))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun notesText(idea: IdeaEntity) = buildString {
        appendLine(idea.title)
        if (idea.bpm > 0) appendLine("Tempo: ${idea.bpm} BPM")
        if (idea.musicalKey.isNotBlank()) appendLine("Key: ${idea.musicalKey}")
        if (idea.notes.isNotBlank()) { appendLine(); append(idea.notes) }
    }

    /** The share sheet for [exported]. */
    fun shareIntent(exported: Exported): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", exported.file)
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(exported.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            "Share ${exported.displayName}",
        )
    }

    /** Copies [exported] to a place the person chose with the system "save as" picker. */
    suspend fun saveTo(exported: Exported, destination: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val out = context.contentResolver.openOutputStream(destination, "w") ?: return@withContext Result.failure(IllegalStateException("Couldn't write there."))
            out.use { sink -> exported.file.inputStream().use { it.copyTo(sink) } }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
