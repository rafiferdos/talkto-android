package app.talkto.model

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

class ModelSetsTest {
    @Test fun `every set names models that exist, hear their language and run in this build`() {
        for (s in ModelSet.entries) {
            val en = ModelCatalog.find(s.english)!!; val bn = ModelCatalog.find(s.bangla)!!
            assertTrue(en.english && ModelCatalog.isSupported(en), s.id); assertTrue(bn.bangla && ModelCatalog.isSupported(bn), s.id)
            assertTrue(s.writer == null || CleanupModels.find(s.writer) != null, s.id)
            assertTrue(s.english !in AutoProfiles.HELPERS && s.bangla !in AutoProfiles.HELPERS)
        }
    }

    @Test fun `Everyday has the best measured model for each language`() {
        val sets = ModelSet.entries
        assertEquals(sets.minOf { ModelCatalog.find(it.english)!!.enWer ?: 99.0 }, ModelCatalog.find(ModelSet.Everyday.english)!!.enWer)
        assertEquals(sets.minOf { ModelCatalog.find(it.bangla)!!.bnCer ?: 99.0 }, ModelCatalog.find(ModelSet.Everyday.bangla)!!.bnCer)
    }

    @Test fun `what is shown first fits the phone and the language`() {
        for (gb in listOf(8, 12, 16)) for (l in listOf("en", "bn", "auto")) assertEquals(ModelSet.Everyday, ModelSet.recommended(gb * 1024 - 500, l), "$gb GB $l")
        assertEquals(ModelSet.Many, ModelSet.recommended(7_500, "de"))
        assertEquals(ModelSet.Light, ModelSet.recommended(3_000, "en")); assertEquals(ModelSet.Light, ModelSet.recommended(2_000, "de"))
        assertFalse(ModelSet.Many.hearsOn(3_000)); assertTrue(ModelSet.Light.hearsOn(3_000))
    }
}
