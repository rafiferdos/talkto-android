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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.design.Accent
import app.talkto.design.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(val settings: SettingsRepository) : ViewModel()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val theme by vm.settings.theme.collectAsStateWithLifecycle()
    var language by remember { mutableStateOf(vm.settings.language) }
    val context = LocalContext.current
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.settings_title)) }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.navigate_back)) } }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Section(R.string.settings_appearance)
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

            Section(R.string.settings_language)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("en" to R.string.language_english, "auto" to R.string.language_auto).forEachIndexed { i, (v, label) ->
                    SegmentedButton(language == v, { language = v; vm.settings.language = v }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(stringResource(label)) }
                }
            }

            Section(R.string.settings_keyboard)
            Text(stringResource(R.string.keyboard_body), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text(stringResource(R.string.keyboard_enable)) }
                OutlinedButton({ context.getSystemService(android.view.inputmethod.InputMethodManager::class.java).showInputMethodPicker() }) { Text(stringResource(R.string.keyboard_choose)) }
            }

            Section(R.string.settings_keepalive)
            Text(stringResource(R.string.keepalive_body), style = MaterialTheme.typography.bodyMedium)
            val pm = context.getSystemService(PowerManager::class.java)
            val exempt = pm.isIgnoringBatteryOptimizations(context.packageName)
            Button({ context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }, enabled = !exempt) {
                Text(stringResource(if (exempt) R.string.keepalive_done else R.string.keepalive_allow))
            }
            OutlinedButton({ context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }) { Text(stringResource(R.string.keepalive_app_info)) }
            Text(stringResource(R.string.keepalive_steps), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Section(R.string.settings_privacy)
            Text(stringResource(R.string.privacy_body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable private fun Section(res: Int) = Text(stringResource(res), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onChange, enabled = enabled)
    }
}
