package com.naryzach.pocketstudio.audio

import android.content.Context
import java.io.File

/** Where recordings live on the phone: the app's private files folder, so nothing else touches them. */
class AudioFiles(context: Context) {
    private val appContext = context.applicationContext

    val dir: File = File(appContext.filesDir, "audio").apply { mkdirs() }

    /** Scratch space for exports handed to the share sheet; cleared whenever the app starts. */
    val exportDir: File = File(appContext.cacheDir, "exports").apply { mkdirs() }

    /** Rendered mixes and backing tracks: cheap to rebuild, so they live in the cache. */
    val mixDir: File = File(appContext.cacheDir, "mix").apply { mkdirs() }

    /** Imported MP3/M4A files turned into WAV once, so they can be mixed. */
    val decodedDir: File = File(appContext.cacheDir, "decoded").apply { mkdirs() }

    fun file(fileName: String) = File(dir, fileName)

    fun newExportFile(name: String): File = File(exportDir, safeName(name)).also { it.parentFile?.mkdirs() }

    fun clearExports() {
        exportDir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
    }

    companion object {
        /** A string that is safe as a file name on every file system a backup might land on. */
        fun safeName(name: String): String {
            val cleaned = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trim('.')
            return cleaned.ifEmpty { "recording" }.take(80)
        }

        fun mimeFor(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
            "wav" -> "audio/x-wav"
            "m4a", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "ogg", "opus" -> "audio/ogg"
            "json" -> "application/json"
            "zip" -> "application/zip"
            else -> "application/octet-stream"
        }
    }
}

/** A growable list of ints without boxing: the waveform of a long recording is tens of thousands of values. */
class IntList(initial: Int = 1024) {
    private var data = IntArray(initial)
    var size = 0
        private set

    fun add(v: Int) {
        if (size == data.size) data = data.copyOf(data.size * 2)
        data[size++] = v
    }

    fun toArray(): IntArray = data.copyOf(size)
    fun raw(): IntArray = data
}
