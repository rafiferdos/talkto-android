package app.talkto.bubble

import android.graphics.Canvas
import android.graphics.Paint
import android.view.VelocityTracker
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.AndroidUiDispatcher
import kotlin.math.roundToInt
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.FilePlus
import com.composables.icons.lucide.AudioLines
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.NotebookPen
import com.composables.icons.lucide.Pause
import com.composables.icons.lucide.Play
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Undo2
import com.composables.icons.lucide.X
import android.Manifest
import android.animation.ValueAnimator
import android.app.Dialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.talkto.AppVisibility
import app.talkto.LaunchRequest
import app.talkto.MainActivity
import app.talkto.R
import app.talkto.design.TalktoOrb
import app.talkto.design.TalktoTheme
import app.talkto.design.ToneSentences
import app.talkto.model.BubbleMath
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.ui.settings.SettingsRepository
import app.talkto.ui.voice.message
import app.talkto.voice.LiveRecording
import app.talkto.voice.RecordingService
import app.talkto.voice.Origin
import app.talkto.voice.VoiceController
import app.talkto.voice.VoiceState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.hypot

/**
 * The floating bubble: a small orb over every other app. Tapping it does not open talkto. The orb glides to the bottom of the screen,
 * the top half darkens into a blurred gradient, and the words you speak appear there sentence by sentence, each in its tone's colour
 * with its emoji. Tap the orb again to stop: the words are copied (and typed into the field you were in), the panel shows what happened for one second and folds away.
 * A long press opens a small menu: the start action a tap does not do (save as note, or dictate), Live type (each phrase is typed into the focused field as you pause), or hide the bubble.
 *
 * Recording runs in this service: while talkto is on screen the service is promoted to a microphone service, and that survives the
 * app going to the background. If it was restarted in the background and has no microphone type, a tap goes through
 * [VoiceTrampolineActivity], which is a visible window for an instant. Drag the orb to park it; drop it on the cross to put it away.
 */
@AndroidEntryPoint
class BubbleService : Service(), LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    @Inject lateinit var controller: VoiceController
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var meetings: app.talkto.meeting.MeetingController
    @Inject lateinit var watch: app.talkto.meeting.MeetingWatch
    /** Everything the orb does for meetings: the pill beside it and the two cards. */
    private var meeting: MeetingOverlay? = null

    private enum class Phase { Idle, Menu, Listening, Working, Result }

    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    private val vmStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = vmStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var wm: WindowManager
    private var bubble: ComposeView? = null
    private var target: View? = null
    private var card: Dialog? = null
    private var chips: ComposeView? = null
    private var chipsPhase = Phase.Idle
    private lateinit var params: WindowManager.LayoutParams
    private var sizePx = 0
    /** The screen width the orb was last placed for. */
    private var turnedW = 0
    private var targetActive = false
        set(v) { if (field != v) { field = v; target?.invalidate() } }
    private var dragging by mutableStateOf(false)
    private var phase by mutableStateOf(Phase.Idle)
    /** The finished state already acted on (copy, type): the state flow also fires for an unrelated change (keyboard, app in front), which must not type the text again. */
    private var handled: VoiceState? = null
    /** What the result panel says while it is up for a moment. */
    private var resultNote by mutableStateOf<Int?>(null)
    private var watchAt = 0L
    private var watchOn = false
    private var chipsAt = ""
    private var panelShown = false
    private var flight: Job? = null
    /** The orb's size as a share of its window. The window never changes size (that would make a new surface every frame): the GPU scales the picture. */
    private var orbScale by mutableFloatStateOf(1f)
    private var timer: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var hasMic = false
    private var session = false
    private var inApp = false
    private var keyboardOpen = false
    /** Live type: the field it started in until the recording begins, then the typist that fills it. */
    private var pendingTarget: FieldRef? = null
    private var typer: LiveTyper? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        saved.performAttach(); saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { settings.bubbleOn = false; stopSelf(); return START_NOT_STICKY }
        if (intent?.action == RecordingService.ACTION_STOP) { controller.stop(); return START_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.bubble_notification_title), NotificationManager.IMPORTANCE_MIN))
        // A restart after the system killed the process may happen in the background, where Android can refuse a foreground service: then the bubble simply stays off until the app is opened.
        if (!promote()) { stopSelf(); return START_NOT_STICKY }
        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (bubble == null) addBubble()
        return START_STICKY
    }

    /**
     * Goes (back) into the foreground. The microphone type is added only when the microphone permission is granted, otherwise Android
     * throws; and only a start made while talkto is on screen may add it, so a refusal falls back to the special-use type alone.
     */
    private fun promote(): Boolean {
        val mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val special = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (mic) {
            try { startForeground(NOTIFICATION_ID, notification(), special or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE); hasMic = true; return true } catch (e: Exception) { /* background restart: try without */ }
        }
        hasMic = false
        return try { startForeground(NOTIFICATION_ID, notification(), special); true } catch (e: Exception) { false }
    }

    /** While the bubble's own recording runs, its notification is the Live Update one; afterwards the quiet bubble one comes back. */
    private fun notifyRecording(s: VoiceState) {
        val phase = if (controller.startedHere) LiveRecording.phase(s) else null
        if (phase == shownPhase) return
        shownPhase = phase
        val n = if (phase == null) notification() else LiveRecording.build(
            this, phase, (s as? VoiceState.Recording)?.seconds ?: 0,
            PendingIntent.getService(this, 4, Intent(this, BubbleService::class.java).setAction(RecordingService.ACTION_STOP), PendingIntent.FLAG_IMMUTABLE),
            PendingIntent.getActivity(this, 5, Intent(this, app.talkto.MainActivity::class.java).setAction(app.talkto.LaunchRequest.ACTION_SHOW_LIVE), PendingIntent.FLAG_IMMUTABLE),
        )
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n)
    }

    private var shownPhase: LiveRecording.Phase? = null

    private fun notification(): Notification {
        val hide = PendingIntent.getService(this, 3, Intent(this, BubbleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_trace).setContentTitle(getString(R.string.bubble_notification_title)).setContentText(getString(R.string.bubble_notification_text))
            .setOngoing(false).setOnlyAlertOnce(true).addAction(0, getString(R.string.bubble_hide), hide).build()   // can be swiped away; the bubble keeps working
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val screenW get() = resources.displayMetrics.widthPixels
    private val screenH get() = resources.displayMetrics.heightPixels
    private val margin get() = dp(8)
    private val statusBarPx get() = resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else dp(32) }
    private val restSize get() = dp(settings.bubbleSizeDp)
    /** The window that holds the orb, for good: big enough for the parked and the recording size. */
    private val windowSize get() = maxOf(restSize, dockSize)
    /** While recording the orb is the only sign that the microphone is on, so a tiny bubble grows a little (never beyond 96 dp). */
    private val dockSize get() = dp((settings.bubbleSizeDp * 0.85f).toInt().coerceIn(56, 96))
    private fun watching(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - watchAt > 2_000) { watchOn = KeyboardWatch.isEnabled(this); watchAt = now }
        return watchOn
    }

    private fun overlayParams(w: Int, h: Int, touchable: Boolean, watchOutside: Boolean = false) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) or (if (watchOutside) WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH else 0),
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun host(content: @Composable () -> Unit) = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@BubbleService); setViewTreeSavedStateRegistryOwner(this@BubbleService); setViewTreeViewModelStoreOwner(this@BubbleService)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            val orb by settings.orb.collectAsStateWithLifecycle(); val style by settings.orbStyle.collectAsStateWithLifecycle(); val toneTheme by settings.toneTheme.collectAsStateWithLifecycle()
            TalktoTheme(settings.theme.value) { androidx.compose.runtime.CompositionLocalProvider(app.talkto.design.LocalOrbPrefs provides orb, app.talkto.design.LocalOrbStyle provides style, app.talkto.design.LocalToneTheme provides toneTheme) { content() } }
        }
    }

    private fun addBubble() {
        turnedW = screenW; sizePx = windowSize; orbScale = restSize.toFloat() / sizePx
        params = overlayParams(sizePx, sizePx, touchable = true)
        params.x = (if (settings.bubbleX >= 0) settings.bubbleX else screenW - sizePx - margin).coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
        params.y = (if (settings.bubbleY >= 0) settings.bubbleY else screenH * 35 / 100).coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
        val view = host { BubbleOrb() }
        view.setOnTouchListener(touch())
        wm.addView(view, params)
        bubble = view
        registry.currentState = Lifecycle.State.RESUMED
        scope.launch { controller.live.collect { typer?.onLive(it) } }
        meeting = MeetingOverlay(this, wm, scope, meetings, watch, settings, ::host, { MeetingOverlay.Orb(params.x, params.y, sizePx, view.visibility == View.VISIBLE && phase == Phase.Idle && !dragging && flight?.isActive != true) }) { applyVisibility() }.also { it.start() }
        watch.start(this)
        scope.launch { combine(controller.state, AppVisibility.foreground, KeyboardWatch.open) { s, fg, kb -> Triple(s, fg, kb) }.collect { (s, fg, kb) -> keyboardOpen = kb; onState(s, fg) } }
    }

    // ---- the state machine: what the recording is doing decides what is on screen ----

    private fun onState(s: VoiceState, foreground: Boolean) {
        inApp = foreground
        applyVisibility()
        notifyRecording(s)
        when (s) {
            is VoiceState.Recording -> {
                session = true; handled = null; timer?.cancel(); enterPhase(Phase.Listening)
                if (typer == null && controller.originFlow.value == Origin.LiveType) typer = pendingTarget?.let { LiveTyper(it, onMoved = ::phrasesMoved) }
                pendingTarget = null
            }
            VoiceState.Transcribing -> { session = true; timer?.cancel(); enterPhase(Phase.Working) }
            is VoiceState.Done -> {
                if (s.origin == Origin.LiveType) {
                    // Live type typed the words as they came: Done never types or copies the whole text again, it only keeps what typing missed
                    if (session && !foreground && handled !== s) {
                        handled = s
                        typer?.finish(controller.live.value, controller.lastText)?.let { copyToClipboard(it) }
                        resultNote = R.string.bubble_saved
                        enterPhase(Phase.Result); autoDismiss(RESULT_MS)
                    } else if (handled !== s) { session = false; enterPhase(Phase.Idle) }
                    typer = null
                    releaseWake()
                    applyPanel(); return
                }
                // the Tasks page makes tasks from its words: they are never copied or typed into another app
                if (session && !foreground && s.origin != app.talkto.voice.Origin.Tasks) {
                    if (handled !== s) {
                        handled = s
                        val said = controller.lastText.ifBlank { controller.live.value.noteText() }
                        if (said.isNotBlank()) {
                            copyToClipboard(said)
                            // With the keyboard watcher on, the words also land in the field you were typing in (never a password field).
                            if (settings.typeIntoField && s.noteId == 0L) KeyboardWatch.insert(said)
                        }
                        resultNote = if (said.isBlank()) null else if (s.noteId != 0L) R.string.bubble_saved_note else if (s.cleanupNote != null) R.string.bubble_saved_no_cleanup else R.string.bubble_saved
                        enterPhase(Phase.Result); autoDismiss(RESULT_MS)
                    }
                } else { session = false; enterPhase(Phase.Idle) }
                releaseWake()
            }
            is VoiceState.Failed, VoiceState.NoModel -> {
                typer = null
                if (session && !foreground) { if (handled !== s) { handled = s; resultNote = null; enterPhase(Phase.Result); autoDismiss(FAILURE_MS) } } else { session = false; enterPhase(Phase.Idle) }
                releaseWake()
            }
            VoiceState.Idle -> { session = false; handled = null; typer = null; releaseWake(); if (phase != Phase.Menu) enterPhase(Phase.Idle) }
        }
        applyPanel()
    }

    /**
     * The orb shows unless talkto itself is in front. In "only while typing" mode it also needs an open keyboard, except while a
     * dictation is going on (listening, working, result), and when the keyboard watcher is not switched on (so the bubble never just vanishes).
     */
    private fun applyVisibility() {
        val typingOnly = settings.bubbleMode == "typing" && watching()
        val busy = session || phase != Phase.Idle || meeting?.active == true
        bubble?.visibility = if (inApp || (typingOnly && !keyboardOpen && !busy)) View.GONE else View.VISIBLE
        watch.orbShows = !inApp   // an offer brings the orb back also in "only while typing" mode
        meeting?.place()
    }

    private fun enterPhase(p: Phase) {
        if (phase == p) return
        phase = p
        applyChips()
        meeting?.place()
    }

    private fun autoDismiss(ms: Long) { timer?.cancel(); timer = scope.launch { delay(ms); dismissResult() } }

    private fun dismissResult() { timer?.cancel(); controller.acknowledge(); session = false; enterPhase(Phase.Idle); applyPanel() }

    private fun startListening(asNote: Boolean = settings.bubbleTap == "note", live: Boolean = false) {
        if (!hasMic) {
            runCatching { startActivity(Intent(this, VoiceTrampolineActivity::class.java).putExtra(VoiceTrampolineActivity.EXTRA_NOTE, asNote).putExtra(VoiceTrampolineActivity.EXTRA_LIVE, live).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) }
            return
        }
        acquireWake()
        if (!controller.startHere(origin = if (live) Origin.LiveType else if (asNote) Origin.BubbleNote else Origin.Bubble)) { releaseWake(); pendingTarget = null }
    }

    /** Long-press > Live type: needs the keyboard watcher (else it opens Accessibility settings) and a text field in focus to start in. */
    private fun startLiveType() {
        if (!watching()) {
            toast(R.string.bubble_livetype_enable)
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        pendingTarget = KeyboardWatch.focusedField() ?: run { toast(R.string.bubble_livetype_nofield); return }
        startListening(live = true)
    }

    /** Focus left the field: the words from now on cannot be typed, so they wait on the clipboard. */
    private fun phrasesMoved(rest: String, first: Boolean) {
        copyToClipboard(rest)
        if (first) toast(R.string.bubble_livetype_moved)
    }

    private fun toast(res: Int) { android.widget.Toast.makeText(this, res, android.widget.Toast.LENGTH_LONG).show() }

    private fun acquireWake() {
        if (wake?.isHeld == true) return
        wake = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "talkto:bubble").apply { acquire(11 * 60_000L) }
    }

    private fun releaseWake() { wake?.takeIf { it.isHeld }?.release(); wake = null }

    private fun copyToClipboard(text: String) {
        if (text.isBlank()) return
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("talkto", text))
    }

    // ---- the windows ----

    private fun applyPanel() {
        val want = (phase == Phase.Listening || phase == Phase.Working || phase == Phase.Result) && !inApp
        if (want == panelShown) { applyChips(); return }
        panelShown = want
        if (want) { showPanel(); dock(true) } else { hidePanel(); dock(false) }
        applyChips()
    }

    /**
     * The words float on one rounded card at the top of the screen; the rest of the app under it stays visible and usable. One window with the system's own
     * background blur (its rounded shape follows the background drawable), shown and put away by a window animation that the system runs, not this process.
     */
    private fun showPanel() {
        if (card != null) return
        card = blurCard(this, host { CardContent() }, statusBarPx + dp(8))
    }

    private fun hidePanel() { card?.let { runCatching { it.dismiss() } }; card = null }

    /** The orb's place while it records: centred near the lower edge, and smaller than parked. */
    private val dockX get() = BubbleMath.dockX(screenW, sizePx)
    private val dockY get() = BubbleMath.dockY(screenH, sizePx, dp(64)) + (sizePx - dockSize) / 2

    private fun dock(on: Boolean) {
        val x = if (on) dockX else (if (settings.bubbleX >= 0) settings.bubbleX else screenW - sizePx - margin)
        val y = if (on) dockY else (if (settings.bubbleY >= 0) settings.bubbleY else screenH * 35 / 100)
        fly(x, y, (if (on) dockSize else restSize).toFloat() / sizePx)
    }

    /** Moves the orb with a spring that starts at the finger's speed ([velocity], px/s) and can be caught and turned around at any moment. */
    private fun fly(toX: Int, toY: Int, scale: Float, velocity: Offset = Offset.Zero, then: () -> Unit = {}) {
        val view = bubble ?: return
        flight?.cancel()
        fun place(at: Offset) { params.x = at.x.roundToInt(); params.y = at.y.roundToInt(); runCatching { wm.updateViewLayout(view, params) } }
        val end = Offset(toX.toFloat(), toY.toFloat())
        if (!ValueAnimator.areAnimatorsEnabled()) { orbScale = scale; place(end); then(); meeting?.place(); return }
        flight = scope.launch(AndroidUiDispatcher.Main) {
            launch { animate(orbScale, scale, animationSpec = spring(0.82f, 300f)) { v, _ -> orbScale = v } }
            animate(Offset.VectorConverter, Offset(params.x.toFloat(), params.y.toFloat()), end, velocity, spring(0.80f, 300f, Offset(1f, 1f))) { v, _ -> place(v) }
            then()
        }.also { it.invokeOnCompletion { e -> if (e == null) scope.launch { meeting?.place() } } }
    }

    private fun applyChips() {
        val show = phase == Phase.Menu || (panelShown && (phase == Phase.Listening || (phase == Phase.Result && resultNote == null)))
        // A window sized for two chips cannot grow to three: a new phase gets a new window.
        if (!show || chipsPhase != phase) { chips?.let { runCatching { wm.removeView(it) } }; chips = null }
        if (!show) return
        if (chips == null) {
            chipsPhase = phase
            val menu = phase == Phase.Menu
            // The menu is a card as wide as its longest label; the chip rows span the screen.
            val p = overlayParams(if (menu) WindowManager.LayoutParams.WRAP_CONTENT else screenW - dp(16), WindowManager.LayoutParams.WRAP_CONTENT, touchable = true, watchOutside = menu)
            chips = host { Chips() }.also { v ->
                if (menu) v.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) { closeMenu(); true } else false }
                wm.addView(v, p)
            }
            chipsAt = ""
        }
        positionChips()
    }

    private fun positionChips() {
        val v = chips ?: return
        val p = v.layoutParams as? WindowManager.LayoutParams ?: return
        if (phase == Phase.Menu) {
            // Next to the orb, on the side that has room, above it when there is space for three rows, below otherwise.
            val onLeft = params.x + sizePx / 2 < screenW / 2
            val menuH = dp(BubbleMath.menuHeightDp(BubbleMath.menuRows(settings.bubbleTap).size))
            val above = params.y - menuH - dp(8)
            p.gravity = Gravity.TOP or (if (onLeft) Gravity.START else Gravity.END)
            p.x = if (onLeft) params.x.coerceAtLeast(margin) else (screenW - params.x - sizePx).coerceAtLeast(margin)
            p.y = if (above > statusBarPx) above else params.y + sizePx + dp(8)
        } else {
            // above the place the orb is flying to, so the chips are put down once and never chase it
            p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            p.x = 0; p.y = dockY + (sizePx - dockSize) / 2 - dp(60)
        }
        // The state flow ticks every 50 ms while recording: only touch the window when it has to move.
        val key = "${p.gravity}/${p.x}/${p.y}"
        if (key == chipsAt) return
        chipsAt = key
        runCatching { wm.updateViewLayout(v, p) }
    }

    // ---- what is drawn ----

    @Composable
    private fun BubbleOrb() {
        val state by controller.state.collectAsStateWithLifecycle()
        val live by controller.live.collectAsStateWithLifecycle()
        val rec = state as? VoiceState.Recording
        val palette by settings.palette.collectAsStateWithLifecycle()
        val busy = rec != null || state is VoiceState.Transcribing
        TalktoOrb(
            level = controller.micLevel,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = orbScale; scaleY = orbScale },
            mode = when { state is VoiceState.Transcribing -> OrbMode.Thinking; rec != null && !rec.paused -> OrbMode.Listening; else -> OrbMode.Idle },
            tone = live.segments.lastOrNull()?.tone,
            palette = OrbLook.paletteOf(palette),
            pulse = live.segments.size,
            animate = busy || dragging,   // a parked bubble is a still picture: it costs no battery over other apps
        )
    }

    /** What is on the floating card: what is happening, for how long, which model is listening, and the sentences. Tap it to stop (or to put the result away). */
    @Composable
    private fun CardContent() {
        val live by controller.live.collectAsStateWithLifecycle()
        val state by controller.state.collectAsStateWithLifecycle()
        val modelNote by controller.modelNote.collectAsStateWithLifecycle()
        val ink by controller.ink.collectAsStateWithLifecycle()
        val caption = when (val s = state) {
            is VoiceState.Recording -> stringResource(if (s.paused) R.string.live_paused else R.string.bubble_listening)
            VoiceState.Transcribing -> stringResource(R.string.bubble_working)
            is VoiceState.Done -> stringResource(resultNote ?: R.string.bubble_saved)
            is VoiceState.Failed -> stringResource(s.kind.message())
            VoiceState.NoModel -> stringResource(R.string.bubble_no_model)
            VoiceState.Idle -> ""
        }
        val seconds = (state as? VoiceState.Recording)?.seconds
        val textMax = with(androidx.compose.ui.platform.LocalDensity.current) { (screenH * CARD_TEXT_PERCENT / 100).toDp() }
        Column(
            Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                when (phase) { Phase.Listening -> controller.stop(); Phase.Result -> dismissResult(); else -> Unit }
            }.padding(horizontal = 14.dp, vertical = 16.dp).testTag("bubble-panel"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(caption, Modifier.weight(1f, fill = false), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (seconds != null) Text("%d:%02d".format(seconds / 60, seconds % 60), color = Color.White.copy(alpha = 0.72f), fontFamily = app.talkto.design.TalktoMono, fontSize = 13.sp)
            }
            if (!live.isEmpty || live.partial.isNotEmpty() || ink.strokes.isNotEmpty()) ToneSentences(live, 24.sp, Color.White, Modifier.fillMaxWidth().heightIn(max = textMax), fadeTop = false, ink = ink.strokes)
            else if (seconds != null) Text(stringResource(R.string.live_speak_hint), Modifier.padding(horizontal = 8.dp), color = Color.White.copy(alpha = 0.6f), fontSize = 24.sp, fontWeight = FontWeight.Medium)
            app.talkto.ui.voice.VoiceModelChip(modelNote, Color.White.copy(alpha = 0.72f), Modifier.padding(horizontal = 8.dp))
        }
    }

    @Composable
    private fun Chips() {
        if (phase == Phase.Menu) { Menu(); return }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            when (phase) {
                Phase.Listening -> {
                    val rec = controller.state.collectAsStateWithLifecycle().value as? VoiceState.Recording
                    val paused = rec?.paused == true
                    Chip(Lucide.Trash2, stringResource(R.string.bubble_discard), "bubble-discard") { controller.discard() }
                    Chip(if (paused) Lucide.Play else Lucide.Pause, stringResource(if (paused) R.string.bubble_resume else R.string.bubble_pause), "bubble-pause") { if (paused) controller.resume() else controller.pause() }
                }
                // A successful result needs no chips: it is copied, typed, and gone after a second. A failure keeps one to put it away.
                Phase.Result -> Chip(Lucide.X, stringResource(R.string.voice_dismiss), "bubble-dismiss") { dismissResult() }
                else -> Unit
            }
        }
    }

    /** The long-press menu: [BubbleMath.menuRows] in one card, each label on one line. */
    @Composable
    private fun Menu() {
        Surface(
            Modifier.widthIn(min = 200.dp).testTag("bubble-menu"), shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), color = Color(0xF2151922), contentColor = Color.White,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), shadowElevation = 6.dp,
        ) {
            Column(Modifier.width(IntrinsicSize.Max).padding(vertical = 8.dp)) {
                for (row in BubbleMath.menuRows(settings.bubbleTap)) when (row) {
                    BubbleMath.MenuRow.Note -> MenuRow(Lucide.FilePlus, stringResource(R.string.bubble_tap_note), "bubble-menu-note") { closeMenu(); startListening(asNote = true) }
                    BubbleMath.MenuRow.Dictate -> MenuRow(Lucide.AudioLines, stringResource(R.string.bubble_tap_dictate), "bubble-menu-dictate") { closeMenu(); startListening(asNote = false) }
                    BubbleMath.MenuRow.LiveType -> MenuRow(Lucide.Keyboard, stringResource(if (watching()) R.string.bubble_menu_livetype else R.string.bubble_menu_livetype_enable), "bubble-menu-livetype") { closeMenu(); startLiveType() }
                    BubbleMath.MenuRow.Meeting -> MenuRow(Lucide.NotebookPen, stringResource(R.string.bubble_menu_meeting), "bubble-menu-meeting") { closeMenu(); if (meeting?.onTap() != true) meeting?.ask(null) }
                    BubbleMath.MenuRow.Hide -> MenuRow(Lucide.EyeOff, stringResource(R.string.bubble_menu_hide), "bubble-menu-hide") { settings.bubbleOn = false; stopSelf() }
                }
            }
        }
    }

    @Composable
    private fun MenuRow(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().height(48.dp).clickable(onClick = onClick).padding(horizontal = 18.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(icon, null, Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun Chip(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
        Surface(
            Modifier.testTag(tag).clip(CircleShape).clickable(onClick = onClick), shape = CircleShape, color = Color(0xE6151922), contentColor = Color.White,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(18.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
            }
        }
    }

    private fun closeMenu() { timer?.cancel(); enterPhase(Phase.Idle) }

    /** The cross an orb is dropped on. A plain view, because it is made at the moment a drag starts: a Compose window there cost the first frames of every drag. */
    private inner class DismissTarget : View(this) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; strokeWidth = dp(2).toFloat(); strokeCap = Paint.Cap.ROUND }
        override fun onDraw(c: Canvas) {
            val m = width / 2f; val r = m * (if (targetActive) 1f else 0.8f); val k = m * 0.24f
            fill.color = if (targetActive) 0xFFE5484D.toInt() else 0x8C000000.toInt()
            c.drawCircle(m, m, r, fill); c.drawLine(m - k, m - k, m + k, m + k, line); c.drawLine(m - k, m + k, m + k, m - k, line)
        }
    }

    private val targetSize get() = dp(80)
    private val targetX get() = screenW / 2
    private val targetY get() = screenH - dp(96)

    private fun showTarget() {
        if (target != null) return
        val p = overlayParams(targetSize, targetSize, touchable = false).apply { x = targetX - targetSize / 2; y = targetY - targetSize / 2 }
        target = DismissTarget().also { wm.addView(it, p) }
    }

    private fun hideTarget() { target?.let { runCatching { wm.removeView(it) } }; target = null; targetActive = false }

    // ---- touch: tap talks, long-press is a menu (or pause), a drag parks the orb ----

    private fun onTap() {
        when (phase) {
            Phase.Idle -> if (meeting?.onTap() != true) startListening()
            Phase.Menu -> closeMenu()
            Phase.Listening -> controller.stop()
            Phase.Result -> dismissResult()
            Phase.Working -> Unit
        }
    }

    private fun onLongPress() {
        when (phase) {
            Phase.Idle -> { enterPhase(Phase.Menu); timer?.cancel(); timer = scope.launch { delay(5_000); closeMenu() } }
            Phase.Listening -> (controller.state.value as? VoiceState.Recording)?.let { if (it.paused) controller.resume() else controller.pause() }
            else -> Unit
        }
    }

    private fun touch() = object : View.OnTouchListener {
        private var downX = 0f; private var downY = 0f; private var startX = 0; private var startY = 0
        private var moved = false
        private val slop = ViewConfiguration.get(this@BubbleService).scaledTouchSlop
        private val longPress = Runnable { if (!moved) { bubble?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); longPressed = true; onLongPress() } }
        private var longPressed = false
        private var slid = false
        private var speed: VelocityTracker? = null
        /** The window moves with the finger, so the finger's speed can only be read from screen coordinates. */
        private fun track(e: MotionEvent) { val m = MotionEvent.obtain(e); m.setLocation(e.rawX, e.rawY); speed?.addMovement(m); m.recycle() }
        private fun canDrag() = phase == Phase.Idle || phase == Phase.Menu

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    flight?.cancel(); speed?.recycle(); speed = VelocityTracker.obtain(); track(e)
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false; longPressed = false; slid = false
                    if (phase == Phase.Idle && hasMic && meeting?.active != true) controller.warm()   // a tap takes a tenth of a second, which the model can already use
                    v.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    track(e)
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!canDrag()) { if (hypot(dx, dy) > slop) { slid = true; v.removeCallbacks(longPress) }; return true }
                    if (!moved && hypot(dx, dy) > slop) { moved = true; dragging = true; meeting?.place(); v.removeCallbacks(longPress); if (phase == Phase.Menu) closeMenu(); showTarget() }
                    if (moved) {
                        params.x = (startX + dx).toInt().coerceIn(0, screenW - sizePx)
                        params.y = (startY + dy).toInt().coerceIn(0, screenH - sizePx)
                        wm.updateViewLayout(v, params)
                        targetActive = BubbleMath.overTarget(params.x, params.y, sizePx, targetX, targetY, targetSize / 2)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(longPress)
                    val over = targetActive
                    hideTarget(); dragging = false
                    when {
                        moved && over && e.actionMasked == MotionEvent.ACTION_UP -> { settings.bubbleOn = false; stopSelf() }
                        moved -> { track(e); speed?.computeCurrentVelocity(1000); snap(Offset(speed?.xVelocity ?: 0f, speed?.yVelocity ?: 0f)) }
                        e.actionMasked == MotionEvent.ACTION_UP && !longPressed && !slid -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onTap() }
                    }
                }
            }
            return true
        }
    }

    /** The bubble is a visible overlay window, which is what lets the service bring the app forward from another app. */
    private fun openApp(intent: Intent) {
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
    }

    /** Let go: the orb goes to the side it was thrown toward. The place is stored at once, so a tap in mid-air still knows where home is. */
    private fun snap(velocity: Offset) {
        val x = BubbleMath.snapX(params.x + (velocity.x * THROW_S).toInt(), sizePx, screenW, margin)
        val y = BubbleMath.clampY(params.y + (velocity.y * THROW_S).toInt(), sizePx, screenH, top = dp(48), bottom = dp(96))
        settings.bubbleX = x; settings.bubbleY = y
        fly(x, y, restSize.toFloat() / sizePx, velocity)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (bubble == null || screenW == turnedW) return
        // the phone was turned: the orb keeps its side, and one that is recording goes to the new middle
        if (settings.bubbleX >= 0) settings.bubbleX = BubbleMath.turnedX(settings.bubbleX, sizePx, turnedW, screenW, margin)
        if (settings.bubbleY >= 0) settings.bubbleY = BubbleMath.clampY(settings.bubbleY, sizePx, screenH, top = dp(48), bottom = dp(96))
        turnedW = screenW
        dock(panelShown); positionChips()
    }

    override fun onDestroy() {
        if (session && controller.state.value is VoiceState.Recording) controller.stop()   // never lose what was said because the bubble went away
        flight?.cancel(); timer?.cancel(); hideTarget(); releaseWake()
        chips?.let { runCatching { wm.removeView(it) } }; chips = null
        hidePanel()
        meeting?.stop(); watch.stop(this); watch.orbShows = false
        bubble?.let { runCatching { wm.removeView(it) } }; bubble = null
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel(); vmStore.clear()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "app.talkto.STOP_BUBBLE"
        const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 3
        private const val CARD_TEXT_PERCENT = 34
        /** How far ahead (seconds) a thrown orb is looked at to pick the side it lands on. */
        private const val THROW_S = 0.12f
        /** A finished dictation shows for this long and then folds away; a failure stays a little longer so it can be read. */
        private const val RESULT_MS = 1_000L
        private const val FAILURE_MS = 3_500L

        /** Starts the bubble if the user has it on and has allowed drawing over other apps. Call only while talkto is on screen. */
        fun ensure(context: Context, settings: SettingsRepository) {
            if (settings.bubbleOn && Settings.canDrawOverlays(context)) start(context)
        }

        fun start(context: Context) { ContextCompat.startForegroundService(context, Intent(context, BubbleService::class.java)) }
        fun stop(context: Context) { context.stopService(Intent(context, BubbleService::class.java)) }
    }
}
