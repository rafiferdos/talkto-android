package app.talkto.model

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** The board every 0.8 P2 test starts from: Wed 16 December 2026, 10:00 in Dhaka. */
object P2 {
    val zone: ZoneId = ZoneId.of("Asia/Dhaka")
    val now: ZonedDateTime = LocalDateTime.of(2026, 12, 16, 10, 0).atZone(zone)
    fun ms(month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long = LocalDateTime.of(2026, month, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    val board = TaskBoard(
        tasks = listOf(
            Task(1, "Call mom", dueAt = ms(12, 16, 18), dueHasTime = true, createdAt = 1, sort = 1),
            Task(2, "Water the plants", dueAt = ms(12, 16), createdAt = 2, sort = 2),
            Task(3, "Send report", dueAt = ms(12, 14), createdAt = 3, sort = 3, projectId = 2, sectionId = 1),
            Task(4, "Pay rent", doneAt = ms(12, 15, 9), createdAt = 4),
        ),
        projects = listOf(Project.inbox, Project(2, "Work")),
        sections = listOf(Section(1, 2, "Todo"), Section(2, 2, "Doing", 1)),
    )

    fun run(text: String, on: TaskBoard = board): TaskOutcome =
        TaskEngine.apply(on, TaskCommands.plain(text, now, on.tasks, null, Names.of(on)), now)
}
