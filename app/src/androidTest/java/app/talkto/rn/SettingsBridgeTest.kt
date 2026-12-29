package app.talkto.rn

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.cleanup.SecretBox
import app.talkto.gallery.TestDeps
import app.talkto.model.Task
import dagger.hilt.android.EntryPointAccessors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import app.talkto.ui.meeting.MeetingNeeds
import app.talkto.ui.settings.NotetakerWaiting
import app.talkto.ui.settings.SettingsRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsBridgeTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private val settings = SettingsRepository(app)
    private val sealed = settings.cleanupKeySealed
    private val minute = settings.allDayMinute
    private val size = settings.liveTextSp

    @After fun back() { settings.cleanupKeySealed = sealed; settings.allDayMinute = minute; settings.liveTextSp = size }

    @Test fun every_setting_of_the_repository_has_a_way_in() {
        val methods = SettingsRepository::class.java.declaredMethods
        val getters = methods.filter { it.parameterCount == 0 }.map { it.name }.toSet()
        val vars = methods.filter { it.name.startsWith("set") && it.parameterCount == 1 && it.name.replaceFirst("set", "get") in getters }
            .map { it.name.removePrefix("set").replaceFirstChar(Char::lowercase) }
        assertTrue("reflection found too little: $vars", vars.size > 30)
        val known = SettingsModule.simple(settings).keys + SettingsModule.named + SettingsModule.elsewhere
        assertEquals(emptyList<String>(), vars.filter { it !in known })
    }

    @Test fun a_number_from_javascript_becomes_an_int() {
        SettingsModule.set(settings, "allDayMinute", 495.0)
        assertEquals(495, settings.allDayMinute)
        SettingsModule.set(settings, "liveTextSp", 40.0)
        assertEquals(40f, settings.liveTextSp)
    }

    @Test fun a_new_all_day_time_moves_the_reminders_already_set() = runBlocking {
        val deps = EntryPointAccessors.fromApplication(app, TestDeps::class.java)
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        fun at(ms: Long?) = Instant.ofEpochMilli(ms!!).atZone(zone).toLocalTime()
        val before = deps.settings().allDayMinute
        val t = deps.taskCapture().save(Task(title = "file the settings taxes", dueAt = day, dueHasTime = false, remindAt = day + 9 * 3_600_000L))
        try {
            SettingsModule().apply { testContext = app }.change("allDayMinute", 435.0)
            val end = System.currentTimeMillis() + 5_000
            while (at(deps.tasks().get(t.id)!!.remindAt) != LocalTime.of(7, 15) && System.currentTimeMillis() < end) delay(50)
            assertEquals(LocalTime.of(7, 15), at(deps.tasks().get(t.id)!!.remindAt))
        } finally { deps.taskCapture().delete(t.id); deps.settings().allDayMinute = before }
    }

    @Test fun the_server_key_never_leaves() {
        settings.cleanupKeySealed = SecretBox.seal("sk-only-on-this-phone")
        val told = SettingsModule().apply { testContext = app }.state(MeetingNeeds(), NotetakerWaiting(0, null, false)).toString()
        assertTrue(told.contains("hasKey=true"))
        assertFalse(told.contains("sk-only-on-this-phone"))
        assertFalse(told.contains(settings.cleanupKeySealed))
    }
}
