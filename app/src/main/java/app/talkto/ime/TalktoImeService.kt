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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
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
    @Inject lateinit var files: app.talkto.model.FileStore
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
    /** The last dictation as tone runs, shown under the orb after it was typed. */
    private var preview by mutableStateOf<List<app.talkto.model.ToneRun>>(emptyList())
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
            setContent {
                val orb by settings.orb.collectAsState(); val style by settings.orbStyle.collectAsState(); val pal by settings.palette.collectAsState(); val toneTheme by settings.toneTheme.collectAsState()
                TalktoTheme(settings.theme.value) { androidx.compose.runtime.CompositionLocalProvider(app.talkto.design.LocalOrbPrefs provides orb, app.talkto.design.LocalOrbStyle provides style, app.talkto.design.LocalOrbPalette provides app.talkto.model.OrbLook.paletteOf(pal), app.talkto.design.LocalToneTheme provides toneTheme) { Keyboard() } }
            }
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
        phase = Phase.Idle; message = ""; preview = emptyList()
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
        val model = store.active(settings.language)
        if (model.isEmpty()) { phase = Phase.Error; message = getString(R.string.voice_error_language); return }
        if (!engine.isDemo(model) && !store.isInstalled(model)) { phase = Phase.Error; message = getString(R.string.voice_no_model); return }
        val r = Recorder(onLevel = { level = it }, source = app.talkto.speech.MicSource(app.talkto.speech.MicDevices.find(this, settings.micDeviceId), settings.micBoost))
        started = session
        try { r.start() } catch (e: Exception) { phase = Phase.Error; message = getString(R.string.voice_error_mic); return }
        recorder = r; pinned = model; phase = Phase.Listening; message = ""
        scope.launch { while (phase == Phase.Listening) { levelUi = level; kotlinx.coroutines.delay(50) } }
    }

    @Volatile private var started = 0
    @Volatile private var pinned = ""
    /** The last result with each tone's colour behind its words, when the setting is on and the words were not rewritten; fields that keep no styling show plain text. */
    @Volatile private var typed: CharSequence? = null
    @Volatile private var lastRuns: List<app.talkto.model.ToneRun> = emptyList()

    private fun toneSpanned(enrich: String, plain: String): CharSequence? {
        val runs = app.talkto.model.ToneRuns.of(enrich)
        if (runs.none { it.tone != null } || runs.joinToString(" ") { it.text }.replace(Regex("""\s+"""), " ") != plain.replace(Regex("""\s+"""), " ")) return null
        val b = android.text.SpannableStringBuilder()
        for (r in runs) {
            if (b.isNotEmpty()) b.append(' ')
            val from = b.length
            b.append(r.text)
            app.talkto.model.ToneStyle.of(r.tone, settings.toneTheme.value)?.let { look ->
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
                val model = pinned.ifEmpty { store.active(settings.language) }   // the model chosen when recording started: one answer for the check and the transcription
                val res = engine.transcribe(f, model, settings.language)
                val words = dictations.words()
                val spoken = WordList.apply(res.text, words).trim()
                if (spoken.isEmpty()) { fail(R.string.voice_error_empty); return@launch }
                // Optional AI cleanup (never for password fields); any failure types the words as they were said.
                val cleaned = if (hidden || !cleanup.enabled) null else cleanup.clean(spoken, app.talkto.model.CleanupStyles.kindOf(target), voiceNote = false, vocabulary = words.map { it.replace }).takeIf { it.error == null }
                val out = cleaned?.text ?: spoken
                val audio = if (hidden) null else runCatching { files.dictationAudioPath().also { files.file(it).writeBytes(Wav.toWavBytes(pcm)) } }.getOrNull()
                if (!hidden) dictations.insert(DictationRecord(0, Instant.now(), ms.toLong(), res.text, out, res.tags, model, audio, System.currentTimeMillis() - t0, "ok", null, res.enrichText, "keyboard"))
                lastRuns = if (cleaned == null) app.talkto.model.ToneRuns.of(WordList.apply(res.enrichText, words)) else emptyList()
                typed = if (cleaned == null && settings.imeColour) toneSpanned(WordList.apply(res.enrichText, words), out) else null
                out
            } catch (e: app.talkto.model.UnsupportedLanguageException) { fail(R.string.voice_error_language); return@launch
            } catch (e: Exception) { fail(R.string.voice_error_engine); return@launch }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (mine != session || inPassword) { phase = Phase.Idle; return@withContext }   // the field changed while transcribing: never type into another app
                currentInputConnection?.commitText(typed?.let { android.text.SpannableStringBuilder(it).append(" ") } ?: "$text ", 1)
                phase = Phase.Done; message = InsertPreview.of(text)
                preview = lastRuns.ifEmpty { listOf(app.talkto.model.ToneRun(text, null)) }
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

    /** What the keyboard says under the orb: the last result with its tone highlights, or the state in a few words. */
    @androidx.compose.runtime.Composable
    private fun Keyboard() {
        val scheme = MaterialTheme.colorScheme
        val status = when {
            inPassword -> stringResource(R.string.ime_password)
            phase == Phase.Listening -> stringResource(R.string.voice_listening)
            phase == Phase.Transcribing -> stringResource(R.string.voice_transcribing)
            message.isNotEmpty() && phase != Phase.Done -> message
            else -> stringResource(R.string.ime_hint)
        }
        val showing = if (phase == Phase.Done && preview.isNotEmpty()) 1 else 0
        Surface(Modifier.fillMaxWidth(), color = scheme.background) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.animation.AnimatedContent(
                    showing, Modifier.fillMaxWidth().heightIn(min = 56.dp),
                    transitionSpec = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)) togetherWith androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) }, label = "ime-status",
                ) { mode ->
                    Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                        if (mode == 1) app.talkto.design.ToneRunList(preview, 15.sp, scheme.onSurface, Modifier.fillMaxWidth())
                        else Text(status, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = if (phase == Phase.Error) scheme.error else scheme.onSurfaceVariant)
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { KeyButton(Lucide.Keyboard, stringResource(R.string.ime_switch), onClick = ::switchKeyboard) }
                    Box(
                        Modifier.size(92.dp).clip(CircleShape).clickable(enabled = !inPassword && phase != Phase.Transcribing, onClick = ::toggle)
                            .semantics { contentDescription = if (phase == Phase.Listening) getString(R.string.voice_stop) else getString(R.string.ime_mic); role = androidx.compose.ui.semantics.Role.Button },
                    ) {
                        app.talkto.design.TalktoOrb(
                            levelUi, Modifier.fillMaxSize().padding(4.dp), mode = when (phase) { Phase.Listening -> app.talkto.model.OrbMode.Listening; Phase.Transcribing -> app.talkto.model.OrbMode.Thinking; else -> app.talkto.model.OrbMode.Idle },
                            animate = phase == Phase.Listening || phase == Phase.Transcribing,
                        )
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RepeatKey(Lucide.Delete, stringResource(R.string.ime_backspace), ::backspace)
                            KeyButton(Lucide.CornerDownLeft, stringResource(R.string.ime_enter), onClick = ::enter)
                        }
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun KeyButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    }

    /** A key that deletes once on press and keeps deleting while it is held. */
    @androidx.compose.runtime.Composable
    private fun RepeatKey(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, action: () -> Unit) {
        Box(
            Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).semantics { contentDescription = label; role = androidx.compose.ui.semantics.Role.Button }
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        action()
                        val hold = scope.launch(Dispatchers.Main) { kotlinx.coroutines.delay(380); while (true) { action(); kotlinx.coroutines.delay(55) } }
                        tryAwaitRelease(); hold.cancel()
                    })
                },
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface) }
    }
}
