package app.talkto.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private fun fixture(name: String) = object {}.javaClass.getResource("/fixtures/$name")!!.readText()

class AnnotatedTranscriptTest {
    @Test
    fun `a real engine response becomes text, pauses, a delivery span and an accent`() {
        val root = Json.parseToJsonElement(fixture("resp-small-10s.verbose.json")).jsonObject
        val enrich = root["segments"]!!.jsonArray[0].jsonObject["enrich_text"]!!.jsonPrimitive.content
        val t = AnnotatedTranscript.parse(enrich)

        assertEquals("american-english", t.accent)
        assertEquals(2, t.tokens.count { it.kind == ToneKind.Pause })
        assertTrue(t.tokens.any { it.kind == ToneKind.Text && it.delivery == "Calm" && it.text == "clock." })
        assertTrue(t.plainText().startsWith("Please remind me to send the quarterly report"))
        assertFalse(t.plainText().contains("["))
        assertTrue(t.hasAnnotations)
        assertNull(t.dominantTone) // one word tagged Calm is noise, not a mood
    }

    @Test
    fun `the documented example nests emotion and delivery and marks emphasis`() {
        val t = AnnotatedTranscript.parse("[Sad][Whispering]I'm ((sorry)) about that[/Whispering][/Sad] [Accent='british-english']")
        val sorry = t.tokens.single { it.text == "sorry" }
        assertEquals(Triple("Sad", "Whispering", 2), Triple(sorry.emotion, sorry.delivery, sorry.emphasis))
        t.tokens.filter { it.text.trim().isNotEmpty() }.forEach { assertEquals("Sad", it.emotion) }
        assertEquals("Sad", t.dominantTone)
        assertEquals("british-english", t.accent)
        assertEquals("I'm sorry about that", t.plainText().replace("  ", " "))
    }

    @Test
    fun `non-verbal sounds and pauses are tokens, not text`() {
        val t = AnnotatedTranscript.parse("Well [Sigh] okay [Pause_long] then [Laugh]")
        assertEquals(
            listOf(ToneKind.Text, ToneKind.Event, ToneKind.Text, ToneKind.Pause, ToneKind.Text, ToneKind.Event),
            t.tokens.map { it.kind },
        )
        assertEquals("Sigh", t.tokens[1].text)
        assertEquals("long", t.tokens[3].text)
        assertEquals("Well  okay  then", t.plainText())
    }

    @Test
    fun `an emotion outranks a longer calm span of similar size`() {
        assertEquals("Happy", AnnotatedTranscript.parse("[Calm]one two three[/Calm] [Happy]great news today[/Happy]").dominantTone)
    }

    @Test
    fun `calm over several words counts as the tone`() {
        assertEquals("Calm", AnnotatedTranscript.parse("[Calm]all quiet here now[/Calm]").dominantTone)
    }

    @Test
    fun `plain text has no annotations and ordinary parentheses survive`() {
        val t = AnnotatedTranscript.parse("It costs (about ten dollars) in total")
        assertFalse(t.hasAnnotations)
        assertEquals("It costs (about ten dollars) in total", t.plainText())
    }

    @Test
    fun `unknown tags stay visible and empty input is fine`() {
        assertTrue(AnnotatedTranscript.parse("a [Weird] b").plainText().contains("[Weird]"))
        val e = AnnotatedTranscript.parse(null)
        assertTrue(e.tokens.isEmpty())
        assertNull(e.accent)
    }
}

class TranscriptionParserTest {
    @Test
    fun `parses the real engine verbose json`() {
        val r = TranscriptionParser.parse(fixture("resp-small-10s.verbose.json"))
        assertTrue(r.text.startsWith("Please remind me to send the quarterly report to Sarah"))
        assertFalse(r.text.contains("["))
        assertTrue(r.enrichText.contains("[Calm]"))
        assertEquals("american-english", r.accent)
        assertTrue("Calm" in r.tags)
        assertTrue(r.tags.none { it.startsWith("Pause") })
        assertEquals(9.855, r.durationSeconds, 0.001)
    }

    @Test
    fun `the in-process json puts the annotations in fields, and gives the same result as the server shape`() {
        val server = TranscriptionParser.parse(fixture("resp-small-10s.verbose.json"))
        val jni = TranscriptionParser.parse(fixture("jni-small-synthetic.json"), audioSeconds = 9.855)
        assertEquals(server.text, jni.text)
        assertEquals(server.enrichText, jni.enrichText)
        assertEquals(server.accent, jni.accent)
        assertEquals(server.tags, jni.tags)
        assertEquals(9.855, jni.durationSeconds, 0.001)
    }

    @Test
    fun `a field accent is used when the enriched text carries none`() {
        val json = """{"text":"hi there","segments":[],"fields":[{"text":"hi there","accent":"scottish-english","enrich_text":"[Calm]hi there[/Calm]"}]}"""
        assertEquals("scottish-english", TranscriptionParser.parse(json).accent)
    }

    @Test
    fun `tiny returns only text and language so there are no tags`() {
        val r = TranscriptionParser.parse("""{"text":"hello world","segments":[],"fields":[{"text":"hello world","language":"English"}]}""")
        assertEquals("hello world", r.text)
        assertEquals("hello world", r.enrichText)
        assertTrue(r.tags.isEmpty())
        assertNull(r.accent)
    }

    @Test
    fun `plain json has text and no tags`() {
        val r = TranscriptionParser.parse("""{"effective":{"model":"x"},"text":"hello world"}""")
        assertEquals("hello world", r.text)
        assertEquals("hello world", r.enrichText)
        assertTrue(r.tags.isEmpty())
        assertNull(r.accent)
    }

    @Test
    fun `extracts emotion, delivery, events and emphasis from the markup`() {
        val json = """
        {"text":"I'm sorry, but I couldn't stop thinking.",
         "segments":[{"enrich_text":"[Sad][Whispering]I'm (sorry), but I ((couldn't)) stop (thinking).[/Whispering][/Sad] [Sigh] [Accent='british-english']"}]}
        """
        val r = TranscriptionParser.parse(json)
        assertEquals("I'm sorry, but I couldn't stop thinking.", r.text)
        assertEquals("british-english", r.accent)
        assertEquals(listOf("Sad", "Whispering", "Sigh", "emphasis:sorry", "emphasis:couldn't", "emphasis:thinking"), r.tags)
    }

    @Test
    fun `multiple segments are joined`() {
        val r = TranscriptionParser.parse("""{"text":"a b","segments":[{"enrich_text":"[Calm]a[/Calm]"},{"enrich_text":"[Calm]b[/Calm]"}]}""")
        assertEquals(listOf("Calm"), r.tags)
        assertTrue(r.enrichText.contains("a"))
        assertTrue(r.enrichText.contains("b"))
    }

    @Test
    fun `missing text falls back to segment text or empty`() {
        assertEquals("seg", TranscriptionParser.parse("""{"segments":[{"text":"seg"}]}""").text)
        assertEquals("", TranscriptionParser.parse("{}").text)
    }

    @Test
    fun `invalid json throws EngineException`() {
        assertThrows(EngineException::class.java) { TranscriptionParser.parse("not json") }
        assertThrows(EngineException::class.java) { TranscriptionParser.parse("[1,2]") }
    }

    @Test
    fun `an error that is a plain string, or an object missing a field, is still an error`() {
        val s = assertThrows(EngineException::class.java) { TranscriptionParser.parse("""{"error":"out of memory"}""") }
        assertTrue(s.message!!.contains("out of memory"))
        val o = assertThrows(EngineException::class.java) { TranscriptionParser.parse("""{"error":{"message":"bad clip"}}""") }
        assertEquals("bad clip", o.message)
        assertEquals("", TranscriptionParser.parse("""{"error":null,"text":""}""").text)   // null is no error
    }

    @Test
    fun `parentheses around several words are plain text, not an emphasis tag`() {
        val r = TranscriptionParser.parse("""{"text":"call me (the other number) later"}""")
        assertTrue(r.tags.isEmpty(), "${r.tags}")
        assertEquals(listOf("emphasis:now"), TranscriptionParser.parse("""{"text":"do it (now)"}""").tags)
    }

    @Test
    fun `an error body is reported with code and hint`() {
        val ex = assertThrows(EngineException::class.java) {
            TranscriptionParser.parse("""{"error":{"code":"model_not_pulled","hint":"run multimodal pull x","message":"x is not pulled"}}""")
        }
        assertTrue(ex.message!!.contains("model_not_pulled"))
        assertTrue(ex.message!!.contains("x is not pulled"))
    }
}
