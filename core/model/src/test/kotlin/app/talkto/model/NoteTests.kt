package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset
import kotlin.io.path.readText

private val zone = ZoneOffset.ofHoursMinutes(5, 30)
private val at = Instant.parse("2026-12-12T11:30:00Z")   // 17:00 at +05:30

class NoteTest {
    @Test
    fun `IsEmpty ignores whitespace but not an image or audio`() {
        assertTrue(Note.blank().isEmpty)
        assertTrue(Note.blank(NoteKind.List).copy(items = listOf(NoteItem(0, "  ", false))).isEmpty)
        assertFalse(Note.blank().copy(images = listOf("a.png")).isEmpty)
        assertFalse(Note.blank().copy(audioPath = "a.wav").isEmpty)
    }

    @Test
    fun `every note gets its own uid and the desktop order is the default`() {
        val a = Note.blank(); val b = Note.blank()
        assertNotEquals(a.uid, b.uid)
        assertEquals(0, a.sortOrder)
        assertEquals(0L, a.rev)
    }
}

class NoteColorsTest {
    @Test
    fun `text and secondary text are readable on every colour in both themes`() {
        for (dark in listOf(false, true)) for (name in NoteColors.names) {
            val bg = NoteColors.hex(name, dark)
            assertTrue(NoteColors.contrast(NoteColors.text(dark), bg) >= 4.5, "$name text dark=$dark")
            assertTrue(NoteColors.contrast(NoteColors.secondary(dark), bg) >= 4.5, "$name secondary dark=$dark")
        }
    }

    @Test
    fun `unknown names fall back to the default fill`() {
        assertEquals(NoteColors.hex("Default", true), NoteColors.hex("nope", true))
        assertEquals(NoteColors.hex("Default", false), NoteColors.hex(null, false))
        assertFalse(NoteColors.isKnown("nope"))
        assertTrue(NoteColors.isKnown("DarkBlue"))
    }

    @Test
    fun `the twelve colours keep the desktop names, order and hexes`() {
        assertEquals(listOf("Default", "Red", "Orange", "Yellow", "Green", "Teal", "Blue", "DarkBlue", "Purple", "Pink", "Brown", "Gray"), NoteColors.names)
        assertEquals("#F28B82", NoteColors.hex("Red", false))
        assertEquals("#5C2B29", NoteColors.hex("Red", true))
        assertEquals("#E8EAED", NoteColors.text(true))
    }
}

class NoteMarkdownTest {
    @Test
    fun `a checklist becomes a task list with the title and label tags`() {
        val n = Note.blank(NoteKind.List, at).copy(
            title = "Groceries", labels = listOf("home", "to do"), tone = "Happy",
            items = listOf(NoteItem(1, "milk", false), NoteItem(2, "eggs", true), NoteItem(3, "  ", false)),
        )
        val md = NoteMarkdown.render(n, zone)
        assertTrue(md.contains("tags: [talkto, home, to-do, Happy]"))
        assertTrue(md.contains("# Groceries"))
        assertTrue(md.contains("- [ ] milk\n- [x] eggs\n"))
        assertFalse(md.contains("- [ ] \n"))
    }

    @Test
    fun `frontmatter carries created and updated in local time with the offset`() {
        val n = Note.blank(NoteKind.Text, at).copy(body = "hello")
        val md = NoteMarkdown.render(n, zone)
        assertTrue(md.startsWith("---\ncreated: 2026-12-12T17:00:00+05:30\nupdated: 2026-12-12T17:00:00+05:30\n"))
        assertTrue(md.endsWith("---\n\nhello\n"))
    }

    @Test
    fun `export never overwrites and names the file after the note`() {
        val dir = Files.createTempDirectory("talkto-md-").toFile()
        try {
            val n = Note.blank(NoteKind.Text, at).copy(title = "Plan: v2?", body = "hello")
            val sink = DirectorySink(dir)
            val a = NoteMarkdown.export(n, sink, zone)
            val b = NoteMarkdown.export(n, sink, zone)
            assertNotEquals(a, b)
            assertEquals("2026-12-12 1700 - Plan v2.md", a)
            assertEquals("2026-12-12 1700 - Plan v2 (2).md", b)
            assertTrue(dir.toPath().resolve(a).readText().contains("hello"))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun `a note with no title is named after its first words, a list after its items`() {
        val text = Note.blank(NoteKind.Text, at).copy(body = "buy milk and eggs")
        assertEquals("2026-12-12 1700 - buy milk and eggs", NoteMarkdown.fileBaseName(text, zone))
        val list = Note.blank(NoteKind.List, at).copy(items = listOf(NoteItem(1, "milk", false), NoteItem(2, "eggs", false)))
        assertEquals("2026-12-12 1700 - milk eggs", NoteMarkdown.fileBaseName(list, zone))
        assertEquals("2026-12-12 1700 - note", NoteMarkdown.fileBaseName(Note.blank(NoteKind.Text, at), zone))
    }
}

class TrashPolicyTest {
    private val now = Instant.parse("2026-12-20T00:00:00Z")

    @Test
    fun `a note is purged only when it has been in the trash longer than seven days`() {
        assertFalse(TrashPolicy.isExpired(now.minusSeconds(6 * 86_400L), now))
        assertFalse(TrashPolicy.isExpired(now.minusSeconds(7 * 86_400L), now))   // exactly seven days: not yet (strictly older)
        assertTrue(TrashPolicy.isExpired(now.minusSeconds(7 * 86_400L + 1), now))
        assertTrue(TrashPolicy.isExpired(now.minusSeconds(8 * 86_400L), now))
    }

    @Test
    fun `the cutoff is now minus seven days`() {
        assertEquals(now.minusSeconds(7 * 86_400L), TrashPolicy.cutoff(now))
        assertEquals(7, TrashPolicy.RETENTION_DAYS)
    }
}
