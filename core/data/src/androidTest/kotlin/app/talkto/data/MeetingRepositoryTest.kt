package app.talkto.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.SpeakerTurn
import app.talkto.model.SummaryItem
import app.talkto.model.SummarySentence
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeetingRepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder<TalktoDatabase>(ApplicationProvider.getApplicationContext<android.content.Context>()).setDriver(BundledSQLiteDriver()).build()
    private val repo = MeetingRepository(db)
    @After fun close() = db.close()

    private suspend fun meeting(uid: String = "a", title: String = "") = repo.create(Meeting(uid = uid, title = title, createdAt = 1000))
    private suspend fun lines(id: Long) = repo.get(id)!!.lines
    private fun summary(vararg ids: Long, title: String = "The plan") = MeetingSummary(listOf(SummarySentence("s", ids.toList())), listOf(SummaryItem(LineKind.Decision, "d", ids.toList())), title, "m")

    @Test fun a_meeting_fills_in_step_by_step_and_goes_with_everything_it_had() = runTest {
        val id = meeting()
        repo.setPieces(id, listOf(SpeakerTurn(0, 4000, 0), SpeakerTurn(4000, 9000, 1)))
        assertEquals(listOf(null, null), lines(id).map { it.text })
        repo.setText(lines(id)[0].id, "hello", "en"); repo.addMark(id, 4200, " "); repo.rename(id, 0, " Anna ")
        val m = repo.get(id)!!
        assertEquals("Anna", m.nameOf(0)); assertEquals("Speaker 2", m.nameOf(1)); assertNull(m.marks.single().note)
        repo.delete(id)
        for (t in listOf("meetings", "meeting_speakers", "meeting_segments", "meeting_marks")) assertEquals(t, 0L, count(t))
    }
    private suspend fun count(t: String) = when (t) { "meetings" -> db.meetings().all().size; "meeting_speakers" -> db.meetings().speakers(1).size; "meeting_segments" -> db.meetings().segments(1).size; else -> db.meetings().marks(1).size }.toLong()

    @Test fun an_edited_summary_is_never_replaced() = runTest {
        val id = meeting()
        repo.putSummary(id, summary()); assertEquals("The plan", repo.get(id)!!.title)
        repo.putSummary(id, summary(title = "Better")); assertEquals("Better", repo.get(id)!!.summary!!.title); assertEquals("a title once given stays", "The plan", repo.get(id)!!.title)
        val mine = summary(title = "Mine"); repo.editSummary(id, mine)
        repo.putSummary(id, summary(title = "Newest"))
        assertEquals(mine, repo.get(id)!!.summary); assertEquals("Newest", repo.get(id)!!.offer!!.title)
        repo.setPieces(id, emptyList()); assertEquals(mine, repo.get(id)!!.summary)
        repo.answerOffer(id, take = false); assertEquals(mine, repo.get(id)!!.summary); assertNull(repo.get(id)!!.offer)
        repo.putSummary(id, summary(title = "Newest")); repo.answerOffer(id, take = true)
        assertEquals("Newest", repo.get(id)!!.summary!!.title); assertFalse(repo.get(id)!!.summaryEdited)
    }

    @Test fun two_speakers_that_are_one_person_become_one() = runTest {
        val id = meeting(); repo.setPieces(id, listOf(SpeakerTurn(0, 1, 0), SpeakerTurn(1, 2, 1), SpeakerTurn(2, 3, 2)))
        repo.rename(id, 2, "Ben"); repo.merge(id, 2, 0)
        val m = repo.get(id)!!
        assertEquals(listOf(0, 1, 0), m.lines.map { it.speaker }); assertEquals(mapOf(0 to "Ben"), m.names)
        repo.merge(id, 1, 1); assertEquals(3, lines(id).size)
    }

    @Test fun search_reads_every_line_and_takes_signs_literally() = runTest {
        val a = meeting("a", "Budget"); val b = meeting("b", "Lunch")
        repo.setPieces(b, listOf(SpeakerTurn(0, 1, 0))); repo.setText(lines(b)[0].id, "আমরা 50% ছাড় দেব", "bn")
        assertEquals(listOf(b), repo.list("50%").map { it.id }); assertEquals(listOf(b), repo.list("ছাড়".let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFC) }).map { it.id }.ifEmpty { repo.list("ছাড়").map { it.id } })
        assertEquals(listOf(a), repo.list("budg").map { it.id }); assertEquals(emptyList<Meeting>(), repo.list("5_%")); assertEquals(2, repo.list(" ").size)
    }

    @Test fun a_found_meeting_says_why_and_the_file_format_finds_nothing() = runTest {
        val a = meeting("a", "Budget"); repo.setPieces(a, listOf(SpeakerTurn(0, 1, 0))); repo.setText(lines(a)[0].id, "we meet on the roof", "en")
        repo.putSummary(a, MeetingSummary(listOf(SummarySentence("Money is short."), SummarySentence("Spring is safe."))))
        assertEquals("we meet on the roof", repo.list("roof").single().found); assertEquals("Spring is safe.", repo.list("spring").single().found)
        assertEquals("the row shows it", null, repo.list("money").single().found)
        assertEquals("a field name of the stored summary", emptyList<Meeting>(), repo.list("overview"))
    }

    @Test fun unfinished_and_cut_off_meetings_are_found() = runTest {
        val a = meeting("a"); val b = meeting("b"); val c = meeting("c")
        repo.setProgress(b, MeetingStatus.Waiting, MeetingStep.Words, 1); repo.setProgress(c, MeetingStatus.Ready, MeetingStep.Done)
        assertEquals(listOf(a), repo.cutOff().map { it.id }); assertEquals(listOf(b to 1), repo.unfinished().map { it.id to it.tries })
    }

    @Test fun a_backup_brings_a_meeting_back_once_with_its_summary_tied_to_its_lines() = runTest {
        val id = repo.create(Meeting(uid = "x", title = "T", createdAt = 5, notes = "n", names = mapOf(1 to "Ben"), lines = listOf(MeetingLine(0, 0, 9, 1, "yes", "en"), MeetingLine(0, 9, 12, 0, "no", "en", "Key"))))
        repo.editSummary(id, summary(lines(id)[1].id)); repo.addMark(id, 3, "here")
        val backup = BackupRepository(db, NoteRepository(db), DictationRepository(db))
        val text = backup.export("test")
        repeat(5) { repo.setPieces(meeting("fill$it"), listOf(SpeakerTurn(0, 1, 0))) }   // so the ids of the copy differ
        backup.import(text); assertEquals(6, repo.list().size)
        repo.delete(id); backup.import(text)
        val m = repo.get(repo.list("yes").single().id)!!
        assertEquals("Ben", m.nameOf(1)); assertEquals("n", m.notes); assertEquals("here", m.marks.single().note); assertEquals("Key", m.lines[1].mark)
        assertEquals(listOf(m.lines[1].id), m.summary!!.items.single().lines); assertTrue(m.summaryEdited && m.status == MeetingStatus.Ready)
    }
}
