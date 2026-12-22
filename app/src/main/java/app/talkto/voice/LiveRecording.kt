package app.talkto.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import app.talkto.R

/**
 * The recording notification, asked to be an Android Live Update: a status-bar chip with a running timer and a card at the top of the shade.
 * A phone that does not promote it (or an older Android) shows the same thing as a normal ongoing notification.
 */
object LiveRecording {
    const val CHANNEL = "recording"

    enum class Phase { Running, Paused, Transcribing }

    fun phase(s: VoiceState): Phase? = when (s) {
        is VoiceState.Recording -> if (s.paused) Phase.Paused else Phase.Running
        VoiceState.Transcribing -> Phase.Transcribing
        else -> null
    }

    fun build(context: Context, phase: Phase, seconds: Int, stop: PendingIntent, open: PendingIntent): Notification {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.voice_notification_title), NotificationManager.IMPORTANCE_LOW))
        val text = when (phase) { Phase.Running -> R.string.voice_notification_text; Phase.Paused -> R.string.live_paused; Phase.Transcribing -> R.string.voice_transcribing }
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_trace).setContentTitle(context.getString(R.string.voice_notification_title)).setContentText(context.getString(text))
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).setRequestPromotedOngoing(true)
        // the system counts the time itself, so the notification is only posted again when the phase changes
        if (phase == Phase.Running) b.setWhen(System.currentTimeMillis() - seconds * 1000L).setUsesChronometer(true).setShowWhen(true)
        else b.setShowWhen(false)
        if (phase == Phase.Paused) b.setShortCriticalText(context.getString(R.string.live_paused))
        if (phase != Phase.Transcribing) b.addAction(0, context.getString(R.string.voice_stop), stop)
        return b.build()
    }
}
