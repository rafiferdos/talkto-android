package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.LocalCleanup
import app.talkto.model.AppKind
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModel
import app.talkto.model.CleanupModels
import app.talkto.speech.CleanupPacks
import app.talkto.speech.ModelStore
import app.talkto.ui.settings.SettingsRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** 0.7 P10: with Smart cleanup on and the language Bangla, the model is shown the Bangla example and told to add । and ?; its reply comes back as the text (fake model, no real inference). */
@RunWith(AndroidJUnit4::class)
class BanglaCleanupServiceTest {
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val root = File(fx.context.cacheDir, "bn-cleanup-${System.nanoTime()}")
    private val totalBefore = CleanupHardware.totalMb
    private val before = listOf(settings.language, settings.cleanupOn, settings.cleanupStyle, settings.cleanupSource, settings.cleanupModel)
    private val said = "আমি মনে করি আমাদের মঙ্গলবার বিকেল তিনটায় দেখা করা উচিত তুমি কি আসতে পারবে"
    private val punctuated = "আমি মনে করি আমাদের মঙ্গলবার বিকেল তিনটায় দেখা করা উচিত। তুমি কি আসতে পারবে?"
    private var prompt: String? = null
    private var sent: String? = null

    @Before fun setUp() {
        CleanupHardware.totalMb = 12_000
        settings.language = "bn"; settings.cleanupOn = true; settings.cleanupStyle = "smart"; settings.cleanupSource = "device"; settings.cleanupModel = "auto"
    }

    @After fun tearDown() {
        CleanupHardware.totalMb = totalBefore
        settings.language = before[0] as String; settings.cleanupOn = before[1] as Boolean; settings.cleanupStyle = before[2] as String
        settings.cleanupSource = before[3] as String; settings.cleanupModel = before[4] as String
        fx.close(); root.deleteRecursively()
    }

    private fun service(reply: String): CleanupService {
        val store = ModelStore(fx.context, root)
        val m = CleanupModels.pick(12_000, "bn")
        assertTrue("Bangla keeps the multilingual models", m.multilingual)
        File(store.packDir(CleanupPacks.idOf(m))!!, m.file).apply { parentFile!!.mkdirs(); writeText("stand-in") }
        val local = object : LocalCleanup {
            override val available = true
            override suspend fun run(model: CleanupModel, modelFile: File, prompt: String, text: String, outputBudget: Int?, jsonSchema: String?): String { this@BanglaCleanupServiceTest.prompt = prompt; sent = text; return reply }
        }
        return CleanupService(settings, store, local)
    }

    @Test fun smart_cleanup_of_unpunctuated_bangla_adds_the_full_stop_and_the_question_mark() = runBlocking {
        val r = service(punctuated).clean(said, AppKind.Other, voiceNote = false)
        assertNull(r.error)
        assertEquals(punctuated, r.text)
        assertEquals("the model is given the spoken words, nothing else", said, sent)
        val p = prompt!!
        assertTrue(p.contains("end every statement with the Bangla full stop ।") && p.contains("end every question with ?"))
        assertTrue("a Bangla example, not the English one", p.contains("আমি মনে করি আমাদের মঙ্গলবার") && !p.contains("meet on Tuesday"))
    }

    @Test fun a_voice_note_in_bangla_gets_the_same_rule() = runBlocking {
        service(punctuated).clean(said, AppKind.Document, voiceNote = true)
        assertTrue(prompt!!.contains("।"))
    }

    @Test fun a_model_that_answers_in_english_is_ignored_and_the_spoken_words_stay() = runBlocking {
        val r = service("I think we should meet on Tuesday at three. Can you come?").clean(said, AppKind.Other, voiceNote = false)
        assertEquals(said, r.text)
        assertTrue(r.error != null)
    }
}
