package app.talkto.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Brush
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
 * Frosted glass, used in exactly two places: the bar at the top of a screen and the floating dock (both blur what scrolls under them), and one moment: the Tasks
 * page blurs its whole content while a recording runs (0.8 "recording focus", see DESIGN.md).
 * [rememberGlass] makes the state, [glassSource] marks the scrolling content, [glass] puts the blur on a bar. Below Android 12 Haze draws a plain scrim instead.
 */
@Composable fun rememberGlass(): HazeState = rememberHazeState()

fun Modifier.glassSource(state: HazeState): Modifier = hazeSource(state)

@Composable
fun Modifier.glass(state: HazeState, strength: Float = 0.62f, blur: Int = 22): Modifier {
    val tint = MaterialTheme.colorScheme.surface
    if (strength >= 0.9f) return background(tint)   // a blur nobody can see through a tint this strong still costs the GPU a pass over the screen every frame
    val style = remember(tint, strength, blur) {
        HazeBlurStyle {
            backgroundColor(tint)   // without an opaque backing the sharp content shows through under the blurred copy
            blurRadius(blur.dp)
            colorEffects(listOf(HazeColorEffect.tint(tint.copy(alpha = strength))))
            noiseFactor(0f)   // grain on a bar that stays put while the content moves under it reads as shimmering lines
        }
    }
    return hazeBlur(input = HazeInput.Backdrop(state), style = style)
}

/** The hairline between rows of a log. */
@Composable fun ruleColor(): Color = MaterialTheme.colorScheme.outlineVariant

/**
 * The lower edge of a glass bar, melted instead of cut: a short fade from the bar's tint to nothing, drawn just under the bar
 * (not inside it). Rows that scroll under a bar used to meet a hard blur edge plus a hairline, which flickered as they passed.
 */
@Composable
fun GlassEdge(modifier: Modifier = Modifier, strength: Float = 0.95f) {
    val tint = MaterialTheme.colorScheme.surface
    Box(modifier.fillMaxWidth().height(16.dp).background(Brush.verticalGradient(listOf(tint.copy(alpha = strength), tint.copy(alpha = strength * 0.4f), androidx.compose.ui.graphics.Color.Transparent))))
}
