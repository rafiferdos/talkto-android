package app.talkto.rn

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import app.talkto.bubble.BubbleService
import android.content.res.Configuration
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.talkto.LaunchRequest
import app.talkto.model.OrbMode
import app.talkto.design.colorSchemeFor
import app.talkto.design.isDark
import app.talkto.model.OrbLook
import app.talkto.model.OrbTone
import app.talkto.model.Rgb
import app.talkto.model.ToneStyle
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import expo.modules.kotlin.functions.Queues
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import android.view.WindowManager
import androidx.core.view.WindowCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull

/** What the window was asked to open (a notification, a share, a tile without the microphone permission), until JavaScript takes it. */
object Launches {
    val waiting = MutableStateFlow<LaunchRequest?>(null)
    /** JavaScript has run far enough to ask. A test reads it: recording must not have waited for this. */
    @Volatile var asked = false
}

/** The app around the pages: what to open, the colours, and the old pages. */
class ShellModule : Module() {
    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Deps { fun settings(): SettingsRepository }

    private val context: Context get() = checkNotNull(appContext.reactContext)
    private val settings by lazy { EntryPointAccessors.fromApplication(context.applicationContext, Deps::class.java).settings() }
    private val feeds = Feeds()
    private var lightBars = false

    override fun definition() = ModuleDefinition {
        Name("TalktoShell")
        Events("launch", "look")
        with(feeds) {
            feed("launch") { Launches.waiting.filterNotNull().collect { sendEvent("launch", emptyMap<String, Any>()) } }
            feed("look") { combine(settings.theme, settings.toneTheme, settings.palette, settings.orbStyle, settings.orb) { _, _, _, _, _ -> look() }.collect { sendEvent("look", it) } }
        }
        OnDestroy { feeds.close() }

        /** The request, once: a second call gets null. */
        Function("takeLaunch") { Launches.asked = true; Launches.waiting.value?.let { r -> Launches.waiting.value = null; map(r) } }
        Function("look") { look() }
        Property("onboarded") { settings.onboarded }
        /** The recording page is in front: the screen stays on, and the status icons are light on its dark ground. */
        AsyncFunction("stage") { on: Boolean ->
            appContext.currentActivity?.window?.let { w ->
                val bars = WindowCompat.getInsetsController(w, w.decorView)
                if (on) { lightBars = bars.isAppearanceLightStatusBars; bars.isAppearanceLightStatusBars = false; w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                else { bars.isAppearanceLightStatusBars = lightBars; w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
            }
            Unit
        }.runOnQueue(Queues.MAIN)
        /** A system page one of our pages sends the person to. */
        Function("system") { page: String ->
            if (page == "chooseKeyboard") context.getSystemService(InputMethodManager::class.java).showInputMethodPicker()
            else systemPage(page)?.let { runCatching { context.applicationContext.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
        /** Tells Android that the first page is complete (what `measure.ps1` waits for). */
        AsyncFunction("fullyDrawn") { appContext.currentActivity?.reportFullyDrawn(); Unit }.runOnQueue(Queues.MAIN)

        /** The orb in Compose: the looks we have no shader for, and phones without Vulkan. */
        View(OrbView::class) {
            Prop("mode") { v: OrbView, m: String -> v.mode = OrbMode.valueOf(m.replaceFirstChar { it.uppercase() }) }
            Prop("tone") { v: OrbView, t: String? -> v.tone = t }
            Prop("look") { v: OrbView, l: String? -> v.look = l }
            Prop("still") { v: OrbView, s: Boolean? -> v.still = s == true }
            OnViewDestroys { v: OrbView -> v.dispose() }
        }

        View(OldPagesView::class) {
            Events("onLeave", "onElsewhere")
            Prop("route") { v: OldPagesView, r: String? -> v.route = r }
            Prop("front") { v: OldPagesView, f: Boolean? -> v.front = f != false }
            OnViewDestroys { v: OldPagesView -> v.dispose() }
        }
    }

    private fun systemPage(page: String): Intent? {
        val app = Uri.parse("package:${context.packageName}")
        return when (page) {
            "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app)
            "battery" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app)
            "appInfo" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
            "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "keyboards" -> Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
            "alarms" -> if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app) else null
            "notifications" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            "bubbleChannel" -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, BubbleService.CHANNEL)
            else -> error("no system page called $page")
        }
    }

    private fun map(r: LaunchRequest) = when (r) {
        LaunchRequest.StartVoice -> mapOf("kind" to "start")
        LaunchRequest.ShowLive -> mapOf("kind" to "live")
        is LaunchRequest.OpenNote -> mapOf("kind" to "note", "id" to r.id)
        is LaunchRequest.OpenTask -> mapOf("kind" to "task", "id" to r.id)
        is LaunchRequest.OpenMeeting -> mapOf("kind" to "meeting", "id" to r.id)
    }

    private fun look(): Map<String, Any?> {
        val t = settings.theme.value
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val wall: ((Boolean) -> ColorScheme)? = if (Build.VERSION.SDK_INT >= 31) ({ d -> if (d) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }) else null
        val s = colorSchemeFor(t, night, wall)
        val tones = settings.toneTheme.value
        return mapOf(
            "dark" to isDark(t.mode, night),
            "colors" to mapOf(
                "background" to s.background, "text" to s.onSurface, "quiet" to s.onSurfaceVariant, "card" to s.surfaceContainer, "raised" to s.surfaceContainerHigh, "top" to s.surfaceContainerHighest,
                "line" to s.outlineVariant, "outline" to s.outline, "accent" to s.primary, "onAccent" to s.onPrimary, "accentSoft" to s.primaryContainer, "onAccentSoft" to s.onPrimaryContainer,
                "inverse" to s.inverseSurface, "onInverse" to s.inverseOnSurface, "inverseAccent" to s.inversePrimary, "chosen" to s.secondaryContainer, "danger" to s.error, "onDanger" to s.onError,
            ).mapValues { (_, c) -> hex(c) },
            "tones" to ToneStyle.tones.associateWith { name -> ToneStyle.of(name, tones)!!.let { l -> mapOf("emoji" to l.emoji, "bg" to hex(l.bg), "fg" to hex(l.fg), "orb" to list(OrbTone.tint(name))) } },
            "orb" to mapOf("style" to settings.orbStyle.value, "speed" to settings.orb.value.speed, "glow" to settings.orb.value.glow, "palette" to OrbLook.paletteOf(settings.palette.value).let { listOf(list(it.a), list(it.b), list(it.c)) }),
        )
    }

    private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)
    private fun hex(c: Rgb) = hex(Color(c.r, c.g, c.b))
    private fun list(c: Rgb) = listOf(c.r, c.g, c.b)
}
