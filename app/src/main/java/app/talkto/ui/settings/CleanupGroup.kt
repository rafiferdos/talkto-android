package app.talkto.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.talkto.R
import app.talkto.cleanup.CleanupService
import app.talkto.cleanup.SecretBox
import app.talkto.model.CleanupHardware
import app.talkto.model.CleanupStyle
import app.talkto.model.CleanupStyles
import app.talkto.speech.CleanupPacks
import app.talkto.speech.ModelStore
import kotlinx.coroutines.launch

/** Settings > AI cleanup: on or off, the style, where it runs (a model on this phone or the user's own server), and a test with the desktop's sample sentence. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CleanupGroup(settings: SettingsRepository, service: CleanupService, store: ModelStore, onModels: () -> Unit) {
    var on by remember { mutableStateOf(settings.cleanupOn) }
    var style by remember { mutableStateOf(CleanupStyles.parse(settings.cleanupStyle)) }
    var custom by remember { mutableStateOf(settings.cleanupCustom) }
    var source by remember { mutableStateOf(settings.cleanupSource) }
    var url by remember { mutableStateOf(settings.cleanupUrl) }
    var serverModel by remember { mutableStateOf(settings.cleanupServerModel) }
    var key by remember { mutableStateOf(SecretBox.open(settings.cleanupKeySealed)) }
    var result by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    var refineStyles by remember { mutableStateOf(settings.refineStyles) }
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.cleanup_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.cleanup_switch), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(on, { on = it; settings.cleanupOn = it }, Modifier.testTag("cleanup-switch"))
        }
        if (on) {
            Text(stringResource(R.string.cleanup_style), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CleanupStyles.all.forEach { i -> FilterChip(style == i.style, { style = i.style; settings.cleanupStyle = CleanupStyles.id(i.style) }, { Text(i.name) }, Modifier.testTag("cleanup-style-${i.name}")) }
            }
            Text(CleanupStyles.all.first { it.style == style }.short, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (style == CleanupStyle.Custom) OutlinedTextField(custom, { custom = it; settings.cleanupCustom = it }, Modifier.fillMaxWidth().testTag("cleanup-custom"), placeholder = { Text(stringResource(R.string.cleanup_custom_hint)) }, minLines = 2)

            Text(stringResource(R.string.cleanup_source), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("device" to R.string.cleanup_on_phone, "server" to R.string.cleanup_my_server).forEachIndexed { i, (v, label) ->
                    SegmentedButton(source == v, { source = v; settings.cleanupSource = v }, SegmentedButtonDefaults.itemShape(i, 2), modifier = Modifier.testTag("cleanup-source-$v")) { Text(stringResource(label)) }
                }
            }
            if (source == "device") {
                val m = service.model(CleanupHardware.totalMb)
                val auto = settings.cleanupModel == "auto"
                val have = store.isInstalled(CleanupPacks.idOf(m))
                Text(
                    stringResource(R.string.cleanup_model_line, if (auto) stringResource(R.string.cleanup_model_auto, m.name) else m.name) + if (have) "" else " · " + stringResource(R.string.cleanup_model_missing),
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedButton(onModels, Modifier.testTag("cleanup-choose")) { Text(stringResource(R.string.cleanup_choose_model)) }
                var gpu by remember { mutableStateOf(settings.cleanupGpu) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.cleanup_gpu), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Switch(gpu, { gpu = it; settings.cleanupGpu = it; if (it) service.retryGpu() }, Modifier.testTag("cleanup-gpu"))
                }
                Text(stringResource(if (service.gpuBlocked && !gpu) R.string.cleanup_gpu_blocked else R.string.cleanup_gpu_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                OutlinedTextField(url, { url = it; settings.cleanupUrl = it }, Modifier.fillMaxWidth().testTag("cleanup-url"), singleLine = true, label = { Text(stringResource(R.string.cleanup_server_url)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                OutlinedTextField(serverModel, { serverModel = it; settings.cleanupServerModel = it }, Modifier.fillMaxWidth().testTag("cleanup-server-model"), singleLine = true, label = { Text(stringResource(R.string.cleanup_server_model)) })
                OutlinedTextField(key, { key = it; settings.cleanupKeySealed = SecretBox.seal(it) }, Modifier.fillMaxWidth().testTag("cleanup-key"), singleLine = true, label = { Text(stringResource(R.string.cleanup_server_key)) }, visualTransformation = PasswordVisualTransformation())
                Text(stringResource(R.string.cleanup_server_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button({ testing = true; result = null; scope.launch { val r = service.test(); result = r.error ?: r.text; testing = false } }, enabled = !testing, modifier = Modifier.testTag("cleanup-test")) {
                Text(stringResource(if (testing) R.string.cleanup_testing else R.string.cleanup_test))
            }
            result?.let {
                Text(stringResource(R.string.cleanup_test_in, "um so i think we should uh meet on tuesday at three and bring the the budget numbers"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.cleanup_test_out, it), Modifier.testTag("cleanup-result"), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(stringResource(R.string.refine_styles), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(R.string.refine_styles_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        app.talkto.refine.RefineStyleList(refineStyles, { refineStyles = it; settings.refineStyles = it }, onRun = null, modifier = Modifier.testTag("settings-refine-styles"))
    }
}
