package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** 0.7 P10: the Models page v2 logic (language switch, meters, purpose sections) and the measured Bangla ranking behind it. */
class ModelsPageTest {
    private val phone12gb = HardwareProfile(12_000, 8_000)
    private fun m(id: String) = ModelCatalog.find(id)!!

    @Test fun `the switch follows the Settings language`() {
        assertEquals(ModelLanguage.English, ModelLanguage.of("en"))
        assertEquals(ModelLanguage.Bangla, ModelLanguage.of("bn"))
        assertEquals(ModelLanguage.All, ModelLanguage.of("auto"))
        assertEquals(listOf("en", "bn", "all"), ModelLanguage.entries.take(3).map { it.key })
    }

    @Test fun `each switch position lists the models that speak it`() {
        val en = ModelCatalog.all.filter(ModelLanguage.English::matches).map { it.id }
        val bn = ModelCatalog.all.filter(ModelLanguage.Bangla::matches).map { it.id }
        assertTrue("kitten-asr-small-enhanced" in en && "indic-bn" !in en && "bangla-vosk" !in en)
        assertTrue("indic-bn" in bn && "bangla-vosk" in bn && "kitten-asr-small-enhanced" !in bn && "parakeet-v3" !in bn)
        assertEquals(ModelCatalog.all.size, ModelCatalog.all.count(ModelLanguage.All::matches))
    }

    @Test fun `every Bangla model carries measured numbers and nothing else claims them`() {
        for (b in ModelCatalog.all.filter { it.bangla }) {
            assertNotNull(b.bnCer, "${b.id} CER"); assertNotNull(b.bnWer, "${b.id} WER"); assertNotNull(b.bnRtfx, "${b.id} speed")
            assertTrue(b.bnCer!! in 0.5..60.0 && b.bnWer!! >= b.bnCer!!, "${b.id}: word errors are never below character errors")
        }
        for (n in ModelCatalog.all.filter { !it.bangla }) assertNull(n.bnCer, "${n.id} was not flagged for Bangla, so it has no Bangla number")
    }

    @Test fun `the accuracy meter shows what was measured and says when nothing was`() {
        val kitten = ModelMeters.accuracy(m("kitten-asr-small-enhanced"), ModelLanguage.English)
        assertEquals("6.6 % WER (PC)", kitten.text)
        assertEquals(1 - 6.64f / 20f, kitten.fill!!, 0.001f)
        val none = ModelMeters.accuracy(m("whisper-tiny"), ModelLanguage.English)
        assertEquals(Meter(null, "not measured"), none)
        val bn = m("indic-bn")
        assertEquals("%.1f %% CER (PC, Bangla)".format(bn.bnCer), ModelMeters.accuracy(bn, ModelLanguage.Bangla).text)
        assertEquals("%.1f %% CER (PC, Bangla)".format(bn.bnCer), ModelMeters.accuracy(bn, ModelLanguage.All).text, "a Bangla-only model speaks Bangla under All too")
    }

    @Test fun `a Bangla-capable model that also does English shows its English figure under English and its Bangla figure under Bangla`() {
        val both = m("parakeet-v3").copy(bangla = true, bnCer = 30.0, bnWer = 70.0)   // a model that does both
        assertTrue(ModelMeters.accuracy(both, ModelLanguage.English).text.endsWith("WER (PC)"))
        assertTrue(ModelMeters.accuracy(both, ModelLanguage.Bangla).text.contains("CER (PC, Bangla)"))
    }

    @Test fun `speed uses the phone's own measurement when there is one and is logarithmic`() {
        val k = m("kitten-asr-small-enhanced")
        assertEquals("6.0x real time (PC)", ModelMeters.speed(k, ModelLanguage.English).text)
        val onPhone = ModelMeters.speed(k, ModelLanguage.English, mapOf(k.id to ModelMeasure(4.1, 1500)))
        assertEquals("4.1x real time (this phone)", onPhone.text)
        val slow = ModelMeters.speed(m("whisper-large-v3"), ModelLanguage.English).fill!!
        val fast = ModelMeters.speed(m("parakeet-v3"), ModelLanguage.English).fill!!
        assertTrue(slow < fast && slow > 0f && fast < 1f)
        assertNull(ModelMeters.speed(m("whisper-tiny"), ModelLanguage.English).fill)
    }

    @Test fun `size is the download and a longer bar is a bigger one`() {
        assertEquals("583 MB", ModelMeters.size(m("kitten-asr-small-enhanced")).text)
        assertEquals("1.65 GB", ModelMeters.size(m("whisper-large-v3")).text)
        assertTrue(ModelMeters.size(m("whisper-tiny")).fill!! < ModelMeters.size(m("whisper-large-v3")).fill!!)
    }

    @Test fun `every model appears once on the page for each language and Best has at most three`() {
        for (lang in ModelLanguage.entries) {
            val sections = ModelSections.of(ModelCatalog.all, lang, phone12gb)
            val ids = sections.values.flatten().map { it.id }
            assertEquals(ids.size, ids.toSet().size, "$lang: no model twice")
            assertEquals(ModelCatalog.all.filter(lang::matches).map { it.id }.toSet(), ids.toSet(), "$lang: no model lost")
            assertTrue((sections[ModelSection.Best]?.size ?: 0) in 1..3, "$lang: Best for you")
            assertEquals(sections.keys.toList(), sections.keys.sortedBy { it.ordinal }, "$lang: page order")
        }
    }

    @Test fun `Bangla has no tone section and its Best is led by the lowest measured error`() {
        val s = ModelSections.of(ModelCatalog.all, ModelLanguage.Bangla, phone12gb)
        assertFalse(ModelSection.Tone in s)
        val best = s.getValue(ModelSection.Best)
        assertEquals(ModelCatalog.all.filter { it.bangla }.minBy { it.bnCer!! }.id, best.first().id)
        assertEquals(best.map { it.bnCer }, best.map { it.bnCer }.sortedBy { it }, "Best is in measured order")
    }

    @Test fun `English puts the models that sense tone in their own section and the small downloads after`() {
        val s = ModelSections.of(ModelCatalog.all, ModelLanguage.English, phone12gb)
        val rest = s.filterKeys { it != ModelSection.Best }
        assertTrue(rest[ModelSection.Tone].orEmpty().all { it.tones })
        assertTrue(rest[ModelSection.Small].orEmpty().all { it.downloadMb < 500 && !it.tones })
        assertTrue(s.values.flatten().filter { it.tones }.size >= 2)
    }

    @Test fun `a small phone does not get a model that needs more than half its memory as Best`() {
        val small = HardwareProfile(3_000, 1_500)
        for (lang in ModelLanguage.entries) {
            val best = ModelSections.of(ModelCatalog.all, lang, small).getValue(ModelSection.Best)
            assertTrue(best.all { AutoProfiles.memoryMb(it) <= 1_500 } || best.size == 1, "$lang: $best")
        }
    }

    @Test fun `a model whose runner is not in this build is listed under More and never as Best`() {
        val s = ModelSections.of(ModelCatalog.all, ModelLanguage.All, phone12gb, available = { it.id != "parakeet-v3" })
        assertFalse(s.getValue(ModelSection.Best).any { it.id == "parakeet-v3" })
        assertTrue(s.getValue(ModelSection.More).any { it.id == "parakeet-v3" })
    }

    @Test fun `Auto for Bangla takes the lowest measured error among the models the phone can hold`() {
        val big = AutoPick.speech(HardwareProfile(12_000, 8_000), false, "bn")
        assertEquals(ModelCatalog.all.filter { it.bangla && AutoProfiles.memoryMb(it) <= 3_000 }.minBy { it.bnCer!! }.id, big)
        val tiny = AutoPick.speech(HardwareProfile(2_000, 1_000), false, "bn")
        assertTrue(ModelCatalog.find(tiny)!!.bangla)
    }

    @Test fun `Auto quality for Bangla ranks by the measured character error, not by a hand-made order`() {
        val have = ModelCatalog.all.filter { it.bangla }.map { it.id }.toSet()
        val pick = AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(16_000, 12_000), "bn", have)
        assertEquals(ModelCatalog.all.filter { it.bangla && AutoProfiles.memoryMb(it) * 1.3 <= 12_000 }.minBy { it.bnCer!! }.id, pick)
    }
}
