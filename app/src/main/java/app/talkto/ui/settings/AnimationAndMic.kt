package app.talkto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
        OrbGallery(settings, speed, glow)
        OrbColours(settings)
        Text(stringResource(R.string.animation_speed, (speed * 100).toInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(speed, { speed = it }, Modifier.testTag("orb-speed"), valueRange = 0.5f..2f, onValueChangeFinished = { settings.setOrb(speed, glow) })
        Text(stringResource(R.string.animation_glow, (glow * 100).toInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(glow, { glow = it }, Modifier.testTag("orb-glow"), valueRange = 0f..2f, onValueChangeFinished = { settings.setOrb(speed, glow) })
    }
}

/** The orb's colours, for every look: the chips change the preview, the bubble, the keyboard, the dock and the live page as you tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OrbColours(settings: SettingsRepository) {
    val chosen by settings.palette.collectAsStateWithLifecycle()
    Text(stringResource(R.string.bubble_colours), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OrbLook.palettes.forEach { p ->
            FilterChip(chosen == p.id, { settings.orbPalette = p.id }, { Text(p.name) }, Modifier.testTag("orb-palette-${p.id}"),
                leadingIcon = { Box(Modifier.size(12.dp).clip(androidx.compose.foundation.shape.CircleShape).background(androidx.compose.ui.graphics.Color(p.a.r, p.a.g, p.a.b))) })
        }
    }
}

/** Which microphone to record with: Automatic, or one of the inputs Android lists right now. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MicControls(settings: SettingsRepository) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(settings.micDeviceId) }
    var devices by remember { mutableStateOf(MicDevices.list(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { devices = MicDevices.list(context); onPauseOrDispose { } }   // a headset plugged in while Settings was away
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
    val tick by store.changes.collectAsStateWithLifecycle()   // Use on the Models page turns Auto off while this is open
    var profile by remember(tick) { mutableStateOf(store.autoProfile) }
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

/** Every orb look, live: a big preview that follows a pretend voice, and a row to pick from. The choice applies to the bubble, the dock, the live page and the keyboard. */
@Composable
private fun OrbGallery(settings: SettingsRepository, speed: Float, glow: Float) {
    var style by remember { mutableStateOf(settings.orbStyle.value) }
    val paletteId by settings.palette.collectAsStateWithLifecycle()
    val palette = OrbLook.paletteOf(paletteId)
    val reduced = app.talkto.design.LocalReducedMotion.current
    val level by androidx.compose.runtime.produceState(0.2f, reduced) {
        if (reduced) return@produceState   // animations off: a still preview, and the frame loop (which never lets a UI test go idle) does not run
        var t = 0.0
        var last = 0L
        while (true) { androidx.compose.runtime.withFrameNanos { now -> if (last != 0L) t += (now - last) / 1e9; last = now }; value = app.talkto.model.FakeVoice.level(t) }
    }
    CompositionLocalProvider(LocalOrbPrefs provides OrbPrefs(speed, glow)) {
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
            CompositionLocalProvider(app.talkto.design.LocalOrbStyle provides style) { app.talkto.design.TalktoOrb(level, Modifier.size(140.dp).testTag("orb-preview"), palette = palette) }
        }
        Text(app.talkto.model.OrbStyles.of(style).let { it.name + " · " + it.source }, Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)) {
            items(app.talkto.model.OrbStyles.all, key = { it.id }) { s ->
                val chosen = s.id == style
                Column(
                    Modifier.width(92.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .clickable { style = s.id; settings.setOrbStyle(s.id) }.padding(10.dp).testTag("orb-style-${s.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CompositionLocalProvider(app.talkto.design.LocalOrbStyle provides s.id) { app.talkto.design.TalktoOrb(0.3f, Modifier.size(64.dp), palette = palette) }
                    Text(s.name, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }
}
