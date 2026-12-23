package app.talkto.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.Group
import app.talkto.meeting.MeetingModels
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupModels
import app.talkto.model.MeetingWait
import app.talkto.model.MeetingWhen
import app.talkto.ui.meeting.LanguageChoice
import app.talkto.ui.meeting.MeetingNeeds
import app.talkto.ui.meeting.MissingModels
import app.talkto.ui.meeting.waitText

fun whenText(w: MeetingWhen): Int = when (w) { MeetingWhen.QuickThenBetter -> R.string.meeting_when_quick; MeetingWhen.WhenFree -> R.string.meeting_when_free; MeetingWhen.Charging -> R.string.meeting_when_charging; MeetingWhen.Manual -> R.string.meeting_when_manual }

/** What is waiting now, for the page to say why and to offer "Run now". */
data class NotetakerWaiting(val count: Int, val why: MeetingWait?, val working: Boolean)

/**
 * Settings > Notetaker. [installed] says whether a summary model is on the phone, [fits] whether it can ever run beside the memory kept free;
 * [callsHeard] is false while Android would give talkto silence during a call, and [onHearCalls] opens the page that changes it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotetakerSettings(
    s: SettingsRepository, needs: MeetingNeeds, waiting: NotetakerWaiting, installed: (String) -> Boolean, fits: (String) -> Boolean, callsHeard: Boolean, detectorOn: Boolean,
    onDownload: () -> Unit, onRunNow: () -> Unit, onModels: () -> Unit, onHearCalls: () -> Unit, onOrb: () -> Unit,
) {
    val tick by s.meetingChanges.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun small(res: Int) = Text(stringResource(res), style = MaterialTheme.typography.bodySmall, color = dim)
    @Composable fun <T> chips(options: List<Pair<T, String>>, now: T, tag: String, set: (T) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for ((v, label) in options) FilterChip(v == now, { set(v) }, { Text(label) }, Modifier.testTag("$tag-$v")) }

    key(tick) {   // the settings are plain preferences: a change draws the page again
        if (waiting.count > 0) Group(stringResource(R.string.meeting_set_waiting)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (waiting.working) stringResource(R.string.meeting_working) else waiting.why?.let { waitText(it) } ?: stringResource(R.string.meeting_wait_soon), Modifier.weight(1f).testTag("notetaker-why"), style = MaterialTheme.typography.bodyMedium)
                if (!waiting.working) OutlinedButton(onRunNow, Modifier.testTag("notetaker-run-now")) { Text(stringResource(R.string.meeting_run_now)) }
            }
        }
        if (needs.missing.isNotEmpty()) Group(stringResource(R.string.meeting_set_models)) { MissingModels(needs, onDownload, onModels = onModels) }
        Group(stringResource(R.string.meeting_set_language)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                LanguageChoice(s.meetingLanguage) { s.meetingLanguage = it }
                Text(stringResource(R.string.meeting_set_summary_language), style = MaterialTheme.typography.labelLarge, color = dim)
                chips(listOf("auto" to stringResource(R.string.meeting_set_as_spoken), "en" to stringResource(R.string.language_english), "bn" to stringResource(R.string.language_bangla)), s.meetingSummaryLanguage, "summary-language") { s.meetingSummaryLanguage = it }
            }
        }
        Group(stringResource(R.string.meeting_set_when)) {
            Column(Modifier.selectableGroup()) {
                for (w in MeetingWhen.entries) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).selectable(s.meetingWhen == w, role = Role.RadioButton) { s.meetingWhen = w }.testTag("when-${w.name}"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RadioButton(s.meetingWhen == w, null); Text(stringResource(whenText(w)), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        Group(stringResource(R.string.meeting_set_better)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                small(R.string.meeting_set_better_note)
                chips(listOf("auto" to stringResource(R.string.meeting_set_auto)) + MeetingModels.SUMMARY.mapNotNull { CleanupModels.find(it) }.map { it.id to it.name } + ("off" to stringResource(R.string.meeting_set_off)), s.meetingBetter, "better") { s.meetingBetter = it }
                val wanted = if (s.meetingBetter == "auto") MeetingModels.BIG else s.meetingBetter
                if (wanted != "off") {
                    if (!installed(wanted)) { Text(stringResource(R.string.meeting_set_not_there, CleanupModels.find(wanted)?.name.orEmpty()), Modifier.testTag("better-missing"), style = MaterialTheme.typography.bodyMedium); OutlinedButton(onModels, Modifier.testTag("better-models")) { Text(stringResource(R.string.drawer_models)) } }
                    if (!fits(wanted)) Text(stringResource(R.string.meeting_set_never_fits, CleanupModels.find(wanted)?.name.orEmpty()), Modifier.testTag("better-too-big"), style = MaterialTheme.typography.bodyMedium, color = dim)
                }
                Text(stringResource(R.string.meeting_set_keep_free), style = MaterialTheme.typography.labelLarge, color = dim)
                chips(listOf(512, 1024, 1536, 2048, 3072).filter { it <= CleanupHardware.totalMb / 2 }.map { it to if (it % 1024 == 0) "${it / 1024} GB" else "%.1f GB".format(it / 1024f) }, s.meetingKeepFreeMb, "keep-free") { s.meetingKeepFreeMb = it }
                small(R.string.meeting_set_keep_free_note)
            }
        }
        Group(stringResource(R.string.meeting_set_detect)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SwitchRow(stringResource(R.string.meeting_set_detect_switch), s.meetingDetect, true, Modifier.testTag("meeting-detect")) { s.meetingDetect = it }
                if (s.meetingDetect && !detectorOn) { small(R.string.meeting_set_needs_orb); OutlinedButton(onOrb, Modifier.testTag("meeting-needs-orb")) { Text(stringResource(R.string.settings_cat_bubble)) } }
                fun allowed() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
                val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) s.meetingCalendar = true }
                SwitchRow(stringResource(R.string.meeting_set_calendar), s.meetingCalendar && allowed(), s.meetingDetect, Modifier.testTag("meeting-calendar")) { if (!it) s.meetingCalendar = false else if (allowed()) s.meetingCalendar = true else ask.launch(Manifest.permission.READ_CALENDAR) }
                SwitchRow(stringResource(R.string.meeting_set_phone_calls), s.meetingPhoneCalls, s.meetingDetect, Modifier.testTag("meeting-phone-calls")) { s.meetingPhoneCalls = it }
                if (s.meetingBlocked.isNotEmpty()) {
                    Text(stringResource(R.string.meeting_set_blocked), style = MaterialTheme.typography.labelLarge, color = dim)
                    for (b in s.meetingBlocked.sorted()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(appName(b), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); TextButton({ s.meetingBlocked = s.meetingBlocked - b }, Modifier.testTag("unblock-$b")) { Text(stringResource(R.string.meeting_set_ask_again)) } }
                }
                Text(stringResource(R.string.meeting_set_calls), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = dim)
                Text(stringResource(if (callsHeard) R.string.meeting_set_calls_on else R.string.meeting_set_calls_off), Modifier.testTag("meeting-calls-status"), style = MaterialTheme.typography.bodyMedium)
                if (!callsHeard) OutlinedButton(onHearCalls, Modifier.testTag("meeting-hear-calls")) { Text(stringResource(R.string.meeting_set_calls_open)) }
            }
        }
        Group(stringResource(R.string.meeting_set_audio)) {
            chips(listOf("always" to stringResource(R.string.meeting_set_audio_always), "30" to stringResource(R.string.meeting_set_audio_30), "delete" to stringResource(R.string.meeting_set_audio_delete)), s.meetingKeepAudio, "keep-audio") { s.meetingKeepAudio = it }
        }
    }
}

@Composable
private fun appName(pkg: String): String { val pm = LocalContext.current.packageManager; return remember(pkg) { runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg) } }
