package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PhoneScoreTest {
    @Test fun `errors are counted on words and characters after normalising`() {
        assertEquals(0.0, ErrorRate.wer("Hello, World!", "hello world"))
        assertEquals(50.0, ErrorRate.wer("one two three four", "one three four five"))   // one deleted, one inserted
        assertEquals(100.0, ErrorRate.wer("one two", ""))
        assertEquals(0.0, ErrorRate.cer("১২ টা।", "12 টা"))
        assertEquals(25.0, ErrorRate.cer("abcd", "abxd"))
    }

    @Test fun `the score is 60 accuracy 30 speed 10 memory`() {
        val perfect = PhoneScore.of(ModelMeasure(rtfx = 20.0, peakMb = 0, wer = 0.0), 8000)
        assertEquals(100, perfect.value); assertTrue(perfect.accuracyMeasured)
        assertEquals(40, PhoneScore.of(ModelMeasure(rtfx = 20.0, peakMb = 0, wer = 40.0), 8000).value)
        assertEquals(60, PhoneScore.of(ModelMeasure(rtfx = 0.0, peakMb = 4000, wer = 0.0), 8000).value)
        // Bangla is scored on characters; a model with both is scored on the mean of the two
        assertEquals(70, PhoneScore.of(ModelMeasure(rtfx = 20.0, peakMb = 0, cer = 12.5), 8000).value)
        assertEquals(85, PhoneScore.of(ModelMeasure(rtfx = 20.0, peakMb = 0, wer = 0.0, cer = 12.5), 8000).value)
    }

    @Test fun `a model with no clip in its language is scored on speed and memory and says so`() {
        val s = PhoneScore.of(ModelMeasure(rtfx = 20.0, peakMb = 4000), 8000)
        assertEquals(75, s.value); assertFalse(s.accuracyMeasured)
    }

    private val hw = HardwareProfile(8192, 6000)
    private val installed = setOf("parakeet-v3", "whisper-tiny-en")

    @Test fun `Quality follows the phone scores only when every candidate has one`() {
        val tiny = ModelMeasure(rtfx = 15.0, peakMb = 200, wer = 2.0)
        val parakeet = ModelMeasure(rtfx = 1.0, peakMb = 1000, wer = 20.0)
        assertEquals("parakeet-v3", AutoProfiles.pick(AutoProfile.Quality, hw, "en", installed, phone = mapOf("whisper-tiny-en" to tiny)))
        assertEquals("whisper-tiny-en", AutoProfiles.pick(AutoProfile.Quality, hw, "en", installed, phone = mapOf("whisper-tiny-en" to tiny, "parakeet-v3" to parakeet)))
    }

    @Test fun `a model that scored well on this phone leads Best for you`() {
        val phone = mapOf("zipformer-small-en" to ModelMeasure(rtfx = 30.0, peakMb = 100, wer = 3.0))
        assertEquals("zipformer-small-en", ModelSections.of(ModelCatalog.all, ModelLanguage.English, hw, phone).getValue(ModelSection.Best).first().id)
        val bad = mapOf("zipformer-small-en" to ModelMeasure(rtfx = 0.1, peakMb = 3000, wer = 60.0))
        assertFalse(ModelSections.of(ModelCatalog.all, ModelLanguage.English, hw, bad).getValue(ModelSection.Best).any { it.id == "zipformer-small-en" })
    }

    @Test fun `the catalogue's language codes agree with the English and Bangla flags`() {
        for (m in ModelCatalog.all.filter { it.langs.isNotEmpty() && it.langs != "*" }) {
            assertEquals("en" in m.langs.split(' '), m.english, "${m.id} english")
            if (m.bangla) assertTrue("bn" in m.langs.split(' '), "${m.id} bangla")
        }
        assertTrue(ModelCatalog.all.size >= 60, "${ModelCatalog.all.size} models")
        assertTrue(ModelCatalog.all.all { it.langs.isNotEmpty() || it.bangla }, "every model has codes or is a Bangla one")
    }

    @Test fun `tiny models have their own section and a search finds by name and language`() {
        val sections = ModelSections.of(ModelCatalog.all, ModelLanguage.All, hw)
        assertTrue(sections.getValue(ModelSection.Tiny).all { it.downloadMb <= 100 })
        assertEquals(ModelCatalog.all.size, sections.values.sumOf { it.size })
        assertTrue(ModelSections.search(ModelCatalog.all, "moonshine japanese").all { it.id.startsWith("moonshine") && "ja" in it.id })
        assertEquals(ModelCatalog.all.size, ModelSections.search(ModelCatalog.all, "  ").size)
    }
}
