package app.talkto.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.bubble.BubbleService
import app.talkto.design.Accent
import app.talkto.design.Group
import app.talkto.design.TalktoScreen
import app.talkto.design.ThemeMode
import app.talkto.design.ruleColor
import app.talkto.model.OrbLook
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.CircleDot
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.ListTodo
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Shield
import com.composables.icons.lucide.Smile
import com.composables.icons.lucide.Sparkles
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val settings: SettingsRepository, val cleanup: app.talkto.cleanup.CleanupService, val store: app.talkto.speech.ModelStore,
    val notes: app.talkto.data.NoteRepository, val dictations: app.talkto.data.DictationRepository,
    val capture: app.talkto.tasks.TaskCapture, val scheduler: app.talkto.tasks.ReminderScheduler,
    private val meetings: app.talkto.data.MeetingRepository, private val work: app.talkto.meeting.MeetingWork, val meetingModels: app.talkto.meeting.MeetingModels, private val downloads: app.talkto.ui.models.ModelDownloads,
) : ViewModel() {
    val meetingNeeds = kotlinx.coroutines.flow.combine(app.talkto.ui.meeting.needs(meetingModels, downloads) { settings.meetingLanguage }, settings.meetingChanges) { n, _ -> n.copy(missing = meetingModels.wanted().filter { !it.installed }) }
    val meetingWaiting = kotlinx.coroutines.flow.combine(meetings.observeUnfinished(), work.waiting, work.now) { left, why, now -> NotetakerWaiting(left.size, left.firstNotNullOfOrNull { why[it.id] }, now != null) }
    fun runMeetings() { viewModelScope.launch { meetings.unfinished().forEach { work.runNow(it.id) } } }
    fun downloadMeetingModels() = meetingModels.wanted().filter { !it.installed }.forEach { downloads.start(it.packId) }
}

/** The ten categories of the top level. Every old group lives on exactly one page: Appearance (mode, theme, colour, animation), Voice (language, speed, microphone), Bubble (bubble, keep alive), Privacy (export, privacy). */
private enum class Cat(val id: String, val title: Int, val icon: ImageVector) {
    Appearance("appearance", R.string.settings_appearance, Lucide.Palette),
    Voice("voice", R.string.settings_cat_voice, Lucide.Mic),
    Emotion("emotion", R.string.settings_emotion, Lucide.Smile),
    Cleanup("cleanup", R.string.settings_cleanup, Lucide.Sparkles),
    Bubble("bubble", R.string.settings_cat_bubble, Lucide.CircleDot),
    Keyboard("keyboard", R.string.settings_cat_keyboard, Lucide.Keyboard),
    Notetaker("notetaker", R.string.meetings_title, Lucide.NotebookPen),
    Tasks("tasks", R.string.settings_cat_tasks, Lucide.ListTodo),
    Privacy("privacy", R.string.settings_cat_privacy, Lucide.Shield),
    About("about", R.string.settings_cat_about, Lucide.Info);
}

/** What the search finds: each setting's name and the page it is on. */
private val entries: List<Pair<Int, Cat>> = listOf(
    R.string.settings_mode to Cat.Appearance, R.string.settings_theme to Cat.Appearance, R.string.settings_colour to Cat.Appearance, R.string.settings_dynamic to Cat.Appearance,
    R.string.settings_amoled to Cat.Appearance, R.string.settings_animation to Cat.Appearance,
    R.string.settings_language to Cat.Voice, R.string.settings_speed_title to Cat.Voice, R.string.settings_backend to Cat.Voice, R.string.settings_mic to Cat.Voice, R.string.settings_auto_title to Cat.Voice,
    R.string.settings_emotion to Cat.Emotion, R.string.settings_cleanup to Cat.Cleanup,
    R.string.settings_bubble to Cat.Bubble, R.string.bubble_size to Cat.Bubble, R.string.bubble_type_into_field to Cat.Bubble, R.string.settings_keepalive to Cat.Bubble,
    R.string.settings_keyboard to Cat.Keyboard, R.string.keyboard_colour to Cat.Keyboard,
    R.string.tasks_settings_allday to Cat.Tasks, R.string.tasks_settings_snooze_short to Cat.Tasks, R.string.tasks_settings_snooze_long to Cat.Tasks, R.string.tasks_settings_alarms to Cat.Tasks,
    R.string.meeting_set_language to Cat.Notetaker, R.string.meeting_set_summary_language to Cat.Notetaker, R.string.meeting_set_when to Cat.Notetaker, R.string.meeting_set_better to Cat.Notetaker, R.string.meeting_set_keep_free to Cat.Notetaker,
    R.string.meeting_set_detect to Cat.Notetaker, R.string.meeting_set_calendar to Cat.Notetaker, R.string.meeting_set_calls to Cat.Notetaker, R.string.meeting_set_audio to Cat.Notetaker,
    R.string.settings_export to Cat.Privacy, R.string.settings_privacy to Cat.Privacy,
)

@Composable
fun SettingsScreen(onBack: () -> Unit, onModels: () -> Unit = {}, vm: SettingsViewModel = hiltViewModel(), open: String? = null) {
    var page by rememberSaveable { mutableStateOf(open) }
    var query by rememberSaveable { mutableStateOf("") }
    val cat = Cat.entries.firstOrNull { it.id == page }
    val leave = { if (page == open) onBack() else page = null }   // opened on one page, Back leaves
    BackHandler(cat != null) { leave() }
    if (cat == null) {
        SettingsList(vm, query, { query = it }, { page = it.id; query = "" }, onBack)
    } else {
        TalktoScreen(stringResource(cat.title), stringResource(R.string.navigate_back), leave) { slot ->
            Column(
                slot.source.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = slot.topPad, bottom = 32.dp).testTag("settings-page-${cat.id}"),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) { Page(cat, vm, onModels) { page = it.id } }
        }
    }
}

@Composable
private fun SettingsList(vm: SettingsViewModel, query: String, onQuery: (String) -> Unit, onOpen: (Cat) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val theme by vm.settings.theme.collectAsStateWithLifecycle()
    val bubbleOn = vm.settings.bubbleOn && Settings.canDrawOverlays(context)
    val keyboardOn = remember { context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == context.packageName } }
    val language = vm.settings.language
    val storeTick by vm.store.changes.collectAsStateWithLifecycle()   // the pick, Auto and downloads change while this is open
    val model = remember(storeTick, language) { vm.store.active(language).let { id -> app.talkto.model.ModelCatalog.find(id)?.name } }
    val exact = vm.scheduler.exact
    @Composable fun summary(c: Cat): String = when (c) {
        Cat.Appearance -> theme.theme.label + ", " + stringResource(when (theme.mode) { ThemeMode.System -> R.string.theme_system; ThemeMode.Light -> R.string.theme_light; ThemeMode.Dark -> R.string.theme_dark })
        Cat.Voice -> stringResource(when (language) { "bn" -> R.string.language_bangla; "auto" -> R.string.language_auto; else -> R.string.language_english }) + (model?.let { ", $it" } ?: "")
        Cat.Emotion -> stringResource(if (vm.settings.toneShow) R.string.summary_on else R.string.summary_off) + ", " + vm.settings.toneSensitivity
        Cat.Cleanup -> stringResource(if (vm.settings.cleanupOn) R.string.summary_on else R.string.summary_off)
        Cat.Bubble -> stringResource(if (bubbleOn) R.string.summary_bubble_on else R.string.summary_bubble_off)
        Cat.Keyboard -> stringResource(if (keyboardOn) R.string.summary_keyboard_on else R.string.summary_keyboard_off)
        Cat.Notetaker -> stringResource(whenText(vm.settings.meetingWhen))
        Cat.Tasks -> clockText(vm.settings.allDayMinute) + ", " + stringResource(if (exact) R.string.summary_exact_on else R.string.summary_exact_off)
        Cat.Privacy -> stringResource(R.string.summary_privacy)
        Cat.About -> versionName(context)
    }
    TalktoScreen(stringResource(R.string.settings_title), stringResource(R.string.navigate_back), onBack) { slot ->
        Column(slot.source.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = slot.topPad, bottom = 32.dp).testTag("settings-list")) {
            SearchPill(query, onQuery)
            val q = query.trim()
            if (q.isEmpty()) {
                Cat.entries.forEach { c -> CategoryRow(c, summary(c), "settings-cat-${c.id}") { onOpen(c) } }
            } else {
                val hits = entries.filter { (label, c) -> stringResource(label).contains(q, true) || stringResource(c.title).contains(q, true) }
                if (hits.isEmpty()) Text(stringResource(R.string.settings_search_none), Modifier.padding(20.dp).testTag("settings-empty"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                hits.forEachIndexed { i, (label, c) -> CategoryRow(c, stringResource(label), "settings-result-$i") { onOpen(c) } }
            }
        }
    }
}

@Composable
private fun SearchPill(query: String, onQuery: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).height(56.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Lucide.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(stringResource(R.string.settings_search_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(query, onQuery, Modifier.fillMaxWidth().testTag("settings-search"), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface), cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
        }
    }
}

@Composable
private fun CategoryRow(cat: Cat, summary: String, tag: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(cat.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f)) {
                Text(stringResource(cat.title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Icon(Lucide.ChevronRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(Modifier.padding(start = 56.dp), color = ruleColor())
    }
}

private fun versionName(context: android.content.Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Page(cat: Cat, vm: SettingsViewModel, onModels: () -> Unit, onPage: (Cat) -> Unit) {
    val context = LocalContext.current
    when (cat) {
        Cat.Appearance -> {
            val theme by vm.settings.theme.collectAsStateWithLifecycle()
            val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val dynamicOn = theme.dynamicColor && dynamicAvailable
            Group(stringResource(R.string.settings_mode)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { i, m ->
                        SegmentedButton(theme.mode == m, { vm.settings.update(theme.copy(mode = m)) }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size), modifier = Modifier.testTag("mode-${m.name.lowercase()}")) {
                            Text(stringResource(when (m) { ThemeMode.System -> R.string.theme_system; ThemeMode.Light -> R.string.theme_light; ThemeMode.Dark -> R.string.theme_dark }))
                        }
                    }
                }
            }
            Group(stringResource(R.string.settings_theme)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThemeGrid(theme.theme, !dynamicOn, { t -> vm.settings.update(theme.copy(theme = t, accent = t.accent)) })
                    if (dynamicOn) Text(stringResource(R.string.settings_theme_dynamic_note), Modifier.testTag("theme-dynamic-note"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Group(stringResource(R.string.settings_colour)) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    SwitchRow(stringResource(R.string.settings_dynamic) + if (dynamicAvailable) "" else " (" + stringResource(R.string.settings_needs_12) + ")", dynamicOn, dynamicAvailable, Modifier.testTag("settings-dynamic")) { vm.settings.update(theme.copy(dynamicColor = it)) }
                    SwitchRow(stringResource(R.string.settings_amoled), theme.amoled, true) { vm.settings.update(theme.copy(amoled = it)) }
                    Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Accent.entries.forEach { a ->
                            FilterChip(theme.accent == a, { vm.settings.update(theme.copy(accent = a)) }, { Text(a.label) }, Modifier.testTag("accent-${a.id}"),
                                leadingIcon = { Box(Modifier.size(12.dp).clip(CircleShape).background(a.seed)) })
                        }
                    }
                }
            }
            Group(stringResource(R.string.settings_animation)) { AnimationControls(vm.settings) }
        }
        Cat.Voice -> {
            var language by remember { mutableStateOf(vm.settings.language) }
            Group(stringResource(R.string.settings_language)) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("en" to R.string.language_english, "bn" to R.string.language_bangla, "auto" to R.string.language_auto).forEachIndexed { i, (v, label) ->
                        SegmentedButton(language == v, { language = v; vm.settings.language = v }, SegmentedButtonDefaults.itemShape(i, 3), modifier = Modifier.testTag("language-$v")) { Text(stringResource(label)) }
                    }
                }
                val tick by vm.store.changes.collectAsStateWithLifecycle()
                val pick = remember(tick, language) { vm.store.resolve(language) }
                val none = pick as? app.talkto.speech.ModelStore.Pick.None
                val cannotHear = none?.reason == app.talkto.speech.ModelStore.Pick.Reason.Language || (none == null && app.talkto.model.ModelCatalog.find(pick.id)?.speaks(language) == false)
                if (none != null || cannotHear) {
                    // nothing chosen or a deleted pick is not "cannot hear this language": it asks for a choice
                    val text = if (none != null && !cannotHear) R.string.voice_no_model else if (language == "bn") R.string.language_bn_note else R.string.language_other_note
                    Text(stringResource(text), Modifier.testTag("language-note"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onModels, Modifier.fillMaxWidth()) { Text(stringResource(R.string.language_choose_model)) }
                }
            } }
            Group(stringResource(R.string.settings_speed_title)) { SpeedControls(vm.settings, vm.store) }
            Group(stringResource(R.string.settings_backend)) { BackendControls(vm.store, language) }
            Group(stringResource(R.string.settings_mic)) { MicControls(vm.settings) }
        }
        Cat.Emotion -> Group(stringResource(R.string.settings_emotion)) { EmotionControls(vm.settings) }
        Cat.Cleanup -> Group(stringResource(R.string.settings_cleanup)) { CleanupGroup(vm.settings, vm.cleanup, vm.store, onModels) }
        Cat.Bubble -> {
            Group(stringResource(R.string.settings_bubble)) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.bubble_body), style = MaterialTheme.typography.bodyMedium)
                var bubbleOn by remember { mutableStateOf(vm.settings.bubbleOn && Settings.canDrawOverlays(context)) }
                val restartBubble = { if (bubbleOn) { BubbleService.stop(context); BubbleService.start(context) } }
                val allowOverlay = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                    if (Settings.canDrawOverlays(context)) { vm.settings.bubbleOn = true; bubbleOn = true; BubbleService.start(context) }
                }
                SwitchRow(stringResource(R.string.bubble_switch), bubbleOn, true) { want ->
                    when {
                        !want -> { vm.settings.bubbleOn = false; bubbleOn = false; BubbleService.stop(context) }
                        Settings.canDrawOverlays(context) -> { vm.settings.bubbleOn = true; bubbleOn = true; BubbleService.start(context) }
                        else -> allowOverlay.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    }
                }
                BubbleBehaviour(vm.settings, restartBubble)
                BubbleSize(vm.settings, restartBubble)
            } }
            Group(stringResource(R.string.settings_keepalive)) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.keepalive_body), style = MaterialTheme.typography.bodyMedium)
                val pm = context.getSystemService(PowerManager::class.java)
                var exempt by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(context.packageName)) }
                androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { exempt = pm.isIgnoringBatteryOptimizations(context.packageName); onPauseOrDispose { } }
                Button({ context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, enabled = !exempt) {
                    Text(stringResource(if (exempt) R.string.keepalive_done else R.string.keepalive_allow))
                }
                OutlinedButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text(stringResource(R.string.keepalive_app_info)) }
                Text(stringResource(R.string.keepalive_steps), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
        }
        Cat.Keyboard -> Group(stringResource(R.string.settings_keyboard)) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.keyboard_body), style = MaterialTheme.typography.bodyMedium)
            var imeColour by remember { mutableStateOf(vm.settings.imeColour) }
            SwitchRow(stringResource(R.string.keyboard_colour), imeColour, true) { imeColour = it; vm.settings.imeColour = it }
            Text(stringResource(R.string.keyboard_colour_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text(stringResource(R.string.keyboard_enable)) }
                OutlinedButton({ context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker() }) { Text(stringResource(R.string.keyboard_choose)) }
            }
        } }
        Cat.Notetaker -> {
            var hears by remember { mutableStateOf(app.talkto.bubble.KeyboardWatch.isEnabled(context)) }
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { hears = app.talkto.bubble.KeyboardWatch.isEnabled(context); onPauseOrDispose { } }
            val needs by vm.meetingNeeds.collectAsStateWithLifecycle(app.talkto.ui.meeting.MeetingNeeds())
            val waiting by vm.meetingWaiting.collectAsStateWithLifecycle(NotetakerWaiting(0, null, false))
            NotetakerSettings(
                vm.settings, needs, waiting, { id -> app.talkto.model.CleanupModels.find(id)?.let { vm.store.isInstalled(app.talkto.speech.CleanupPacks.idOf(it)) } == true },
                { id -> app.talkto.model.CleanupModels.find(id)?.let(vm.meetingModels::fits) != false },
                hears, hears || (vm.settings.bubbleOn && Settings.canDrawOverlays(context)), vm::downloadMeetingModels, vm::runMeetings, onModels,
                { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }, { onPage(Cat.Bubble) },
            )
        }
        Cat.Tasks -> {
            var exact by remember { mutableStateOf(vm.scheduler.exact) }
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { exact = vm.scheduler.exact; onPauseOrDispose { } }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            TasksSettings(vm.settings, exact, {
                if (Build.VERSION.SDK_INT >= 31) context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }, { vm.capture.retimeAllDay() })
        }
        Cat.Privacy -> {
            Group(stringResource(R.string.settings_export)) { ExportGroup(vm.settings, vm.notes, vm.dictations) }
            Group(stringResource(R.string.settings_privacy)) { Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Cat.About -> Group(stringResource(R.string.app_name)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.about_version, versionName(context)), Modifier.testTag("about-version"), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.about_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange, enabled = enabled)
    }
}

/** Settings > Floating bubble: when it shows (always, or only while a keyboard is open), typing the words into the field, and the notification. */
@Composable
private fun BubbleBehaviour(settings: SettingsRepository, restartBubble: () -> Unit) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(settings.bubbleMode) }
    var typeInto by remember { mutableStateOf(settings.typeIntoField) }
    var watching by remember { mutableStateOf(app.talkto.bubble.KeyboardWatch.isEnabled(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { watching = app.talkto.bubble.KeyboardWatch.isEnabled(context); onPauseOrDispose { } }
    Text(stringResource(R.string.bubble_mode_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("always" to R.string.bubble_mode_always, "typing" to R.string.bubble_mode_typing).forEachIndexed { i, (id, label) ->
            SegmentedButton(mode == id, { mode = id; settings.bubbleMode = id; restartBubble() }, SegmentedButtonDefaults.itemShape(i, 2), modifier = Modifier.testTag("bubble-mode-$id")) { Text(stringResource(label)) }
        }
    }
    var tap by remember { mutableStateOf(settings.bubbleTap) }
    Text(stringResource(R.string.bubble_tap_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("dictate" to R.string.bubble_tap_dictate, "note" to R.string.bubble_tap_note).forEachIndexed { i, (id, label) ->
            SegmentedButton(tap == id, { tap = id; settings.bubbleTap = id }, SegmentedButtonDefaults.itemShape(i, 2), modifier = Modifier.testTag("bubble-tap-$id")) { Text(stringResource(label)) }
        }
    }
    SwitchRow(stringResource(R.string.bubble_type_into_field), typeInto, true) { typeInto = it; settings.typeIntoField = it }
    Text(stringResource(R.string.bubble_type_into_field_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if ((mode == "typing" || typeInto) && !watching) {
        Text(stringResource(R.string.bubble_watch_off), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton({ context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, Modifier.fillMaxWidth().testTag("bubble-watch-open")) { Text(stringResource(R.string.bubble_watch_open)) }
    } else if (watching) {
        Text(stringResource(R.string.bubble_watch_on), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }
    Text(stringResource(R.string.bubble_notification_hide_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    OutlinedButton({
        context.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, app.talkto.bubble.BubbleService.CHANNEL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }, Modifier.fillMaxWidth().testTag("bubble-notification")) { Text(stringResource(R.string.bubble_notification_hide)) }
}

/** Settings > Floating bubble > size: a slider from tiny to large, with the orb itself as the preview. It applies when the finger lifts. */
@Composable
private fun BubbleSize(settings: SettingsRepository, restartBubble: () -> Unit) {
    var dp by remember { mutableStateOf(settings.bubbleSizeDp.toFloat()) }
    val palette by settings.palette.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.bubble_size), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.bubble_size_value, dp.toInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Box(Modifier.fillMaxWidth().height(SettingsRepository.BUBBLE_MAX_DP.dp), contentAlignment = Alignment.Center) {
        app.talkto.design.TalktoOrb({ 0.25f }, Modifier.size(dp.dp).testTag("bubble-size-preview"), palette = OrbLook.paletteOf(palette))
    }
    Slider(dp, { dp = it }, Modifier.testTag("bubble-size"), valueRange = SettingsRepository.BUBBLE_MIN_DP.toFloat()..SettingsRepository.BUBBLE_MAX_DP.toFloat(), onValueChangeFinished = { settings.bubbleSizeDp = dp.toInt(); restartBubble() })
    Row(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.bubble_size_tiny), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.bubble_size_large), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "Run speech on": Auto takes the GPU only where this phone's check found it as good and not slower; GPU also takes it when it was slower. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BackendControls(store: app.talkto.speech.ModelStore, language: String) {
    val tick by store.changes.collectAsStateWithLifecycle()
    var backend by remember { mutableStateOf(store.speechBackend) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("auto" to R.string.backend_auto, "gpu" to R.string.backend_gpu, "cpu" to R.string.backend_cpu).forEachIndexed { i, (v, label) ->
                SegmentedButton(backend == v, { backend = v; store.speechBackend = v; if (v == "gpu") store.retryGpu() }, SegmentedButtonDefaults.itemShape(i, 3), modifier = Modifier.testTag("speech-backend-$v"), icon = {}) { Text(stringResource(label)) }
            }
        }
        val status = remember(tick, language, backend) {
            val m = app.talkto.model.ModelCatalog.find(store.active(language))
            val api = if (m?.runner == "sherpa") "NNAPI" else "Vulkan"
            api to when {
                m == null -> R.string.voice_no_model
                backend == "cpu" -> R.string.backend_status_cpu
                else -> when (store.gpuCheck(m.id)) {
                    app.talkto.speech.ModelStore.GPU_OK -> R.string.backend_status_gpu
                    app.talkto.speech.ModelStore.GPU_SLOWER -> if (backend == "gpu") R.string.backend_status_gpu_slow else R.string.backend_status_slower
                    app.talkto.speech.ModelStore.GPU_WORDS -> R.string.backend_status_words
                    app.talkto.speech.ModelStore.GPU_FAILED -> R.string.backend_status_failed
                    app.talkto.speech.ModelStore.GPU_CRASHED -> R.string.backend_status_crashed
                    else -> if (m.runner == "sherpa") R.string.backend_status_unchecked else R.string.backend_status_unchecked_kitten
                }
            }
        }
        // with no model the line above this group already says so
        if (status.second != R.string.voice_no_model) Text(stringResource(status.second, status.first), Modifier.testTag("speech-backend-status"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
