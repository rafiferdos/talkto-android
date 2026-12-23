package app.talkto.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.TaskRepository
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.Project
import app.talkto.model.Task
import app.talkto.ui.home.HomeBar
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 1.1.2: Material's search bar and floating toolbar on Home, and the page the search opens. */
@RunWith(AndroidJUnit4::class)
class HomeBarTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    /** "note 0" is the oldest, so it stands last. */
    private fun many(n: Int = 40) { repeat(n) { fx.note("note $it", "words ".repeat(it % 9 + 1)) }; fx.show(compose); compose.waitForText("note ${n - 1}") }
    private fun gone(tag: String) = compose.waitUntil(5_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    @Test fun the_search_offers_only_what_the_notes_have() {
        fx.note("Plain", "nothing"); fx.show(compose); compose.waitForText("Plain")
        compose.onNodeWithTag("search").performClick(); compose.onNodeWithTag("search-start").assertIsDisplayed(); gone("find-voice"); gone("find-lists"); gone("home-toolbar")
        fx.list("Shopping", "milk"); compose.waitUntil(5_000) { compose.onAllNodesWithTag("find-lists").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("search-close").performClick(); compose.waitForText("Plain"); compose.onNodeWithTag("open-tasks").assertIsDisplayed()
    }

    @Test fun leaving_the_search_leaves_no_words_and_no_filter_behind() {
        fx.list("Shopping", "milk"); fx.note("Milk tea", "sugar"); fx.show(compose); compose.waitForText("Milk tea")
        compose.onNodeWithTag("search").performTextInput("milk"); compose.waitUntil(5_000) { compose.onAllNodesWithTag("chip-lists").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("2 notes found", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("chip-lists").performClick(); compose.waitUntilGone("Milk tea"); compose.onNodeWithContentDescription("1 note found", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("search-close").performClick(); compose.waitForText("Milk tea"); compose.waitForText("Shopping"); gone("chip-lists")
        compose.onNodeWithTag("search").assertTextContains("")
    }

    @Test fun a_found_note_shows_the_words_even_from_deep_in_its_text() {
        fx.note("Long one", "This goes on about something else for quite a while before it gets there, and then the zebra turns up."); fx.show(compose); compose.waitForText("Long one")
        compose.onNodeWithTag("search").performTextInput("zebra")
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("…", substring = true) and androidx.compose.ui.test.hasText("the zebra turns up.", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun back_closes_the_menu_and_then_the_search() {
        fx.note("Milk tea", "sugar"); var left = 0; var back: androidx.activity.OnBackPressedDispatcher? = null
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { androidx.compose.runtime.CompositionLocalProvider(LocalFileStore provides fx.files) {
            back = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher; androidx.activity.compose.BackHandler { left++ }
            app.talkto.ui.home.HomeScreen(fx.vm, {}, { _, _ -> }, {})
        } } }
        compose.waitForText("Milk tea"); compose.onNodeWithContentDescription("Open navigation drawer").performClick(); compose.onNodeWithTag("drawer-trash").assertIsDisplayed()
        compose.runOnIdle { back!!.onBackPressed() }; compose.waitForIdle(); assertTrue("the menu is shut", runCatching { compose.onNodeWithTag("drawer-trash").assertIsDisplayed() }.isFailure); assertEquals(0, left)
        compose.onNodeWithTag("search").performClick(); compose.onNodeWithTag("search-close").assertIsDisplayed(); compose.runOnIdle { back!!.onBackPressed() }; gone("search-close"); assertEquals(0, left)
        compose.runOnIdle { back!!.onBackPressed() }; compose.waitForIdle(); assertEquals(1, left)
    }

    @Test fun selecting_does_not_move_the_notes() {
        many(6); val before = compose.onNodeWithText("note 3").getUnclippedBoundsInRoot().top
        compose.onNodeWithText("note 3").performTouchInput { longClick() }; compose.waitForText("1 selected"); assertEquals(before, compose.onNodeWithText("note 3").getUnclippedBoundsInRoot().top)
    }

    @Test fun reading_on_folds_the_toolbar_into_the_orb_and_going_back_up_opens_it() {
        repeat(40) { fx.note("note $it", "words") }
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { androidx.compose.runtime.CompositionLocalProvider(LocalFileStore provides fx.files) { app.talkto.ui.home.HomeScreen(fx.vm, {}, { _, _ -> }, {}, onVoice = {}) } } }
        compose.waitForText("note 39")
        compose.onNodeWithTag("notes-grid").performTouchInput { swipeUp() }; gone("home-toolbar"); compose.onNodeWithTag("new-voice").assertIsDisplayed()
        compose.onNodeWithTag("notes-grid").performTouchInput { swipeDown() }; compose.waitUntil(5_000) { compose.onAllNodesWithTag("home-toolbar").fetchSemanticsNodes().isNotEmpty() }
        // folded, then somewhere else and back: it is there again
        compose.onNodeWithTag("notes-grid").performTouchInput { swipeUp() }; gone("home-toolbar")
        compose.onNodeWithTag("search").performTextInput("note 3"); compose.waitUntilGone("note 20"); compose.onNodeWithTag("search-close").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("home-toolbar").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun the_toolbar_has_room_for_everything_on_any_screen() {
        var width by mutableIntStateOf(320); var folded by mutableStateOf(false); val pressed = ArrayList<String>(); val tags = listOf("open-meetings", "open-tasks", "new-text", "new-voice")
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { Box(Modifier.requiredWidth(width.dp)) { HomeBar({ pressed += "orb" }, { pressed += "note" }, { pressed += "tasks" }, { pressed += "meetings" }, 120, folded) } } }
        for (w in listOf(320, 360, 402, 600, 900)) {
            width = w; compose.waitForIdle()
            val all = tags.map { compose.onNodeWithTag(it).getUnclippedBoundsInRoot() }
            for ((a, b) in all.zipWithNext()) assertTrue("$w dp: they stand apart", a.right <= b.left + 0.5.dp)
            for (b in all) assertTrue("$w dp: big enough for a thumb", b.right - b.left >= 47.5.dp && b.bottom - b.top >= 47.5.dp)
        }
        width = 320; for (t in tags) compose.onNodeWithTag(t).performClick()
        assertEquals(listOf("meetings", "tasks", "note", "orb"), pressed)
        val orb = compose.onNodeWithTag("new-voice").getUnclippedBoundsInRoot(); folded = true; gone("home-toolbar")
        assertEquals("the orb stays where the thumb knows it", orb.left.value, compose.onNodeWithTag("new-voice").getUnclippedBoundsInRoot().left.value, 0.5f)
    }

    @Test fun the_badge_counts_what_the_tasks_page_shows_for_today() {
        val tasks = TaskRepository(fx.db); val now = System.currentTimeMillis()
        runBlocking {
            tasks.upsert(Task(title = "late", dueAt = now - 86_400_000, dueHasTime = true)); val p = tasks.upsert(Task(title = "today", dueAt = now)); tasks.upsert(Task(title = "some day"))
            tasks.upsert(Task(title = "a step without a day", parentId = p.id)); tasks.upsert(Task(title = "next week", dueAt = now + 7 * 86_400_000L))
        }
        fx.show(compose); compose.waitUntil(5_000) { runCatching { compose.onNodeWithContentDescription("Tasks, 2 for today").assertIsDisplayed() }.isSuccess }
        runBlocking { val b = tasks.board(); tasks.commit(b, b.copy(projects = b.projects + Project(-1, "Old", archived = true))); val old = tasks.board().projects.first { it.name == "Old" }.id; tasks.upsert(Task(title = "archived", dueAt = now, projectId = old)); tasks.setDone(1, true) }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithContentDescription("Tasks, 1 for today").assertIsDisplayed() }.isSuccess }
    }
}
