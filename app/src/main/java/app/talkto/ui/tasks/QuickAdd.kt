package app.talkto.ui.tasks

import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.model.Names
import app.talkto.model.TaskBoard
import app.talkto.model.TaskSyntax
import app.talkto.model.WhenParser
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plus
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * The typed line. What quick-add reads out of it (#project, /section, @label, p1, {deadline}, "for 45 min", a date) is marked as it is typed
 * and listed under the field (`quickadd-*`), so nothing is a surprise when the task is made.
 */
@Composable
fun QuickAddField(text: String, onChange: (String) -> Unit, board: TaskBoard, onAdd: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val now = remember(text) { ZonedDateTime.now() }
    val mods = remember(text, board) { TaskSyntax.read(text, now, Names.of(board)) }
    val due = remember(text, board) { WhenParser.parse(mods.strip(text), now) }
    val marks = remember(text, board) {
        // positions are in the folded text; if folding changed the length (Bangla composed letters) only the list below is shown
        if (WhenParser.fold(text).length != text.length) emptyList() else mods.spans + WhenParser.parse(text, now)?.spans.orEmpty()
    }
    val mark = SpanStyle(background = scheme.surfaceContainerHighest, fontWeight = FontWeight.SemiBold)
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        TextField(
            text, onChange, Modifier.fillMaxWidth().testTag("task-new-field"), singleLine = true, shape = CircleShape,
            placeholder = { Text(stringResource(R.string.tasks_new_hint)) },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = scheme.surfaceContainerHigh, unfocusedContainerColor = scheme.surfaceContainer, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
            visualTransformation = VisualTransformation { s ->
                val out = AnnotatedString.Builder(s.text)
                marks.forEach { r -> if (r.first >= 0 && r.last < s.length) out.addStyle(mark, r.first, r.last + 1) }
                TransformedText(out.toAnnotatedString(), OffsetMapping.Identity)
            },
            trailingIcon = { IconButton(onAdd, Modifier.testTag("task-new-add")) { Icon(Lucide.Plus, stringResource(R.string.tasks_new_add)) } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onAdd() }),
        )
        val read = buildList {
            due?.let { d ->
                val at = java.time.Instant.ofEpochMilli(d.at).atZone(now.zone)
                add("quickadd-date" to at.format(DateTimeFormatter.ofPattern(if (d.hasTime) "EEE d MMM HH:mm" else "EEE d MMM")))
                d.repeat?.let { add("quickadd-repeat" to it) }
            }
            mods.project?.let { add("quickadd-project" to "#$it") }
            mods.section?.let { add("quickadd-section" to "/$it") }
            mods.labels.forEach { add("quickadd-label" to "@$it") }
            mods.priority?.let { add("quickadd-priority" to "p${4 - it}") }
            mods.deadlineAt?.let { add("quickadd-deadline" to "{" + java.time.Instant.ofEpochMilli(it).atZone(now.zone).format(DateTimeFormatter.ofPattern("d MMM")) + "}") }
            mods.durationMin?.let { add("quickadd-duration" to "$it min") }
            mods.remindBefore.forEach { add("quickadd-reminder" to "−$it min") }
        }
        if (read.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, top = 6.dp).testTag("quickadd-preview"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            read.forEach { (tag, value) -> Text(value, Modifier.testTag(tag), fontFamily = TalktoMono, fontSize = 12.sp, color = scheme.onSurfaceVariant) }
        }
    }
}
