package app.talkto.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

/**
 * Frosted glass, used in exactly two places: the bar at the top of a screen and the floating dock. Both blur what scrolls under them.
 * [rememberGlass] makes the state, [glassSource] marks the scrolling content, [glass] puts the blur on a bar. Below Android 12 Haze draws a plain scrim instead.
 */
@Composable fun rememberGlass(): HazeState = rememberHazeState()

fun Modifier.glassSource(state: HazeState): Modifier = hazeSource(state)

@Composable
fun Modifier.glass(state: HazeState, strength: Float = 0.62f, blur: Int = 22): Modifier {
    val tint = MaterialTheme.colorScheme.surface
    val style = remember(tint, strength, blur) {
        HazeBlurStyle {
            blurRadius(blur.dp)
            colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = strength))))
            noiseFactor(0.035f)
        }
    }
    return hazeBlur(input = HazeInput.Backdrop(state), style = style)
}

/** The hairline between rows of a log. */
@Composable fun ruleColor(): Color = MaterialTheme.colorScheme.outlineVariant
