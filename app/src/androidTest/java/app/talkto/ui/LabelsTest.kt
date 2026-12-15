package app.talkto.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeSettings
import app.talkto.ui.home.EditLabelsScreen
import app.talkto.ui.home.LabelsViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LabelsTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    @After fun tearDown() = fx.close()

    private fun showEditor() = compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { EditLabelsScreen(onBack = {}, vm = LabelsViewModel(fx.repo)) } }

    @Test fun the_drawer_lists_the_labels_and_choosing_one_shows_only_its_notes() {
        fx.note("Work thing") { copy(labels = listOf("work")) }
        fx.note("Home thing") { copy(labels = listOf("home")) }
        fx.show(compose)
        compose.waitForText("Work thing")
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.waitForText("home")
        compose.onNodeWithTag("drawer-label-home").performClick()
        compose.waitUntilGone("Work thing")
        compose.onNodeWithText("Home thing").assertIsDisplayed()
    }

    @Test fun an_empty_label_view_names_the_label() {
        runBlocking { fx.repo.createLabel("errands") }
        fx.show(compose)
        compose.onNodeWithContentDescription("Open navigation drawer").performClick()
        compose.waitForText("errands")
        compose.onNodeWithTag("drawer-label-errands").performClick()
        compose.waitForText("No notes with the label \"errands\" yet")
    }

    @Test fun a_label_can_be_created_and_a_duplicate_is_refused() {
        showEditor()
        compose.onNodeWithTag("label-draft").performTextInput("errands")
        compose.onNodeWithTag("label-create").performClick()
        compose.waitForText("errands")
        compose.onNodeWithTag("label-draft").performTextInput("ERRANDS")
        compose.onNodeWithTag("label-create").performClick()
        compose.waitForText("A label with this name already exists")
        assertEquals(listOf("errands"), runBlocking { fx.repo.labels() })
    }

    @Test fun a_label_can_be_renamed_and_the_notes_follow() {
        fx.note("x") { copy(labels = listOf("work")) }
        showEditor()
        compose.waitForText("work")
        compose.onNodeWithContentDescription("Rename work").performClick()
        compose.onNodeWithTag("label-rename").performTextClearance()
        compose.onNodeWithTag("label-rename").performTextInput("office")
        compose.onAllNodesWithText("Rename").onLast().performClick()
        compose.waitForText("office")
        assertEquals(listOf("office"), runBlocking { fx.repo.labels() })
        assertEquals(listOf("office"), runBlocking { fx.repo.all().single().labels })
    }

    @Test fun deleting_a_label_asks_first_and_takes_it_off_the_notes() {
        fx.note("x") { copy(labels = listOf("work")) }
        showEditor()
        compose.waitForText("work")
        compose.onNodeWithContentDescription("Delete label work").performClick()
        compose.onAllNodesWithText("Delete label").onLast().performClick()
        compose.waitUntilGone("work")
        assertEquals(emptyList<String>(), runBlocking { fx.repo.all().single().labels })
    }
}
