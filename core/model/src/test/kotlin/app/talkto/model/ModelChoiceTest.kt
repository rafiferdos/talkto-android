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

    @Test fun `Auto quality takes the biggest downloaded model that fits free memory, Auto speed the smallest that senses tone`() {
        val have = setOf(EngineModels.TINY, EngineModels.SMALL, EngineModels.MEDIUM)
        assertEquals(EngineModels.MEDIUM, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "en", have))
        assertEquals(EngineModels.SMALL, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 3_000), "en", have), "medium needs 3.1 GB + 30% free")
        assertEquals(EngineModels.SMALL, AutoProfiles.pick(AutoProfile.Speed, HardwareProfile(12_000, 8_000), "en", have), "tiny is smaller but does not sense tone")
        assertEquals(EngineModels.TINY, AutoProfiles.pick(AutoProfile.Speed, HardwareProfile(12_000, 8_000), "en", setOf(EngineModels.TINY)))
    }

    @Test fun `Auto keeps to what is downloaded, falls back to the smallest when nothing fits, and Manual picks nothing`() {
        assertEquals(null, AutoProfiles.pick(AutoProfile.Manual, HardwareProfile(12_000, 8_000), "en", setOf(EngineModels.SMALL)))
        assertEquals(null, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "en", emptySet()))
        assertEquals(EngineModels.TINY, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(2_000, 500), "en", setOf(EngineModels.TINY, EngineModels.SMALL)))
        assertEquals(AutoProfile.Quality, AutoProfile.of("quality")); assertEquals(AutoProfile.Manual, AutoProfile.of("nonsense"))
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

class TitlesTest {
    @Test fun `a title is the first sentence without filler, capitalised`() {
        assertEquals("Call the dentist about Tuesday", Titles.heuristic("um so call the dentist about Tuesday. Then buy milk."))
        assertEquals("", Titles.heuristic("   "))
        assertEquals("", Titles.heuristic("um uh"))
    }

    @Test fun `a long first sentence is cut at a word`() {
        val t = Titles.heuristic("we need to finish the quarterly budget slides before the board meeting on friday afternoon")
        assertTrue(t.endsWith("…") && t.length <= Titles.MAX_CHARS + 1, t)
        assertTrue(!t.dropLast(1).endsWith(" "), t)
    }

    @Test fun `a model reply is accepted as a title only when it looks like one`() {
        assertEquals("Budget meeting on Tuesday", Titles.accept("\"Budget meeting on Tuesday.\""))
        assertEquals("Trip plans", Titles.accept("<think>hmm</think>\nTrip plans\nBecause you said..."))
        assertEquals(null, Titles.accept(""))
        assertEquals(null, Titles.accept("Sure! Here is a really long answer to your question that goes on and on and on"))
    }
}
