package app.talkto.ui.meeting

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeMode
import app.talkto.design.ThemeSettings
import app.talkto.meeting.MeetingRecording
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.MeetingWait
import app.talkto.ui.LocalFileStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The Notetaker's screens: what they show, what a tap changes in the database, and pictures of each for docs/screenshots/1.0. */
@RunWith(AndroidJUnit4::class)
class MeetingScreensTest {
    @get:Rule val compose = createComposeRule()
    private val f = MeetingFixture()
    @After fun tearDown() = f.close()

    /** The plain one would switch the phone owner's own accessibility services off while the tests run. */
    private val ui get() = InstrumentationRegistry.getInstrumentation().getUiAutomation(android.app.UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private var dark by mutableStateOf(true)
    private var fontScale by mutableStateOf(1f)
    private fun show(content: @Composable () -> Unit) = compose.setContent {
        val d = androidx.compose.ui.platform.LocalDensity.current
        TalktoTheme(ThemeSettings(mode = if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false)) {
            CompositionLocalProvider(LocalReducedMotion provides true, LocalFileStore provides f.fx.files, androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(d.density, fontScale), content = content)
        }
    }
    private fun shot(name: String) {
        compose.waitForIdle(); Thread.sleep(350)
        File(f.fx.context.getExternalFilesDir(null)!!.also { it.mkdirs() }, "m1-$name.png").outputStream().use { ui.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    private fun wait(tag: String) = compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(tag: String) = compose.waitUntil(5_000) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty() }
    private fun at(tag: String) = compose.onNodeWithTag("meeting-page").performScrollToNode(hasTestTag(tag))

    /** The page over the real view model. */
    private fun page(m: Meeting = MeetingFixture.sample()): Pair<Long, MeetingViewModel> {
        val id = runBlocking { f.repo.create(m.copy(audioPath = f.wav(118, "page"))) }
        val vm = MeetingViewModel(SavedStateHandle(mapOf("id" to id)), f.repo, f.controller, f.work, f.processor, f.models, f.downloads, f.capture, f.settings, f.fx.files, f.store)
        show { MeetingScreen({}, {}, vm) }
        wait("meeting-page")
        return id to vm
    }
    private fun now(id: Long) = runBlocking { f.repo.get(id)!! }
    private fun until(ok: () -> Boolean) = compose.waitUntil(5_000) { ok() }

    @Test fun the_page_in_pictures() {
        f.installAll(); page()
        compose.onNodeWithTag("meeting-overview").assertIsDisplayed(); shot("page-top")
        at("transcript-head"); shot("page-transcript")
        compose.onNodeWithTag("meeting-page").performTouchInput { swipeUp(startY = height * 0.75f, endY = height * 0.12f, durationMillis = 600) }; shot("page-lines")
        dark = false; shot("page-lines-light"); compose.onNodeWithTag("meeting-page").performScrollToNode(hasTestTag("meeting-title")); shot("page-top-light")
        dark = true; fontScale = 1.6f; shot("page-large-text")
    }

    @Test fun a_summary_line_leads_to_where_it_was_said() {
        val (id, _) = page(); val l = now(id).lines
        compose.onNodeWithTag("item-1").performClick()
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("line-${l[6].id}").assertIsDisplayed(); true }.getOrDefault(false) }
        compose.onNodeWithTag("meeting-play").performClick()   // it plays: a second tap pauses it
    }

    @Test fun filters_and_search_narrow_the_transcript() {
        val (id, _) = page(); val l = now(id).lines
        at("filter-decision"); compose.onNodeWithTag("filter-decision").performClick()
        at("line-${l[2].id}"); gone("line-${l[0].id}")
        compose.onNodeWithTag("filter-marked").performScrollTo().performClick(); wait("line-${l[6].id}"); gone("line-${l[2].id}")
        compose.onNodeWithTag("filter-all").performScrollTo().performClick()
        compose.onNodeWithTag("meeting-search-open").performClick(); wait("meeting-search"); compose.onNodeWithTag("meeting-search").performTextInput("sign-in")
        gone("line-${l[0].id}"); at("line-${l[9].id}"); at("line-${l[10].id}")
        compose.onNodeWithTag("meeting-search-count", useUnmergedTree = true).assertIsDisplayed(); shot("page-search")
        compose.onNodeWithContentDescription("Clear search").performClick(); at("line-${l[0].id}")
        compose.onNodeWithContentDescription("Close search").performClick(); gone("meeting-search"); wait("meeting-search-open")
    }

    @Test fun a_speaker_is_renamed_everywhere_and_two_can_be_one() {
        val (id, _) = page()
        at("speaker-1"); compose.onNodeWithTag("speaker-1").performClick(); wait("speaker-name"); shot("speaker-sheet")
        compose.onNodeWithTag("speaker-name").performTextClearance(); compose.onNodeWithTag("speaker-name").performTextInput("Sara"); compose.onNodeWithTag("speaker-save").performClick()
        until { now(id).nameOf(1) == "Sara" }
        at("speaker-2"); compose.onNodeWithTag("speaker-2").performClick(); wait("speaker-merge-1")
        compose.onNodeWithTag("speaker-merge-1").performClick(); compose.onNodeWithTag("speaker-merge").performClick()
        until { now(id).lines.none { it.speaker == 2 } }
        assertEquals("Sara", now(id).nameOf(1))
    }

    @Test fun a_line_gets_another_colour_words_and_speaker() {
        val (id, _) = page(); val line = now(id).lines[1].id
        at("line-$line"); compose.onNodeWithTag("line-$line").performTouchInput { longClick() }; wait("meeting-line-sheet"); shot("line-sheet")
        compose.onNodeWithTag("line-kind-key").performScrollTo().performClick(); compose.onNodeWithTag("line-speaker-0").performScrollTo().performClick()
        compose.onNodeWithTag("line-text").performScrollTo().performTextClearance(); compose.onNodeWithTag("line-text").performTextInput("Six days last time."); compose.onNodeWithTag("line-done").performScrollTo().performClick()
        until { now(id).lines[1].let { it.mark == LineKind.Key.name && it.speaker == 0 && it.text == "Six days last time." } }
    }

    @Test fun an_edited_summary_is_kept_and_the_new_one_offered() {
        val (id, _) = page()
        compose.onNodeWithTag("item-0").performTouchInput { longClick() }; wait("statement-text")
        compose.onNodeWithTag("statement-text").performTextClearance(); compose.onNodeWithTag("statement-text").performTextInput("Launch in January"); compose.onNodeWithTag("statement-save").performClick()
        until { now(id).summary!!.items[0].text == "Launch in January" }
        runBlocking { f.repo.putSummary(id, MeetingSummary(title = "New", model = "x", overview = listOf(app.talkto.model.SummarySentence("A new one.")))) }
        wait("meeting-offer"); shot("offer"); assertEquals("Launch in January", now(id).summary!!.items[0].text)
        compose.onNodeWithTag("meeting-offer-take").performClick(); until { now(id).summary!!.model == "x" }
    }

    @Test fun actions_become_tasks_after_a_look() {
        val (id, _) = page()
        at("meeting-add-tasks"); compose.onNodeWithTag("meeting-add-tasks").performClick(); wait("meeting-tasks-sheet"); shot("tasks-sheet")
        compose.onNodeWithTag("action-on-0", useUnmergedTree = true).performClick()   // the first is not wanted; the third was only "possible" and starts unticked
        compose.onNodeWithTag("actions-add").performScrollTo().performClick()
        until { now(id).summary!!.items.any { it.taskId != null } }
        val t = runBlocking { f.tasks.open() }.single()
        assertEquals("Imran: Write the help pages", t.title); assertEquals("counted from the day of the meeting", java.time.LocalDate.of(2026, 12, 21), java.time.Instant.ofEpochMilli(t.dueAt!!).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        assertNull("a date alone never rings", t.remindAt); assertEquals(t.id, now(id).summary!!.items[3].taskId)
    }

    @Test fun a_question_is_answered_from_the_lines() {
        f.installAll(); f.answer = { _, _ -> "The price is 4.99 [7]." }; page()
        compose.onNodeWithTag("meeting-ask").performClick(); wait("meeting-ask-field"); compose.onNodeWithTag("meeting-ask-field").performTextInput("What is the price?"); compose.onNodeWithTag("meeting-ask-send").performClick()
        runCatching { wait("meeting-answer") }.onFailure { shot("ask-failed"); fun there(t: String) = compose.onAllNodes(hasTestTag(t)).fetchSemanticsNodes().size
            throw AssertionError("no answer: asked ${f.asked}, error ${there("meeting-ask-error")}, field ${there("meeting-ask-field")}, sheet's button ${there("meeting-ask-send")}", it) }
        compose.onNode(hasText("Tareq 1:03", substring = true)).assertExists(); shot("ask")
    }

    @Test fun title_and_notes_are_saved_while_typing() {
        val (id, _) = page()
        compose.onNodeWithTag("meeting-title").performTextClearance(); compose.onNodeWithTag("meeting-title").performTextInput("Launch"); at("meeting-notes"); compose.onNodeWithTag("meeting-notes").performTextInput("bring the numbers")
        until { now(id).let { it.title == "Launch" && it.notes == "bring the numbers" } }
    }

    @Test fun the_list_says_what_happens_with_each() {
        val base = MeetingFixture.sample(); val today = System.currentTimeMillis()
        runBlocking {
            f.repo.create(base.copy(uid = "a", createdAt = today - 3_600_000))
            f.repo.create(Meeting(uid = "b", createdAt = today - 1_800_000, durationMs = 2_520_000, app = "WhatsApp", origin = "call", status = MeetingStatus.Working, step = MeetingStep.Words))
            f.repo.create(Meeting(uid = "c", title = "Budget talk", createdAt = today - 90_000_000, durationMs = 1_260_000, status = MeetingStatus.Waiting))
            f.repo.create(Meeting(uid = "d", title = "Interview", createdAt = today - 95_000_000, durationMs = 1_900_000, status = MeetingStatus.Failed, error = app.talkto.meeting.MeetingProcessor.NO_BANGLA))
        }
        val all = runBlocking { f.repo.list() }; var opened = 0L; var query by mutableStateOf("")
        show { MeetingsContent(all.filter { query.isEmpty() || it.title.contains(query, true) }, query, { query = it }, app.talkto.meeting.MeetingWork.Now(all.first { it.uid == "b" }.id, MeetingStep.Words, 0.4f), mapOf(all.first { it.uid == "c" }.id to MeetingWait.Memory), MeetingRecording.Idle, {}, { opened = it }, {}, {}) }
        shot("list"); dark = false; shot("list-light")
        val c = all.first { it.uid == "c" }.id
        compose.onNodeWithTag("meeting-status-$c", useUnmergedTree = true).assertTextContains("Waits for free memory"); compose.onNodeWithTag("meeting-$c").performClick(); assertEquals(c, opened)
        compose.onNodeWithTag("meetings-search-open").performClick(); compose.onNodeWithTag("meetings-search").performTextInput("budget"); gone("meeting-${all.first { it.uid == "a" }.id}")
    }

    /** The real search: a meeting found by what was said shows the sentence, one found by its name does not. */
    @Test fun a_found_meeting_shows_why() {
        val said = runBlocking {
            f.repo.create(Meeting(uid = "n", title = "Roof repair", createdAt = 2)); val id = f.repo.create(Meeting(uid = "s", title = "Lunch", createdAt = 1))
            f.repo.setPieces(id, listOf(app.talkto.model.SpeakerTurn(0, 1_000, 0))); f.repo.setText(f.repo.get(id)!!.lines[0].id, "and then somebody has to look at the roof before spring", "en"); id
        }
        var query by mutableStateOf("")
        show { val found by androidx.compose.runtime.remember(query) { f.repo.observeList(query) }.collectAsState(null); MeetingsContent(found, query, { query = it }, null, emptyMap(), MeetingRecording.Idle, {}, {}, {}, {}) }
        wait("meeting-$said"); compose.onNodeWithTag("meetings-search-open").performClick(); compose.onNodeWithTag("meetings-search").performTextInput("roof"); compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("meeting-found-$said", useUnmergedTree = true).fetchSemanticsNode() }.isSuccess }
        compose.onNodeWithTag("meeting-found-$said", useUnmergedTree = true).assertTextContains("roof before spring", substring = true); shot("list-search"); dark = false; shot("list-search-light")
        compose.onNodeWithTag("meetings-search").performTextInput(" repair"); gone("meeting-$said")
        compose.onNodeWithContentDescription("Clear search").performClick(); wait("meeting-$said")
    }

    /** At rest the search is an icon in the bar and nothing else. Back closes it first and shows every meeting again; only then it leaves the page. */
    @Test fun the_search_is_an_icon_and_back_leaves_no_words_behind() {
        val lunch = runBlocking { f.repo.create(Meeting(uid = "l", title = "Lunch", createdAt = 2)).also { f.repo.create(Meeting(uid = "r", title = "Roof", createdAt = 1)) } }
        var query by mutableStateOf(""); var left = 0; var back: androidx.activity.OnBackPressedDispatcher? = null
        show { back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher; val found by androidx.compose.runtime.remember(query) { f.repo.observeList(query) }.collectAsState(null); MeetingsContent(found, query, { query = it }, null, emptyMap(), MeetingRecording.Idle, {}, {}, { left++ }, {}) }
        wait("meeting-$lunch"); gone("meetings-search")
        compose.onNodeWithTag("meetings-search-open").performClick(); compose.onNodeWithTag("meetings-search").performTextInput("roof"); gone("meeting-$lunch")
        compose.runOnIdle { back!!.onBackPressed() }; wait("meeting-$lunch"); gone("meetings-search"); assertEquals("", query); assertEquals(0, left)
        compose.onNodeWithTag("meetings-search-open").performClick(); compose.onNodeWithTag("meetings-search").performTextInput("zzz"); compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("No matching meetings")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Close search").performClick(); wait("meeting-$lunch"); compose.onNodeWithContentDescription("Navigate back").performClick(); assertEquals(1, left)
    }

    @Test fun empty_list_start_sheet_and_recording() {
        var step by mutableStateOf(0); val marks = ArrayList<String?>(); var language by mutableStateOf("mix")
        val m = MeetingFixture.sample().copy(status = MeetingStatus.Recording, summary = null, lines = emptyList(), app = "WhatsApp")
        show { when (step) {
            0 -> MeetingsContent(emptyList(), "", {}, null, emptyMap(), MeetingRecording.Idle, {}, {}, {}, {})
            1 -> androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer) { StartMeeting(language, { language = it }, MeetingNeeds(f.models.wanted("mix")), {}, {}, {}, {}) }
            else -> RecordingPage(m, MeetingRecording.On(7, 754, silenced = step == 3), { 0.5f }, {}, { marks += it }, {}, {}, {}, {}, {})
        } }
        shot("empty"); step = 1; shot("start"); compose.onNodeWithTag("meeting-language-bn").performClick(); assertEquals("bn", language)
        step = 2; compose.onNodeWithTag("meeting-clock").assertTextContains("12:34"); compose.onNodeWithTag("meeting-mark").performClick()
        compose.onNodeWithTag("meeting-note-field").performTextInput("the price"); compose.onNodeWithTag("meeting-note-save", useUnmergedTree = true).performClick()
        assertEquals(listOf(null, "the price"), marks); ui.executeShellCommand("input keyevent 111").close(); shot("recording"); step = 3; wait("meeting-silenced"); shot("recording-silenced")
    }

    /** The cards of the floating orb, drawn here over a light page as they lie over another app. */
    @Test fun the_orbs_cards() {
        var step by mutableStateOf(0); var said = ""
        val whatsapp = app.talkto.meeting.FoundMeeting("call", "com.whatsapp", "WhatsApp")
        show { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF14161C)).padding(top = 120.dp)) { when (step) {
            0 -> app.talkto.bubble.AskCard(whatsapp, "mix", false, false, { said = "record $it" }, { said = "no" }, { said = "never" }, {})
            1 -> app.talkto.bubble.AskCard(whatsapp, "mix", true, false, {}, {}, {}, { said = "settings" })
            2 -> app.talkto.bubble.AskCard(app.talkto.meeting.FoundMeeting("calendar", title = "Weekly review"), "en", false, true, {}, {}, {}, {})
            else -> app.talkto.bubble.ControlCard(MeetingRecording.On(1, 754), { said = "mark" }, { said = it }, { said = "pause" }, { said = "stop" }, { said = "open" })
        } } }
        compose.onNodeWithTag("ask-speaker").assertIsDisplayed(); shot("orb-ask")
        compose.onNodeWithTag("ask-language-bn").performClick(); compose.onNodeWithTag("ask-record").performClick(); assertEquals("record bn", said)
        compose.onNodeWithTag("ask-never").performClick(); assertEquals("never", said); compose.onNodeWithTag("ask-no").performClick(); assertEquals("no", said)
        step = 1; wait("ask-silent"); compose.onNodeWithTag("ask-settings").performClick(); assertEquals("settings", said); gone("ask-record")
        step = 2; wait("ask-earphones"); gone("ask-never")
        step = 3; wait("control-mark"); shot("orb-controls"); for (t in listOf("mark", "pause", "stop", "open")) { compose.onNodeWithTag("control-$t").performClick(); assertEquals(t, said) }
        compose.onNodeWithTag("control-write").performClick(); compose.onNodeWithTag("control-note").performTextInput("the price"); compose.onNodeWithTag("control-note-save").performClick(); assertEquals("the price", said)
    }

    @Test fun the_dock_opens_the_notetaker_and_the_plus_a_note() {
        var opened = ""
        show { app.talkto.ui.home.HomeScreen(f.fx.vm, {}, { _, _ -> opened = "note" }, {}, onVoice = { opened = "voice" }, onTasks = { opened = "tasks" }, onMeetings = { opened = "meetings" }) }
        f.fx.note("Groceries", "Rice, lentils, eggs"); f.fx.note("Trip", "Book the train before Friday"); wait("open-meetings"); shot("home"); dark = false; shot("home-light")
        for ((tag, what) in listOf("open-meetings" to "meetings", "new-text" to "note", "open-tasks" to "tasks", "new-voice" to "voice")) { compose.onNodeWithTag(tag).performClick(); assertEquals(what, opened) }
    }

    @Test fun a_silent_recording_says_so() {
        page(MeetingFixture.sample().copy(origin = "call", app = "WhatsApp", summary = null, offer = null, lines = emptyList(), marks = emptyList(), names = emptyMap(), status = app.talkto.model.MeetingStatus.Ready, step = app.talkto.model.MeetingStep.Done))
        wait("meeting-status"); gone("meeting-run-now"); shot("page-silent")
    }

    @Test fun skipping_silence_jumps_only_over_long_pauses() {
        val l = MeetingFixture.sample().lines
        assertNull(MeetingPlayer.nextSound(l, 5_000)); assertNull(MeetingPlayer.nextSound(l, 27_800)); assertEquals(63_000L, MeetingPlayer.nextSound(l, 61_400)); assertNull(MeetingPlayer.nextSound(l, 118_000))
    }

    /** Text stays readable on the marker ink: 7:1 with the page's own text colour, in both modes. */
    @Test fun marker_ink_keeps_the_words_readable() {
        fun ch(v: Float): Double = if (v <= 0.03928f) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
        fun lum(c: androidx.compose.ui.graphics.Color): Double = 0.2126 * ch(c.red) + 0.7152 * ch(c.green) + 0.0722 * ch(c.blue)
        for (isDark in listOf(true, false)) {
            val scheme = app.talkto.design.colorSchemeFor(ThemeSettings(mode = if (isDark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false), isDark, null)
            for (k in LineKind.entries) {
                val a = if (isDark) MeetingColours.MARKER_DARK else MeetingColours.MARKER_LIGHT; val c = MeetingColours.of(k); val b = scheme.background
                val mix = androidx.compose.ui.graphics.Color(c.red * a + b.red * (1 - a), c.green * a + b.green * (1 - a), c.blue * a + b.blue * (1 - a))
                val (x, y) = listOf(lum(mix), lum(scheme.onSurface)).sorted(); val ratio = (y + 0.05) / (x + 0.05)
                assertTrue("$k dark=$isDark $ratio", ratio >= 7)
            }
        }
    }
}
