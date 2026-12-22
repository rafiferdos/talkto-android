package app.talkto

import android.content.Context
import android.content.Intent
import java.util.UUID

/** What MainActivity was asked to do by something outside it: the tile, a share, a "voice note saved" tap. */
sealed interface LaunchRequest {
    data object StartVoice : LaunchRequest
    /** "Take me to the recording": the notification and the bubble while a recording is running. Harmless without one. */
    data object ShowLive : LaunchRequest
    data class OpenNote(val id: Long) : LaunchRequest
    /** A reminder notification was tapped: the Tasks page, with that task open. */
    data class OpenTask(val id: Long) : LaunchRequest
    /** A meeting's page, or the Notetaker list for 0. */
    data class OpenMeeting(val id: Long) : LaunchRequest

    companion object {
        const val ACTION_START_VOICE = "app.talkto.START_VOICE_NOTE"
        const val ACTION_SHOW_LIVE = "app.talkto.SHOW_LIVE"
        const val ACTION_MEETING = "app.talkto.OPEN_MEETING"
        const val EXTRA_MEETING_ID = "app.talkto.MEETING_ID"
        const val EXTRA_NOTE_ID = "app.talkto.NOTE_ID"
        const val EXTRA_TOKEN = "app.talkto.TOKEN"

        /** A secret that only this app's own tile knows: MainActivity is exported (it is the launcher), so another app must not be able to switch the microphone on. */
        fun token(context: Context): String {
            val prefs = context.getSharedPreferences("launch", Context.MODE_PRIVATE)
            return prefs.getString("token", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("token", it).apply() }
        }

        fun from(context: Context, intent: Intent?): LaunchRequest? = when {
            intent == null -> null
            intent.action == ACTION_START_VOICE -> StartVoice.takeIf { intent.getStringExtra(EXTRA_TOKEN) == token(context) }
            intent.action == ACTION_SHOW_LIVE -> ShowLive
            intent.action == ACTION_MEETING -> OpenMeeting(intent.getLongExtra(EXTRA_MEETING_ID, 0))
            intent.hasExtra(app.talkto.tasks.ReminderReceiver.EXTRA_ID) -> OpenTask(intent.getLongExtra(app.talkto.tasks.ReminderReceiver.EXTRA_ID, 0)).takeIf { it.id != 0L }
            intent.hasExtra(EXTRA_NOTE_ID) -> OpenNote(intent.getLongExtra(EXTRA_NOTE_ID, 0)).takeIf { it.id != 0L }
            else -> null
        }
    }
}
