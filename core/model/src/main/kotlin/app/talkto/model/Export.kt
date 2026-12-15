package app.talkto.model

import java.io.File
import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where exported files go. [create] must be atomic and return false when a file of that name exists (never overwrite). */
interface ExportSink {
    fun create(name: String, bytes: ByteArray): Boolean
}

/** A plain folder (tests, and app storage); the phone's picked Obsidian folder uses a Storage Access Framework sink in `:core:data`. */
class DirectorySink(private val dir: File) : ExportSink {
    override fun create(name: String, bytes: ByteArray): Boolean {
        dir.mkdirs()
        return try {
            Files.newOutputStream(dir.toPath().resolve(name), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE).use { it.write(bytes) }
            true
        } catch (_: FileAlreadyExistsException) {
            false
        }
    }
}

/** One dictation, as the desktop stores it in `dictations`. */
data class DictationRecord(
    val id: Long,
    val createdAt: Instant,
    val durationMs: Long,
    val rawText: String,
    val text: String,
    val tags: List<String>,
    val model: String,
    val audioPath: String?,
    val latencyMs: Long,
    val status: String,
    val error: String?,
    /** Kitten's annotated text with the tone tags (null for older records and for desktop imports). */
    val enrichText: String? = null,
    /** Where it was dictated: "app", "bubble", "keyboard" or "tile". */
    val origin: String = "app",
)

private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmm", Locale.ROOT)
private val iso = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx", Locale.ROOT)

private val tagUnsafe = Regex("[^\\p{L}\\p{N}_/-]+")

/** An Obsidian tag: letters, digits, `_`, `/` and `-` only, so a label like "work, home" or "q]" cannot break the YAML list. May be empty. */
private fun cleanTag(t: String) = t.replace(tagUnsafe, "-").trim('-')

private fun tagList(tags: Iterable<String>): List<String> {
    val out = mutableListOf("talkto")
    for (t in tags) cleanTag(t).let { clean -> if (clean.isNotEmpty() && out.none { it.equals(clean, ignoreCase = true) }) out += clean }
    return out
}

private const val MAX_EXPORT_NAMES = 1000

/** Tries "name.md", "name (2).md", ... until the sink accepts one; returns the name used. */
private fun createUnique(sink: ExportSink, baseName: String, markdown: String): String {
    val bytes = markdown.toByteArray(Charsets.UTF_8)
    for (k in 1..MAX_EXPORT_NAMES) {
        val name = baseName + (if (k == 1) "" else " ($k)") + ".md"
        if (sink.create(name, bytes)) return name
    }
    // A sink that says "exists" 1000 times in a row is failing for another reason (access revoked, disk full).
    throw IOException("Could not create an export file in the chosen folder.")
}

/** Writes one dictation as an Obsidian-friendly Markdown note. */
object MarkdownExporter {
    fun export(r: DictationRecord, sink: ExportSink, zone: ZoneId = ZoneId.systemDefault()): String {
        val local = r.createdAt.atZone(zone)
        val tags = tagList(r.tags)
        val seconds = DecimalFormat("0.###", DecimalFormatSymbols(Locale.ROOT)).format(r.durationMs / 1000.0)
        val md = buildString {
            append("---\n")
            append("created: ").append(iso.format(local)).append('\n')
            append("duration: ").append(seconds).append('\n')
            append("model: ").append(r.model).append('\n')
            append("tags: [").append(tags.joinToString(", ")).append("]\n")
            append("---\n\n")
            append(r.text.trim()).append('\n')
        }
        return createUnique(sink, "${stamp.format(local)} - ${slug(r.text)}", md)
    }

    /** The first seven words, without characters a file name cannot hold, at most 60 characters. */
    fun slug(text: String, fallback: String = "dictation"): String {
        val invalid = "<>:\"/\\|?*"
        var s = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.take(7)
            .map { w -> w.filter { it !in invalid && !it.isISOControl() } }
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        if (s.length > 60) s = s.substring(0, 60)
        s = s.trimEnd(' ', '.')
        return s.ifEmpty { fallback }
    }
}

/** Writes one note as an Obsidian-friendly Markdown file (checklists become task lists). */
object NoteMarkdown {
    fun render(n: Note, zone: ZoneId = ZoneId.systemDefault()): String {
        val tags = tagList(n.labels + listOfNotNull(n.tone))
        return buildString {
            append("---\n")
            append("created: ").append(iso.format(n.createdAt.atZone(zone))).append('\n')
            append("updated: ").append(iso.format(n.updatedAt.atZone(zone))).append('\n')
            append("tags: [").append(tags.joinToString(", ")).append("]\n")
            append("---\n\n")
            if (n.title.isNotBlank()) append("# ").append(n.title.trim()).append("\n\n")
            if (n.kind == NoteKind.List) {
                for (i in n.items.filter { it.text.isNotBlank() }) append(if (i.checked) "- [x] " else "- [ ] ").append(i.text.trim()).append('\n')
            } else append(n.body.trim()).append('\n')
        }
    }

    fun fileBaseName(n: Note, zone: ZoneId = ZoneId.systemDefault()): String {
        val lead = when {
            n.title.isNotBlank() -> n.title
            n.kind == NoteKind.List -> n.items.joinToString(" ") { it.text }
            else -> n.body
        }
        return "${stamp.format(n.updatedAt.atZone(zone))} - ${MarkdownExporter.slug(lead, "note")}"
    }

    /** Saves the note through the sink and returns the file name. Never overwrites an existing file. */
    fun export(n: Note, sink: ExportSink, zone: ZoneId = ZoneId.systemDefault()): String =
        createUnique(sink, fileBaseName(n, zone), render(n, zone))
}
