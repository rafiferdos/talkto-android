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

/** One nine-step ramp of neutrals: n0 is the deepest ground, n9 the text. */
class Ramp(val n0: Color, val n1: Color, val n2: Color, val n3: Color, val n4: Color, val n5: Color, val n6: Color, val n7: Color, val n8: Color, val n9: Color) {
    companion object {
        fun of(vararg hex: Long): Ramp { require(hex.size == 10); val c = hex.map { Color(0xFF000000 or it) }; return Ramp(c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9]) }
    }
}

/**
 * The themes: each one is an ink ramp (dark and light) plus the accent it starts with. They are the same lightness and chroma steps as Session,
 * with the hue rotated (docs/design/0.7.md section 12 has the measured ramps), so contrast is the same in every theme.
 * The only saturated colours in the app stay the accent (live and active state) and the tone colours of a voice note.
 */
enum class AppTheme(val id: String, val label: String, val accent: Accent, internal val dark: Ramp, internal val light: Ramp) {
    Session("session", "Session", Accent.Aurora,
        Ramp.of(0x090A0E, 0x0C0D12, 0x12141A, 0x171A21, 0x1E222B, 0x262B36, 0x2B303C, 0x5E6579, 0x9BA2B4, 0xE8EBF2),
        Ramp.of(0xFFFFFF, 0xF3F5F9, 0xF8F9FC, 0xEEF0F5, 0xE7EAF0, 0xDFE3EA, 0xD3D8E2, 0x7C8398, 0x4F566A, 0x14171E)),
    Harbour("harbour", "Harbour", Accent.Ocean,
        Ramp.of(0x070B0D, 0x090E11, 0x0F1519, 0x141B20, 0x1A242A, 0x212D34, 0x25323A, 0x546976, 0x92A5B1, 0xE5ECF1),
        Ramp.of(0xFFFFFF, 0xF1F6F8, 0xF3FAFF, 0xECF1F4, 0xE5EBEF, 0xDDE4E9, 0xCFDAE0, 0x718795, 0x445A67, 0x11181D)),
    Moss("moss", "Moss", Accent.Forest,
        Ramp.of(0x080B08, 0x0A0F0B, 0x101611, 0x151C17, 0x1C251E, 0x242E25, 0x28342A, 0x596B5C, 0x97A799, 0xE7EDE8),
        Ramp.of(0xFFFFFF, 0xF2F6F3, 0xF4FCF5, 0xEDF1EE, 0xE6ECE7, 0xDEE5DF, 0xD1DBD3, 0x768A79, 0x495C4D, 0x121914)),
    Plum("plum", "Plum", Accent.Violet,
        Ramp.of(0x0B090D, 0x0E0C11, 0x151319, 0x1C1820, 0x242029, 0x2D2834, 0x332D3A, 0x6A6175, 0xA69EB0, 0xECE9F1),
        Ramp.of(0xFFFFFF, 0xF6F4F8, 0xFBF8FF, 0xF1EFF4, 0xEBE9EF, 0xE4E1E9, 0xDAD6E0, 0x887F94, 0x5B5266, 0x19151D)),
    Ember("ember", "Ember", Accent.Amber,
        Ramp.of(0x0D0907, 0x110C09, 0x19130F, 0x201814, 0x29201A, 0x342821, 0x392D25, 0x756154, 0xB09E92, 0xF1E9E5),
        Ramp.of(0xFFFFFF, 0xF8F4F1, 0xFFF8F3, 0xF4EFEC, 0xEFE9E5, 0xE9E1DC, 0xE0D6CF, 0x947F71, 0x665245, 0x1D1511)),
    Rosewood("rosewood", "Rosewood", Accent.Rose,
        Ramp.of(0x0E0909, 0x120B0C, 0x191213, 0x201718, 0x2A1F20, 0x352729, 0x3B2C2D, 0x775E61, 0xB39C9E, 0xF2E8E9),
        Ramp.of(0xFFFFFF, 0xF9F3F4, 0xFFF7F8, 0xF5EEEF, 0xF0E8E9, 0xEAE0E1, 0xE1D4D6, 0x967C7F, 0x684F52, 0x1D1415));

    fun ramp(dark: Boolean) = if (dark) this.dark else light

    companion object {
        fun of(id: String?): AppTheme = entries.firstOrNull { it.id == id } ?: Session
    }
}

/** The ink scheme with the accent preset supplying only the primary roles. */
internal fun inkScheme(dark: Boolean, accent: Accent, theme: AppTheme = AppTheme.Session): ColorScheme {
    val r = theme.ramp(dark)
    val tone = dynamicColorScheme(seedColor = accent.seed, isDark = dark, style = PaletteStyle.TonalSpot)
    val base = if (dark) {
        darkColorScheme(
            background = r.n1, onBackground = r.n9, surface = r.n1, onSurface = r.n9, onSurfaceVariant = r.n8,
            surfaceVariant = r.n4, surfaceDim = r.n0, surfaceBright = r.n5,
            surfaceContainerLowest = r.n0, surfaceContainerLow = r.n2, surfaceContainer = r.n3, surfaceContainerHigh = r.n4, surfaceContainerHighest = r.n5,
            outline = r.n7, outlineVariant = r.n6,
            secondary = r.n8, onSecondary = r.n0, secondaryContainer = r.n5, onSecondaryContainer = r.n9,
            tertiary = r.n8, onTertiary = r.n0, tertiaryContainer = r.n5, onTertiaryContainer = r.n9,
            inverseSurface = r.n9, inverseOnSurface = r.n1, scrim = Color.Black,
        )
    } else {
        lightColorScheme(
            background = r.n1, onBackground = r.n9, surface = r.n1, onSurface = r.n9, onSurfaceVariant = r.n8,
            surfaceVariant = r.n4, surfaceDim = r.n5, surfaceBright = r.n0,
            surfaceContainerLowest = r.n0, surfaceContainerLow = r.n2, surfaceContainer = r.n3, surfaceContainerHigh = r.n4, surfaceContainerHighest = r.n5,
            outline = r.n7, outlineVariant = r.n6,
            secondary = r.n8, onSecondary = r.n0, secondaryContainer = r.n4, onSecondaryContainer = r.n9,
            tertiary = r.n8, onTertiary = r.n0, tertiaryContainer = r.n4, onTertiaryContainer = r.n9,
            inverseSurface = r.n9, inverseOnSurface = r.n1,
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
