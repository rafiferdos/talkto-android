package app.talkto.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.Reminder
import app.talkto.model.Task
import app.talkto.model.TaskCommands
import app.talkto.model.TaskEngine
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration

@RunWith(AndroidJUnit4::class)
class TaskRepositoryTest {
    private lateinit var db: TalktoDatabase
    private val clock = TestClock()
    private lateinit var tasks: TaskRepository

    @Before fun open() { db = inMemoryDb(); tasks = TaskRepository(db, clock) }
    @After fun close() { db.close() }

    @Test fun a_task_round_trips_and_open_ones_come_soonest_first_with_undated_last() = runTest {
        val soon = tasks.upsert(Task(title = "Call mom", dueAt = 2_000, dueHasTime = true, remindAt = 2_000, labels = listOf("family"), reminders = listOf(Reminder(offsetMin = 30))))
        tasks.upsert(Task(title = "Someday"))
        tasks.upsert(Task(title = "Earlier", dueAt = 1_000, repeat = "weekly", priority = 2))
        assertEquals(listOf("Earlier", "Call mom", "Someday"), tasks.open().map { it.title })
        val back = tasks.get(soon.id)!!
        assertEquals(listOf("family"), back.labels); assertEquals(listOf(Reminder(offsetMin = 30)), back.reminders); assertEquals(2_000L, back.remindAt); assertTrue(back.dueHasTime)
        assertEquals(clock.millis(), back.createdAt)
    }

    @Test fun completing_moves_a_task_to_done_and_it_can_be_undone_or_deleted() = runTest {
        val t = tasks.upsert(Task(title = "Buy milk"))
        clock.advance(Duration.ofMinutes(1))
        tasks.setDone(t.id, true)
        assertEquals(0, tasks.open().size); assertEquals(1, tasks.done().size)
        assertEquals(clock.millis(), tasks.get(t.id)!!.doneAt)
        tasks.setDone(t.id, false)
        assertEquals(1, tasks.open().size); assertNull(tasks.get(t.id)!!.doneAt)
        tasks.delete(t.id)
        assertNull(tasks.get(t.id))
    }

    @Test fun updating_keeps_the_creation_time_and_withReminders_lists_only_open_tasks_with_an_alert() = runTest {
        val t = tasks.upsert(Task(title = "A", remindAt = 5_000))
        tasks.upsert(Task(title = "B"))
        val c = tasks.upsert(Task(title = "C", remindAt = 6_000))
        tasks.setDone(c.id, true)
        clock.advance(Duration.ofHours(1))
        val edited = tasks.upsert(t.copy(title = "A2"))
        assertEquals(t.createdAt, edited.createdAt); assertTrue(edited.updatedAt > t.updatedAt)
        assertEquals(listOf("A2"), tasks.withReminders().map { it.title })
    }

    @Test fun a_task_deleted_while_it_was_being_edited_comes_back_as_a_new_one() = runTest {
        val t = tasks.upsert(Task(title = "A"))
        tasks.delete(t.id)
        assertNotNull(tasks.upsert(t.copy(title = "A again")).also { assertEquals("A again", it.title) })
        assertEquals(1, tasks.all().size)
    }

    @Test fun a_change_made_by_the_engine_is_saved_and_the_reverse_difference_puts_it_back_with_the_same_ids() = runTest {
        val now = ZonedDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Dhaka"))
        val start = tasks.board()
        val made = tasks.commit(start, TaskEngine.apply(start, TaskCommands.plain("create project Home and add paint the door to project Home label diy", now, emptyList()), now).board)
        val door = made.tasks.single()
        assertEquals("Home", made.project(door.projectId)!!.name); assertEquals(listOf("diy"), door.labels)
        val step = tasks.commit(made, TaskEngine.apply(made, TaskCommands.plain("add a sub-task to paint the door: buy paint", now, made.tasks), now).board)
        val commented = tasks.commit(step, TaskEngine.apply(step, TaskCommands.plain("comment on paint the door: the green one", now, step.tasks), now).board)
        val gone = tasks.commit(commented, TaskEngine.delete(commented, door.id, now))
        assertEquals(0, gone.tasks.size); assertEquals(0, gone.comments.size)
        val back = tasks.commit(gone, commented)
        assertEquals(commented.tasks.map { it.id to it.title }.toSet(), back.tasks.map { it.id to it.title }.toSet())
        assertEquals(door.id, back.tasks.first { it.parentId != null }.parentId)
        assertEquals("The green one", back.comments.single().text); assertEquals(listOf("diy"), back.task(door.id)!!.labels)
    }
}
