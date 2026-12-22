package app.talkto.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpineTest {
    @Test fun many_stretches_stay_inside_a_short_row() {
        val h = spineHeights(List(12) { it + 1 }, height = 100f, gap = 3f, floor = 9f)
        assertEquals(100f, h.sum() + 3f * 11, 0.01f)
        assertTrue(h.all { it > 0f })
    }

    @Test fun short_stretches_keep_the_floor_while_there_is_room() {
        val h = spineHeights(listOf(1, 99), height = 200f, gap = 3f, floor = 9f)
        assertTrue(h[0] >= 9f)
        assertEquals(200f, h.sum() + 3f, 0.01f)
    }
}
