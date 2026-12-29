package app.talkto.rn

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import app.talkto.design.Accent
import app.talkto.design.AppTheme
import app.talkto.design.ThemeMode
import app.talkto.speech.ModelStore
import app.talkto.tasks.ReminderReceiver
import app.talkto.ui.settings.SettingsRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The Settings pages in React Native: every case of the old SettingsScreenTest that is about a page. */
class SettingsRnTest {
    @get:Rule val rn = RnRule()
    private val settings get() = rn.deps.settings()
    private val store by lazy { ModelStore(rn.app) }
    private lateinit var theme: app.talkto.design.ThemeSettings
    private var minute = 0; private var short = 0; private var long = 0; private var show = true; private var key = ""; private var backend = ""; private var meeting = ""; private var audio = ""

    @Before fun remember() {
        theme = settings.theme.value; minute = settings.allDayMinute; short = settings.snoozeShort; long = settings.snoozeLong; show = settings.toneShow
        key = settings.cleanupKeySealed; backend = store.speechBackend; meeting = settings.meetingWhen.name; audio = settings.meetingKeepAudio
        settings.update(theme.copy(mode = ThemeMode.Dark, dynamicColor = false, amoled = false, theme = AppTheme.Session, accent = AppTheme.Session.accent))
    }

    @After fun putBack() {
        SettingsModule.exactForTests = null
        settings.update(theme); settings.allDayMinute = minute; settings.snoozeShort = short; settings.snoozeLong = long; settings.toneShow = show
        settings.cleanupKeySealed = key; store.speechBackend = backend; settings.meetingWhen = app.talkto.model.MeetingWhen.valueOf(meeting); settings.meetingKeepAudio = audio
    }

    private fun list() { rn.open(); rn.see("notes-grid"); Thread.sleep(500); rn.tap("home-menu"); rn.see("drawer-settings"); Thread.sleep(500); rn.tap("drawer-settings"); rn.see("settings-list"); Thread.sleep(500) }
    private fun page(id: String) { rn.scrollTo("settings-cat-$id").click(); rn.see("settings-page-$id"); Thread.sleep(500) }
    private fun click(id: String) { rn.scrollTo(id).click(); Thread.sleep(400) }
    private fun back(to: String) { rn.tap("settings-back"); rn.see(to); Thread.sleep(400) }
    private fun exists(id: String) = rn.device.hasObject(By.res(id))
    private fun until(what: String, ok: () -> Boolean) { val end = System.currentTimeMillis() + 8_000; while (!ok() && System.currentTimeMillis() < end) Thread.sleep(100); assertTrue(what, ok()) }

    @Test fun every_category_opens_its_page_and_back_returns_to_the_list() {
        list()
        for (id in listOf("appearance", "voice", "emotion", "cleanup", "bubble", "keyboard", "notetaker", "tasks", "privacy", "about")) { page(id); back("settings-list") }
    }

    @Test fun the_summaries_are_live_values() {
        settings.allDayMinute = 8 * 60 + 30
        list()
        rn.text("08:30")
        rn.text(settings.theme.value.theme.label)
        val version = rn.app.packageManager.getPackageInfo(rn.app.packageName, 0).versionName!!
        rn.scrollTo("settings-cat-about"); rn.text(version)
    }

    @Test fun search_finds_a_setting_by_its_name_and_says_so_when_there_is_none() {
        list()
        rn.see("settings-search").text = "amoled"
        rn.see("settings-result-0"); assertFalse(exists("settings-cat-voice"))
        rn.tap("settings-result-0"); rn.see("settings-page-appearance"); rn.see("settings-amoled")   // the page scrolled to it
        back("settings-list")
        rn.see("settings-search").text = "zzzqq"
        rn.see("settings-empty"); assertFalse(exists("settings-result-0"))
    }

    @Test fun search_matches_a_setting_on_a_deep_page_not_only_the_category() {
        list()
        rn.see("settings-search").text = "snooze"
        rn.see("settings-result-0"); Thread.sleep(400); rn.tap("settings-result-0")
        rn.see("settings-page-tasks")
    }

    @Test fun speech_backend_is_chosen_on_the_voice_page_and_found_by_search() {
        list()
        rn.see("settings-search").text = "run speech"
        rn.see("settings-result-0"); Thread.sleep(400); rn.tap("settings-result-0")
        rn.see("settings-page-voice"); Thread.sleep(500)
        click("speech-backend-cpu")
        until("cpu chosen") { store.speechBackend == "cpu" }
        assertEquals(store.active(settings.language).isNotEmpty(), exists("speech-backend-status"))
    }

    @Test fun a_theme_tile_sets_the_theme_and_its_accent_and_an_accent_chip_overrides_it() {
        list(); page("appearance")
        click("theme-plum")
        until("plum") { settings.theme.value.theme == AppTheme.Plum }
        assertEquals(Accent.Violet, settings.theme.value.accent)
        Thread.sleep(900)   // the circle that spreads from the tile
        click("accent-rose")
        until("rose") { settings.theme.value.accent == Accent.Rose }
        assertEquals(AppTheme.Plum, settings.theme.value.theme)
        val fresh = SettingsRepository(rn.app).theme.value   // survives a restart
        assertEquals(AppTheme.Plum, fresh.theme); assertEquals(Accent.Rose, fresh.accent)
    }

    @Test fun dynamic_colour_turns_the_theme_grid_off_and_says_why() {
        settings.update(settings.theme.value.copy(dynamicColor = true))
        list(); page("appearance")
        rn.scrollTo("theme-moss"); rn.scrollTo("theme-dynamic-note")
        rn.device.findObject(By.res("theme-moss"))?.click(); Thread.sleep(900)
        assertEquals(AppTheme.Session, settings.theme.value.theme)   // the tap did nothing
    }

    @Test fun changing_the_theme_moves_the_whole_colour_scheme() {
        list(); page("appearance")
        fun ground() = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().let { it.getPixel(4, it.height / 2) and 0xFFFFFF }
        assertEquals(0x0C0D12, ground())
        click("theme-harbour")
        until("harbour ground, was ${"%06X".format(ground())}") { ground() == 0x090E11 }
    }

    @Test fun the_tasks_page_saves_the_snooze_lengths_and_opens_the_all_day_dialog() {
        settings.allDayMinute = 9 * 60   // before the page is opened: it shows what it was told
        list(); page("tasks")
        click("settings-snooze-short-15"); click("settings-snooze-long-120")
        until("saved") { settings.snoozeShort == 15 && settings.snoozeLong == 120 }
        assertEquals(15, SettingsRepository(rn.app).snoozeShort)
        click("settings-allday-time"); rn.text("OK").click(); Thread.sleep(600)
        assertEquals("OK without a change keeps the time", 9 * 60, settings.allDayMinute)
    }

    @Test fun the_exact_alarm_row_says_allowed_or_not_and_the_fix_button_only_shows_when_it_is_not() {
        SettingsModule.exactForTests = true
        list(); page("tasks")
        rn.scrollTo("settings-alarms-status"); assertFalse(exists("settings-alarms-fix"))
        SettingsModule.exactForTests = false
        list(); page("tasks")   // coming back to the app is what reads the permission again
        rn.scrollTo("settings-alarms-fix")
    }

    @Test fun the_snooze_buttons_of_a_reminder_follow_the_setting() {
        assertEquals("Snooze 15 min", ReminderReceiver.snoozeLabel(rn.app, 15))
        assertEquals("Snooze 1 h", ReminderReceiver.snoozeLabel(rn.app, 60))
        assertEquals("Snooze 2 h", ReminderReceiver.snoozeLabel(rn.app, 120))
    }

    @Test fun a_switch_and_a_chip_write_their_setting_and_the_page_follows() {
        settings.toneShow = true
        list(); page("emotion")
        rn.see("emotion-preview")
        click("emotion-show")
        until("off") { !settings.toneShow }
        rn.gone("emotion-preview")
    }

    @Test fun a_typed_server_key_is_stored_sealed_and_never_shown_again() {
        val on = settings.cleanupOn; val source = settings.cleanupSource; settings.cleanupOn = true; settings.cleanupSource = "server"; settings.cleanupKeySealed = ""
        try {
            list(); page("cleanup")
            rn.scrollTo("cleanup-key").text = "sk-typed-here"
            until("sealed") { app.talkto.cleanup.SecretBox.open(settings.cleanupKeySealed) == "sk-typed-here" }
            assertFalse(settings.cleanupKeySealed.contains("sk-typed-here"))
            rn.leave(); rn.see("settings-list"); Thread.sleep(400); page("cleanup")
            rn.scrollTo("cleanup-key")
            assertFalse(rn.device.hasObject(By.textContains("sk-typed-here")))
        } finally { settings.cleanupOn = on; settings.cleanupSource = source }
    }

    @Test fun the_notetaker_choices_are_saved() {
        list(); page("notetaker")
        click("when-Manual"); until("manual") { settings.meetingWhen.name == "Manual" }
        click("keep-audio-30"); until("30 days") { settings.meetingKeepAudio == "30" }
    }

    @Test fun each_back_goes_one_step_from_a_page_to_the_list_to_home() {
        list(); page("privacy")
        rn.scrollTo("export-folder")
        back("settings-list"); back("notes-grid")
    }
}
