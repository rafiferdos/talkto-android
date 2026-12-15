package app.talkto.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme

/**
 * The neutrals of the app, one nine-step ramp per theme (no stray greys anywhere else): a cool ink for the dark theme, a cool paper for the light one.
 * The only saturated colours in the app are the accent (live and active state) and the tone colours of a voice note.
 */
private object Dark {
    val n0 = Color(0xFF090A0E); val n1 = Color(0xFF0C0D12); val n2 = Color(0xFF12141A); val n3 = Color(0xFF171A21)
    val n4 = Color(0xFF1E222B); val n5 = Color(0xFF262B36); val n6 = Color(0xFF2B303C); val n7 = Color(0xFF5E6579)
    val n8 = Color(0xFF9BA2B4); val n9 = Color(0xFFE8EBF2)
}

private object Light {
    val n0 = Color(0xFFFFFFFF); val n1 = Color(0xFFF3F5F9); val n2 = Color(0xFFF8F9FC); val n3 = Color(0xFFEEF0F5)
    val n4 = Color(0xFFE7EAF0); val n5 = Color(0xFFDFE3EA); val n6 = Color(0xFFD3D8E2); val n7 = Color(0xFF7C8398)
    val n8 = Color(0xFF4F566A); val n9 = Color(0xFF14171E)
}

/** The ink scheme with the accent preset supplying only the primary roles. */
internal fun inkScheme(dark: Boolean, accent: Accent): ColorScheme {
    val tone = dynamicColorScheme(seedColor = accent.seed, isDark = dark, style = PaletteStyle.TonalSpot)
    val base = if (dark) {
        darkColorScheme(
            background = Dark.n1, onBackground = Dark.n9, surface = Dark.n1, onSurface = Dark.n9, onSurfaceVariant = Dark.n8,
            surfaceVariant = Dark.n4, surfaceDim = Dark.n0, surfaceBright = Dark.n5,
            surfaceContainerLowest = Dark.n0, surfaceContainerLow = Dark.n2, surfaceContainer = Dark.n3, surfaceContainerHigh = Dark.n4, surfaceContainerHighest = Dark.n5,
            outline = Dark.n7, outlineVariant = Dark.n6,
            secondary = Dark.n8, onSecondary = Dark.n0, secondaryContainer = Dark.n5, onSecondaryContainer = Dark.n9,
            tertiary = Dark.n8, onTertiary = Dark.n0, tertiaryContainer = Dark.n5, onTertiaryContainer = Dark.n9,
            inverseSurface = Dark.n9, inverseOnSurface = Dark.n1, scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            background = Light.n1, onBackground = Light.n9, surface = Light.n1, onSurface = Light.n9, onSurfaceVariant = Light.n8,
            surfaceVariant = Light.n4, surfaceDim = Light.n5, surfaceBright = Light.n0,
            surfaceContainerLowest = Light.n0, surfaceContainerLow = Light.n2, surfaceContainer = Light.n3, surfaceContainerHigh = Light.n4, surfaceContainerHighest = Light.n5,
            outline = Light.n7, outlineVariant = Light.n6,
            secondary = Light.n8, onSecondary = Light.n0, secondaryContainer = Light.n4, onSecondaryContainer = Light.n9,
            tertiary = Light.n8, onTertiary = Light.n0, tertiaryContainer = Light.n4, onTertiaryContainer = Light.n9,
            inverseSurface = Light.n9, inverseOnSurface = Light.n1,
        )
    }
    return base.copy(
        primary = tone.primary, onPrimary = tone.onPrimary, primaryContainer = tone.primaryContainer, onPrimaryContainer = tone.onPrimaryContainer,
        inversePrimary = tone.inversePrimary, surfaceTint = tone.primary,
    )
}

/** Tighter corners than Material's defaults: ruled rows and hairlines read as a log, not as stacked pills. */
val TalktoShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp), small = RoundedCornerShape(8.dp), medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp), extraLarge = RoundedCornerShape(24.dp),
)
