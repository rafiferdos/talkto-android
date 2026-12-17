package app.talkto.bubble

import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.FilePlus
import com.composables.icons.lucide.AudioLines
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.Keyboard
import com.composables.icons.lucide.Mic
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
import android.view.ContextThemeWrapper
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
import app.talkto.voice.Failure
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
    private var target: ComposeView? = null
    private var panel: ComposeView? = null
    private var chips: ComposeView? = null
    private var chipsPhase = Phase.Idle
    private val blurs = ArrayList<Dialog>()
    private lateinit var params: WindowManager.LayoutParams
    private var sizePx = 0
    private var targetActive by mutableStateOf(false)
    private var dragging by mutableStateOf(false)
    private var phase by mutableStateOf(Phase.Idle)
    /** The finished state already acted on (copy, type): the state flow also fires for an unrelated change (keyboard, app in front), which must not type the text again. */
    private var handled: VoiceState? = null
    /** What the result panel says while it is up for a moment. */
    private var resultNote by mutableStateOf<Int?>(null)
    private var watchAt = 0L
    private var watchOn = false
    private var chipsAt = ""
    private var panelProgress by mutableFloatStateOf(0f)
    private var panelShown = false
    private var snapAnim: ValueAnimator? = null
    private var dockAnim: ValueAnimator? = null
    private var panelAnim: ValueAnimator? = null
    private var timer: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var hasMic = false
    private var session = false
    private var inApp = false
    private var keyboardOpen = false
    private var blurOn = false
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
        sizePx = restSize
        params = overlayParams(sizePx, sizePx, touchable = true)
        params.x = (if (settings.bubbleX >= 0) settings.bubbleX else screenW - sizePx - margin).coerceIn(0, (screenW - sizePx).coerceAtLeast(0))
        params.y = (if (settings.bubbleY >= 0) settings.bubbleY else screenH * 35 / 100).coerceIn(0, (screenH - sizePx).coerceAtLeast(0))
        val view = host { BubbleOrb() }
        view.setOnTouchListener(touch())
        wm.addView(view, params)
        bubble = view
        registry.currentState = Lifecycle.State.RESUMED
        scope.launch { controller.live.collect { typer?.onLive(it) } }
        scope.launch { combine(controller.state, AppVisibility.foreground, KeyboardWatch.open) { s, fg, kb -> Triple(s, fg, kb) }.collect { (s, fg, kb) -> keyboardOpen = kb; onState(s, fg) } }
    }

    // ---- the state machine: what the recording is doing decides what is on screen ----

    private fun onState(s: VoiceState, foreground: Boolean) {
        inApp = foreground
        applyVisibility()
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
        val busy = session || phase != Phase.Idle
        bubble?.visibility = if (inApp || (typingOnly && !keyboardOpen && !busy)) View.GONE else View.VISIBLE
    }

    private fun enterPhase(p: Phase) {
        if (phase == p) return
        phase = p
        applyChips()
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

    private fun showPanel() {
        blurOn = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && wm.isCrossWindowBlurEnabled
        val panelH = screenH * PANEL_PERCENT / 100
        if (blurOn && blurs.isEmpty()) { val tint = BubbleMath.bandAlphas(BANDS, BAND_TINT); for ((i, h) in BubbleMath.bandHeights(panelH, BANDS).withIndex()) blurs += blurBand(h, tint[i]) }
        if (panel == null) {
            val p = overlayParams(WindowManager.LayoutParams.MATCH_PARENT, panelH, touchable = true)
            panel = host { PanelContent() }.also { wm.addView(it, p) }
        }
        bubble?.let { wm.removeView(it); wm.addView(it, params) }   // the orb stays above the panel
        panelAnim?.cancel()
        panelAnim = ValueAnimator.ofFloat(panelProgress, 1f).apply {
            duration = 320; interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { a -> panelProgress = a.animatedValue as Float; setBlur(panelProgress) }
            start()
        }
    }

    private fun hidePanel() {
        panelAnim?.cancel()
        panelAnim = ValueAnimator.ofFloat(panelProgress, 0f).apply {
            duration = 220
            addUpdateListener { a -> panelProgress = a.animatedValue as Float; setBlur(panelProgress) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (!panelShown) removePanelWindows() }
            })
            start()
        }
    }

    private fun removePanelWindows() {
        panel?.let { runCatching { wm.removeView(it) } }; panel = null
        for (d in blurs) runCatching { d.dismiss() }
        blurs.clear()
    }

    /** Each band blurs by its own radius (dp, converted to px here): the tallest by under 1 dp and every shorter one by a little more, so the blur fades out instead of ending on a line. */
    private fun setBlur(progress: Float) {
        val radii = BubbleMath.bandRadii(BANDS, BLUR_MAX_DP)
        for ((i, d) in blurs.withIndex()) d.window?.setBackgroundBlurRadius((radii[i] * resources.displayMetrics.density * progress).toInt())
    }

    /** A window with nothing in it that blurs what is behind it, within its own bounds. Several of different heights, stacked, make the top blurrier than the bottom. */
    private fun blurBand(height: Int, tint: Int): Dialog = Dialog(ContextThemeWrapper(this, R.style.Theme_Talkto_Blur)).apply {
        setContentView(View(context))
        window?.apply {
            setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            setGravity(Gravity.TOP)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, height)
            setBackgroundDrawable(ColorDrawable(tint shl 24))   // a blur needs a window that is not completely transparent
            setBackgroundBlurRadius(0)
        }
        setCancelable(false)
        show()
    }

    private fun dock(on: Boolean) {
        val view = bubble ?: return
        snapAnim?.cancel(); dockAnim?.cancel()
        val fromX = params.x; val fromY = params.y; val fromS = sizePx
        val toS = if (on) dockSize else restSize
        val toX = if (on) BubbleMath.dockX(screenW, toS) else if (settings.bubbleX >= 0) settings.bubbleX else screenW - toS - margin
        val toY = if (on) BubbleMath.dockY(screenH, toS, dp(64)) else if (settings.bubbleY >= 0) settings.bubbleY else screenH * 35 / 100
        dockAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380; interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                sizePx = (fromS + (toS - fromS) * f).toInt()
                params.width = sizePx; params.height = sizePx
                params.x = (fromX + (toX - fromX) * f).toInt(); params.y = (fromY + (toY - fromY) * f).toInt()
                runCatching { wm.updateViewLayout(view, params) }
                if (chips != null) positionChips()
            }
            start()
        }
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
            val above = params.y - dp(60)
            p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            p.x = 0; p.y = if (above > statusBarPx) above else params.y + sizePx + dp(8)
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
            level = rec?.level ?: 0f,
            modifier = Modifier.fillMaxSize(),
            mode = when { state is VoiceState.Transcribing -> OrbMode.Thinking; rec != null && !rec.paused -> OrbMode.Listening; else -> OrbMode.Idle },
            tone = live.segments.lastOrNull()?.tone,
            palette = OrbLook.paletteOf(palette),
            pulse = live.segments.size,
            animate = busy || dragging,   // a parked bubble is a still picture: it costs no battery over other apps
        )
    }

    /** The top of the screen: a heavy blur under a black scrim that is darkest at the top and fades to nothing lower down, with the sentences on it. Tap it to stop (or to put the result away). */
    @Composable
    private fun PanelContent() {
        val live by controller.live.collectAsStateWithLifecycle()
        val state by controller.state.collectAsStateWithLifecycle()
        val modelNote by controller.modelNote.collectAsStateWithLifecycle()
        val scrim = if (blurOn) 0.96f else 0.98f
        val caption = when (val s = state) {
            is VoiceState.Recording -> stringResource(if (s.paused) R.string.live_paused else R.string.bubble_listening)
            VoiceState.Transcribing -> stringResource(R.string.bubble_working)
            is VoiceState.Done -> stringResource(resultNote ?: R.string.bubble_saved)
            is VoiceState.Failed -> stringResource(when (s.kind) { Failure.TooShort -> R.string.voice_error_short; Failure.Silent -> R.string.voice_error_silent; Failure.Empty -> R.string.voice_error_empty; Failure.Engine -> R.string.voice_error_engine; Failure.Language -> R.string.voice_error_language; else -> R.string.voice_error_mic })
            VoiceState.NoModel -> stringResource(R.string.bubble_no_model)
            VoiceState.Idle -> ""
        }
        val density = androidx.compose.ui.platform.LocalDensity.current
        // The words must stay where the scrim is still dark (the top half): the text box ends there, whatever the font size.
        val textMax = with(density) { (screenH * PANEL_PERCENT / 100 * 0.5f).toDp() - (statusBarPx.toDp() + 12.dp + 34.dp) }.coerceAtLeast(96.dp)
        Box(
            Modifier.fillMaxSize().alpha(panelProgress)
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = scrim), 0.3f to Color.Black.copy(alpha = scrim * 0.9f), 0.55f to Color.Black.copy(alpha = scrim * 0.55f), 0.8f to Color.Black.copy(alpha = scrim * 0.18f), 1f to Color.Transparent))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    when (phase) { Phase.Listening -> controller.stop(); Phase.Result -> dismissResult(); else -> Unit }
                }.testTag("bubble-panel"),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = with(density) { statusBarPx.toDp() } + 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(caption, color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                app.talkto.ui.voice.VoiceModelChip(modelNote, Color.White.copy(alpha = 0.6f))
                ToneSentences(live, 30.sp, Color.White, Modifier.fillMaxWidth().heightIn(max = textMax), fadeTop = false)
            }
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

    @Composable
    private fun DismissTarget() {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.scale(if (targetActive) 1.25f else 1f).background(if (targetActive) Color(0xFFE5484D) else Color.Black.copy(alpha = 0.55f), CircleShape).fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { Icon(Lucide.X, null, tint = Color.White) }
        }
    }

    private val targetSize get() = dp(64)
    private val targetX get() = screenW / 2
    private val targetY get() = screenH - dp(96)

    private fun showTarget() {
        if (target != null) return
        val p = overlayParams(targetSize, targetSize, touchable = false).apply { x = targetX - targetSize / 2; y = targetY - targetSize / 2 }
        target = host { DismissTarget() }.also { wm.addView(it, p) }
    }

    private fun hideTarget() { target?.let { runCatching { wm.removeView(it) } }; target = null; targetActive = false }

    // ---- touch: tap talks, long-press is a menu (or pause), a drag parks the orb ----

    private fun onTap() {
        when (phase) {
            Phase.Idle -> startListening()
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
        private fun canDrag() = phase == Phase.Idle || phase == Phase.Menu

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnim?.cancel()
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false; longPressed = false; slid = false
                    v.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (!canDrag()) { if (hypot(dx, dy) > slop) { slid = true; v.removeCallbacks(longPress) }; return true }
                    if (!moved && hypot(dx, dy) > slop) { moved = true; dragging = true; v.removeCallbacks(longPress); if (phase == Phase.Menu) closeMenu(); showTarget() }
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
                        moved -> snap()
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

    private fun snap() {
        val view = bubble ?: return
        val toX = BubbleMath.snapX(params.x, sizePx, screenW, margin)
        val toY = BubbleMath.clampY(params.y, sizePx, screenH, top = dp(48), bottom = dp(96))
        val fromX = params.x; val fromY = params.y
        snapAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240; interpolator = DecelerateInterpolator(2f)
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                params.x = (fromX + (toX - fromX) * f).toInt(); params.y = (fromY + (toY - fromY) * f).toInt()
                runCatching { wm.updateViewLayout(view, params) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { settings.bubbleX = params.x; settings.bubbleY = params.y } })
            start()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble?.let { params.x = params.x.coerceIn(0, (screenW - sizePx).coerceAtLeast(0)); params.y = params.y.coerceIn(0, (screenH - sizePx).coerceAtLeast(0)); runCatching { wm.updateViewLayout(it, params) } }
    }

    override fun onDestroy() {
        if (session && controller.state.value is VoiceState.Recording) controller.stop()   // never lose what was said because the bubble went away
        snapAnim?.cancel(); dockAnim?.cancel(); panelAnim?.cancel(); timer?.cancel(); hideTarget(); releaseWake()
        chips?.let { runCatching { wm.removeView(it) } }; chips = null
        removePanelWindows()
        bubble?.let { runCatching { wm.removeView(it) } }; bubble = null
        registry.currentState = Lifecycle.State.DESTROYED
        scope.cancel(); vmStore.clear()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "app.talkto.STOP_BUBBLE"
        const val CHANNEL = "bubble"
        private const val NOTIFICATION_ID = 3
        private const val BANDS = 16
        private const val BLUR_MAX_DP = 12f   // the shortest band; see BubbleMath.bandRadii
        private const val BAND_TINT = 10     // of 255, at the shortest band
        private const val PANEL_PERCENT = 62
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
