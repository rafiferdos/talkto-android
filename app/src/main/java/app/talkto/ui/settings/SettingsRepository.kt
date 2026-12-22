package app.talkto.ui.settings

import android.content.Context
import app.talkto.design.Accent
import app.talkto.design.ThemeMode
import app.talkto.design.ThemeSettings
import app.talkto.model.ToneRules
import app.talkto.model.ToneStyle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Appearance and language choices, kept in a small private preferences file (everything stays on the phone). */
@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    // ---- emotion: whether tones show, how sure the app must be of one, and how their backgrounds look ----
    private val _toneRules = MutableStateFlow(ToneRules.of(prefs.getString("tone_sensitivity", null), prefs.getBoolean("tone_show", true)))
    val toneRules: StateFlow<ToneRules> = _toneRules
    var toneSensitivity: String
        get() = prefs.getString("tone_sensitivity", "balanced")!!.takeIf { it == "strict" || it == "everything" } ?: "balanced"
        set(v) { prefs.edit().putString("tone_sensitivity", v).apply(); applyToneRules() }
    var toneShow: Boolean
        get() = prefs.getBoolean("tone_show", true)
        set(v) { prefs.edit().putBoolean("tone_show", v).apply(); applyToneRules() }
    private fun applyToneRules() { _toneRules.value = ToneRules.of(toneSensitivity, toneShow); ToneRules.current = _toneRules.value }
    private val _toneTheme = MutableStateFlow(prefs.getString("tone_theme", ToneStyle.HIGHLIGHTER)!!.takeIf { it in ToneStyle.themes } ?: ToneStyle.HIGHLIGHTER)
    /** A [ToneStyle] theme id: highlighter, deep or chalk. */
    val toneTheme: StateFlow<String> = _toneTheme
    fun setToneTheme(id: String) { _toneTheme.value = id.takeIf { it in ToneStyle.themes } ?: ToneStyle.HIGHLIGHTER; prefs.edit().putString("tone_theme", _toneTheme.value).apply() }
    init { ToneRules.current = _toneRules.value }

    private val _theme = MutableStateFlow(
        ThemeSettings(
            mode = runCatching { ThemeMode.valueOf(prefs.getString("mode", null) ?: "Dark") }.getOrDefault(ThemeMode.Dark),
            dynamicColor = prefs.getBoolean("dynamic", false), amoled = prefs.getBoolean("amoled", false), accent = Accent.of(prefs.getString("accent", null)), theme = app.talkto.design.AppTheme.of(prefs.getString("app_theme", null)),
        ),
    )
    val theme: StateFlow<ThemeSettings> = _theme

    fun update(t: ThemeSettings) {
        _theme.value = t
        prefs.edit().putString("mode", t.mode.name).putBoolean("dynamic", t.dynamicColor).putBoolean("amoled", t.amoled).putString("accent", t.accent.id).putString("app_theme", t.theme.id).apply()
        runCatching { app.talkto.widget.VoiceWidget.refresh(context) }   // a placed widget wears the theme too
    }

    /** "en", "bn" (Bangla) or "auto" (let the model detect the language). */
    var language: String
        get() = prefs.getString("language", "en")!!.takeIf { it == "auto" || it == "bn" } ?: "en"
        set(v) { prefs.edit().putString("language", if (v == "auto" || v == "bn") v else "en").apply() }

    /** Size of the words on the live page, 28..64 sp. */
    var liveTextSp: Float
        get() = prefs.getFloat("live_text_sp", 38f).coerceIn(28f, 64f)
        set(v) { prefs.edit().putFloat("live_text_sp", v.coerceIn(28f, 64f)).apply() }

    /** Which palette the orb wears (an [app.talkto.model.OrbLook] palette id). */
    private val _palette = MutableStateFlow(prefs.getString("orb_palette", "siri") ?: "siri")
    /** The palette id as a flow, so the bubble, keyboard and previews follow a change without restarting. */
    val palette: StateFlow<String> = _palette
    var orbPalette: String
        get() = _palette.value
        set(v) { _palette.value = v; prefs.edit().putString("orb_palette", v).apply() }

    /** The floating bubble is switched on (it needs the "display over other apps" permission). */
    var bubbleOn: Boolean
        get() = prefs.getBoolean("bubble_on", false)
        set(v) { prefs.edit().putBoolean("bubble_on", v).apply() }

    /** The bubble's size in dp, 40 (tiny) to 140 (large). An older "small/medium/large" choice carries over as 80/104/136. */
    var bubbleSizeDp: Int
        get() = if (prefs.contains("bubble_size_dp")) prefs.getInt("bubble_size_dp", 104).coerceIn(BUBBLE_MIN_DP, BUBBLE_MAX_DP) else app.talkto.model.OrbLook.sizeDip(prefs.getString("bubble_size", null))
        set(v) { prefs.edit().putInt("bubble_size_dp", v.coerceIn(BUBBLE_MIN_DP, BUBBLE_MAX_DP)).apply() }

    /** What a tap on the bubble records: "dictate" (copy and type the words, saved in Dictations) or "note" (a new note). */
    var bubbleTap: String
        get() = prefs.getString("bubble_tap", "dictate")!!.takeIf { it == "note" } ?: "dictate"
        set(v) { prefs.edit().putString("bubble_tap", if (v == "note") "note" else "dictate").apply() }

    /** Where the bubble was left, in pixels; -1 means "not placed yet". */
    var bubbleX: Int
        get() = prefs.getInt("bubble_x", -1)
        set(v) { prefs.edit().putInt("bubble_x", v).apply() }
    var bubbleY: Int
        get() = prefs.getInt("bubble_y", -1)
        set(v) { prefs.edit().putInt("bubble_y", v).apply() }

    // ---- AI cleanup (off by default; see CleanupService) ----
    var cleanupOn: Boolean
        get() = prefs.getBoolean("cleanup_on", false)
        set(v) { prefs.edit().putBoolean("cleanup_on", v).apply() }
    /** "smart", "polish", "concise", "organize", "message" or "custom". */
    var cleanupStyle: String
        get() = prefs.getString("cleanup_style", "smart") ?: "smart"
        set(v) { prefs.edit().putString("cleanup_style", v).apply() }
    var cleanupCustom: String
        get() = prefs.getString("cleanup_custom", "") ?: ""
        set(v) { prefs.edit().putString("cleanup_custom", v).apply() }
    /** The Refine presets the user made, in their order (JSON under "refineStyles"). */
    var refineStyles: List<app.talkto.model.RefineStyle>
        get() = app.talkto.model.RefineStyles.parse(prefs.getString("refineStyles", null))
        set(v) { prefs.edit().putString("refineStyles", app.talkto.model.RefineStyles.encode(v.take(app.talkto.model.RefineStyles.MAX))).apply() }
    /** "auto" (the best that fits this phone) or a cleanup model id such as "qwen2.5:0.5b". */
    var cleanupModel: String
        get() = prefs.getString("cleanup_model", "auto") ?: "auto"
        set(v) { prefs.edit().putString("cleanup_model", v).apply() }
    /** Run the cleanup model on the phone's GPU when it can (it falls back to the CPU on any problem). */
    var cleanupGpu: Boolean
        get() = prefs.getBoolean("cleanup_gpu", true)
        set(v) { prefs.edit().putBoolean("cleanup_gpu", v).apply() }
    /** "device" (a model downloaded to this phone) or "server" (the user's own OpenAI-compatible server). */
    var cleanupSource: String
        get() = prefs.getString("cleanup_source", "device") ?: "device"
        set(v) { prefs.edit().putString("cleanup_source", v).apply() }
    var cleanupUrl: String
        get() = prefs.getString("cleanup_url", "") ?: ""
        set(v) { prefs.edit().putString("cleanup_url", v.trim()).apply() }
    var cleanupServerModel: String
        get() = prefs.getString("cleanup_server_model", "") ?: ""
        set(v) { prefs.edit().putString("cleanup_server_model", v.trim()).apply() }
    /** The API key, encrypted with a keystore key (see SecretBox); readable only through it. */
    var cleanupKeySealed: String
        get() = prefs.getString("cleanup_key", "") ?: ""
        set(v) { prefs.edit().putString("cleanup_key", v).apply() }

    /** True once the first-run screens were finished or skipped. */
    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) { prefs.edit().putBoolean("onboarded", v).apply() }

    /** True once the Tasks page explained the two reminder permissions (shown with the first reminder only). */
    var reminderPermissionAsked: Boolean
        get() = prefs.getBoolean("reminder_permission_asked", false)
        set(v) { prefs.edit().putBoolean("reminder_permission_asked", v).apply() }

    // ---- tasks and reminders ----
    // ---- the Tasks area: goals, templates, sort and group per view (one JSON string), and the calendar opt-in ----
    private val _taskPrefs = MutableStateFlow(readTaskPrefs())
    val taskPrefsFlow: kotlinx.coroutines.flow.StateFlow<app.talkto.model.TaskPrefs> get() = _taskPrefs
    var taskPrefs: app.talkto.model.TaskPrefs
        get() = readTaskPrefs()
        set(v) { prefs.edit().putString("task_prefs", v.toJson()).apply(); _taskPrefs.value = v }
    private fun readTaskPrefs() = app.talkto.model.TaskPrefs.of(prefs.getString("task_prefs", null))

    /** Upcoming shows the phone's calendar events (needs READ_CALENDAR; off until asked for). */
    var taskCalendar: Boolean
        get() = prefs.getBoolean("task_calendar", false)
        set(v) { prefs.edit().putBoolean("task_calendar", v).apply() }

    /** When an all-day task alerts, in minutes after midnight (default 9:00). */
    var allDayMinute: Int
        get() = prefs.getInt("all_day_minute", app.talkto.model.Repeats.ALL_DAY_MINUTE).coerceIn(0, 1439)
        set(v) { prefs.edit().putInt("all_day_minute", v.coerceIn(0, 1439)).apply() }
    /** The two snooze buttons on a reminder, in minutes (default 10 and 60). */
    var snoozeShort: Int
        get() = prefs.getInt("snooze_short", 10).takeIf { it in SNOOZE_SHORT } ?: 10
        set(v) { prefs.edit().putInt("snooze_short", v).apply() }
    var snoozeLong: Int
        get() = prefs.getInt("snooze_long", 60).takeIf { it in SNOOZE_LONG } ?: 60
        set(v) { prefs.edit().putInt("snooze_long", v).apply() }

    // ---- notetaker ----
    /** Bumped by every notetaker setting, so the page and the detector follow a change at once. */
    val meetingChanges = MutableStateFlow(0)
    private fun put(change: android.content.SharedPreferences.Editor.() -> Unit) { prefs.edit().apply(change).apply(); meetingChanges.value++ }
    var meetingWhen: app.talkto.model.MeetingWhen
        get() = prefs.getString("meeting_when", null)?.let { s -> app.talkto.model.MeetingWhen.entries.firstOrNull { it.name == s } } ?: app.talkto.model.MeetingWhen.QuickThenBetter
        set(v) = put { putString("meeting_when", v.name) }
    /** The model that writes the better summary: "auto", "off" or a summary model's id. */
    var meetingBetter: String
        get() = prefs.getString("meeting_better", "auto")!!
        set(v) = put { putString("meeting_better", v) }
    /** Memory that stays free for other apps while a model runs in the background, in MB. */
    var meetingKeepFreeMb: Int
        get() = prefs.getInt("meeting_keep_free", app.talkto.model.MeetingGate.defaultKeepMb(app.talkto.model.CleanupHardware.totalMb)).coerceIn(256, 4096)
        set(v) = put { putInt("meeting_keep_free", v.coerceIn(256, 4096)) }
    /** What meetings are spoken in: "en", "bn" or "mix". Until it is chosen it follows the dictation language. */
    var meetingLanguage: String
        get() = prefs.getString("meeting_language", null)?.takeIf { it in MEETING_LANGUAGES } ?: when (language) { "bn" -> "bn"; "auto" -> "mix"; else -> "en" }
        set(v) = put { putString("meeting_language", v) }
    /** What the summary is written in: "auto" (what most of the meeting was spoken in), "en" or "bn". */
    var meetingSummaryLanguage: String
        get() = prefs.getString("meeting_summary_language", "auto")!!
        set(v) = put { putString("meeting_summary_language", v) }
    var meetingDetect: Boolean
        get() = prefs.getBoolean("meeting_detect", true)
        set(v) = put { putBoolean("meeting_detect", v) }
    var meetingCalendar: Boolean
        get() = prefs.getBoolean("meeting_calendar", false)
        set(v) = put { putBoolean("meeting_calendar", v) }
    var meetingPhoneCalls: Boolean
        get() = prefs.getBoolean("meeting_phone_calls", false)
        set(v) = put { putBoolean("meeting_phone_calls", v) }
    /** Packages the user said "never for this app" to. */
    var meetingBlocked: Set<String>
        get() = prefs.getStringSet("meeting_blocked", emptySet())!!.toSet()
        set(v) = put { putStringSet("meeting_blocked", v) }
    /** "always", "30" (days) or "delete" (once it was read). */
    var meetingKeepAudio: String
        get() = prefs.getString("meeting_keep_audio", "always")!!
        set(v) = put { putString("meeting_keep_audio", v) }

    // ---- animation, microphone, keyboard ----
    private val _orb = MutableStateFlow(app.talkto.design.OrbPrefs(prefs.getFloat("orb_speed", 1f).coerceIn(0.5f, 2f), prefs.getFloat("orb_glow", 1f).coerceIn(0f, 2f)))
    /** Speed (0.5..2) and glow (0..2) of the orb, as the desktop's animation settings. */
    val orb: StateFlow<app.talkto.design.OrbPrefs> = _orb
    fun setOrb(speed: Float, glow: Float) {
        _orb.value = app.talkto.design.OrbPrefs(speed.coerceIn(0.5f, 2f), glow.coerceIn(0f, 2f))
        prefs.edit().putFloat("orb_speed", _orb.value.speed).putFloat("orb_glow", _orb.value.glow).apply()
    }

    private val _orbStyle = MutableStateFlow(app.talkto.model.OrbStyles.of(prefs.getString("orb_style", null)).id)
    /** Which orb look is drawn everywhere (an OrbStyles id). */
    val orbStyle: StateFlow<String> = _orbStyle
    fun setOrbStyle(id: String) {
        _orbStyle.value = app.talkto.model.OrbStyles.of(id).id
        prefs.edit().putString("orb_style", _orbStyle.value).apply()
    }

    /** The microphone to prefer (an Android audio device id); 0 lets Android choose. */
    var micDeviceId: Int
        get() = prefs.getInt("mic_device", 0)
        set(v) { prefs.edit().putInt("mic_device", v).apply() }

    /** When the bubble shows: "always", or "typing" (only while a keyboard is open; needs the keyboard watcher in Accessibility settings). */
    var bubbleMode: String
        get() = prefs.getString("bubble_mode", "always") ?: "always"
        set(v) { prefs.edit().putString("bubble_mode", v).apply() }

    /** After a bubble dictation, type the text into the focused field (needs the keyboard watcher). */
    var typeIntoField: Boolean
        get() = prefs.getBoolean("type_into_field", true)
        set(v) { prefs.edit().putBoolean("type_into_field", v).apply() }

    /** Give a new voice note a title from its first words (a cleanup model writes a better one when it can). */
    var autoTitle: Boolean
        get() = prefs.getBoolean("auto_title", true)
        set(v) { prefs.edit().putBoolean("auto_title", v).apply() }

    /** Boost quiet voices: the phone's automatic gain control while recording (on by default). */
    var micBoost: Boolean
        get() = prefs.getBoolean("mic_boost", true)
        set(v) { prefs.edit().putBoolean("mic_boost", v).apply() }

    /** The voice keyboard types each tone's words with that tone's colour behind them, where the field keeps styled text. */
    var imeColour: Boolean
        get() = prefs.getBoolean("ime_colour", false)
        set(v) { prefs.edit().putBoolean("ime_colour", v).apply() }

    /** The folder picked for Markdown export (a Storage Access Framework tree URI), or empty. */
    var exportTree: String
        get() = prefs.getString("export_tree", "") ?: ""
        set(v) { prefs.edit().putString("export_tree", v).apply() }

    companion object { val MEETING_LANGUAGES = listOf("en", "bn", "mix"); const val BUBBLE_MIN_DP = 40; const val BUBBLE_MAX_DP = 140; val SNOOZE_SHORT = listOf(5, 10, 15, 30); val SNOOZE_LONG = listOf(30, 60, 120, 180) }
}
