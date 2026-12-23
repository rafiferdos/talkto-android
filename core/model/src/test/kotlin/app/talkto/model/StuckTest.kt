package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StuckTest {
    @Test fun `a model that got stuck is cut short and the words around it stay`() {
        assertEquals("Well no, no, no, This is it.", Stuck.cut("Well " + "no, ".repeat(44) + "This is it."))
        assertEquals("Thank you. Thank you. Thank you.", Stuck.cut("Thank you. ".repeat(12)))
        assertEquals("না না না ঠিক আছে", Stuck.cut("না ".repeat(20) + "ঠিক আছে"))
    }

    @Test fun `a dot alone is nothing`() { for (s in listOf(".", " . ", "...", "-")) assertEquals("", Stuck.cut(s)); assertEquals("5", Stuck.cut("5")) }

    @Test fun `what a person says stays as it was`() {
        for (s in listOf("", "no, no, no, no, no", "ha ha ha ha ha ha", "five five five five one two", "0 0 0 0 0 0 0 0 0 0 1", "It was very, very, very good.")) assertEquals(s, Stuck.cut(s))
    }

    @Test fun `a long text takes no time`() {
        val t = (1..4000).joinToString(" ") { "word${it % 97}" }; val at = System.nanoTime()
        assertEquals(t, Stuck.cut(t)); assert(System.nanoTime() - at < 2_000_000_000)
    }
}
