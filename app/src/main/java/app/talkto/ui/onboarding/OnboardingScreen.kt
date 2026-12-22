package app.talkto.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.talkto.R
import app.talkto.bubble.BubbleService
import app.talkto.design.TalktoOrb
import app.talkto.model.AutoPick
import app.talkto.model.CleanupHardware
import app.talkto.model.HardwareProfile
import app.talkto.model.ModelCatalog
import app.talkto.speech.ModelStore
import app.talkto.ui.models.ModelDownloads
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(val settings: SettingsRepository, val downloads: ModelDownloads, val store: ModelStore) : ViewModel() {
    /** The speech model Auto would pick for this phone, among those this build can run. */
    val recommended = ModelCatalog.find(AutoPick.speech(HardwareProfile(CleanupHardware.totalMb, 0), preferTone = true, language = settings.language))!!
}

/**
 * The first run: what the app is, the microphone, a speech model (the one Auto picks for this phone, downloaded here), and the optional bubble.
 * Every step can be skipped; nothing is required to look around.
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: OnboardingViewModel = hiltViewModel()) {
    val pager = rememberPagerState { 4 }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val finish = { vm.settings.onboarded = true; onDone() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 20.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(4) { i -> Box(Modifier.height(4.dp).width(if (i == pager.currentPage) 28.dp else 12.dp).background(if (i <= pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)) }
                }
                TextButton({ finish() }, Modifier.testTag("onboarding-skip")) { Text(stringResource(R.string.onboarding_skip)) }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = true) { page ->
                when (page) {
                    0 -> Page(stringResource(R.string.onboarding_welcome_title), stringResource(R.string.onboarding_welcome_body), { TalktoOrb({ 0f }, Modifier.size(180.dp)) }) {
                        Button({ scope.launch { pager.animateScrollToPage(1) } }, Modifier.fillMaxWidth().testTag("onboarding-next")) { Text(stringResource(R.string.onboarding_start)) }
                    }
                    1 -> {
                        var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
                        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; if (it) scope.launch { pager.animateScrollToPage(2) } }
                        Page(stringResource(R.string.onboarding_mic_title), stringResource(R.string.onboarding_mic_body), { TalktoOrb({ 0.4f }, Modifier.size(140.dp)) }) {
                            if (granted) Text(stringResource(R.string.onboarding_mic_done), color = MaterialTheme.colorScheme.primary)
                            Button({ if (granted) scope.launch { pager.animateScrollToPage(2) } else ask.launch(Manifest.permission.RECORD_AUDIO) }, Modifier.fillMaxWidth().testTag("onboarding-mic")) { Text(stringResource(if (granted) R.string.onboarding_next else R.string.onboarding_mic_allow)) }
                        }
                    }
                    2 -> ModelPage(vm) { scope.launch { pager.animateScrollToPage(3) } }
                    else -> {
                        val allow = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                            if (Settings.canDrawOverlays(context)) { vm.settings.bubbleOn = true; BubbleService.start(context) }
                        }
                        Page(stringResource(R.string.onboarding_bubble_title), stringResource(R.string.onboarding_bubble_body), { TalktoOrb({ 0f }, Modifier.size(96.dp)) }) {
                            OutlinedButton({ if (Settings.canDrawOverlays(context)) { vm.settings.bubbleOn = true; BubbleService.start(context) } else allow.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))) }, Modifier.fillMaxWidth().testTag("onboarding-bubble")) { Text(stringResource(R.string.onboarding_bubble_allow)) }
                            Button({ finish() }, Modifier.fillMaxWidth().testTag("onboarding-done")) { Text(stringResource(R.string.onboarding_finish)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelPage(vm: OnboardingViewModel, next: () -> Unit) {
    val m = vm.recommended
    val progress by vm.downloads.progress.collectAsStateWithLifecycle()
    val errors by vm.downloads.errors.collectAsStateWithLifecycle()
    val changes by vm.downloads.changes.collectAsStateWithLifecycle()
    val installed = remember(changes) { vm.store.isInstalled(m.id) }
    val p = progress[m.id]
    Page(stringResource(R.string.onboarding_model_title), stringResource(R.string.onboarding_model_body, m.name, if (m.downloadMb >= 1024) "%.1f GB".format(m.downloadMb / 1024.0) else "${m.downloadMb} MB"), { TalktoOrb({ 0f }, Modifier.size(120.dp), animate = p != null) }) {
        if (p != null) { if (p >= 0) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth()) }
        errors[m.id]?.let { Text(stringResource(R.string.models_failed, it), color = MaterialTheme.colorScheme.error) }
        when {
            installed -> { Text(stringResource(R.string.onboarding_model_ready, m.name), color = MaterialTheme.colorScheme.primary); Button({ vm.store.selected = m.id; next() }, Modifier.fillMaxWidth().testTag("onboarding-model-next")) { Text(stringResource(R.string.onboarding_next)) } }
            p != null -> OutlinedButton({ vm.downloads.cancel(m.id) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.models_cancel)) }
            else -> { Button({ vm.store.selected = m.id; vm.downloads.start(m.id) }, Modifier.fillMaxWidth().testTag("onboarding-download")) { Text(stringResource(R.string.models_download, if (m.downloadMb >= 1024) "%.1f GB".format(m.downloadMb / 1024.0) else "${m.downloadMb} MB")) }; TextButton(next) { Text(stringResource(R.string.onboarding_later)) } }
        }
    }
}

@Composable
private fun Page(title: String, body: String, art: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { art() }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.ExtraBold)
            Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            actions()
        }
    }
}
