package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WordDiffTest {
    private fun words(parts: List<DiffPart>, kind: DiffKind) = parts.filter { it.kind == kind }.flatMap { it.text.trim().split(Regex("\\s+")) }.filter { it.isNotEmpty() }

    @Test fun `same text is one unchanged part`() {
        val d = WordDiff.diff("hello there", "hello there")
        assertEquals(listOf(DiffPart("hello there ", DiffKind.Same)), d)
    }

    @Test fun `a replaced word is a deletion then an insertion`() {
        val d = WordDiff.diff("we meet on tuesday at three", "we meet on friday at three")
        assertEquals(listOf(DiffKind.Same, DiffKind.Delete, DiffKind.Insert, DiffKind.Same), d.map { it.kind })
        assertEquals(listOf("tuesday"), words(d, DiffKind.Delete))
        assertEquals(listOf("friday"), words(d, DiffKind.Insert))
    }

    @Test fun `dropped filler is only deletions`() {
        val d = WordDiff.diff("um so i think we should go", "I think we should go")
        assertEquals(listOf("um", "so", "i"), words(d, DiffKind.Delete))
        assertEquals(listOf("I"), words(d, DiffKind.Insert))
        assertEquals("I think we should go", WordDiff.after(d))
    }

    @Test fun `the after text is rebuilt from the same and inserted parts`() {
        val before = "buy milk then eggs and also bread and call the dentist"
        val after = "- Buy milk, eggs and bread\n- Call the dentist"
        assertEquals(after, WordDiff.after(WordDiff.diff(before, after)))
    }

    @Test fun `line breaks stay line breaks`() {
        val d = WordDiff.diff("a b", "a\nb")
        assertEquals("a\nb", WordDiff.after(d))
        assertFalse(d.any { it.text.contains(" \n") && it.kind != DiffKind.Delete })
    }

    @Test fun `empty before is all insertion and empty after is all deletion`() {
        assertEquals(listOf(DiffKind.Insert), WordDiff.diff("", "new words").map { it.kind })
        assertEquals(listOf(DiffKind.Delete), WordDiff.diff("old words", "").map { it.kind })
        assertTrue(WordDiff.diff("", "").isEmpty())
    }

    @Test fun `bangla words diff like any others`() {
        val d = WordDiff.diff("আমি কাল যাব", "আমি আজ যাব")
        assertEquals(listOf("কাল"), words(d, DiffKind.Delete)); assertEquals(listOf("আজ"), words(d, DiffKind.Insert))
    }

    @Test fun `a huge change falls back to one deletion and one insertion`() {
        val a = (1..3000).joinToString(" ") { "a$it" }; val b = (1..3000).joinToString(" ") { "b$it" }
        val d = WordDiff.diff(a, b)
        assertEquals(listOf(DiffKind.Delete, DiffKind.Insert), d.map { it.kind })
    }

    @Test fun `every deletion in a run comes before its insertions`() {
        val d = WordDiff.diff("one two three four five", "one 2 three 4 five")
        assertEquals(listOf(DiffKind.Same, DiffKind.Delete, DiffKind.Insert, DiffKind.Same, DiffKind.Delete, DiffKind.Insert, DiffKind.Same), d.map { it.kind })
    }
}

class RefineStylesTest {
    private fun s(id: String) = RefineStyle(id, "Name $id", "✨", "Do $id")

    @Test fun `styles survive being stored and read back`() {
        val list = listOf(s("a"), RefineStyle("b", "বাংলা", "🙂", "Say it in \"quotes\"\nand lines"))
        assertEquals(list, RefineStyles.parse(RefineStyles.encode(list)))
    }

    @Test fun `bad or empty storage reads as no styles`() {
        assertEquals(emptyList<RefineStyle>(), RefineStyles.parse(null))
        assertEquals(emptyList<RefineStyle>(), RefineStyles.parse("not json"))
        assertEquals(emptyList<RefineStyle>(), RefineStyles.parse("[{\"id\":\"x\",\"name\":\"\",\"emoji\":\"a\",\"prompt\":\"p\"}]"))
    }

    @Test fun `make needs a name and an instruction and keeps one emoji`() {
        assertNull(RefineStyles.make("1", " ", "🙂", "p")); assertNull(RefineStyles.make("1", "n", "🙂", " "))
        assertEquals("🙂", RefineStyles.make("1", "n", "🙂😀", "p")!!.emoji)
        assertEquals("👩‍💻", RefineStyles.make("1", "n", "👩‍💻x", "p")!!.emoji)
        assertEquals(RefineStyles.DEFAULT_EMOJI, RefineStyles.make("1", "n", "", "p")!!.emoji)
        assertEquals(24, RefineStyles.make("1", "x".repeat(40), "", "p")!!.name.length)
    }

    @Test fun `upsert adds then replaces, and stops at the limit`() {
        var l = RefineStyles.upsert(emptyList(), s("a"))
        l = RefineStyles.upsert(l, s("b"))
        l = RefineStyles.upsert(l, s("a").copy(name = "Renamed"))
        assertEquals(listOf("Renamed", "Name b"), l.map { it.name })
        val full = (1..RefineStyles.MAX).map { s("$it") }
        assertEquals(full, RefineStyles.upsert(full, s("extra")))
    }

    @Test fun `delete and move keep the rest in order`() {
        val l = listOf(s("a"), s("b"), s("c"))
        assertEquals(listOf("a", "c"), RefineStyles.delete(l, "b").map { it.id })
        assertEquals(listOf("b", "c", "a"), RefineStyles.move(l, 0, 2).map { it.id })
        assertEquals(listOf("c", "a", "b"), RefineStyles.move(l, 2, 0).map { it.id })
        assertEquals(l, RefineStyles.move(l, 0, 5))
    }

    @Test fun `new ids differ`() { assertTrue(RefineStyles.newId() != RefineStyles.newId()) }
}

class RefineActionsTest {
    @Test fun `every action but tasks has an instruction`() {
        for (a in RefineAction.entries) if (a == RefineAction.Tasks) assertNull(RefineActions.prompt(a, "hi")) else assertTrue(RefineActions.prompt(a, "hi")!!.length > 40, a.name)
    }

    @Test fun `translate goes to english from bangla and to bangla from anything else`() {
        assertTrue(RefineActions.prompt(RefineAction.Translate, "আমি কাল যাব")!!.contains("into English"))
        assertTrue(RefineActions.prompt(RefineAction.Translate, "I will go tomorrow")!!.contains("Bangla"))
        assertTrue(RefineActions.isBangla("আমি go")); assertFalse(RefineActions.isBangla("I go আ"))
        assertFalse(RefineActions.isBangla("123 !!"))
    }

    @Test fun `the custom instruction carries the user's words and no dictation tag`() {
        val p = RefineActions.custom("  make it rhyme ")
        assertTrue(p.contains("\"make it rhyme\"")); assertFalse(p.contains(CleanupStyles.TAG))
    }

    @Test fun `only a translation asks for a bigger output`() {
        assertNotNull(RefineActions.budget(RefineAction.Translate, "x".repeat(100)))
        assertEquals(256, RefineActions.budget(RefineAction.Translate, "hi")); assertEquals(2048, RefineActions.budget(RefineAction.Translate, "x".repeat(5000)))
        assertNull(RefineActions.budget(RefineAction.Polish, "hi")); assertNull(RefineActions.budget(null, "hi"))
    }
}
