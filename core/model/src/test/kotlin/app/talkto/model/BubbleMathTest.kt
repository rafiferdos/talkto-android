package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BubbleMathTest {
    @Test
    fun `a bubble let go in the left half goes to the left edge, in the right half to the right edge`() {
        assertEquals(16, BubbleMath.snapX(x = 100, size = 200, screenW = 1080, margin = 16))
        assertEquals(1080 - 200 - 16, BubbleMath.snapX(x = 600, size = 200, screenW = 1080, margin = 16))
    }

    @Test
    fun `a bubble exactly in the middle goes right`() {
        assertEquals(1080 - 200 - 16, BubbleMath.snapX(x = 440, size = 200, screenW = 1080, margin = 16))
    }

    @Test
    fun `the bubble never leaves the usable height`() {
        assertEquals(100, BubbleMath.clampY(y = -50, size = 200, screenH = 2400, top = 100, bottom = 120))
        assertEquals(2400 - 200 - 120, BubbleMath.clampY(y = 5000, size = 200, screenH = 2400, top = 100, bottom = 120))
        assertEquals(800, BubbleMath.clampY(y = 800, size = 200, screenH = 2400, top = 100, bottom = 120))
    }

    @Test
    fun `a screen shorter than the bubble still gives a position`() {
        assertEquals(50, BubbleMath.clampY(y = 10, size = 400, screenH = 300, top = 50, bottom = 50))
    }

    @Test
    fun `the bubble is over the dismiss target when its centre is close to it`() {
        // target centre (540, 2200), radius 80; bubble 200 wide: centre = x+100, y+100
        assertTrue(BubbleMath.overTarget(x = 440, y = 2100, size = 200, targetX = 540, targetY = 2200, radius = 80))
        assertTrue(BubbleMath.overTarget(x = 400, y = 2050, size = 200, targetX = 540, targetY = 2200, radius = 80))
        assertFalse(BubbleMath.overTarget(x = 100, y = 1000, size = 200, targetX = 540, targetY = 2200, radius = 80))
    }

    @Test
    fun `the docked bubble is centred above the bottom edge`() {
        assertEquals(492, BubbleMath.dockX(1080, 96)); assertEquals(1700, BubbleMath.dockY(1920, 96, 124))
    }

    @Test
    fun `blur bands shrink evenly and the last is one nth of the panel`() {
        assertEquals(listOf(1200, 1000, 800, 600, 400, 200), BubbleMath.bandHeights(1200, 6))
    }

    @Test
    fun `blur radii grow as the bands get shorter, the lowest edge is under 1 dp and no step is more than one nth of the maximum`() {
        val r = BubbleMath.bandRadii(16, 12f)
        assertEquals(16, r.size)
        assertTrue(r.first() <= 1f, "the tallest band, at the lower edge: ${r.first()}")
        assertEquals(12f, r.last(), 1e-4f)
        r.zipWithNext().forEach { (a, b) -> assertTrue(b > a, "$a then $b"); assertTrue(b - a <= 12f / 16 + 1e-4f, "step ${b - a}") }
        assertTrue(r.first() <= 12f / 16 + 1e-4f)   // the first edge is a step from nothing
    }

    @Test
    fun `the tint of the tallest band is the faintest and none is clear`() {
        val a = BubbleMath.bandAlphas(16, 10)
        assertEquals(1, a.first()); assertEquals(10, a.last())
        assertTrue(a.all { it >= 1 }); a.zipWithNext().forEach { (x, y) -> assertTrue(y >= x) }
    }

    @Test
    fun `the menu offers the start action the tap does not do, then Live type and Hide`() {
        assertEquals(listOf(BubbleMath.MenuRow.Note, BubbleMath.MenuRow.LiveType, BubbleMath.MenuRow.Hide), BubbleMath.menuRows("dictate"))
        assertEquals(listOf(BubbleMath.MenuRow.Dictate, BubbleMath.MenuRow.LiveType, BubbleMath.MenuRow.Hide), BubbleMath.menuRows("note"))
        assertEquals(3 * 48 + 16, BubbleMath.menuHeightDp(BubbleMath.menuRows("dictate").size))
    }
}
