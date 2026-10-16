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
import com.naryzach.pocketstudio.PocketApp
import com.naryzach.pocketstudio.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Shows what is playing (a take, the mix or the song) in a notification with Pause / Play and Stop, and keeps the sound going when another
 * app or the lock screen is in front. It holds no playback logic of its own: [TakePlayer] plays, and this only watches it and presses its buttons.
 *
 * While the sound plays it is a foreground service (the notification stays). When it is paused the notification stays but can be swiped away,
 * which stops (unloads) the playback; it goes by itself when the playback ends or is stopped from inside the app.
 */
class PlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching: Job? = null
    private var foreground = false
    private var lastKey = ""
    private var lastRenderedAt = 0L
    private var wasPlaying = false

    private val player get() = (application as PocketApp).container.player

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        MediaNotes.channel(this, CHANNEL, "Playback")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> player.playPause()
            ACTION_STOP -> player.release()
        }
        val state = player.state.value
        if (state.takeId == null) {
            // nothing is loaded any more (a notification left over from before the app was closed): clear it
            leave()
            return START_NOT_STICKY
        }
        // started as a foreground service: the system wants it in the foreground within seconds, even if the sound has been paused again since
        if (intent?.getBooleanExtra(EXTRA_FOREGROUND, false) == true && !foreground) enterForeground(build(state))
        render(state, force = true)
        if (watching == null) {
            wasPlaying = state.playing
            watching = scope.launch {
                player.state.collect { s ->
                    // it played to the end (stopped by itself and went back to the start), or was unloaded: nothing left to show
                    val ended = wasPlaying && !s.playing && s.positionMs == 0L
                    wasPlaying = s.playing
                    if (s.takeId == null || ended) leave() else render(s, force = false)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun render(s: PlayerState, force: Boolean) {
        // the words only change with these, and the bar moves about once a second: do not redo the notification 30 times a second
        val key = "${s.takeId}|${s.playing}|${s.title}|${s.durationMs}|${s.speed}"
        val now = System.currentTimeMillis()
        if (!force && key == lastKey && now - lastRenderedAt < 1000) return
        lastKey = key
        lastRenderedAt = now
        val note = build(s)
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (s.playing) {
            // already in the foreground: update it; otherwise go there (which shows it), or just show it if the system will not allow that
            if (foreground || !enterForeground(note)) manager.notify(NOTIFICATION_ID, note)
        } else {
            if (foreground) {
                // paused: the notification stays, but it is no longer holding the app up, and it can be swiped away
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                foreground = false
            }
            manager.notify(NOTIFICATION_ID, note)
        }
    }

    /** Makes this a foreground service showing [note]. False when the system refuses (e.g. started from the background): the sound still plays while the app is on screen. */
    @SuppressLint("InlinedApi")
    private fun enterForeground(note: Notification): Boolean {
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            foreground = true
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun build(s: PlayerState): Notification {
        val t = PlaybackNote.of(s)
        val toggle = MediaNotes.action(
            this, if (t.playing) R.drawable.ic_stat_pause else R.drawable.ic_stat_play, if (t.playing) "Pause" else "Play",
            MediaNotes.service(this, PlaybackService::class.java, ACTION_PLAY_PAUSE, 10),
        )
        val stopIntent = MediaNotes.service(this, PlaybackService::class.java, ACTION_STOP, 11)
        val stop = MediaNotes.action(this, R.drawable.ic_stat_stop, "Stop", stopIntent)
        val builder = MediaNotes.builder(this, CHANNEL, R.drawable.ic_stat_play, t.title, t.line, toggle, stop)
            .setContentIntent(MediaNotes.open(this))
            .setOngoing(t.playing)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setShowWhen(false)
        if (t.max > 0) builder.setProgress(t.max, t.progress, false)
        // swiping a paused notification away means "I am done with this"
        if (!t.playing) builder.setDeleteIntent(stopIntent)
        return builder.build()
    }

    /** The playback is over: take the notification away and shut down. */
    private fun leave() {
        watching?.cancel()
        watching = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        foreground = false
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIFICATION_ID)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "playback"
        private const val NOTIFICATION_ID = 42
        private const val ACTION_PLAY_PAUSE = "com.naryzach.pocketstudio.PLAY_PAUSE"
        private const val ACTION_STOP = "com.naryzach.pocketstudio.STOP_PLAYBACK"
        private const val EXTRA_FOREGROUND = "foreground"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PlaybackService::class.java).putExtra(EXTRA_FOREGROUND, true)) }
        }
    }
}
