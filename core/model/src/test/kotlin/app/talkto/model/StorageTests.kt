package app.talkto.model

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class FileStoreTest {
    private val root = Files.createTempDirectory("talkto-files-").toFile()
    private val clock = Clock.fixed(Instant.parse("2026-12-12T11:30:05.123Z"), ZoneOffset.UTC)
    private val store = FileStore(root, clock, ZoneOffset.UTC) { "a1b2c3" }

    @AfterEach fun cleanUp() { root.deleteRecursively() }

    @Test
    fun `paths follow the desktop layout and are relative`() {
        assertEquals("images/2026/12/20261212-113005-a1b2c3.jpg", store.imagePath(".jpg"))
        assertEquals("audio/2026/12/20261212-113005-123.wav", store.dictationAudioPath())
        assertEquals("audio/notes/Please remind me-a1b2c3.wav", store.voiceNoteAudioPath("Please remind me"))
    }

    @Test
    fun `an odd extension or note name cannot smuggle a path in`() {
        assertEquals("images/2026/12/20261212-113005-a1b2c3.jpg", store.imagePath("../../x"))
        assertEquals("images/2026/12/20261212-113005-a1b2c3.png", store.imagePath("png"))
        assertEquals("audio/notes/x-a1b2c3.wav", store.voiceNoteAudioPath("../x"))
        assertEquals("audio/notes/voice note-a1b2c3.wav", store.voiceNoteAudioPath("///"))
    }

    @Test
    fun `resolve stays under the root`() {
        assertTrue(store.resolve("images/a.jpg").path.startsWith(root.path))
        for (bad in listOf("../x", "a/../../x", "/etc/passwd", "C:\\x", "a\\..\\..\\x", "")) {
            assertThrows(IllegalArgumentException::class.java, { store.resolve(bad) }, bad)
        }
    }

    @Test
    fun `a name that already exists is never handed out again`() {
        val hex = ArrayDeque(listOf("aaaaaa", "aaaaaa", "bbbbbb"))
        val s = FileStore(root, clock, ZoneOffset.UTC) { hex.removeFirst() }
        val first = s.imagePath(".jpg")
        s.file(first).writeText("x")
        assertEquals("images/2026/12/20261212-113005-bbbbbb.jpg", s.imagePath(".jpg"))   // aaaaaa again would overwrite the first
        s.file(store.dictationAudioPath()).writeText("x")
        assertEquals("audio/2026/12/20261212-113005-123-1.wav", store.dictationAudioPath())
    }

    @Test
    fun `a voice note name is cut without splitting an emoji`() {
        val name = "x".repeat(39) + "\uD83D\uDE00tail"
        val path = store.voiceNoteAudioPath(name)
        for (i in path.indices) if (path[i].isHighSurrogate()) assertTrue(i + 1 < path.length && path[i + 1].isLowSurrogate())
    }

    @Test
    fun `the safe-path rule is the one resolve enforces`() {
        for (ok in listOf("images/a.jpg", "audio/notes/x y.wav")) assertTrue(FileStore.isSafeRelative(ok), ok)
        for (bad in listOf("", "/a", "a/../b", "..", "C:\\x", "a\\b", "x:y")) assertFalse(FileStore.isSafeRelative(bad), bad)
    }

    @Test
    fun `file creates the folders and delete reports what it removed`() {
        val f = store.file("images/2026/12/a.jpg").also { it.writeText("x") }
        assertTrue(f.exists())
        store.file("audio/b.wav").writeText("y")
        assertEquals(2, store.delete(listOf("images/2026/12/a.jpg", "audio/b.wav", "missing.png", "../outside")))
        assertFalse(f.exists())
    }
}

class InterchangeTest {
    private val at = Instant.parse("2026-12-12T11:30:00.1234567Z")

    private fun snapshot() = Interchange.Snapshot(
        notes = listOf(
            Note.blank(NoteKind.List, at).copy(
                title = "Groceries", color = "Teal", pinned = true, sortOrder = 3, rev = 9, labels = listOf("home", "to do"),
                items = listOf(NoteItem(0, "milk", false), NoteItem(0, "eggs", true)), images = listOf("images/2026/12/a.jpg"),
                uid = "uid-1", sourceDictationId = 7, audioPath = "audio/notes/x.wav", enrichText = "[Calm]hi[/Calm]", tone = "Calm",
                trashedAt = at.plusSeconds(60), archived = false,
            ),
            Note.blank(NoteKind.Text, at).copy(uid = "uid-2", body = "plain \"quoted\" ✓ বাংলা", title = "", bodyHtml = "<p><b>plain</b></p>"),
        ),
        dictations = listOf(DictationRecord(7, at, 12_500, "raw", "text", listOf("Calm", "emphasis:hi"), "kitten-asr-small-enhanced", "audio/a.wav", 1300, "ok", null)),
        words = listOf(WordEntry("kitten asr", "Kitten-ASR")),
    )

    @Test
    fun `everything survives a round trip, including odd text and sub-second times`() {
        val s = snapshot()
        val back = Interchange.decode(Interchange.encode(s, at, "talkto-android 0.1.0"))
        assertEquals(s.notes, back.notes)
        assertEquals(s.dictations, back.dictations)
        assertEquals(s.words.map { it.find to it.replace }, back.words.map { it.find to it.replace })
    }

    @Test
    fun `the file names its format and carries the exporting app`() {
        val json = Interchange.encode(snapshot(), at, "talkto-android 0.1.0")
        assertTrue(json.contains("\"format\": \"talkto-export-v1\""), json.take(200))
        assertTrue(json.contains("talkto-android 0.1.0"))
    }

    @Test
    fun `unknown keys from a newer app are ignored and another format is refused`() {
        val extra = Interchange.encode(snapshot(), at, "x").replaceFirst("\"notes\"", "\"future\": 1, \"notes\"")
        assertEquals(2, Interchange.decode(extra).notes.size)
        assertThrows(IllegalArgumentException::class.java) { Interchange.decode("""{"format":"other","notes":[]}""") }
        assertThrows(IllegalArgumentException::class.java) { Interchange.decode("not json") }
    }

    @Test
    fun `a file from a writer that knows fewer fields still imports, with defaults`() {
        val minimal = """{"format":"talkto-export-v1","exportedUtc":"x","app":"desktop","notes":[
            {"title":"From the desktop","createdUtc":"2026-12-12T10:00:00.1234567Z","updatedUtc":"2026-12-12T10:00:00.1234567Z"}]}"""
        val n = Interchange.decode(minimal).notes.single()
        assertEquals("From the desktop", n.title)
        assertTrue(n.uid.isNotBlank())          // a file without uids gets fresh ones
        assertEquals(listOf(NoteKind.Text, 0, 0L), listOf(n.kind, n.sortOrder, n.rev))
        assertEquals(NoteColors.DEFAULT, n.color)
    }

    @Test
    fun `the format is checked first and every bad input is an IllegalArgumentException`() {
        val v2 = assertThrows(IllegalArgumentException::class.java) { Interchange.decode("""{"format":"talkto-export-v2","notes":"a new shape"}""") }
        assertTrue(v2.message!!.contains("unsupported"), v2.message)
        val badDate = """{"format":"talkto-export-v1","exportedUtc":"x","app":"a","notes":[{"createdUtc":"yesterday","updatedUtc":"x"}]}"""
        assertThrows(IllegalArgumentException::class.java) { Interchange.decode(badDate) }
        assertThrows(IllegalArgumentException::class.java) { Interchange.decode("""{"notes":[]}""") }
        assertThrows(IllegalArgumentException::class.java) { Interchange.decode("[]") }
    }

    @Test
    fun `paths that could leave the storage folder are dropped on import`() {
        val json = """{"format":"talkto-export-v1","exportedUtc":"x","app":"a","notes":[{"createdUtc":"2026-12-12T10:00:00Z","updatedUtc":"2026-12-12T10:00:00Z",
            "audioPath":"../../databases/talkto.db","images":["images/ok.jpg","/etc/passwd","C:\\x.png","a/../../b.png"]}],
            "dictations":[{"id":1,"createdUtc":"2026-12-12T10:00:00Z","audioPath":"..\\x.wav"}]}"""
        val s = Interchange.decode(json)
        assertNull(s.notes.single().audioPath)
        assertEquals(listOf("images/ok.jpg"), s.notes.single().images)
        assertNull(s.dictations.single().audioPath)
    }

    @Test
    fun `tasks that are each other's parent are both kept as tasks of their own`() {
        val b = Interchange.decode("""{"format":"talkto-export-v1","exportedUtc":"2026-12-23T00:00:00Z","app":"x","tasks":[{"title":"A","parent":1},{"title":"B","parent":0},{"title":"C","parent":0}]}""").board
        val id = { t: String -> b.tasks.single { it.title == t }.id }
        assertEquals(listOf(null, null, id("A")), listOf("A", "B", "C").map { t -> b.tasks.single { it.title == t }.parentId })
    }

    @Test
    fun `an empty export is valid`() {
        val back = Interchange.decode(Interchange.encode(Interchange.Snapshot(emptyList(), emptyList(), emptyList()), at, "x"))
        assertTrue(back.notes.isEmpty() && back.dictations.isEmpty() && back.words.isEmpty())
    }
}
