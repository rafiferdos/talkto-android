package app.talkto.design

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme

enum class ThemeMode { System, Light, Dark }

/** The accent presets used when dynamic colour is off (or unavailable below Android 12). Each seeds a full Material 3 tonal scheme. */
enum class Accent(val id: String, val label: String, val seed: Color) {
    Aurora("aurora", "Aurora", Color(0xFF1FBF9A)),   // the desktop's aurora teal
    Violet("violet", "Violet", Color(0xFF7B61FF)),
    Rose("rose", "Rose", Color(0xFFE0457B)),
    Amber("amber", "Amber", Color(0xFFE0A100)),
    Ocean("ocean", "Ocean", Color(0xFF1E7CE0)),
    Forest("forest", "Forest", Color(0xFF3F9B4F));

    companion object {
        fun of(id: String?): Accent = entries.firstOrNull { it.id == id } ?: Aurora
    }
}

/** What the user chose in Settings > Appearance. Persisted in M10. */
data class ThemeSettings(
    val mode: ThemeMode = ThemeMode.System,
    /** Wallpaper colours on Android 12+; ignored (the accent is used) where unavailable. */
    val dynamicColor: Boolean = true,
    /** True-black surfaces in dark mode. */
    val amoled: Boolean = false,
    val accent: Accent = Accent.Aurora,
)

fun isDark(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.System -> systemDark
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

/**
 * The colour scheme for a set of choices. [dynamic] gives the wallpaper scheme (null where the device cannot): with dynamic colour on and
 * available it wins, otherwise the accent preset is used. AMOLED only changes dark schemes.
 */
fun colorSchemeFor(settings: ThemeSettings, systemDark: Boolean, dynamic: ((dark: Boolean) -> ColorScheme)?): ColorScheme {
    val dark = isDark(settings.mode, systemDark)
    val amoled = dark && settings.amoled
    val base = if (settings.dynamicColor && dynamic != null) dynamic(dark)
    else dynamicColorScheme(seedColor = settings.accent.seed, isDark = dark, style = PaletteStyle.TonalSpot)
    return if (amoled) base.toAmoled() else base   // one AMOLED recipe for both sources, so the container steps never jump between them
}

/** Pure-black base surfaces, with the container steps kept just above black so cards and sheets still separate. */
fun ColorScheme.toAmoled(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF111111),
    surfaceContainerHigh = Color(0xFF191919),
    surfaceContainerHighest = Color(0xFF222222),
    surfaceBright = Color(0xFF2A2A2A),
)

/**
 * True when Android's "Remove animations" (animator duration scale 0) is on. Compose already snaps its own animations to the end in that
 * case; this flag lets our code pick a cross-fade where a movement would be lost, and freezes the infinite ones (the orb).
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** True while the app's own theme (not the system's) is dark: note cards pick their light or dark colour variant from it. */
val LocalIsDark = staticCompositionLocalOf { false }

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember { mutableStateOf(animatorScale(context) == 0f) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reduced = animatorScale(context) == 0f }
        }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return reduced
}

private fun animatorScale(context: Context): Float = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

/**
 * The one theme the app uses. Material 3 Expressive is used only through this wrapper (its APIs are still experimental),
 * so a rename in a later Material release touches this file alone.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TalktoTheme(settings: ThemeSettings = ThemeSettings(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val systemDark = isSystemDarkTheme()
    // The configuration is a key so a wallpaper change (new dynamic colours) or a locale/uiMode change recomputes the scheme.
    val configuration = LocalConfiguration.current
    val scheme = remember(settings, systemDark, context, configuration) {
        val dynamic: ((Boolean) -> ColorScheme)? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) { dark -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }
            else null
        colorSchemeFor(settings, systemDark, dynamic)
    }
    val reduced = rememberReducedMotion()
    // The app's theme can differ from the system's (Settings: Dark while the phone is light): the clock and battery icons must follow the app.
    val dark = isDark(settings.mode, systemDark)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            context.findActivity()?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
            }
        }
    }
    CompositionLocalProvider(LocalReducedMotion provides reduced, LocalIsDark provides dark) {
        MaterialExpressiveTheme(
            colorScheme = scheme,
            motionScheme = if (reduced) MotionScheme.standard() else MotionScheme.expressive(),
            typography = TalktoTypography,
            content = content,
        )
    }
}

@Composable
private fun isSystemDarkTheme(): Boolean = isSystemInDarkTheme()

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
