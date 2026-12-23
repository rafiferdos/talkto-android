package app.talkto.gallery

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.talkto.meeting.MeetingRecording
import app.talkto.model.LineKind
import app.talkto.model.Meeting
import app.talkto.model.MeetingLine
import app.talkto.model.MeetingStatus
import app.talkto.model.MeetingStep
import app.talkto.model.MeetingSummary
import app.talkto.model.SummaryItem
import app.talkto.model.SummarySentence
import app.talkto.ui.meeting.MeetingActions
import app.talkto.ui.meeting.MeetingContent
import app.talkto.ui.meeting.MeetingNeeds
import app.talkto.ui.meeting.MeetingsContent

/** The Notetaker's pages with made-up meetings, for looking at them and for measuring how they scroll: an hour with 930 lines, and a list of 40. */
private fun hour(): Meeting {
    val say = listOf("The release goes out on the fourteenth if the review is done by then.", "Can we keep the old price for the people who are already with us?", "দামটা নিয়ে আরেকবার কথা বলতে হবে, কারণ ছাত্রদের জন্য এটা বেশি হয়ে যায়।", "Agreed.", "I will write the help pages before Monday, and Mina looks at them.", "Then the last thing is the sign-in problem, which took most of the support time this week.")
    val lines = List(930) { MeetingLine(it + 1L, it * 3_900L, it * 3_900L + 3_400, it / 4 % 3, say[it % say.size]) }
    fun item(k: LineKind, i: Int, t: String) = SummaryItem(k, t, listOf(i * 40L + 5), who = "Mina".takeIf { k == LineKind.Action }, whenSaid = "by Monday".takeIf { k == LineKind.Action })
    val items = List(24) { item(LineKind.entries[it % 4], it, say[it % say.size]) }
    return Meeting(uid = "g", title = "Release planning", createdAt = 1_766_460_000_000, durationMs = 3_630_000, status = MeetingStatus.Ready, step = MeetingStep.Done, lines = lines,
        summary = MeetingSummary(listOf(SummarySentence("The release is set for the fourteenth and keeps one price.", listOf(1)), SummarySentence("The sign-in problem comes first.", listOf(6))), items, "Release planning", "x"))
}

@Composable
fun MeetingGallery(list: Boolean) {
    var q by remember { mutableStateOf("") }
    val m = remember { hour() }
    if (!list) MeetingContent(m, null, null, MeetingNeeds(), null, {}, MeetingActions())
    else MeetingsContent(remember { List(40) { m.copy(id = it + 1L, title = listOf("Release planning", "সাপ্তাহিক মিটিং", "Interview with Mina", "Budget")[it % 4], createdAt = m.createdAt - it * 40_000_000L, lines = emptyList()) } }.let { all -> if (q.isBlank()) all else all.filter { app.talkto.model.MeetingSearch.shows(it, q) || app.talkto.model.MeetingSearch.reason(it, q, null) != null }.map { it.copy(found = if (app.talkto.model.MeetingSearch.shows(it, q)) null else app.talkto.model.MeetingSearch.reason(it, q, null)) } }, q, { q = it }, null, emptyMap(), MeetingRecording.Idle, {}, {}, {}, {})
}
