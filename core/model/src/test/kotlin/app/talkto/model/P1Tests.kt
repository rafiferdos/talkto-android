package app.talkto.model

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Instant

/** 0.7 P1: the HTML of appended words, a recording that grows, and the new fields in the export. */
class P1Tests {
    @Test fun plain_text_becomes_escaped_paragraphs() {
        assertEquals("<p>a &amp; b</p><p>&lt;x&gt;</p>", RichHtml.ofPlain("a & b\n<x>"))
    }

    @Test fun appended_words_land_after_the_existing_html_as_a_new_paragraph() {
        assertEquals("<p><b>Monday</b> was fine.</p><p>I am angry</p>", RichHtml.appendPlain("<p><b>Monday</b> was fine.</p>\n", "I am angry"))
        assertEquals("<p>first</p>", RichHtml.appendPlain(null, "first"))
    }

    @Test fun a_clip_added_to_a_wav_keeps_every_sample_of_both() {
        val a = ByteArray(200) { (it * 7).toByte() }.also { it[1] = 0x12; it[199] = 0x7F }
        val b = ByteArray(100) { (it * 3).toByte() }
        val joined = Wav.concat(Wav.toWavBytes(a), b)
        assertArrayEquals(a + b, Wav.pcmOf(joined))
        assertEquals(150, (Wav.parse(joined).samples.size))
    }

    @Test fun the_export_carries_a_notes_model_and_language_and_the_tasks() {
        val at = Instant.parse("2026-12-16T10:00:00Z")
        val note = Note.blank(now = at).copy(title = "t", body = "b", model = "kitten-asr-small-enhanced", language = "en", uid = "u1")
        val task = Task(-1, "Buy milk", "2 litres", 1_800_000_000_000, true, 1_800_000_000_000, "weekly", 2, null, 5, 6, null, 3, labels = listOf("errands"), reminders = listOf(Reminder(offsetMin = 30)))
        val back = Interchange.decode(Interchange.encode(Interchange.Snapshot(listOf(note), emptyList(), emptyList(), TaskBoard(listOf(task))), at, "x"))
        assertEquals("kitten-asr-small-enhanced", back.notes.single().model)
        assertEquals("en", back.notes.single().language)
        assertEquals(task, back.tasks.single())
    }

    @Test fun a_dictations_tone_marks_and_origin_survive_the_export() {
        val at = Instant.parse("2026-12-16T10:00:00Z")
        val d = DictationRecord(3, at, 900, "raw", "text", listOf("Calm"), "m", null, 5, "ok", null, "[Calm]text[/Calm]", "keyboard")
        // a made-up backup cannot name another file of the app: deleting the row would delete that file
        for (bad in listOf("meetings/a.wav", "models/sherpa/x.onnx", "datastore/x", "audio/../models/x")) assertNull(Interchange.decode(Interchange.encode(Interchange.Snapshot(emptyList(), listOf(d.copy(audioPath = bad)), emptyList()), at, "x")).dictations.single().audioPath, bad)
        val back = Interchange.decode(Interchange.encode(Interchange.Snapshot(emptyList(), listOf(d), emptyList()), at, "x")).dictations.single()
        assertEquals("[Calm]text[/Calm]", back.enrichText); assertEquals("keyboard", back.origin)
    }

    @Test fun an_older_export_without_tasks_or_model_still_reads() {
        val old = """{"format":"talkto-export-v1","exportedUtc":"2026-12-01T00:00:00Z","app":"x","notes":[{"title":"a","createdUtc":"2026-12-01T00:00:00Z","updatedUtc":"2026-12-01T00:00:00Z"}]}"""
        val s = Interchange.decode(old)
        assertEquals(null, s.notes.single().model); assertEquals(0, s.tasks.size)
    }
}
