package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModelChoiceTest {
    private val all = { _: ModelInfo -> true }
    private fun hw(mb: Int) = HardwareProfile(mb, mb / 2)

    @Test fun `the catalogue has every desktop speech model once`() {
        val ids = ModelCatalog.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (id in listOf("kitten-asr-tiny", "kitten-asr-small-enhanced", "kitten-asr-medium-enhanced", "parakeet", "parakeet-q8", "qwen3-asr", "qwen3-asr-q8", "whisper-turbo", "whisper-turbo-q8",
            "whisper-tiny-en", "whisper-base-en", "whisper-small-en", "whisper-small", "whisper-medium", "whisper-large-v3", "distil-whisper-large-v35", "indic-conformer", "indic-conformer-nemo-hi")) assertTrue(id in ids, id)
        assertEquals("json", ModelCatalog.responseFormatOf("qwen3-asr-q8")); assertEquals("verbose_json", ModelCatalog.responseFormatOf("parakeet"))
    }

    @Test fun `with tone wanted and room for it the pick is Kitten Small`() {
        assertEquals(EngineModels.SMALL, AutoPick.speech(hw(12_000), true, "en", all))
    }

    @Test fun `without tone a big phone gets Parakeet and a small one a small Whisper`() {
        assertEquals("parakeet", AutoPick.speech(hw(12_000), false, "en", all))
        assertEquals("whisper-base-en", AutoPick.speech(hw(3_000), false, "en", all))
        assertEquals("whisper-tiny-en", AutoPick.speech(hw(1_500), false, "en", all))
    }

    @Test fun `other languages get a multilingual model`() {
        assertEquals("parakeet", AutoPick.speech(hw(8_000), false, "auto", all))
        assertEquals("whisper-small", AutoPick.speech(hw(3_000), false, "auto", all))
    }

    @Test fun `a model this build cannot run is never picked`() {
        val onlyKitten = { m: ModelInfo -> m.runner == "kitten-asr" }
        assertEquals(EngineModels.SMALL, AutoPick.speech(hw(12_000), false, "en", onlyKitten))
        assertEquals(EngineModels.SMALL, AutoPick.speech(hw(12_000), false, "auto", onlyKitten))
    }

    @Test fun `filters read the catalogue`() {
        val inst = setOf("parakeet")
        val got = { f: ModelFilter -> ModelCatalog.all.filter { ModelRanking.matches(it, f, inst) }.map { it.id } }
        assertEquals(listOf("parakeet"), got(ModelFilter.Downloaded))
        assertTrue("whisper-base-en" in got(ModelFilter.EnglishOnly) && "parakeet" !in got(ModelFilter.EnglishOnly))
        assertTrue("whisper-large-v3" in got(ModelFilter.ManyLanguages) && "kitten-asr-small-enhanced" !in got(ModelFilter.ManyLanguages))
        assertEquals(setOf("kitten-asr-small-enhanced", "kitten-asr-medium-enhanced"), got(ModelFilter.SensesTone).toSet())
        assertTrue("whisper-tiny-en" in got(ModelFilter.Under500Mb) && "whisper-medium" !in got(ModelFilter.Under500Mb) && "indic-conformer" !in got(ModelFilter.Under500Mb))
    }

    @Test fun `ordering puts runnable models first, then by size or languages`() {
        val onlyKitten = { m: ModelInfo -> m.runner == "kitten-asr" }
        val rec = ModelRanking.order(ModelCatalog.all, RankBy.Recommended, onlyKitten).map { it.id }
        assertEquals(listOf("kitten-asr-tiny", "kitten-asr-small-enhanced", "kitten-asr-medium-enhanced"), rec.take(3))
        val bySize = ModelRanking.order(ModelCatalog.all, RankBy.Size).map { it.downloadMb }.filter { it > 0 }
        assertEquals(bySize.sorted(), bySize)
        assertEquals("whisper-tiny-en", ModelRanking.order(ModelCatalog.all, RankBy.Size).first().id)
        assertEquals(99, ModelRanking.order(ModelCatalog.all, RankBy.Languages).first().languageCount)
        assertEquals("Smallest download", ModelRanking.crown(RankBy.Size))
    }
}
