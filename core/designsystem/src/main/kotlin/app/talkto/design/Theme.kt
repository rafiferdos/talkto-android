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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
    val mode: ThemeMode = ThemeMode.Dark,
    /** Wallpaper colours on Android 12+ instead of the ink palette; off by default, ignored (the accent is used) where unavailable. */
    val dynamicColor: Boolean = false,
    /** True-black surfaces in dark mode. */
    val amoled: Boolean = false,
    val accent: Accent = Accent.Aurora,
    /** The ink ramp (neutrals). Picking a theme in Settings also sets [accent] to the theme's own; an accent chip then overrides it. */
    val theme: AppTheme = AppTheme.Session,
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
    else inkScheme(dark, settings.accent, settings.theme)
    return if (amoled) base.toAmoled() else base   // one AMOLED recipe for both sources, so the container steps never jump between them
}

/** The colours halfway between two schemes, for the cross-fade when the theme changes ([to] supplies every role that is not blended). */
internal fun lerpScheme(from: ColorScheme, to: ColorScheme, f: Float): ColorScheme {
    fun l(a: Color, b: Color) = androidx.compose.ui.graphics.lerp(a, b, f)
    return to.copy(
        background = l(from.background, to.background), onBackground = l(from.onBackground, to.onBackground),
        surface = l(from.surface, to.surface), onSurface = l(from.onSurface, to.onSurface), surfaceVariant = l(from.surfaceVariant, to.surfaceVariant),
        onSurfaceVariant = l(from.onSurfaceVariant, to.onSurfaceVariant), surfaceDim = l(from.surfaceDim, to.surfaceDim), surfaceBright = l(from.surfaceBright, to.surfaceBright),
        surfaceContainerLowest = l(from.surfaceContainerLowest, to.surfaceContainerLowest), surfaceContainerLow = l(from.surfaceContainerLow, to.surfaceContainerLow),
        surfaceContainer = l(from.surfaceContainer, to.surfaceContainer), surfaceContainerHigh = l(from.surfaceContainerHigh, to.surfaceContainerHigh),
        surfaceContainerHighest = l(from.surfaceContainerHighest, to.surfaceContainerHighest),
        outline = l(from.outline, to.outline), outlineVariant = l(from.outlineVariant, to.outlineVariant),
        secondary = l(from.secondary, to.secondary), onSecondary = l(from.onSecondary, to.onSecondary),
        secondaryContainer = l(from.secondaryContainer, to.secondaryContainer), onSecondaryContainer = l(from.onSecondaryContainer, to.onSecondaryContainer),
        tertiary = l(from.tertiary, to.tertiary), onTertiary = l(from.onTertiary, to.onTertiary),
        tertiaryContainer = l(from.tertiaryContainer, to.tertiaryContainer), onTertiaryContainer = l(from.onTertiaryContainer, to.onTertiaryContainer),
        inverseSurface = l(from.inverseSurface, to.inverseSurface), inverseOnSurface = l(from.inverseOnSurface, to.inverseOnSurface), inversePrimary = l(from.inversePrimary, to.inversePrimary),
        primary = l(from.primary, to.primary), onPrimary = l(from.onPrimary, to.onPrimary),
        primaryContainer = l(from.primaryContainer, to.primaryContainer), onPrimaryContainer = l(from.onPrimaryContainer, to.onPrimaryContainer), surfaceTint = l(from.surfaceTint, to.surfaceTint),
    )
}

/** Moves from the scheme on screen to [target] in 220 ms (at once with reduced motion), starting from the colours showing now if a change interrupts another. */
@Composable
private fun rememberCrossFade(target: ColorScheme, reduced: Boolean): ColorScheme {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target === to) return@LaunchedEffect
        from = if (progress.value >= 1f) to else lerpScheme(from, to, progress.value)
        to = target
        if (reduced) progress.snapTo(1f) else { progress.snapTo(0f); progress.animateTo(1f, tween(220)) }
    }
    return if (progress.value >= 1f) to else lerpScheme(from, to, progress.value)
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
    val target = remember(settings, systemDark, context, configuration) {
        val dynamic: ((Boolean) -> ColorScheme)? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) { dark -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context) }
            else null
        colorSchemeFor(settings, systemDark, dynamic)
    }
    val reduced = rememberReducedMotion()
    val scheme = rememberCrossFade(target, reduced)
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
            shapes = TalktoShapes,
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
