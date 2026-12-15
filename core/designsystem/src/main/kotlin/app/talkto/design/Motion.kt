package app.talkto.design

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * Motion numbers in one place (the desktop's, carried over, tightened for a thumb). Rules: UI motion under 300 ms; springs for what a
 * finger moves or what has weight, tweens only for opacity and colour; nothing grows from scale 0; exits are faster than entrances;
 * no motion on repeated high-frequency actions; reduced motion (see [LocalReducedMotion]) turns springs into fades.
 */
object Motion {
    /** The desktop's ease-out, an already-visible default that decelerates. */
    val EaseOut = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    const val RISE_MS = 220
    const val FADE_MS = 150
    const val EXIT_MS = 140
    /** First-load stagger: 18 ms per card, at most [STAGGER_MAX] cards. */
    const val STAGGER_MS = 18
    const val STAGGER_MAX = 8
    const val RISE_DP = 12f
    /** Things appear from 92 % and fade in, never from zero. */
    const val POP_FROM = 0.92f

    fun <T> fade(ms: Int = FADE_MS): FiniteAnimationSpec<T> = tween(ms, easing = EaseOut)
    fun <T> rise(): FiniteAnimationSpec<T> = tween(RISE_MS, easing = EaseOut)
    fun <T> exit(): FiniteAnimationSpec<T> = tween(EXIT_MS, easing = EaseOut)

    /** For objects with weight: a card into the editor, the record button, a dragged card settling. A touch of overshoot (about 1.5 %), enough to feel alive without wobbling. */
    fun <T> weighty(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.8f, stiffness = 500f)

    /** For playful emphasis only (orb flash, a confirmed save). */
    fun <T> bouncy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.7f, stiffness = 400f)

    /** A spring when motion is allowed, a plain fade when the user turned animations off. */
    fun <T> adaptive(reduced: Boolean): FiniteAnimationSpec<T> = if (reduced) fade() else weighty()
}
