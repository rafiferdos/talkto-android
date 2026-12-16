package app.talkto.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class TaskGroupsTest {
    private val zone = ZoneId.of("Asia/Dhaka")
    private val now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone)   // Wednesday
    private val nowMs = now.toInstant().toEpochMilli()
    private fun at(day: Int, hour: Int? = null) = ZonedDateTime.of(2026, 12, day, hour ?: 0, 0, 0, 0, zone).toInstant().toEpochMilli()
    private fun task(id: Long, due: Long? = null, time: Boolean = false, priority: Int = 0) = Task(id = id, title = "t$id", dueAt = due, dueHasTime = time, priority = priority)

    @Test fun `sections follow the clock`() {
        val g = TaskGroups.of(listOf(
            task(1, at(15)),            // all day yesterday: overdue
            task(2, at(16, 9), true),   // 9:00 today, now is 10:00: overdue
            task(3, at(16, 17), true),  // 17:00 today
            task(4, at(16)),            // all day today: still today
            task(5, at(18)), task(6, at(17, 8), true), task(7, at(17)),
            task(8),
        ), nowMs, zone)
        assertEquals(listOf(1L, 2L), g.overdue.map { it.id })
        assertEquals(listOf(4L, 3L), g.today.map { it.id })   // all-day (midnight) sorts before a time
        assertEquals(listOf(17, 18), g.upcoming.map { it.date.dayOfMonth })
        assertEquals(listOf(7L, 6L), g.upcoming[0].tasks.map { it.id })
        assertEquals(listOf(8L), g.someday.map { it.id })
        assertEquals(8, g.openCount)
    }

    @Test fun `someday puts the urgent ones first and an empty list is empty`() {
        assertEquals(listOf(2L, 1L), TaskGroups.of(listOf(task(1), task(2, priority = 2)), nowMs, zone).someday.map { it.id })
        assertEquals(0, TaskGroups.of(emptyList(), nowMs, zone).openCount)
    }

    @Test fun `due chips`() {
        fun label(t: Task, under: Boolean = false) = TaskGroups.dueLabel(t, nowMs, zone, under, Locale.ENGLISH)
        assertEquals("17:00", label(task(1, at(16, 17), true)))
        assertEquals("Today", label(task(2, at(16))))
        assertEquals("Fri 18", label(task(3, at(18))))
        assertEquals("Fri 18 08:00", label(task(4, at(18, 8), true)))
        assertEquals("08:00", label(task(4, at(18, 8), true), under = true))
        assertNull(label(task(5, at(18)), under = true))
        assertNull(label(task(6)))
    }
}
