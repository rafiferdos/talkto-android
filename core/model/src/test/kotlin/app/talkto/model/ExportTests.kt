package app.talkto.model

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class MarkdownExporterTest {
    private val dir = File(Files.createTempDirectory("talkto-md-").toFile(), UUID.randomUUID().toString().take(8))
    private val zone = ZoneOffset.ofHoursMinutes(5, 30)
    private val at = Instant.parse("2026-12-12T11:30:00Z")   // 17:00 local

    @AfterEach fun cleanUp() { dir.parentFile.deleteRecursively() }

    private fun rec(text: String, tags: List<String> = emptyList()) =
        DictationRecord(7, at, 12_500, text, text, tags, "kitten-asr-small-enhanced", null, 1300, "ok", null)

    private fun read(name: String) = File(dir, name).readText().replace("\r\n", "\n")

    @Test
    fun `creates the folder and names the file from local time and first words`() {
        val name = MarkdownExporter.export(rec("Please remind me to send the report to Sarah today"), DirectorySink(File(dir, "vault/inbox")), zone)
        assertEquals("2026-12-12 1700 - Please remind me to send the report.md", name)
        assertTrue(File(dir, "vault/inbox/$name").exists())
    }

    @Test
    fun `content has frontmatter and body`() {
        val name = MarkdownExporter.export(rec("Hello there.", listOf("Calm", "emphasis:there")), DirectorySink(dir), zone)
        val md = read(name)
        assertTrue(md.startsWith("---\n"))
        assertTrue(md.contains("created: 2026-12-12T17:00:00+05:30"))
        assertTrue(md.contains("duration: 12.5"))
        assertTrue(md.contains("model: kitten-asr-small-enhanced"))
        assertTrue(md.contains("tags: [talkto, Calm, emphasis-there]"))
        assertTrue(md.endsWith("---\n\nHello there.\n"))
    }

    @Test
    fun `invalid filename characters are removed`() {
        val name = MarkdownExporter.export(rec("what: is <this> | a \"test\"? yes/no\\maybe*"), DirectorySink(dir), zone)
        assertTrue(name.none { it in "<>:\"/\\|?*" }, name)
        assertTrue(File(dir, name).exists())
    }

    @Test
    fun `an existing file is never overwritten`() {
        val sink = DirectorySink(dir)
        val names = List(3) { MarkdownExporter.export(rec("same words here"), sink, zone) }
        assertEquals(3, names.toSet().size)
        assertTrue(names[1].endsWith(" (2).md"))
        assertTrue(names[2].endsWith(" (3).md"))
    }

    @Test
    fun `empty text gets a fallback name`() {
        assertTrue(MarkdownExporter.export(rec(""), DirectorySink(dir), zone).contains("dictation"))
    }

    @Test
    fun `very long text gives a short filename`() {
        val name = MarkdownExporter.export(rec(List(30) { "supercalifragilistic" }.joinToString(" ")), DirectorySink(dir), zone)
        assertTrue(name.length < 120)
    }

    @Test
    fun `a sink that keeps refusing makes the export fail instead of spinning`() {
        val refusing = object : ExportSink { override fun create(name: String, bytes: ByteArray) = false }
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException::class.java) { MarkdownExporter.export(rec("hello"), refusing, zone) }
    }

    @Test
    fun `tags with commas or brackets cannot break the front matter`() {
        val name = MarkdownExporter.export(rec("hi", listOf("work, home", "q]", "  ", "Calm", "calm", "emphasis:couldn't")), DirectorySink(dir), zone)
        assertTrue(read(name).contains("tags: [talkto, work-home, q, Calm, emphasis-couldn-t]\n"), read(name))
    }

    @Test
    fun `slug keeps at most seven words, drops control characters and trailing dots`() {
        assertEquals("a b c d e f g", MarkdownExporter.slug("a b c d e f g h i j", "x"))
        assertEquals("tab ed", MarkdownExporter.slug("tab\u0007 ed...", "x"))
        assertEquals("x", MarkdownExporter.slug("???", "x"))
        assertFalse(MarkdownExporter.slug("a".repeat(90), "x").length > 60)
    }
}
