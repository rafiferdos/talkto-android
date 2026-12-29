package app.talkto.ui

import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.assertTextContains
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.UnavailableLocalCleanup
import app.talkto.data.DictationRepository
import app.talkto.data.TaskRepository
import app.talkto.design.Accent
import app.talkto.design.AppTheme
import app.talkto.design.LocalReducedMotion
import app.talkto.design.TalktoTheme
import app.talkto.design.ThemeMode
import app.talkto.design.ThemeSettings
import app.talkto.model.Task
import app.talkto.model.ToneRules
import app.talkto.speech.DemoSource
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.tasks.ReminderReceiver
import app.talkto.tasks.ReminderScheduler
import app.talkto.tasks.TaskCapture
import app.talkto.tasks.TaskExtractor
import app.talkto.ui.settings.SettingsRepository
import app.talkto.ui.settings.SettingsScreen
import app.talkto.ui.settings.SettingsViewModel
import app.talkto.ui.settings.TasksSettings
import app.talkto.voice.VoiceController
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** 0.7 P11: Settings v2 (nine categories, search, themes) and the Tasks and reminders page, whose settings must change what the reminders do. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val fx = HomeFixture()
    private val settings = SettingsRepository(fx.context)
    private val store = ModelStore(fx.context)
    private val tasks = TaskRepository(fx.db)
    private val scheduler = ReminderScheduler(fx.context, tasks)
    private val dict = DictationRepository(fx.db)
    private val zone = ZoneId.systemDefault()
    private val themeBefore = settings.theme.value
    private val minuteBefore = settings.allDayMinute
    private val shortBefore = settings.snoozeShort
    private val longBefore = settings.snoozeLong
    private val rulesBefore = ToneRules.current

    @After fun tearDown() {
        runBlocking { tasks.all().forEach { scheduler.cancel(it.id) } }
        settings.update(themeBefore); settings.allDayMinute = minuteBefore; settings.snoozeShort = shortBefore; settings.snoozeLong = longBefore
        ToneRules.current = rulesBefore
        fx.close()
    }

    private fun capture(): TaskCapture {
        val controller = VoiceController(fx.context, fx.repo, dict, fx.files, FakeSpeechEngine(script = listOf("x"), pauseMs = 20), store, settings, CleanupService(settings, store, UnavailableLocalCleanup))
            .also { it.sourceFactory = { DemoSource(speechMs = 1200, pauseMs = 1000) } }
        return TaskCapture(controller, TaskExtractor(CleanupService(settings, store, UnavailableLocalCleanup)), tasks, scheduler, dict, settings)
    }

    private val meeting by lazy { app.talkto.ui.meeting.MeetingFixture(fx) }

    private fun showSettings() {
        val vm = SettingsViewModel(settings, CleanupService(settings, store, UnavailableLocalCleanup), store, fx.repo, dict, capture(), scheduler, meeting.repo, meeting.work, meeting.models, meeting.downloads)
        compose.setContent {
            val t by settings.theme.collectAsState()
            TalktoTheme(t) { CompositionLocalProvider(LocalReducedMotion provides true) { SettingsScreen(onBack = {}, vm = vm) } }
        }
    }

    private fun exists(tag: String) = compose.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun back() = compose.onNodeWithContentDescription(fx.context.getString(app.talkto.R.string.navigate_back)).performClick()
    private fun click(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun every_category_opens_its_page_and_back_returns_to_the_list() {
        showSettings()
        for (id in listOf("appearance", "voice", "emotion", "cleanup", "bubble", "keyboard", "tasks", "privacy", "about")) {
            compose.onNodeWithTag("settings-cat-$id").performClick()
            compose.waitUntil(5_000) { exists("settings-page-$id") }
            back()
            compose.waitUntil(5_000) { exists("settings-cat-$id") }
        }
    }

    @Test fun the_summaries_are_live_values() {
        settings.allDayMinute = 8 * 60 + 30
        showSettings()
        compose.onNodeWithTag("settings-cat-tasks").assertTextContains("08:30", substring = true)
        compose.onNodeWithTag("settings-cat-about").assertTextContains(fx.context.packageManager.getPackageInfo(fx.context.packageName, 0).versionName!!, substring = true)
        compose.onNodeWithTag("settings-cat-appearance").assertTextContains(settings.theme.value.theme.label, substring = true)
    }

    @Test fun search_finds_a_setting_by_its_name_and_says_so_when_there_is_none() {
        showSettings()
        compose.onNodeWithTag("settings-search").performTextInput("amoled")
        compose.waitUntil(5_000) { exists("settings-result-0") }
        assertFalse(exists("settings-cat-voice"))
        compose.onNodeWithTag("settings-result-0").performClick()
        compose.waitUntil(5_000) { exists("settings-page-appearance") }
        back()
        compose.onNodeWithTag("settings-search").performTextInput("zzzqq")
        compose.waitUntil(5_000) { exists("settings-empty") }
        assertFalse(exists("settings-result-0"))
    }

    @Test fun speech_backend_is_chosen_on_the_voice_page_and_found_by_search() {   // 0.8 P3
        val before = store.speechBackend
        try {
            showSettings()
            compose.onNodeWithTag("settings-search").performTextInput("run speech")
            compose.waitUntil(5_000) { exists("settings-result-0") }
            compose.onNodeWithTag("settings-result-0").performClick()
            compose.waitUntil(5_000) { exists("settings-page-voice") }
            click("speech-backend-cpu")
            compose.waitUntil(5_000) { store.speechBackend == "cpu" }
            assertEquals(store.active(app.talkto.ui.settings.SettingsRepository(fx.context).language).isNotEmpty(), exists("speech-backend-status"))
        } finally { store.speechBackend = before }
    }

    @Test fun search_matches_a_setting_on_a_deep_page_not_only_the_category() {
        showSettings()
        compose.onNodeWithTag("settings-search").performTextInput("snooze")
        compose.waitUntil(5_000) { exists("settings-result-0") }
        compose.onNodeWithTag("settings-result-0").performClick()
        compose.waitUntil(5_000) { exists("settings-page-tasks") }
    }

    @Test fun a_theme_tile_sets_the_theme_and_its_accent_and_an_accent_chip_overrides_it() {
        showSettings()
        compose.onNodeWithTag("settings-cat-appearance").performClick()
        compose.waitUntil(5_000) { exists("theme-plum") }
        click("theme-plum")
        compose.waitUntil(5_000) { settings.theme.value.theme == AppTheme.Plum }
        assertEquals(Accent.Violet, settings.theme.value.accent)
        click("accent-rose")
        compose.waitUntil(5_000) { settings.theme.value.accent == Accent.Rose }
        assertEquals(AppTheme.Plum, settings.theme.value.theme)
        val fresh = SettingsRepository(fx.context).theme.value   // survives a restart
        assertEquals(AppTheme.Plum, fresh.theme); assertEquals(Accent.Rose, fresh.accent)
    }

    @Test fun dynamic_colour_turns_the_theme_grid_off_and_says_why() {
        settings.update(settings.theme.value.copy(dynamicColor = true, theme = AppTheme.Session))
        showSettings()
        compose.onNodeWithTag("settings-cat-appearance").performClick()
        compose.waitUntil(5_000) { exists("theme-moss") }
        assertTrue(exists("theme-dynamic-note"))
        compose.onNodeWithTag("theme-moss").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(AppTheme.Session, settings.theme.value.theme)   // the tap did nothing
    }

    @Test fun changing_the_theme_moves_the_whole_colour_scheme() {
        var t by mutableStateOf(ThemeSettings(ThemeMode.Dark, dynamicColor = false, theme = AppTheme.Session))
        var surface = androidx.compose.ui.graphics.Color.Unspecified
        compose.setContent { TalktoTheme(t) { surface = MaterialTheme.colorScheme.surface } }
        compose.waitForIdle()
        assertEquals(androidx.compose.ui.graphics.Color(0xFF0C0D12), surface)
        t = t.copy(theme = AppTheme.Harbour)
        compose.waitUntil(5_000) { surface == androidx.compose.ui.graphics.Color(0xFF090E11) }   // after the 220 ms cross-fade
    }

    @Test fun the_tasks_page_saves_the_snooze_lengths_and_opens_the_all_day_dialog() {
        var changed = 0
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) { TasksSettings(settings, true, {}, { changed++ }) } } }
        click("settings-snooze-short-15"); click("settings-snooze-long-120")
        assertEquals(15, settings.snoozeShort); assertEquals(120, settings.snoozeLong)
        assertEquals(15, SettingsRepository(fx.context).snoozeShort)
        click("settings-allday-time"); compose.waitUntil(5_000) { exists("settings-allday-ok") }
        compose.onNodeWithTag("settings-allday-ok").performClick()
        compose.waitUntil(5_000) { changed == 1 }
        assertEquals(minuteBefore, settings.allDayMinute)
    }

    @Test fun the_exact_alarm_row_says_allowed_or_not_and_the_fix_button_only_shows_when_it_is_not() {
        var fixed = 0
        var exact by mutableStateOf(true)
        compose.setContent { TalktoTheme(ThemeSettings(dynamicColor = false)) { androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) { TasksSettings(settings, exact, { fixed++ }, {}) } } }
        assertFalse(exists("settings-alarms-fix"))
        exact = false
        compose.waitUntil(5_000) { exists("settings-alarms-fix") }
        click("settings-alarms-fix")
        assertEquals(1, fixed)
    }

    @Test fun the_snooze_buttons_of_a_reminder_follow_the_setting() {
        assertEquals("Snooze 15 min", ReminderReceiver.snoozeLabel(fx.context, 15))
        assertEquals("Snooze 1 h", ReminderReceiver.snoozeLabel(fx.context, 60))
        assertEquals("Snooze 2 h", ReminderReceiver.snoozeLabel(fx.context, 120))
    }

    private fun tomorrow() = LocalDate.now(zone).plusDays(1)
    private fun at(ms: Long?) = Instant.ofEpochMilli(ms!!).atZone(zone).toLocalTime()
    private fun day(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    @Test fun the_all_day_time_decides_when_typed_voice_and_repeating_reminders_ring() = runBlocking {
        settings.allDayMinute = 8 * 60 + 30
        val c = capture()
        // typed or spoken words: both go through add()
        val added = c.add("remind me to call mom tomorrow", plain = true)
        val t = tasks.get((added as TaskCapture.Status.Added).ids.first())!!
        assertEquals(LocalTime.of(8, 30), at(t.remindAt)); assertTrue(scheduler.isSet(t.id))
        // a repeating task moves to its next day at the same time
        val rep = c.save(Task(title = "water plants", dueAt = day(tomorrow()), dueHasTime = false, remindAt = day(tomorrow()) + 1000, repeat = "daily"))
        assertEquals(LocalTime.of(8, 30), at(rep.remindAt))
        c.setDone(rep, true)
        val next = tasks.get(rep.id)!!
        assertEquals(LocalTime.of(8, 30), at(next.remindAt)); assertTrue(next.dueAt!! > rep.dueAt!!)
        // a task with a time keeps its own time
        val timed = c.save(Task(title = "call", dueAt = day(tomorrow()) + 18 * 3_600_000L, dueHasTime = true, remindAt = day(tomorrow()) + 18 * 3_600_000L))
        assertEquals(LocalTime.of(18, 0), at(timed.remindAt))
    }

    @Test fun a_new_all_day_time_moves_the_reminders_already_set() = runBlocking {
        settings.allDayMinute = 9 * 60   // whatever the phone had before; tearDown puts it back
        val c = capture()
        val t = c.save(Task(title = "file taxes", dueAt = day(tomorrow()), dueHasTime = false, remindAt = day(tomorrow()) + 9 * 3_600_000L))
        assertEquals(LocalTime.of(9, 0), at(t.remindAt))
        settings.allDayMinute = 7 * 60 + 15
        c.retimeAllDay()   // runs on TaskCapture's own scope: wait for the new time
        val end = System.currentTimeMillis() + 5_000
        while (at(tasks.get(t.id)!!.remindAt) != LocalTime.of(7, 15) && System.currentTimeMillis() < end) kotlinx.coroutines.delay(50)
        val moved = tasks.get(t.id)!!
        assertEquals(LocalTime.of(7, 15), at(moved.remindAt)); assertTrue(scheduler.isSet(t.id))
        assertNotNull(moved.dueAt)
    }
}
