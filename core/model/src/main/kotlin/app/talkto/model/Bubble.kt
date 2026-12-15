package app.talkto.model

import kotlin.math.hypot

/** The floating bubble's positioning rules, in pixels, apart from any window code so they can be tested. */
object BubbleMath {
    /** The edge a released bubble settles on: the nearer side of the screen (the middle counts as right). */
    fun snapX(x: Int, size: Int, screenW: Int, margin: Int): Int = if (x + size / 2 < screenW / 2) margin else screenW - size - margin

    /** Keeps the bubble between the status bar and the navigation area. */
    fun clampY(y: Int, size: Int, screenH: Int, top: Int, bottom: Int): Int = y.coerceIn(top, maxOf(top, screenH - size - bottom))

    /** True when the bubble's centre is within the dismiss target's radius plus a third of the bubble, so it does not take a perfect aim. */
    fun overTarget(x: Int, y: Int, size: Int, targetX: Int, targetY: Int, radius: Int): Boolean =
        hypot((x + size / 2 - targetX).toDouble(), (y + size / 2 - targetY).toDouble()) <= radius + size / 3.0

    /** Where the bubble rests while the voice panel is open: centred, [bottom] above the screen's lower edge. */
    fun dockX(screenW: Int, size: Int): Int = (screenW - size) / 2
    fun dockY(screenH: Int, size: Int, bottom: Int): Int = screenH - bottom - size

    /** The voice panel's bands, tallest first: [count] windows anchored at the top that shrink evenly to one [count]th of [panelH]. Stacked blurs make the top the blurriest. */
    fun bandHeights(panelH: Int, count: Int): List<Int> = List(count) { panelH * (count - it) / count }
}
