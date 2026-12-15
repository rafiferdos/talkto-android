package app.talkto.ime

import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.CornerDownLeft
import com.composables.icons.lucide.Delete
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Square
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.talkto.R
import app.talkto.data.DictationRepository
import app.talkto.design.TalktoTheme
import app.talkto.model.AudioLevel
import app.talkto.model.DictationRecord
import app.talkto.model.InsertPreview
import app.talkto.model.Wav
import app.talkto.model.WordList
import app.talkto.speech.FakeSpeechEngine
import app.talkto.speech.ModelStore
import app.talkto.speech.Recorder
import app.talkto.speech.SpeechEngine
import app.talkto.ui.settings.SettingsRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import javax.inject.Inject

/**
 * The voice keyboard: one big mic key that records, transcribes on the phone and types the words into the focused field,
 * plus keys to switch back to the normal keyboard, delete and enter. It records in this process (an input method with a visible
 * window may use the microphone) and never records in password fields.
 */
@AndroidEntryPoint
class TalktoImeService : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    @Inject lateinit var engine: SpeechEngine
    @Inject lateinit var store: ModelStore
    @Inject lateinit var dictations: DictationRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var cleanup: app.talkto.cleanup.CleanupService

    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private val vmStore = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var recorder: Recorder? = null
    @Volatile private var level = 0f

    private enum class Phase { Idle, Listening, Transcribing, Done, Error }
    private var phase by mutableStateOf(Phase.Idle)
    private var message by mutableStateOf("")
    private var levelUi by mutableStateOf(0f)
    private var inPassword by mutableStateOf(false)
    /** Counts input sessions; a result is typed only if the field it was spoken into is still the one in front of the user. */
    @Volatile private var session = 0
    @Volatile private var noHistory = false

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = vmStore

    override fun onCreate() {
        super.onCreate()
        saved.performAttach(); saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    override fun onCreateInputView(): View {
        // ComposeView needs lifecycle, saved-state and view-model-store owners on the window's decor view, which an IME does not have by default.
        window.window?.decorView?.let { d -> d.setViewTreeLifecycleOwner(this); d.setViewTreeSavedStateRegistryOwner(this); d.setViewTreeViewModelStoreOwner(this) }
        return ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { TalktoTheme(settings.theme.value) { Keyboard() } }
        }
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        registry.currentState = Lifecycle.State.RESUMED
        session++
        noHistory = ((info?.imeOptions ?: 0) and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        val v = (info?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        inPassword = cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) ||
            cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        phase = Phase.Idle; message = ""
    }

    override fun onFinishInputView(finishingInput: Boolean) { session++; cancelRecording(); registry.currentState = Lifecycle.State.STARTED; super.onFinishInputView(finishingInput) }

    override fun onDestroy() { cancelRecording(); scope.cancel(); registry.currentState = Lifecycle.State.DESTROYED; vmStore.clear(); super.onDestroy() }

    private fun cancelRecording() { recorder?.let { runCatching { it.stop() } }; recorder = null; if (phase == Phase.Listening) phase = Phase.Idle }

    private fun toggle() {
        when (phase) {
            Phase.Listening -> stopAndType()
            Phase.Transcribing -> Unit
            else -> startRecording()
        }
    }

    private fun startRecording() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, PermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return
        }
        if (engine !is FakeSpeechEngine && !store.isInstalled(store.active(settings.language))) { phase = Phase.Error; message = getString(R.string.voice_no_model); return }
        val r = Recorder(onLevel = { level = it }, source = app.talkto.speech.MicSource(app.talkto.speech.MicDevices.find(this, settings.micDeviceId), settings.micBoost))
        started = session
        try { r.start() } catch (e: Exception) { phase = Phase.Error; message = getString(R.string.voice_error_mic); return }
        recorder = r; phase = Phase.Listening; message = ""
        scope.launch { while (phase == Phase.Listening) { levelUi = level; kotlinx.coroutines.delay(50) } }
    }

    @Volatile private var started = 0
    /** The last result with each tone's colour behind its words, when the setting is on and the words were not rewritten; fields that keep no styling show plain text. */
    @Volatile private var typed: CharSequence? = null

    private fun toneSpanned(enrich: String, plain: String): CharSequence? {
        val runs = app.talkto.model.ToneRuns.of(enrich)
        if (runs.none { it.tone != null } || runs.joinToString(" ") { it.text }.replace(Regex("""\s+"""), " ") != plain.replace(Regex("""\s+"""), " ")) return null
        val b = android.text.SpannableStringBuilder()
        for (r in runs) {
            if (b.isNotEmpty()) b.append(' ')
            val from = b.length
            b.append(r.text)
            app.talkto.model.ToneStyle.of(r.tone)?.let { look ->
                fun argb(c: app.talkto.model.Rgb) = android.graphics.Color.rgb((c.r * 255).toInt(), (c.g * 255).toInt(), (c.b * 255).toInt())
                b.setSpan(android.text.style.BackgroundColorSpan(argb(look.bg)), from, b.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                b.setSpan(android.text.style.ForegroundColorSpan(argb(look.fg)), from, b.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return b
    }

    private fun stopAndType() {
        val r = recorder ?: return
        val mine = started
        val hidden = inPassword || noHistory
        val target = currentInputEditorInfo?.packageName   // where the words are going, for the Smart cleanup style
        recorder = null
        phase = Phase.Transcribing
        scope.launch {
            val pcm = r.stop()
            val ms = Wav.durationMs(pcm.size)
            val text = try {
                if (ms < 300) { fail(R.string.voice_error_short); return@launch }
                if (AudioLevel.peak(pcm) < app.talkto.model.Gain.NOISE_PEAK) { fail(R.string.voice_error_silent); return@launch }
                val f = app.talkto.model.Gain.apply(FloatArray(pcm.size / 2).also { a -> val b = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN); for (i in a.indices) a[i] = b.getShort(i * 2) / 32768f })
                val t0 = System.currentTimeMillis()
                val model = store.active(settings.language)
                val res = engine.transcribe(f, model, settings.language)
                val words = dictations.words()
                val spoken = WordList.apply(res.text, words).trim()
                if (spoken.isEmpty()) { fail(R.string.voice_error_empty); return@launch }
                // Optional AI cleanup (never for password fields); any failure types the words as they were said.
                val cleaned = if (hidden || !cleanup.enabled) null else cleanup.clean(spoken, app.talkto.model.CleanupStyles.kindOf(target), voiceNote = false).takeIf { it.error == null }
                val out = cleaned?.text ?: spoken
                if (!hidden) dictations.insert(DictationRecord(0, Instant.now(), ms.toLong(), res.text, out, res.tags, model, null, System.currentTimeMillis() - t0, "ok", null, res.enrichText, "keyboard"))
                typed = if (cleaned == null && settings.imeColour) toneSpanned(WordList.apply(res.enrichText, words), out) else null
                out
            } catch (e: Exception) { fail(R.string.voice_error_mic); return@launch }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (mine != session || inPassword) { phase = Phase.Idle; return@withContext }   // the field changed while transcribing: never type into another app
                currentInputConnection?.commitText(typed?.let { android.text.SpannableStringBuilder(it).append(" ") } ?: "$text ", 1)
                phase = Phase.Done; message = InsertPreview.of(text)
            }
        }
    }

    private suspend fun fail(res: Int) = kotlinx.coroutines.withContext(Dispatchers.Main) { phase = Phase.Error; message = getString(res) }

    private fun backspace() { currentInputConnection?.let { ic -> if (ic.getSelectedText(0).isNullOrEmpty()) ic.deleteSurroundingText(1, 0) else ic.commitText("", 1) } }

    private fun enter() {
        val ic = currentInputConnection ?: return
        val action = currentInputEditorInfo?.imeOptions?.and(android.view.inputmethod.EditorInfo.IME_MASK_ACTION) ?: 0
        if (action != 0 && action != android.view.inputmethod.EditorInfo.IME_ACTION_NONE && action != android.view.inputmethod.EditorInfo.IME_ACTION_UNSPECIFIED) ic.performEditorAction(action)
        else ic.commitText("\n", 1)
    }

    private fun switchKeyboard() {
        if (!switchToPreviousInputMethod()) getSystemService(InputMethodManager::class.java).showInputMethodPicker()
    }

    @androidx.compose.runtime.Composable
    private fun Keyboard() {
        Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    when {
                        inPassword -> stringResource(R.string.ime_password)
                        phase == Phase.Listening -> stringResource(R.string.voice_listening)
                        phase == Phase.Transcribing -> stringResource(R.string.voice_transcribing)
                        message.isNotEmpty() -> message
                        else -> stringResource(R.string.ime_hint)
                    },
                    style = MaterialTheme.typography.bodyMedium, color = if (phase == Phase.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    IconButton(::switchKeyboard) { Icon(Lucide.Keyboard, stringResource(R.string.ime_switch)) }
                    if (phase == Phase.Transcribing) CircularProgressIndicator(Modifier.size(72.dp))
                    else FilledIconButton(::toggle, Modifier.size(72.dp), enabled = !inPassword) {
                        Icon(if (phase == Phase.Listening) Lucide.Square else Lucide.Mic, stringResource(if (phase == Phase.Listening) R.string.voice_stop else R.string.ime_mic), Modifier.size(32.dp + 12.dp * levelUi.coerceIn(0f, 1f)))
                    }
                    Row { IconButton(::backspace) { Icon(Lucide.Delete, stringResource(R.string.ime_backspace)) }; IconButton(::enter) { Icon(Lucide.CornerDownLeft, stringResource(R.string.ime_enter)) } }
                }
            }
        }
    }
}
