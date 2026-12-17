package app.talkto.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.Task
import app.talkto.widget.TasksWidget
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class TasksWidgetTest {
    @Test fun lists_today_and_overdue() {
        val zone = ZoneId.of("Asia/Dhaka")
        val today = LocalDate.of(2026, 12, 16)
        fun at(d: LocalDate, hour: Int) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        val open = listOf(Task(1, "Late", dueAt = at(today.minusDays(1), 0)), Task(2, "Call mom", dueAt = at(today, 18), dueHasTime = true), Task(3, "Later", dueAt = at(today.plusDays(1), 0)), Task(4, "Someday"))
        assertEquals("○ Late\n○ Call mom  18:00", TasksWidget.lines(open, "none", today, zone))
        assertEquals("none", TasksWidget.lines(emptyList(), "none", today, zone))
    }
}
