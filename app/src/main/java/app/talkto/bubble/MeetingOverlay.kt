package app.talkto.bubble

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.TalktoMono
import app.talkto.meeting.FoundMeeting
import app.talkto.meeting.MeetingController
import app.talkto.meeting.MeetingNotice
import app.talkto.meeting.MeetingRecording
import app.talkto.meeting.MeetingService
import app.talkto.meeting.MeetingStartActivity
import app.talkto.meeting.MeetingWatch
import app.talkto.model.MeetingNotes
import app.talkto.ui.meeting.MeetingColours
import app.talkto.ui.settings.SettingsRepository
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Square
import com.composables.icons.lucide.Star
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private val Dim = Color.White.copy(alpha = 0.72f)

/**
 * The orb's meeting side: a pill beside it that says what is going on (a meeting was noticed, the time of the recording, the call ended), the card that asks
 * whether to record, and the card with the controls while it records. [BubbleService] owns the orb and asks here first when it is tapped.
 */
class MeetingOverlay(
    private val context: Context, private val wm: WindowManager, private val scope: CoroutineScope, private val controller: MeetingController, private val watch: MeetingWatch,
    private val settings: SettingsRepository, private val host: (@Composable () -> Unit) -> View, private val orb: () -> Orb, private val onChange: () -> Unit,
) {
    /** Where the parked orb is, in pixels; null while it is hidden, dragged or dictating. */
    data class Orb(val x: Int, val y: Int, val size: Int, val shown: Boolean)

    private enum class Pill { Found, Time, Silenced, Over, Saved, Short, Mic }
    private var pill by mutableStateOf<Pill?>(null)
    private var pillView: View? = null
    private var pillKey = ""
    private var card: Dialog? = null
    private var folding: Job? = null
    /** The offer's pill folds away after a while; the orb then dictates again. */
    private var offered = false

    /** True while the orb has to be on screen for a meeting, also in "only while typing" mode. */
    val active: Boolean get() = offered || controller.state.value is MeetingRecording.On || pill != null

    fun start() {
        scope.launch { watch.found.collect { f -> if (f != null) { offered = true; show(Pill.Found, OFFER_MS) } else if (offered) { offered = false; closeCard(); if (pill == Pill.Found) show(null) } } }
        scope.launch {
            combine(controller.state, watch.callOver) { s, over -> s to over }.collect { (s, over) ->
                if (s is MeetingRecording.On) { if (watch.found.value != null) watch.clear(); show(when { over -> Pill.Over; s.silenced && !s.paused -> Pill.Silenced; else -> Pill.Time }) }
                else { watch.callOver.value = false; if (pill in setOf(Pill.Time, Pill.Over, Pill.Silenced)) { closeCard(); show(if (controller.ended.value != null) Pill.Saved else null, SAVED_MS) } }
            }
        }
        scope.launch { controller.notice.collect { n -> when (n) { MeetingNotice.TooShort -> show(Pill.Short, SAVED_MS); MeetingNotice.Microphone -> show(Pill.Mic, SAVED_MS); else -> Unit }; if (n == MeetingNotice.TooShort || n == MeetingNotice.Microphone) controller.notice.value = null } }
    }

    fun stop() { folding?.cancel(); closeCard(); pill = null; place() }

    private fun show(p: Pill?, forMs: Long = 0) {
        folding?.cancel()
        if (pill != p) { pill = p; onChange() }
        if (forMs > 0) folding = scope.launch { delay(forMs); if (pill == Pill.Found) offered = false; pill = null; onChange(); place() }
        place()
    }

    /** Puts the pill on the side of the orb that has room. Called after every move of the orb. */
    fun place() {
        val o = orb()
        if (pill == null || !o.shown) { pillView?.let { runCatching { wm.removeView(it) } }; pillView = null; pillKey = ""; return }
        val d = context.resources.displayMetrics
        val left = o.x + o.size / 2 < d.widthPixels / 2
        val key = "$left/${o.x}/${o.y}"
        if (pillView != null && key == pillKey) return
        pillKey = key
        val p = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, o.size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or (if (left) Gravity.START else Gravity.END); y = o.y; x = if (left) o.x + o.size else d.widthPixels - o.x
        }
        val v = pillView
        if (v == null) pillView = host { PillContent() }.also { wm.addView(it, p) } else runCatching { wm.updateViewLayout(v, p) }
    }

    /** The orb was tapped. True when that meant something for a meeting. */
    fun onTap(): Boolean {
        when {
            controller.state.value is MeetingRecording.On -> controls()
            offered -> ask(watch.found.value)
            else -> return false
        }
        return true
    }

    /** The question, also from the orb's own menu ([f] null: nothing was noticed, the user just wants to record). */
    fun ask(f: FoundMeeting?) {
        if (card != null) return
        folding?.cancel()
        card = blurCard(context, host { AskCard(f, settings.meetingLanguage, f?.origin == "call" && !watch.hearsCalls(), watch.earphones(), { record(f, it) }, { closeCard(); watch.clear() }, { closeCard(); f?.pkg?.let(watch::never) }) {
            closeCard(); runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } }, 0, modal = true) { card = null; if (pill == Pill.Found) show(Pill.Found, OFFER_MS) }
    }

    private fun record(f: FoundMeeting?, language: String) {
        settings.meetingLanguage = language
        closeCard(); offered = false; watch.clear()
        runCatching { context.startActivity(MeetingStartActivity.intent(context, watch.plan(f, language))) }
    }

    private fun controls() {
        if (card != null) return
        card = blurCard(context, host { val s by controller.state.collectAsStateWithLifecycle(); (s as? MeetingRecording.On)?.let { on -> ControlCard(on, { controller.mark(); closeCard() }, { controller.mark(it); closeCard() }, controller::togglePause, { closeCard(); controller.stop() }) { closeCard(); open(on.id) } } }, 0, modal = true) { card = null }
    }

    private fun open(id: Long) { runCatching { MeetingService.open(context, id).send(context, 0, null, null, null, null, sendOptions()) } }
    /** Android 14+ opens a screen from a PendingIntent only when the sender says it may use its own right to (the visible orb). */
    private fun sendOptions() = if (android.os.Build.VERSION.SDK_INT >= 34) android.app.ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null

    private fun closeCard() { card?.let { it.setOnCancelListener(null); runCatching { it.dismiss() } }; card = null }

    private fun onPill() {
        when (pill) {
            Pill.Found -> ask(watch.found.value)
            Pill.Over -> controller.stop()
            Pill.Time, Pill.Silenced -> controls()
            Pill.Saved -> { controller.ended.value?.let { open(it) }; show(null) }
            else -> show(null)
        }
    }

    @Composable
    private fun PillContent() {
        val s by controller.state.collectAsStateWithLifecycle()
        val p = pill ?: return
        Box(Modifier.padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { MeetingPill(when (p) {
            Pill.Found -> stringResource(R.string.meeting_found); Pill.Time -> ""; Pill.Silenced -> stringResource(R.string.meeting_chip_silenced); Pill.Over -> stringResource(R.string.meeting_call_over)
            Pill.Saved -> stringResource(R.string.meeting_saved_chip); Pill.Short -> stringResource(R.string.meeting_too_short); Pill.Mic -> stringResource(R.string.meeting_mic_failed)
        }, (s as? MeetingRecording.On)?.takeIf { p != Pill.Found }, if (p == Pill.Found) watch.found.value?.let { it.title.ifBlank { it.app } } else null, p == Pill.Found, ::onPill) }
    }

    private companion object { const val OFFER_MS = 60_000L; const val SAVED_MS = 6_000L }
}

/** The pill beside the orb: words, the app or event it is about, and the clock while it records. */
@Composable
internal fun MeetingPill(text: String, on: MeetingRecording.On?, detail: String?, icon: Boolean, onClick: () -> Unit) {
    Surface(Modifier.widthIn(max = 260.dp).clip(CircleShape).clickable(onClick = onClick).testTag("meeting-pill"), shape = CircleShape, color = Color(0xF2151922), contentColor = Color.White, border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon) Icon(Lucide.NotebookPen, null, Modifier.size(18.dp))
            if (on != null) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(if (on.paused || on.silenced) Dim else MaterialTheme.colorScheme.primary))
                Text(MeetingNotes.clock(on.seconds * 1000L), fontFamily = TalktoMono, fontSize = 14.sp, maxLines = 1)
            }
            if (text.isNotEmpty() || detail != null) Column(Modifier.weight(1f, fill = false)) {
                if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, style = MaterialTheme.typography.labelMedium, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun RowScope.CardButton(label: String, tag: String, filled: Boolean = false, icon: ImageVector? = null, tint: Color? = null, onClick: () -> Unit) {
    val fill = MaterialTheme.colorScheme.primary
    Surface(Modifier.weight(1f).heightIn(min = 52.dp).clip(CircleShape).clickable(onClick = onClick).testTag(tag), shape = CircleShape, color = if (filled) fill else Color.White.copy(alpha = 0.10f), contentColor = if (filled) MaterialTheme.colorScheme.onPrimary else Color.White) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = tint ?: if (filled) MaterialTheme.colorScheme.onPrimary else Color.White)
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2)
        }
    }
}

/** "Record this meeting?" with what was noticed, the language, and what the phone will and will not hear. */
@Composable
internal fun AskCard(f: FoundMeeting?, first: String, silent: Boolean, earphones: Boolean, onRecord: (String) -> Unit, onNo: () -> Unit, onNever: () -> Unit, onSettings: () -> Unit) {
    var language by remember { mutableStateOf(first) }
    val call = f?.origin == "call"
    Column(Modifier.fillMaxWidth().padding(20.dp).testTag("meeting-ask-card"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(if (f == null) R.string.meeting_record else R.string.meeting_ask_title), color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            val about = f?.title?.ifBlank { null } ?: f?.app ?: if (call) stringResource(R.string.meeting_ask_a_call) else null
            if (about != null) Text(about, color = Dim, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((v, label) in listOf("en" to R.string.language_english, "bn" to R.string.language_bangla, "mix" to R.string.meeting_language_mix)) {
                val on = language == v
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = 0.92f) else Color.Transparent).clickable { language = v }.testTag("ask-language-$v"), contentAlignment = Alignment.Center) {
                    Text(stringResource(label), color = if (on) Color(0xFF14171E) else Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (silent) Text(stringResource(R.string.meeting_ask_silent), Modifier.testTag("ask-silent"), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            else if (earphones && f != null) Text(stringResource(R.string.meeting_ask_earphones), Modifier.testTag("ask-earphones"), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            else if (call) Text(stringResource(R.string.meeting_ask_speaker), Modifier.testTag("ask-speaker"), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.meeting_ask_consent), color = Dim, style = MaterialTheme.typography.bodyMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(stringResource(R.string.meeting_ask_not_now), "ask-no", onClick = onNo)
            if (silent) CardButton(stringResource(R.string.meeting_set_calls_open), "ask-settings", filled = true, onClick = onSettings)
            else CardButton(stringResource(R.string.meeting_ask_record), "ask-record", filled = true) { onRecord(language) }
        }
        if (f?.pkg != null) Text(stringResource(R.string.meeting_ask_never, f.app ?: f.pkg), Modifier.align(Alignment.CenterHorizontally).clip(CircleShape).clickable(onClick = onNever).padding(horizontal = 16.dp, vertical = 12.dp).testTag("ask-never"), color = Dim, style = MaterialTheme.typography.labelLarge)
    }
}

/** While a meeting records: the clock, a note at this moment, and Mark, Pause, Stop. */
@Composable
internal fun ControlCard(s: MeetingRecording.On, onMark: () -> Unit, onNote: (String) -> Unit, onPause: () -> Unit, onStop: () -> Unit, onOpen: () -> Unit) {
    var writing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    val save = { if (note.isNotBlank()) onNote(note.trim()) }
    Column(Modifier.fillMaxWidth().padding(20.dp).testTag("meeting-controls"), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(MeetingNotes.clock(s.seconds * 1000L), color = Color.White, fontFamily = TalktoMono, fontSize = 32.sp, fontWeight = FontWeight.Medium)
                Text(stringResource(if (s.silenced && !s.paused) R.string.meeting_silenced else if (s.paused) R.string.live_paused else R.string.meeting_recording), color = Dim, style = MaterialTheme.typography.bodyMedium)
            }
            Text(stringResource(R.string.meeting_open), Modifier.clip(CircleShape).clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 14.dp).testTag("control-open"), color = Color.White, style = MaterialTheme.typography.labelLarge)
        }
        if (writing) {
            val style = MaterialTheme.typography.bodyLarge.copy(color = Color.White)
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            androidx.compose.runtime.LaunchedEffect(Unit) { focus.requestFocus() }
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Color.White.copy(alpha = 0.08f)).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                    if (note.isEmpty()) Text(stringResource(R.string.meeting_note_hint), style = style, color = Dim)
                    BasicTextField(note, { note = it }, Modifier.fillMaxWidth().focusRequester(focus).testTag("control-note"), textStyle = style, cursorBrush = SolidColor(Color.White), maxLines = 4, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { save() })
                }
                Text(stringResource(R.string.meeting_save), Modifier.clip(CircleShape).clickable(onClick = save).padding(16.dp).testTag("control-note-save"), color = Color.White, style = MaterialTheme.typography.labelLarge)
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(stringResource(R.string.meeting_mark_short), "control-mark", icon = Lucide.Star, tint = MeetingColours.MARKED, onClick = onMark)
            CardButton(stringResource(R.string.meeting_note), "control-write", icon = Lucide.Pencil) { writing = true }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(stringResource(if (s.paused) R.string.live_resume else R.string.live_pause), "control-pause", icon = if (s.paused) Lucide.Play else Lucide.Pause, onClick = onPause)
            CardButton(stringResource(R.string.voice_stop), "control-stop", filled = true, icon = Lucide.Square, onClick = onStop)
        }
    }
}
