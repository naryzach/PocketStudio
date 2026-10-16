package com.naryzach.pocketstudio.data.backup

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.naryzach.pocketstudio.PocketApp
import com.naryzach.pocketstudio.R
import com.naryzach.pocketstudio.audio.AudioFiles
import com.naryzach.pocketstudio.data.db.AppDatabase
import com.naryzach.pocketstudio.data.db.CustomChordEntity
import com.naryzach.pocketstudio.data.db.IdeaEntity
import com.naryzach.pocketstudio.data.db.IdeaTagEntity
import com.naryzach.pocketstudio.data.db.MarkerEntity
import com.naryzach.pocketstudio.data.db.SongClipEntity
import com.naryzach.pocketstudio.data.db.SongTrackEntity
import com.naryzach.pocketstudio.data.db.TakeEntity
import com.naryzach.pocketstudio.data.settings.AppSettings
import com.naryzach.pocketstudio.data.settings.AutoBackup
import com.naryzach.pocketstudio.data.settings.SecretStore
import com.naryzach.pocketstudio.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** The two places a library can be copied to. Both can be on at once: a copy on the NAS at home and a copy in the cloud. */
enum class SyncTarget(val label: String) {
    FOLDER("Cloud folder"),
    WEBDAV("NAS (WebDAV)"),
}

sealed interface TargetResult {
    data class Success(val uploadedFiles: Int, val uploadedBytes: Long, val alreadyThere: Int, val missingLocally: Int, val ideas: Int) : TargetResult
    data class Failure(val message: String) : TargetResult

    /** A scheduled run found nothing new since this destination's last good backup. */
    data object Unchanged : TargetResult
}

data class SyncProgress(val target: SyncTarget?, val message: String, val done: Int = 0, val total: Int = 0)

class RestoreReport(val ideasAdded: Int, val takesAdded: Int, val audioDownloaded: Int, val audioFailed: Int, val message: String? = null)

class SyncPlan(val toSend: List<TakeDto>, val alreadyThere: Int, val missingLocally: Int)

/** Decides which audio files a backup has to send: only those the destination doesn't already hold at the same size. */
object SyncPlanner {
    /**
     * @param remote file name -> size on the destination
     * @param localSize size of the file on this phone, or null when it isn't there (a take whose audio was lost)
     */
    fun plan(takes: List<TakeDto>, remote: Map<String, Long>, localSize: (String) -> Long?): SyncPlan {
        val toSend = ArrayList<TakeDto>()
        var already = 0
        var missing = 0
        for (t in takes.distinctBy { it.fileName }) {
            val size = localSize(t.fileName)
            when {
                size == null -> missing++
                remote[t.fileName] == size -> already++
                else -> toSend.add(t)
            }
        }
        return SyncPlan(toSend, already, missing)
    }
}

class SyncManager(
    context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val files: AudioFiles,
) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val state = appContext.getSharedPreferences("sync_state", Context.MODE_PRIVATE)

    private val _progress = MutableStateFlow<SyncProgress?>(null)
    /** What a backup or restore is doing right now; null when idle. */
    val progress: StateFlow<SyncProgress?> = _progress.asStateFlow()

    private val _lastRun = MutableStateFlow<Map<SyncTarget, TargetResult>>(emptyMap())
    val lastRun: StateFlow<Map<SyncTarget, TargetResult>> = _lastRun.asStateFlow()

    fun destinationFor(target: SyncTarget, cfg: AppSettings, passwordOverride: String? = null): SyncDestination? = when (target) {
        SyncTarget.FOLDER -> if (cfg.folder.uri.isBlank()) null else FolderDestination(appContext, Uri.parse(cfg.folder.uri), cfg.folder.label)
        SyncTarget.WEBDAV ->
            if (cfg.webDav.url.isBlank()) null
            else WebDavDestination(
                cfg.webDav.url, cfg.webDav.user, passwordOverride ?: secrets.get(SecretStore.WEBDAV_PASSWORD).orEmpty(),
                cfg.webDav.folder, cfg.webDav.trustedCertSha256,
            )
    }

    private fun activeTargets(cfg: AppSettings): List<SyncTarget> = buildList {
        if (cfg.folder.isActive) add(SyncTarget.FOLDER)
        if (cfg.webDav.isActive) add(SyncTarget.WEBDAV)
    }

    // ---- backing up ------------------------------------------------------------------------------------------

    private fun tick() = state.getLong("tick", 0L)
    private fun fingerprintKey(t: SyncTarget) = "done_tick_${t.name}"

    /**
     * Copies the library to every destination that is switched on: first any audio file the destination doesn't already hold
     * with the same size, then a fresh manifest last, so a manifest never describes audio that isn't there. Never throws.
     */
    suspend fun backup(onlyIfChanged: Boolean = false, only: Set<SyncTarget>? = null): Map<SyncTarget, TargetResult> = mutex.withLock {
        val cfg = settings.current
        val targets = activeTargets(cfg).filter { only == null || it in only }
        val results = LinkedHashMap<SyncTarget, TargetResult>()
        if (targets.isEmpty()) return@withLock results
        try {
            val currentTick = tick()
            val manifestFile = File.createTempFile("library", ".json", appContext.cacheDir)
            try {
                val manifest = snapshot()
                manifestFile.writeText(ManifestCodec.encode(manifest))
                val takes = manifest.ideas.flatMap { it.takes }
                for (t in targets) {
                    val last = if (t == SyncTarget.FOLDER) cfg.folder.lastOk to cfg.folder.lastAt else cfg.webDav.lastOk to cfg.webDav.lastAt
                    if (onlyIfChanged && last.first && last.second > 0 && state.getLong(fingerprintKey(t), -1) == currentTick) {
                        results[t] = TargetResult.Unchanged
                        continue
                    }
                    results[t] = try {
                        val dest = destinationFor(t, cfg) ?: throw BackupException("This destination isn't set up.")
                        backupTo(t, dest, takes, manifestFile, manifest.ideas.size).also {
                            state.edit().putLong(fingerprintKey(t), currentTick).apply()
                        }
                    } catch (e: BackupException) {
                        TargetResult.Failure(e.message ?: "Backup failed")
                    } catch (e: Exception) {
                        TargetResult.Failure("Backup failed: ${e.message ?: e.javaClass.simpleName}")
                    }
                }
            } finally {
                manifestFile.delete()
            }
        } finally {
            _progress.value = null
        }
        record(results)
        _lastRun.value = results
        results
    }

    private suspend fun backupTo(target: SyncTarget, dest: SyncDestination, takes: List<TakeDto>, manifestFile: File, ideaCount: Int): TargetResult {
        _progress.value = SyncProgress(target, "Checking ${dest.description}...")
        val remote = dest.list(AUDIO_DIR).associate { it.name to it.size }
        val plan = SyncPlanner.plan(takes, remote) { name -> files.file(name).takeIf { it.isFile }?.length() }
        val toSend = plan.toSend
        val already = plan.alreadyThere
        val missing = plan.missingLocally
        var bytes = 0L
        toSend.forEachIndexed { index, t ->
            val local = files.file(t.fileName)
            _progress.value = SyncProgress(target, "Uploading ${index + 1} of ${toSend.size}: ${t.label.ifBlank { t.fileName }}", index, toSend.size)
            dest.upload(AUDIO_DIR, t.fileName, local, AudioFiles.mimeFor(t.fileName))
            bytes += local.length()
        }
        if (toSend.isNotEmpty()) {
            // trust, but verify: the destination must now list every file at the size we sent
            val after = dest.list(AUDIO_DIR).associate { it.name to it.size }
            // a destination that can't report sizes says 0: only a real, different size counts as a bad copy
            val bad = toSend.count { t ->
                val remoteSize = after[t.fileName]
                remoteSize == null || (remoteSize > 0 && remoteSize != files.file(t.fileName).length())
            }
            if (bad > 0) throw BackupException("$bad file${if (bad == 1) "" else "s"} didn't arrive complete. Run the backup again.")
        }
        _progress.value = SyncProgress(target, "Saving the library list...", toSend.size, toSend.size)
        val name = "library-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".json"
        dest.upload(LIBRARY_DIR, name, manifestFile, "application/json")
        val old = dest.list(LIBRARY_DIR).filter { it.name.startsWith("library-") && it.name.endsWith(".json") }.sortedByDescending { it.name }
        old.drop(KEEP_MANIFESTS).filter { it.name != name }.forEach { runCatching { dest.delete(LIBRARY_DIR, it.name) } }
        return TargetResult.Success(toSend.size, bytes, already, missing, ideaCount)
    }

    /** Reads the whole library out of the database in one consistent view. */
    private suspend fun snapshot(): LibraryManifest = db.withTransaction {
        ManifestCodec.build(
            ideas = db.ideas().all(),
            takes = db.takes().all(),
            markers = db.markers().all(),
            tags = db.tags().all().groupBy({ it.ideaId }, { it.tag }),
            now = System.currentTimeMillis(),
            customChords = db.chords().all(),
            songTracks = db.song().allTracks(),
            songClips = db.song().allClips(),
        )
    }

    private fun record(results: Map<SyncTarget, TargetResult>) {
        val now = System.currentTimeMillis()
        settings.update { s ->
            var out = s
            for ((t, r) in results) {
                val (ok, msg) = when (r) {
                    is TargetResult.Success -> true to summarize(r)
                    is TargetResult.Failure -> false to r.message
                    TargetResult.Unchanged -> continue
                }
                out = when (t) {
                    SyncTarget.FOLDER -> out.copy(folder = out.folder.copy(lastAt = now, lastOk = ok, lastMessage = msg))
                    SyncTarget.WEBDAV -> out.copy(webDav = out.webDav.copy(lastAt = now, lastOk = ok, lastMessage = msg))
                }
            }
            out
        }
    }

    fun summarize(r: TargetResult.Success): String {
        val sent = if (r.uploadedFiles == 0) "Nothing new to send" else "Sent ${r.uploadedFiles} recording${if (r.uploadedFiles == 1) "" else "s"} (${formatSize(r.uploadedBytes)})"
        val missing = if (r.missingLocally > 0) ", ${r.missingLocally} missing on this phone" else ""
        return "$sent$missing. ${r.ideas} idea${if (r.ideas == 1) "" else "s"} in the library list."
    }

    // ---- restoring ---------------------------------------------------------------------------------------------

    suspend fun listLibraries(target: SyncTarget): List<RemoteFile> {
        val dest = destinationFor(target, settings.current) ?: throw BackupException("That destination isn't set up.")
        return dest.list(LIBRARY_DIR).filter { it.name.startsWith("library-") && it.name.endsWith(".json") }.sortedByDescending { it.name }
    }

    /**
     * Brings back anything from [library] that this phone doesn't have: ideas, takes, lyrics and the audio itself.
     * Never overwrites or removes anything already here.
     */
    suspend fun restore(target: SyncTarget, library: RemoteFile): RestoreReport = mutex.withLock {
        try {
            val dest = destinationFor(target, settings.current) ?: throw BackupException("That destination isn't set up.")
            _progress.value = SyncProgress(target, "Reading the library list...")
            val temp = File.createTempFile("library-restore", ".json", appContext.cacheDir)
            val manifest = try {
                dest.download(LIBRARY_DIR, library.name, temp)
                ManifestCodec.decode(temp.readText())
            } catch (e: BackupException) {
                throw e
            } catch (e: Exception) {
                throw BackupException("That library file couldn't be read: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                temp.delete()
            }

            var ideasAdded = 0
            var takesAdded = 0
            db.withTransaction {
                val haveIdeas = db.ideas().all().map { it.id }.toHashSet()
                val haveTakes = db.takes().all().map { it.id }.toHashSet()
                val haveChords = db.chords().all().map { it.id }.toHashSet()
                for (c in manifest.customChords) {
                    if (c.id !in haveChords) db.chords().insert(CustomChordEntity(c.id, c.name, c.frets, c.baseFret, c.createdAt))
                }
                for (i in manifest.ideas) {
                    if (i.id !in haveIdeas) {
                        db.ideas().insert(
                            IdeaEntity(
                                i.id, i.title, i.lyrics, i.notes, i.bpm, i.musicalKey, i.favorite, i.createdAt, i.updatedAt, i.deletedAt,
                                capo = i.capo, tabJson = i.tab, reverb = i.reverb, chordSet = i.chordSet, scoreJson = i.score,
                                mixMaster = i.mixMaster, mixBass = i.mixBass, mixTreble = i.mixTreble,
                            )
                        )
                        i.tags.forEach { db.tags().insert(IdeaTagEntity(i.id, it)) }
                        ideasAdded++
                    }
                    for (t in i.takes) {
                        if (t.id in haveTakes) continue
                        db.takes().insert(
                            TakeEntity(
                                t.id, i.id, t.fileName, t.label, t.note, t.durationMs, t.sizeBytes, t.sampleRate, t.channels, t.peaks, t.clipped, t.createdAt,
                                volume = t.volume, pan = t.pan, inMix = t.inMix, offsetMs = t.offsetMs,
                                bass = t.bass, treble = t.treble, reverb = t.reverb, notesJson = t.notes, noteSound = t.noteSound,
                            )
                        )
                        t.markers.forEach { db.markers().insert(MarkerEntity(it.id, t.id, it.positionMs, it.label)) }
                        takesAdded++
                    }
                    // the song builder's layers and clips: only the ones that are missing (a clip needs its take to be here)
                    val haveTracks = db.song().tracksNow(i.id).map { it.id }.toHashSet()
                    for (st in i.songTracks) {
                        if (st.id !in haveTracks) db.song().insertTrack(SongTrackEntity(st.id, i.id, st.name, st.colorIndex, st.volume, st.muted, st.sortOrder))
                    }
                    val haveClips = db.song().clipsNow(i.id).map { it.id }.toHashSet()
                    val haveTakeIds = db.takes().listFor(i.id).map { it.id }.toHashSet()
                    for (sc in i.songClips) {
                        if (sc.id !in haveClips && sc.takeId in haveTakeIds && (sc.trackId in haveTracks || i.songTracks.any { it.id == sc.trackId })) {
                            db.song().insertClip(SongClipEntity(sc.id, i.id, sc.trackId, sc.takeId, sc.startMs, sc.srcStartMs, sc.srcEndMs, sc.volume))
                        }
                    }
                }
            }

            val need = manifest.ideas.flatMap { it.takes }.filter { !files.file(it.fileName).isFile }
            var got = 0
            var failed = 0
            need.forEachIndexed { index, t ->
                _progress.value = SyncProgress(target, "Downloading ${index + 1} of ${need.size}: ${t.label.ifBlank { t.fileName }}", index, need.size)
                val part = File(files.dir, t.fileName + ".part")
                try {
                    dest.download(AUDIO_DIR, t.fileName, part)
                    if (t.sizeBytes > 0 && part.length() != t.sizeBytes) throw BackupException("${t.fileName} arrived at the wrong size.")
                    if (!part.renameTo(files.file(t.fileName))) throw BackupException("Couldn't save ${t.fileName}.")
                    got++
                } catch (e: Exception) {
                    part.delete()
                    failed++
                }
            }
            RestoreReport(ideasAdded, takesAdded, got, failed)
        } catch (e: BackupException) {
            RestoreReport(0, 0, 0, 0, message = e.message)
        } catch (e: Exception) {
            RestoreReport(0, 0, 0, 0, message = "Restore failed: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            _progress.value = null
        }
    }

    // ---- scheduling --------------------------------------------------------------------------------------------

    private fun constraints(cfg: AppSettings) = Constraints.Builder()
        .setRequiredNetworkType(if (cfg.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    /** (Re)applies the automatic schedule for the given settings. */
    fun applySchedule(cfg: AppSettings = settings.current) {
        val wm = WorkManager.getInstance(appContext)
        if (!cfg.anyBackupActive || cfg.autoBackup != AutoBackup.DAILY) wm.cancelUniqueWork(PERIODIC_WORK)
        if (!cfg.anyBackupActive || cfg.autoBackup != AutoBackup.AFTER_RECORDING) wm.cancelUniqueWork(AFTER_CHANGE_WORK)
        if (cfg.anyBackupActive && cfg.autoBackup == AutoBackup.DAILY) {
            val request = PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints(cfg))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .build()
            wm.enqueueUniquePeriodicWork(PERIODIC_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }

    /** Called whenever the library changes. With "soon after I record or edit" selected, queues one backup a few minutes out. */
    fun onDataChanged() {
        state.edit().putLong("tick", tick() + 1).apply()
        val cfg = settings.current
        if (!cfg.anyBackupActive || cfg.autoBackup != AutoBackup.AFTER_RECORDING) return
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInitialDelay(3, TimeUnit.MINUTES)
            .setConstraints(constraints(cfg))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        // KEEP: edits made while one is waiting ride along with it, so typing doesn't queue a backup per keystroke
        WorkManager.getInstance(appContext).enqueueUniqueWork(AFTER_CHANGE_WORK, ExistingWorkPolicy.KEEP, request)
    }

    /**
     * "Back up now": hands the job to WorkManager, so it carries on if the person leaves the app, and shows a notification
     * while it runs (a few gigabytes of recordings can take a while).
     */
    fun backupNow(only: SyncTarget? = null) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(Data.Builder().putBoolean(SyncWorker.KEY_MANUAL, true).apply { only?.let { putString(SyncWorker.KEY_ONLY, it.name) } }.build())
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(MANUAL_WORK, ExistingWorkPolicy.KEEP, request)
    }

    companion object {
        const val AUDIO_DIR = "audio"
        const val LIBRARY_DIR = "library"
        const val KEEP_MANIFESTS = 15
        const val PERIODIC_WORK = "pocketstudio-auto-backup"
        const val AFTER_CHANGE_WORK = "pocketstudio-backup-after-change"
        const val MANUAL_WORK = "pocketstudio-backup-now"

        fun formatSize(bytes: Long): String = when {
            bytes >= 1_073_741_824 -> "%.1f GB".format(bytes / 1_073_741_824.0)
            bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
            bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
            else -> "$bytes B"
        }
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo("Backing up your recordings")

    @SuppressLint("InlinedApi")
    private fun foregroundInfo(text: String): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Backup", NotificationManager.IMPORTANCE_LOW))
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_mic)
            .setContentTitle("Pocket Studio backup")
            .setContentText(text)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    override suspend fun doWork(): Result {
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        // Long uploads need to run as a foreground service or the system stops them after about ten minutes.
        // Starting one from the background is sometimes refused; the work still runs, just with the shorter limit.
        runCatching { setForeground(foregroundInfo("Backing up your recordings")) }
        val container = (applicationContext as PocketApp).container
        val only = inputData.getString(KEY_ONLY)?.let { name -> SyncTarget.entries.firstOrNull { it.name == name } }?.let { setOf(it) }
        val results = container.sync.backup(onlyIfChanged = !manual, only = only)
        val failed = results.values.any { it is TargetResult.Failure }
        return if (failed && !manual && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        const val KEY_MANUAL = "manual"
        const val KEY_ONLY = "only"
        private const val CHANNEL = "backup"
        private const val NOTIFICATION_ID = 42
    }
}
