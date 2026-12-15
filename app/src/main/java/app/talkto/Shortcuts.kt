package app.talkto

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/** The "Voice note" entry when the app icon is long-pressed. Dynamic rather than static because its intent carries this install's start token. */
object Shortcuts {
    fun publish(context: Context) {
        val intent = Intent(context, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE).putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(context))
        val shortcut = ShortcutInfoCompat.Builder(context, "voice")
            .setShortLabel(context.getString(R.string.new_voice)).setLongLabel(context.getString(R.string.new_voice))
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_mic)).setIntent(intent).build()
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, listOf(shortcut)) }
    }
}
