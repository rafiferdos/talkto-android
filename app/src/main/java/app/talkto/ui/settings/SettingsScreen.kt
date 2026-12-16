package app.talkto.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import app.talkto.design.Group
import app.talkto.design.TalktoScreen
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.talkto.bubble.BubbleService
import app.talkto.design.Accent
import app.talkto.model.OrbLook
import app.talkto.design.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(val settings: SettingsRepository, val cleanup: app.talkto.cleanup.CleanupService, val store: app.talkto.speech.ModelStore, val notes: app.talkto.data.NoteRepository, val dictations: app.talkto.data.DictationRepository) : ViewModel()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, onModels: () -> Unit = {}, vm: SettingsViewModel = hiltViewModel()) {
    val theme by vm.settings.theme.collectAsStateWithLifecycle()
    var language by remember { mutableStateOf(vm.settings.language) }
    val context = LocalContext.current
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    TalktoScreen(stringResource(R.string.settings_title), stringResource(R.string.navigate_back), onBack) { slot ->
        Column(slot.source.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = slot.topPad, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Group(stringResource(R.string.settings_appearance)) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(theme.mode == m, { vm.settings.update(theme.copy(mode = m)) }, SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size)) {
                        Text(stringResource(when (m) { ThemeMode.System -> R.string.theme_system; ThemeMode.Light -> R.string.theme_light; ThemeMode.Dark -> R.string.theme_dark }))
                    }
                }
            }
            SwitchRow(stringResource(R.string.settings_dynamic) + if (dynamicAvailable) "" else " (" + stringResource(R.string.settings_needs_12) + ")", theme.dynamicColor && dynamicAvailable, dynamicAvailable) { vm.settings.update(theme.copy(dynamicColor = it)) }
            SwitchRow(stringResource(R.string.settings_amoled), theme.amoled, true) { vm.settings.update(theme.copy(amoled = it)) }
            Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Accent.entries.forEach { a ->
                    FilterChip(theme.accent == a, { vm.settings.update(theme.copy(accent = a)) }, { Text(a.label) },
                        leadingIcon = { Box(Modifier.size(12.dp).clip(CircleShape).background(a.seed)) })
                }
            }

            } }
            Group(stringResource(R.string.settings_emotion)) { EmotionControls(vm.settings) }
            Group(stringResource(R.string.settings_animation)) { AnimationControls(vm.settings) }
            Group(stringResource(R.string.settings_speed_title)) { SpeedControls(vm.settings, vm.store) }
            Group(stringResource(R.string.settings_mic)) { MicControls(vm.settings) }
            Group(stringResource(R.string.settings_language)) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("en" to R.string.language_english, "bn" to R.string.language_bangla, "auto" to R.string.language_auto).forEachIndexed { i, (v, label) ->
                    SegmentedButton(language == v, { language = v; vm.settings.language = v }, SegmentedButtonDefaults.itemShape(i, 3), modifier = Modifier.testTag("language-$v")) { Text(stringResource(label)) }
                }
            }
            val speaksIt = vm.store.active(language).let { id -> id.isNotEmpty() && app.talkto.model.ModelCatalog.find(id)?.speaks(language) != false }   // "" = no downloaded model can hear it
            if (!speaksIt) {
                Text(stringResource(if (language == "bn") R.string.language_bn_note else R.string.language_other_note), Modifier.testTag("language-note"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onModels, Modifier.fillMaxWidth()) { Text(stringResource(R.string.language_choose_model)) }
            }

            } }
            Group(stringResource(R.string.settings_cleanup)) { CleanupGroup(vm.settings, vm.cleanup, vm.store, onModels) }
            Group(stringResource(R.string.settings_export)) { ExportGroup(vm.settings, vm.notes, vm.dictations) }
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
            Group(stringResource(R.string.settings_keyboard)) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.keyboard_body), style = MaterialTheme.typography.bodyMedium)
            var imeColour by remember { mutableStateOf(vm.settings.imeColour) }
            SwitchRow(stringResource(R.string.keyboard_colour), imeColour, true) { imeColour = it; vm.settings.imeColour = it }
            Text(stringResource(R.string.keyboard_colour_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text(stringResource(R.string.keyboard_enable)) }
                OutlinedButton({ context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker() }) { Text(stringResource(R.string.keyboard_choose)) }
            }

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
            Group(stringResource(R.string.settings_privacy)) { Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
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
        app.talkto.design.TalktoOrb(0.25f, Modifier.size(dp.dp).testTag("bubble-size-preview"), palette = OrbLook.paletteOf(palette))
    }
    Slider(dp, { dp = it }, Modifier.testTag("bubble-size"), valueRange = SettingsRepository.BUBBLE_MIN_DP.toFloat()..SettingsRepository.BUBBLE_MAX_DP.toFloat(), onValueChangeFinished = { settings.bubbleSizeDp = dp.toInt(); restartBubble() })
    Row(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.bubble_size_tiny), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.bubble_size_large), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
