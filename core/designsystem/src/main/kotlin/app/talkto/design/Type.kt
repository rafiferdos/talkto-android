package app.talkto.design

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// One family for everything (Operate surface): Roboto Flex, the variable face Material 3 Expressive is drawn for, subset to Latin and
// reduced to the opsz, wght and wdth axes (467 KB, OFL). Scripts it does not cover (Bengali, Arabic, CJK...) fall back to the system font.
// Two optical sizes: text sizes use the 14 pt master, display/headline/title-large use a larger one for finer large letters.
private fun family(opticalSize: Float) = FontFamily(
    listOf(300, 400, 500, 600, 700).map { w ->
        Font(
            R.font.roboto_flex,
            FontWeight(w),
            variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.opticalSizing(opticalSize.sp)),
        )
    },
)

private val TextFamily by lazy { family(14f) }
private val DisplayFamily by lazy { family(36f) }

/**
 * The Material 3 type scale, unchanged in sizes (never hand-pick a size per screen), with the family swapped in, on the
 * Expressive "emphasized" styles too, so Expressive components do not fall back to the system font.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
val TalktoTypography: Typography by lazy {
    val t = Typography()
    t.copy(
        displayLarge = t.displayLarge.copy(fontFamily = DisplayFamily),
        displayMedium = t.displayMedium.copy(fontFamily = DisplayFamily),
        displaySmall = t.displaySmall.copy(fontFamily = DisplayFamily),
        headlineLarge = t.headlineLarge.copy(fontFamily = DisplayFamily),
        headlineMedium = t.headlineMedium.copy(fontFamily = DisplayFamily),
        headlineSmall = t.headlineSmall.copy(fontFamily = DisplayFamily),
        titleLarge = t.titleLarge.copy(fontFamily = DisplayFamily),
        titleMedium = t.titleMedium.copy(fontFamily = TextFamily),
        titleSmall = t.titleSmall.copy(fontFamily = TextFamily),
        bodyLarge = t.bodyLarge.copy(fontFamily = TextFamily),
        bodyMedium = t.bodyMedium.copy(fontFamily = TextFamily),
        bodySmall = t.bodySmall.copy(fontFamily = TextFamily),
        labelLarge = t.labelLarge.copy(fontFamily = TextFamily),
        labelMedium = t.labelMedium.copy(fontFamily = TextFamily),
        labelSmall = t.labelSmall.copy(fontFamily = TextFamily),
        displayLargeEmphasized = t.displayLargeEmphasized.copy(fontFamily = DisplayFamily),
        displayMediumEmphasized = t.displayMediumEmphasized.copy(fontFamily = DisplayFamily),
        displaySmallEmphasized = t.displaySmallEmphasized.copy(fontFamily = DisplayFamily),
        headlineLargeEmphasized = t.headlineLargeEmphasized.copy(fontFamily = DisplayFamily),
        headlineMediumEmphasized = t.headlineMediumEmphasized.copy(fontFamily = DisplayFamily),
        headlineSmallEmphasized = t.headlineSmallEmphasized.copy(fontFamily = DisplayFamily),
        titleLargeEmphasized = t.titleLargeEmphasized.copy(fontFamily = DisplayFamily),
        titleMediumEmphasized = t.titleMediumEmphasized.copy(fontFamily = TextFamily),
        titleSmallEmphasized = t.titleSmallEmphasized.copy(fontFamily = TextFamily),
        bodyLargeEmphasized = t.bodyLargeEmphasized.copy(fontFamily = TextFamily),
        bodyMediumEmphasized = t.bodyMediumEmphasized.copy(fontFamily = TextFamily),
        bodySmallEmphasized = t.bodySmallEmphasized.copy(fontFamily = TextFamily),
        labelLargeEmphasized = t.labelLargeEmphasized.copy(fontFamily = TextFamily),
        labelMediumEmphasized = t.labelMediumEmphasized.copy(fontFamily = TextFamily),
        labelSmallEmphasized = t.labelSmallEmphasized.copy(fontFamily = TextFamily),
    )
}
