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
import app.talkto.ui.voice.message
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
    @Inject lateinit var voice: app.talkto.voice.VoiceController
    @Inject lateinit var sounds: app.talkto.speech.SoundTagger

    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private val vmStore = ViewModelStore()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    internal companion object {
        /** The microphone; a test puts a pretend voice here. */
        var micSource: (android.content.Context, SettingsRepository) -> app.talkto.speech.PcmSource = { c, s -> app.talkto.speech.MicSource(app.talkto.speech.MicDevices.find(c, s.micDeviceId), s.micBoost) }
        /** Outlives this service: another keyboard is chosen while the last words are still being heard, and they belong in History all the same. */
        private val hearing = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
    @Volatile private var recorder: Recorder? = null
    @Volatile private var level = 0f

    private enum class Phase { Idle, Listening, Transcribing, Done, Error }
    private var phase by mutableStateOf(Phase.Idle)
    private var message by mutableStateOf("")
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
                TalktoTheme(settings.theme.value) { BarIcons(); androidx.compose.runtime.CompositionLocalProvider(app.talkto.design.LocalOrbPrefs provides orb, app.talkto.design.LocalOrbStyle provides style, app.talkto.design.LocalOrbPalette provides app.talkto.model.OrbLook.paletteOf(pal), app.talkto.design.LocalToneTheme provides toneTheme) { Keyboard() } }
            }
        }
    }

    /** The hide and switch buttons Android draws under the keyboard are white unless told that the ground is light. */
    @androidx.compose.runtime.Composable
    private fun BarIcons() {
        val dark = app.talkto.design.LocalIsDark.current; val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect { window.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view).isAppearanceLightNavigationBars = !dark } }
    }

    override fun onStartInputView(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        registry.currentState = Lifecycle.State.RESUMED
        // an app may restart the input of the field you are speaking into (it changed the text or the keyboard type): it is still the same field, so go on
        val goOn = restarting && (phase == Phase.Listening || phase == Phase.Transcribing)
        if (!goOn) session++
        noHistory = ((info?.imeOptions ?: 0) and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        val v = (info?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        inPassword = cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) ||
            cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        if (goOn && inPassword) { session++; cancelRecording() }
        if (!goOn || inPassword) { phase = Phase.Idle; message = ""; preview = emptyList() }
        if (!inPassword) voice.warm()
    }

    /** The keyboard goes away while you speak (the phone is turned, another app comes up): nothing is typed any more, but the words are kept in History. */
    override fun onFinishInputView(finishingInput: Boolean) { if (phase == Phase.Listening && !inPassword && !noHistory) stopAndType(); session++; cancelRecording(); registry.currentState = Lifecycle.State.STARTED; super.onFinishInputView(finishingInput) }

    /** Android closes an open keyboard inside super.onDestroy (another keyboard was chosen): that has to come first, or [onFinishInputView] finds a dead lifecycle and the whole app falls. */
    override fun onDestroy() { super.onDestroy(); cancelRecording(); scope.cancel(); registry.currentState = Lifecycle.State.DESTROYED; vmStore.clear() }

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
        val pick = store.resolve(settings.language)
        app.talkto.voice.VoiceController.whyNot(pick, engine, store)?.let { why -> phase = Phase.Error; message = getString((why as? app.talkto.voice.VoiceState.Failed)?.kind?.message() ?: R.string.voice_no_model); return }
        val r = Recorder(onLevel = { level = it }, source = micSource(this, settings))
        started = session
        try { r.start() } catch (e: Exception) { phase = Phase.Error; message = getString(R.string.voice_error_mic); return }
        recorder = r; pinned = pick.id; phase = Phase.Listening; message = ""
        val g = if (engine.isDemo(pick.id)) null else sounds.gate()
        gate = g
        if (g != null) hearing.launch { while (recorder === r) { g.follow(r.size, r::slice); kotlinx.coroutines.delay(300) } }   // judged while you speak: nothing to wait for after Stop
    }

    @Volatile private var started = 0
    @Volatile private var pinned = ""
    @Volatile private var gate: app.talkto.model.VoiceGate? = null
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
        val mine = started; val g = gate; val model = pinned.ifEmpty { store.active(settings.language) }   // the model chosen when recording started
        val hidden = inPassword || noHistory
        val target = currentInputEditorInfo?.packageName   // where the words are going, for the Smart cleanup style
        recorder = null
        phase = Phase.Transcribing
        hearing.launch {
            val pcm = r.stop()
            val dictation = KeyboardDictation(engine, dictations, files) { spoken, to, vocab ->
                if (hidden || !cleanup.enabled) null
                else cleanup.clean(spoken, app.talkto.model.CleanupStyles.kindOf(to), voiceNote = false, vocabulary = vocab).takeIf { it.error == null }?.text
            }
            val done = dictation.run(pcm, model, settings.language, hidden, target, g)
            val typedResult = when (done) {
                is KeyboardDictation.Result.Failed -> {
                    fail(mine, done.kind.message())
                    return@launch
                }
                is KeyboardDictation.Result.Typed -> done
            }
            val text = typedResult.text
            lastRuns = if (!typedResult.tidied) app.talkto.model.ToneRuns.of(typedResult.enrich) else emptyList()
            typed = if (!typedResult.tidied && settings.imeColour) toneSpanned(typedResult.enrich, text) else null
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                if (mine != session || inPassword) return@withContext   // the field changed while transcribing: never type into another app, and it may already be listening again
                currentInputConnection?.commitText(typed?.let { android.text.SpannableStringBuilder(it).append(" ") } ?: "$text ", 1)
                phase = Phase.Done; message = InsertPreview.of(text)
                preview = lastRuns.ifEmpty { listOf(app.talkto.model.ToneRun(text, null)) }
            }
        }
    }

    private suspend fun fail(mine: Int, res: Int) = kotlinx.coroutines.withContext(Dispatchers.Main) { if (mine == session) { phase = Phase.Error; message = getString(res) } }

    private fun backspace() { currentInputConnection?.let { ic -> if (ic.getSelectedText(0).isNullOrEmpty()) ic.deleteSurroundingTextInCodePoints(1, 0) else ic.commitText("", 1) } }

    private fun enter() {
        val ic = currentInputConnection ?: return
        enterAction(currentInputEditorInfo?.imeOptions ?: 0)?.let(ic::performEditorAction) ?: ic.commitText("\n", 1)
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
                            { if (phase == Phase.Listening) level else 0f }, Modifier.fillMaxSize().padding(4.dp), mode = when (phase) { Phase.Listening -> app.talkto.model.OrbMode.Listening; Phase.Transcribing -> app.talkto.model.OrbMode.Thinking; else -> app.talkto.model.OrbMode.Idle },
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
