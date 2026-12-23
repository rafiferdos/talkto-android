package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BubbleMathTest {
    @Test fun `a turned phone keeps the orb on its side`() {
        assertEquals(2400 - 200 - 16, BubbleMath.turnedX(x = 864, size = 200, oldW = 1080, newW = 2400, margin = 16), "parked right in portrait: right in landscape, not in the middle")
        assertEquals(16, BubbleMath.turnedX(x = 16, size = 200, oldW = 1080, newW = 2400, margin = 16))
        assertEquals(1080 - 200 - 16, BubbleMath.turnedX(x = 2184, size = 200, oldW = 2400, newW = 1080, margin = 16))
    }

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
    fun `the menu offers the start action the tap does not do, then Live type and Hide`() {
        assertEquals(listOf(BubbleMath.MenuRow.Note, BubbleMath.MenuRow.LiveType, BubbleMath.MenuRow.Meeting, BubbleMath.MenuRow.Hide), BubbleMath.menuRows("dictate"))
        assertEquals(listOf(BubbleMath.MenuRow.Dictate, BubbleMath.MenuRow.LiveType, BubbleMath.MenuRow.Meeting, BubbleMath.MenuRow.Hide), BubbleMath.menuRows("note"))
        assertEquals(4 * 48 + 16, BubbleMath.menuHeightDp(BubbleMath.menuRows("dictate").size))
    }
}
