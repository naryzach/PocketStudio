package com.naryzach.pocketstudio.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import com.naryzach.pocketstudio.MainActivity

/** What the playback notification says for the state of the player. Plain data, so it can be tested without a phone. */
object PlaybackNote {
    class Text(val title: String, val line: String, val max: Int, val progress: Int, val playing: Boolean)

    fun of(state: PlayerState): Text {
        val duration = state.durationMs.coerceAtLeast(0)
        val position = state.positionMs.coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
        val parts = ArrayList<String>()
        parts += if (state.playing) "Playing" else "Paused"
        if (duration > 0) parts += "${clock(position)} / ${clock(duration)}"
        if (kotlin.math.abs(state.speed - 1f) > 0.01f) parts += "%.2f".format(java.util.Locale.US, state.speed).trimEnd('0').trimEnd('.') + "x"
        return Text(
            title = state.title.ifBlank { "Pocket Studio" },
            line = parts.joinToString("  ·  "),
            max = duration.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            progress = position.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            playing = state.playing,
        )
    }

    /** "3:07" or "1:02:09". */
    fun clock(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }
}

/** What the recording notification says, and which buttons it offers. */
object RecordingNote {
    class Text(
        val title: String,
        val line: String,
        /** The clock ticks in the notification (only while sound is really being recorded). */
        val ticking: Boolean,
        /** There is a Pause (or, when paused, a Resume) button. */
        val canPause: Boolean,
        val paused: Boolean,
        /** The other button: it saves the recording, or throws away one that has not started yet. */
        val stopLabel: String,
    )

    fun of(s: RecSession, elapsedMs: Long): Text = when {
        s.phase == RecPhase.PREPARING || s.phase == RecPhase.IDLE ->
            Text("Getting ready", "Preparing the backing track", false, false, false, "Cancel")
        s.phase == RecPhase.COUNT_IN -> Text("Count-in", "Recording starts in a moment", false, false, false, "Cancel")
        s.paused -> Text("Recording paused", "Paused at ${PlaybackNote.clock(elapsedMs)}", false, true, true, "Stop and save")
        else -> Text(
            "Recording",
            when {
                s.backingCount > 0 -> "Over ${s.backingCount} layer${if (s.backingCount == 1) "" else "s"}"
                s.clickOn -> "With the click"
                else -> "Tap to open"
            },
            ticking = true, canPause = s.canPause, paused = false, stopLabel = "Stop and save",
        )
    }
}

/** The pieces both notifications are made of. */
internal object MediaNotes {
    fun channel(context: Context, id: String, name: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
    }

    fun service(context: Context, service: Class<*>, action: String, code: Int): PendingIntent =
        PendingIntent.getService(context, code, Intent(context, service).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Opens the app (on the record screen when [action] is the quick-record one). */
    fun open(context: Context, action: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        if (action != null) intent.setAction(action) else intent.setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun action(context: Context, icon: Int, title: String, intent: PendingIntent): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(context, icon), title, intent).build()

    /** A media-style notification: the buttons also show when it is folded up. */
    fun builder(context: Context, channel: String, smallIcon: Int, title: String, line: String, vararg actions: Notification.Action): Notification.Builder {
        val builder = Notification.Builder(context, channel)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(line)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(*IntArray(actions.size) { it }))
        actions.forEach { builder.addAction(it) }
        if (android.os.Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        return builder
    }
}
