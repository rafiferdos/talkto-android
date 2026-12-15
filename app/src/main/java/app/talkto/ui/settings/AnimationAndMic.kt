package app.talkto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.design.LocalOrbPrefs
import app.talkto.design.OrbPrefs
import app.talkto.design.StrandsOrb
import app.talkto.model.OrbLook
import app.talkto.speech.MicDevices
import androidx.compose.runtime.CompositionLocalProvider

/** Speed and glow of the orb (the desktop's animation settings), with the orb itself as the preview. Speed is 50 to 200 %, glow 0 to 200 %. */
@Composable
fun AnimationControls(settings: SettingsRepository) {
    var speed by remember { mutableStateOf(settings.orb.value.speed) }
    var glow by remember { mutableStateOf(settings.orb.value.glow) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalOrbPrefs provides OrbPrefs(speed, glow)) { StrandsOrb(0.45f, Modifier.size(120.dp), palette = OrbLook.paletteOf(settings.orbPalette)) }
        }
        Text(stringResource(R.string.animation_speed, (speed * 100).toInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(speed, { speed = it }, Modifier.testTag("orb-speed"), valueRange = 0.5f..2f, onValueChangeFinished = { settings.setOrb(speed, glow) })
        Text(stringResource(R.string.animation_glow, (glow * 100).toInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(glow, { glow = it }, Modifier.testTag("orb-glow"), valueRange = 0f..2f, onValueChangeFinished = { settings.setOrb(speed, glow) })
    }
}

/** Which microphone to record with: Automatic, or one of the inputs Android lists right now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MicControls(settings: SettingsRepository) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(settings.micDeviceId) }
    val devices = remember { MicDevices.list(context) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FilterChip(chosen == 0, { chosen = 0; settings.micDeviceId = 0 }, { Text(stringResource(R.string.mic_auto)) }, Modifier.testTag("mic-auto"))
        devices.forEach { d -> FilterChip(chosen == d.id, { chosen = d.id; settings.micDeviceId = d.id }, { Text(MicDevices.label(d)) }) }
    }
    var boost by remember { mutableStateOf(settings.micBoost) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.mic_boost), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.mic_boost_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(boost, { boost = it; settings.micBoost = it }, Modifier.testTag("mic-boost"))
    }
    Text(stringResource(R.string.mic_note), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Settings > Speed and quality: Auto (best quality or fastest, by the free memory of the phone at that moment) or the model chosen on the Models page; and automatic titles. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeedControls(settings: SettingsRepository, store: app.talkto.speech.ModelStore) {
    var profile by remember { mutableStateOf(store.autoProfile) }
    var autoTitle by remember { mutableStateOf(settings.autoTitle) }
    Text(stringResource(R.string.settings_speed_body), style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("quality" to R.string.speed_auto_quality, "speed" to R.string.speed_auto_speed, "manual" to R.string.speed_manual).forEach { (id, label) ->
            FilterChip(profile == id, { profile = id; store.autoProfile = id }, { Text(stringResource(label)) }, Modifier.testTag("speed-$id"))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_auto_title), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.settings_auto_title_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(autoTitle, { autoTitle = it; settings.autoTitle = it }, Modifier.testTag("auto-title"))
    }
}
