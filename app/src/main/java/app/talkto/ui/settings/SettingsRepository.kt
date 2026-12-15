package app.talkto.ui.settings

import android.content.Context
import app.talkto.design.Accent
import app.talkto.design.ThemeMode
import app.talkto.design.ThemeSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Appearance and language choices, kept in a small private preferences file (everything stays on the phone). */
@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(
        ThemeSettings(
            mode = runCatching { ThemeMode.valueOf(prefs.getString("mode", null) ?: "System") }.getOrDefault(ThemeMode.System),
            dynamicColor = prefs.getBoolean("dynamic", true), amoled = prefs.getBoolean("amoled", false), accent = Accent.of(prefs.getString("accent", null)),
        ),
    )
    val theme: StateFlow<ThemeSettings> = _theme

    fun update(t: ThemeSettings) {
        _theme.value = t
        prefs.edit().putString("mode", t.mode.name).putBoolean("dynamic", t.dynamicColor).putBoolean("amoled", t.amoled).putString("accent", t.accent.id).apply()
    }

    /** "en" or "auto" (let the model detect the language). */
    var language: String
        get() = prefs.getString("language", "en")!!.takeIf { it == "auto" } ?: "en"
        set(v) { prefs.edit().putString("language", if (v == "auto") "auto" else "en").apply() }

    /** Size of the words on the live page, 28..64 sp. */
    var liveTextSp: Float
        get() = prefs.getFloat("live_text_sp", 44f).coerceIn(28f, 64f)
        set(v) { prefs.edit().putFloat("live_text_sp", v.coerceIn(28f, 64f)).apply() }

    /** Which Strands palette the orb wears (an [app.talkto.model.OrbLook] palette id). */
    var orbPalette: String
        get() = prefs.getString("orb_palette", "siri") ?: "siri"
        set(v) { prefs.edit().putString("orb_palette", v).apply() }
}
