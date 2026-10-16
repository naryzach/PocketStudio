package com.naryzach.pocketstudio.audio

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.naryzach.pocketstudio.MainActivity
import com.naryzach.pocketstudio.PocketApp
import com.naryzach.pocketstudio.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the app alive (and the microphone allowed) while recording with the screen off or another app in front, and shows the recording in a
 * notification with a running clock and buttons: Pause / Resume (when the recording can be paused) and Stop and save.
 * It holds no recording logic of its own: that is [RecordingController]'s job, and this only shows the notification and presses its buttons.
 */
class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false
    private val controller get() = (application as PocketApp).container.recording

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("InlinedApi")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { controller.stopAndSave(); return START_NOT_STICKY }
            ACTION_PAUSE -> { controller.pause(); return START_NOT_STICKY }
            ACTION_RESUME -> { controller.resume(); return START_NOT_STICKY }
        }
        MediaNotes.channel(this, CHANNEL, "Recording")
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // the system refused (e.g. started from the background): recording still works while the app is on screen
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                var last = ""
                controller.session.collect { s ->
                    // the words change with the phase, and with pause and resume; the clock in the notification runs by itself
                    val key = "${s.phase}|${s.paused}|${s.backingCount}|${s.clickOn}"
                    if (key == last || s.phase == RecPhase.IDLE || s.phase == RecPhase.SAVING) return@collect
                    last = key
                    (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, notification())
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val container = (application as PocketApp).container
        val note = RecordingNote.of(container.recording.session.value, container.recording.capture.elapsedMs.value)
        val actions = ArrayList<Notification.Action>()
        if (note.canPause) {
            actions += if (note.paused) {
                MediaNotes.action(this, R.drawable.ic_stat_play, "Resume", MediaNotes.service(this, RecordingService::class.java, ACTION_RESUME, 2))
            } else {
                MediaNotes.action(this, R.drawable.ic_stat_pause, "Pause", MediaNotes.service(this, RecordingService::class.java, ACTION_PAUSE, 3))
            }
        }
        actions += MediaNotes.action(this, R.drawable.ic_stat_stop, note.stopLabel, MediaNotes.service(this, RecordingService::class.java, ACTION_STOP, 1))
        val builder = MediaNotes.builder(this, CHANNEL, R.drawable.ic_stat_mic, note.title, note.line, *actions.toTypedArray())
            .setContentIntent(MediaNotes.open(this, MainActivity.ACTION_QUICK_RECORD))
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
        if (note.ticking) {
            // a clock that counts up from the length recorded so far, with nothing to update until something changes
            builder.setUsesChronometer(true).setShowWhen(true).setWhen(System.currentTimeMillis() - container.recording.capture.elapsedMs.value)
        } else builder.setShowWhen(false)
        return builder.build()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "recording"
        private const val NOTIFICATION_ID = 41
        private const val ACTION_STOP = "com.naryzach.pocketstudio.STOP_RECORDING"
        private const val ACTION_PAUSE = "com.naryzach.pocketstudio.PAUSE_RECORDING"
        private const val ACTION_RESUME = "com.naryzach.pocketstudio.RESUME_RECORDING"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, RecordingService::class.java)) }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, RecordingService::class.java)) }
        }
    }
}
