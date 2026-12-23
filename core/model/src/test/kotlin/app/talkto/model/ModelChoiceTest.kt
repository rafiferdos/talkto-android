package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ModelChoiceTest {
    private val all = { _: ModelInfo -> true }
    private fun hw(mb: Int) = HardwareProfile(mb, mb / 2)

    @Test fun `the catalogue has every model once and each has a pack of the same id`() {
        val ids = ModelCatalog.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (id in listOf("kitten-asr-tiny", "kitten-asr-small-enhanced", "kitten-asr-medium-enhanced", "parakeet-v3", "whisper-tiny", "whisper-small", "whisper-medium", "whisper-turbo", "whisper-large-v3",
            "sense-voice", "qwen3-asr", "dolphin-small", "omnilingual-300m", "omnilingual-1b", "indic-bn", "bangla-vosk")) assertTrue(id in ids, id)
        assertEquals("json", ModelCatalog.responseFormatOf("qwen3-asr")); assertEquals("verbose_json", ModelCatalog.responseFormatOf("parakeet-v3"))
        assertTrue(ModelCatalog.all.all { ModelCatalog.isSupported(it) })
    }

    @Test fun `Bangla has models and English-only is not offered for it`() {
        val bn = ModelCatalog.all.filter { it.speaks("bn") }.map { it.id }
        assertTrue(bn.containsAll(listOf("indic-bn", "omnilingual-300m", "omnilingual-1b", "dolphin-small", "bangla-vosk")), bn.toString())
        assertTrue(EngineModels.SMALL !in bn && "parakeet-v3" !in bn && "qwen3-asr" !in bn)
        assertTrue(!ModelCatalog.find("indic-bn")!!.speaks("en") && !ModelCatalog.find("bangla-vosk")!!.speaks("en"))
        assertTrue(ModelCatalog.all.filter { it.bangla }.all { it.bnCer != null })
    }

    @Test fun `Auto quality takes the most accurate downloaded model that fits free memory, Auto speed the fastest`() {
        val have = setOf(EngineModels.TINY, EngineModels.SMALL, EngineModels.MEDIUM)
        assertEquals(EngineModels.MEDIUM, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "en", have))
        assertEquals(EngineModels.SMALL, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 3_000), "en", have), "medium needs 3.1 GB + 30% free")
        assertEquals(EngineModels.TINY, AutoProfiles.pick(AutoProfile.Speed, HardwareProfile(12_000, 8_000), "en", have), "tiny is the fastest Kitten")
        assertEquals(EngineModels.TINY, AutoProfiles.pick(AutoProfile.Speed, HardwareProfile(12_000, 8_000), "en", setOf(EngineModels.TINY)))
        val phone = mapOf(EngineModels.SMALL to ModelMeasure(30.0, 1500))
        assertEquals(EngineModels.SMALL, AutoProfiles.pick(AutoProfile.Speed, HardwareProfile(12_000, 8_000), "en", have, all, phone), "a measurement on this phone beats the PC reference")
    }

    @Test fun `Auto quality knows Parakeet v2 is the most accurate for English, though it was measured on other clips`() {
        val have = setOf("parakeet-v2", "whisper-small", "canary-180m", EngineModels.SMALL)
        assertEquals("parakeet-v2", AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "en", have))
        assertEquals(EngineModels.SMALL, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "en", setOf(EngineModels.SMALL, "whisper-base")), "a model nobody measured never beats a measured one")
    }

    @Test fun `Auto never writes a dictation with the Notetaker's language helper`() {
        for (p in listOf(AutoProfile.Quality, AutoProfile.Speed)) {
            assertEquals(null, AutoProfiles.pick(p, HardwareProfile(8_000, 3_000), "auto", setOf("whisper-tiny", "parakeet-v2")))
            assertEquals("parakeet-v2", AutoProfiles.pick(p, HardwareProfile(8_000, 300), "en", setOf("whisper-tiny", "parakeet-v2")), "not even when memory is short")
        }
    }

    @Test fun `Auto for Bangla only picks Bangla models, by measured error for quality`() {
        val have = setOf("indic-bn", "omnilingual-300m", "whisper-small", EngineModels.SMALL)
        assertEquals("indic-bn", AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "bn", have), "IndicConformer measured lower character errors than Omnilingual 300M")
        assertEquals(null, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "bn", setOf(EngineModels.SMALL)))
    }

    @Test fun `Auto keeps to what is downloaded, falls back to the smallest when nothing fits, and Manual picks nothing`() {
        assertEquals(null, AutoProfiles.pick(AutoProfile.Manual, HardwareProfile(12_000, 8_000), "en", setOf(EngineModels.SMALL)))
        assertEquals(null, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(12_000, 8_000), "en", emptySet()))
        assertEquals(EngineModels.TINY, AutoProfiles.pick(AutoProfile.Quality, HardwareProfile(2_000, 500), "en", setOf(EngineModels.TINY, EngineModels.SMALL)))
        assertEquals(AutoProfile.Quality, AutoProfile.of("quality")); assertEquals(AutoProfile.Manual, AutoProfile.of("nonsense"))
    }

    @Test fun `memory is the phone's measurement, else the catalogue, else an estimate from the download`() {
        val parakeet = ModelCatalog.find("parakeet-v3")!!
        assertEquals(1100, AutoProfiles.memoryMb(parakeet, mapOf("parakeet-v3" to ModelMeasure(5.0, 1100))))
        assertEquals(1126, AutoProfiles.memoryMb(parakeet), "the figure measured while it transcribed")
        assertEquals(640 * 2 + 300, AutoProfiles.memoryMb(parakeet.copy(memory = "")), "no figure: twice the download plus the runtime")
        assertEquals(1638, AutoProfiles.memoryMb(ModelCatalog.find(EngineModels.SMALL)!!))
    }

    @Test fun `with tone wanted and room for it the pick is Kitten Small`() {
        assertEquals(EngineModels.SMALL, AutoPick.speech(hw(12_000), true, "en", all))
    }

    @Test fun `without tone a big phone gets Parakeet and a small one a Kitten`() {
        assertEquals("parakeet-v3", AutoPick.speech(hw(12_000), false, "en", all))
        assertEquals(EngineModels.SMALL, AutoPick.speech(hw(3_000), false, "en", all))
        assertEquals(EngineModels.TINY, AutoPick.speech(hw(1_500), false, "en", all))
    }

    @Test fun `other languages get a multilingual model and Bangla a Bangla one`() {
        assertEquals("parakeet-v3", AutoPick.speech(hw(8_000), false, "auto", all))
        assertEquals("whisper-small", AutoPick.speech(hw(3_000), false, "auto", all))
        assertEquals("indic-bn", AutoPick.speech(hw(8_000), false, "bn", all), "the lowest measured Bangla error that fits")
    }

    @Test fun `a model this build cannot run is never picked`() {
        val onlyKitten = { m: ModelInfo -> m.runner == "kitten-asr" }
        assertEquals(EngineModels.SMALL, AutoPick.speech(hw(12_000), false, "en", onlyKitten))
        assertEquals(EngineModels.SMALL, AutoPick.speech(hw(12_000), false, "auto", onlyKitten))
    }

    @Test fun `filters read the catalogue`() {
        val inst = setOf("parakeet-v3")
        val got = { f: ModelFilter -> ModelCatalog.all.filter { ModelRanking.matches(it, f, inst) }.map { it.id } }
        assertEquals(listOf("parakeet-v3"), got(ModelFilter.Downloaded))
        assertTrue("whisper-large-v3" in got(ModelFilter.ManyLanguages) && "kitten-asr-small-enhanced" !in got(ModelFilter.ManyLanguages))
        assertEquals(setOf("kitten-asr-small-enhanced", "kitten-asr-medium-enhanced", "sense-voice"), got(ModelFilter.SensesTone).toSet())
        assertTrue("whisper-tiny" in got(ModelFilter.Under500Mb) && "whisper-medium" !in got(ModelFilter.Under500Mb))
        assertTrue("indic-bn" in got(ModelFilter.Bangla) && "parakeet-v3" !in got(ModelFilter.Bangla))
    }

    @Test fun `positions are shared by ties and skip models without a value`() {
        val m = { id: String, wer: Double? -> ModelCatalog.all.first().copy(id = id, wer = wer) }
        val p = ModelRanking.positions(listOf(m("a", 3.0), m("b", 3.0), m("c", 5.0), m("d", null)), { it.wer }, higherIsBetter = false)
        assertEquals(mapOf("a" to 1, "b" to 1, "c" to 3), p)
    }

    @Test fun `ordering ranks by the desktop's criteria and puts Bangla models first for Bangla`() {
        val byAccuracy = ModelRanking.order(ModelCatalog.all, RankBy.Accuracy).mapNotNull { it.englishError }
        assertEquals(byAccuracy.sorted(), byAccuracy)
        assertEquals("parakeet-v3", ModelRanking.order(ModelCatalog.all, RankBy.Speed).first().id)
        val bySize = ModelRanking.order(ModelCatalog.all, RankBy.Size).map { it.downloadMb }.filter { it > 0 }
        assertEquals(bySize.sorted(), bySize)
        assertEquals("bangla-vosk", ModelRanking.order(ModelCatalog.all, RankBy.Size, language = "bn").first().id, "smallest of the Bangla models")
        assertEquals(1600, ModelRanking.order(ModelCatalog.all, RankBy.Languages).first().languageCount)
        assertEquals("indic-bn", ModelRanking.order(ModelCatalog.all, RankBy.Recommended, language = "bn").first().id, "lowest measured CER first")
        val rec = ModelRanking.order(ModelCatalog.all, RankBy.Recommended, language = "en")
        assertTrue(rec.first().speaks("en"))
        val onlyKitten = { m: ModelInfo -> m.runner == "kitten-asr" }
        assertTrue(ModelRanking.order(ModelCatalog.all, RankBy.Recommended, onlyKitten).take(3).all { it.runner == "kitten-asr" })
    }

    @Test fun `crowns name the best model on each criterion`() {
        val all = ModelCatalog.all
        assertTrue("Fastest" in ModelRanking.crowns(ModelCatalog.find("parakeet-v3")!!, all))
        assertTrue("Most accurate" in ModelRanking.crowns(ModelCatalog.find("parakeet-v2")!!, all))
        assertTrue("Smallest download" in ModelRanking.crowns(all.minBy { it.downloadMb }, all))
        assertTrue("Senses tone" in ModelRanking.crowns(ModelCatalog.find("sense-voice")!!, all))
        assertTrue("Bangla" in ModelRanking.crowns(ModelCatalog.find("indic-bn")!!, all))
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
