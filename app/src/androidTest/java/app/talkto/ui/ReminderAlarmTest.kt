package app.talkto.ui

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.talkto.data.TalktoDatabase
import app.talkto.data.TaskRepository
import app.talkto.tasks.ReminderScheduler
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * P7 exit test on the emulator: a reminder one minute ahead is in `dumpsys alarm`, and after it fires the notification is in `dumpsys notification`.
 * Uses a made-up task id and title, so no real task is touched. The shell grants the notification permission and the exact-alarm app-op first.
 */
class ReminderAlarmTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder<TalktoDatabase>(context).setDriver(BundledSQLiteDriver()).build()
    private val scheduler = ReminderScheduler(context, TaskRepository(db))
    private val id = 987_001L
    private val title = "Reminder alarm test ${System.nanoTime() % 100000}"

    private fun shell(cmd: String): String {
        val fd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).bufferedReader().use { it.readText() }
    }

    @Before fun setUp() {
        shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        shell("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
        shell("cmd notification cancel_all ${context.packageName}")
    }

    @After fun tearDown() { scheduler.cancel(id); shell("cmd notification cancel_all ${context.packageName}"); db.close() }

    @Test fun reminderIsInTheAlarmListAndThenInTheNotificationList() {
        assertTrue("exact alarms should be allowed after the app-op", scheduler.exact)
        val at = System.currentTimeMillis() + 60_000
        assertTrue(scheduler.schedule(id, title, at))
        val alarms = shell("dumpsys alarm")
        assertTrue("the alarm list should hold an RTC_WAKEUP alarm of ${context.packageName}", alarms.lines().any { it.contains("RTC_WAKEUP") && it.contains(context.packageName) })
        assertTrue(alarms.contains("talkto://task/$id") || alarms.contains("ReminderReceiver") || alarms.contains("REMINDER_FIRE"))

        var posted = false
        val deadline = System.currentTimeMillis() + 100_000
        while (System.currentTimeMillis() < deadline && !posted) {
            Thread.sleep(3_000)
            posted = shell("dumpsys notification --noredact").contains(title)
        }
        assertTrue("the notification \"$title\" should be posted after the alarm fires", posted)
    }

    @Test fun cancelledReminderDoesNotStay() {
        scheduler.schedule(id, title, System.currentTimeMillis() + 120_000)
        scheduler.cancel(id)
        assertFalse(shell("dumpsys alarm").lines().any { it.contains("talkto://task/$id") })
    }

    @Test fun aReminderInThePastIsNotSet() { assertFalse(scheduler.schedule(id, title, System.currentTimeMillis() - 1_000)) }
}
