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

    /**
     * The blur radius of each band in dp, band 0 (the tallest, reaching the panel's lower edge) first. Blurs stack, so a band's radius is the step the eye sees at its lower edge:
     * the tallest has the smallest ([maxDp]/[count], under 1 dp for the defaults) and each shorter one adds the same amount, so no edge is a line and the last edge is invisible.
     */
    fun bandRadii(count: Int, maxDp: Float): List<Float> = List(count) { maxDp * (it + 1) / count }

    /** The tint behind each band (0..[maxAlpha] of 255, never 0 because a blur needs a window that is not completely clear): the tallest, at the lower edge, is the faintest. */
    fun bandAlphas(count: Int, maxAlpha: Int): List<Int> = List(count) { maxOf(1, maxAlpha * (it + 1) / count) }

    /** The rows of the bubble's long-press menu: the start action a tap does *not* do (a tap that dictates offers "Save as note", a tap that saves a note offers "Dictate"), then Live type and Hide. */
    enum class MenuRow { Note, Dictate, LiveType, Hide }
    fun menuRows(tap: String): List<MenuRow> = listOf(if (tap == "note") MenuRow.Dictate else MenuRow.Note, MenuRow.LiveType, MenuRow.Hide)
    const val MENU_ROW_DP = 48
    const val MENU_PAD_DP = 16
    fun menuHeightDp(rows: Int): Int = rows * MENU_ROW_DP + MENU_PAD_DP
}
