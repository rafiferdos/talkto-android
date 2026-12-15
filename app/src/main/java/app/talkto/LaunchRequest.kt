package app.talkto

import android.content.Intent

/** What MainActivity was asked to do by something outside it: the tile, a share, a "voice note saved" tap. */
sealed interface LaunchRequest {
    data object StartVoice : LaunchRequest
    data class OpenNote(val id: Long) : LaunchRequest

    companion object {
        const val ACTION_START_VOICE = "app.talkto.START_VOICE_NOTE"
        const val EXTRA_NOTE_ID = "app.talkto.NOTE_ID"

        fun from(intent: Intent?): LaunchRequest? = when {
            intent == null -> null
            intent.action == ACTION_START_VOICE -> StartVoice
            intent.hasExtra(EXTRA_NOTE_ID) -> OpenNote(intent.getLongExtra(EXTRA_NOTE_ID, 0)).takeIf { it.id != 0L }
            else -> null
        }
    }
}
