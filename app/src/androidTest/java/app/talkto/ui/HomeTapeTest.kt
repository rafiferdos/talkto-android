package app.talkto.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.data.TaskRepository
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.model.Project
import app.talkto.model.Task
import app.talkto.ui.home.Horizon
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 1.1.1: the strip of all notes above the list, the filters that lie over the list, and the horizon at the bottom. */
@RunWith(AndroidJUnit4::class)
class HomeTapeTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    /** "note 0" is the oldest, so it stands last. */
    private fun many(n: Int = 40) { repeat(n) { fx.note("note $it", "words ".repeat(it % 9 + 1)) }; fx.show(compose); compose.waitForText("note ${n - 1}") }
    private fun top(text: String) = compose.onNodeWithText(text).getUnclippedBoundsInRoot().top

    @Test fun dragging_the_strip_moves_through_the_notes_and_names_the_day() {
        many()
        compose.onNodeWithTag("note-strip").performTouchInput { down(Offset(5f, centerY)); moveTo(Offset(width * 0.4f, centerY)); moveTo(Offset(width * 0.75f, centerY)) }
        compose.onNodeWithTag("strip-day").assertTextEquals("Today")
        compose.onNodeWithTag("note-strip").performTouchInput { moveTo(Offset(width - 1f, centerY)); up() }
        compose.waitForText("note 0"); compose.onNodeWithText("note 0").assertIsDisplayed()
        compose.onAllNodesWithTag("strip-day").assertCountEquals(0)
        compose.onNodeWithTag("drawer").let { runCatching { it.assertIsDisplayed() } }.let { assertTrue("the drawer stayed shut", it.isFailure) }
    }

    @Test fun talkback_can_move_along_the_strip() {
        many()
        compose.onNodeWithTag("note-strip").performSemanticsAction(SemanticsActions.SetProgress) { it(39f) }
        compose.waitForText("note 0")
    }

    @Test fun while_searching_the_strip_goes_only_to_matches() {
        many(); fx.note("the needle", "in the hay"); compose.waitForText("the needle")
        compose.onNodeWithTag("search").performTextInput("note 1"); compose.waitUntilGone("the needle")   // a 1 anywhere: 1, 10 to 19, 21, 31
        compose.onNodeWithTag("search-count").assertTextEquals("13 of 41")
        compose.onNodeWithTag("note-strip").performTouchInput { down(Offset(width * 0.2f, centerY)); moveTo(Offset(width - 1f, centerY)); up() }
        compose.waitForText("note 1"); compose.onNodeWithText("note 1").assertIsDisplayed()
        compose.onNodeWithContentDescription("Clear search").performClick(); compose.waitForText("the needle")   // back at the top
    }

    @Test fun filters_and_selecting_do_not_move_the_notes() {
        many(6); val before = top("note 3")
        compose.onNodeWithTag("search-filters").performClick(); compose.onNodeWithTag("chip-lists").assertIsDisplayed(); assertEquals(before, top("note 3"))
        compose.onNodeWithTag("search-filters").performClick(); compose.waitUntil(3_000) { compose.onAllNodesWithTag("chip-lists").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("note 3").performTouchInput { longClick() }; compose.waitForText("1 selected"); assertEquals(before, top("note 3"))
    }

    @Test fun a_few_notes_need_no_strip_to_move_and_none_is_no_trouble() {
        fx.show(compose); compose.onNodeWithTag("note-strip").performTouchInput { down(center); moveBy(Offset(80f, 0f)); up() }
        fx.note("only one"); compose.waitForText("only one")
        compose.onNodeWithTag("note-strip").performTouchInput { down(center); moveBy(Offset(80f, 0f)); up() }; compose.onNodeWithText("only one").assertIsDisplayed()
    }

    @Test fun the_horizon_has_room_for_everything_on_any_screen() {   // 360 dp crashed while it was made
        var width by mutableIntStateOf(320); val pressed = ArrayList<String>()
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { Box(Modifier.requiredWidth(width.dp)) { Horizon({ pressed += "orb" }, { pressed += "note" }, { pressed += "tasks" }, { pressed += "meetings" }, 12, { 0f }) } } }
        for (w in listOf(320, 360, 402, 600, 900)) {
            width = w; compose.waitForIdle()
            val all = listOf("open-meetings", "new-voice", "open-tasks", "new-text").map { compose.onNodeWithTag(it).getUnclippedBoundsInRoot() }
            for ((a, b) in all.zipWithNext()) assertTrue("$w dp: they stand apart", a.right <= b.left + 0.5.dp)
            for (b in all) assertTrue("$w dp: big enough for a thumb", b.right - b.left >= 47.5.dp && b.bottom - b.top >= 47.5.dp)
        }
        width = 320; for (t in listOf("open-meetings", "new-voice", "open-tasks", "new-text")) compose.onNodeWithTag(t).performClick()
        assertEquals(listOf("meetings", "orb", "tasks", "note"), pressed)
    }

    @Test fun the_task_slip_counts_what_the_tasks_page_shows_for_today() {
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
