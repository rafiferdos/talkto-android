package app.talkto.bubble

import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.FilePlus
import com.composables.icons.lucide.EyeOff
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
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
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
import app.talkto.design.StrandsOrb
import app.talkto.design.TalktoTheme
import app.talkto.design.ToneSentences
import app.talkto.model.BubbleMath
import app.talkto.model.OrbLook
import app.talkto.model.OrbMode
import app.talkto.ui.settings.SettingsRepository
import app.talkto.voice.Failure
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
 * with its emoji. Tap the orb again to stop: the note is saved and copied, with Copy / Open note / Undo for a few seconds.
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
    private var copied by mutableStateOf(false)
    private var lastDone: VoiceState.Done? = null
    /** The note made by "Save as note" on the result chips (a dictation from the bubble is only in the history until then). */
    private var savedNoteId by mutableStateOf(0L)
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
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(getString(R.string.bubble_notification_title)).setContentText(getString(R.string.bubble_notification_text))
            .setOngoing(false).setOnlyAlertOnce(true).addAction(0, getString(R.string.bubble_hide), hide).build()   // can be swiped away; the bubble keeps working
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private val screenW get() = resources.displayMetrics.widthPixels
    private val screenH get() = resources.displayMetrics.heightPixels
    private val margin get() = dp(8)
    private val statusBarPx get() = resources.getIdentifier("status_bar_height", "dimen", "android").let { if (it > 0) resources.getDimensionPixelSize(it) else dp(32) }
    private val dockSize get() = dp(96)

    private fun overlayParams(w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun host(content: @Composable () -> Unit) = ComposeView(this).apply {
        setViewTreeLifecycleOwner(this@BubbleService); setViewTreeSavedStateRegistryOwner(this@BubbleService); setViewTreeViewModelStoreOwner(this@BubbleService)
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent { TalktoTheme(settings.theme.value) { androidx.compose.runtime.CompositionLocalProvider(app.talkto.design.LocalOrbPrefs provides settings.orb.value) { content() } } }
    }

    private fun addBubble() {
        sizePx = dp(OrbLook.sizeDip(settings.bubbleSize))
        params = overlayParams(sizePx, sizePx, touchable = true)
        params.x = if (settings.bubbleX >= 0) settings.bubbleX else screenW - sizePx - margin
        params.y = if (settings.bubbleY >= 0) settings.bubbleY else screenH * 35 / 100
        val view = host { BubbleOrb() }
        view.setOnTouchListener(touch())
        wm.addView(view, params)
        bubble = view
        registry.currentState = Lifecycle.State.RESUMED
        scope.launch { combine(controller.state, AppVisibility.foreground, KeyboardWatch.open) { s, fg, kb -> Triple(s, fg, kb) }.collect { (s, fg, kb) -> keyboardOpen = kb; onState(s, fg) } }
    }

    // ---- the state machine: what the recording is doing decides what is on screen ----

    private fun onState(s: VoiceState, foreground: Boolean) {
        inApp = foreground
        applyVisibility()
        when (s) {
            is VoiceState.Recording -> { session = true; timer?.cancel(); enterPhase(Phase.Listening) }
            VoiceState.Transcribing -> { session = true; timer?.cancel(); enterPhase(Phase.Working) }
            is VoiceState.Done -> {
                if (session && !foreground) {
                    lastDone = s; savedNoteId = 0
                    val said = controller.lastText.ifBlank { controller.live.value.noteText() }
                    copyToClipboard(said); copied = true
                    // With the keyboard watcher on, the words also land in the field you were typing in (never a password field).
                    if (settings.typeIntoField && said.isNotBlank() && s.noteId == 0L) KeyboardWatch.insert(said)
                    enterPhase(Phase.Result); autoDismiss(7_000)
                } else { session = false; enterPhase(Phase.Idle) }
                releaseWake()
            }
            is VoiceState.Failed, VoiceState.NoModel -> {
                if (session && !foreground) { lastDone = null; enterPhase(Phase.Result); autoDismiss(6_000) } else { session = false; enterPhase(Phase.Idle) }
                releaseWake()
            }
            VoiceState.Idle -> { session = false; releaseWake(); if (phase != Phase.Menu) enterPhase(Phase.Idle) }
        }
        applyPanel()
    }

    /**
     * The orb shows unless talkto itself is in front. In "only while typing" mode it also needs an open keyboard, except while a
     * dictation is going on (listening, working, result), and when the keyboard watcher is not switched on (so the bubble never just vanishes).
     */
    private fun applyVisibility() {
        val typingOnly = settings.bubbleMode == "typing" && KeyboardWatch.isEnabled(this)
        val busy = session || phase != Phase.Idle
        bubble?.visibility = if (inApp || (typingOnly && !keyboardOpen && !busy)) View.GONE else View.VISIBLE
    }

    private fun enterPhase(p: Phase) {
        if (phase == p) return
        phase = p
        if (p != Phase.Result) copied = false
        applyChips()
    }

    private fun autoDismiss(ms: Long) { timer?.cancel(); timer = scope.launch { delay(ms); dismissResult() } }

    private fun dismissResult() { timer?.cancel(); controller.acknowledge(); session = false; enterPhase(Phase.Idle); applyPanel() }

    private fun startListening() {
        if (!hasMic) {
            runCatching { startActivity(Intent(this, VoiceTrampolineActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)) }
            return
        }
        acquireWake()
        if (!controller.startHere()) releaseWake()
    }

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
        val panelH = screenH * 55 / 100
        if (blurOn && blurs.isEmpty()) for (h in BubbleMath.bandHeights(panelH, BANDS)) blurs += blurBand(h)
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

    private fun setBlur(progress: Float) { for (d in blurs) d.window?.setBackgroundBlurRadius((BLUR_PER_BAND * progress).toInt()) }

    /** A window with nothing in it that blurs what is behind it, within its own bounds. Several of different heights, stacked, make the top blurrier than the bottom. */
    private fun blurBand(height: Int): Dialog = Dialog(ContextThemeWrapper(this, R.style.Theme_Talkto_Blur)).apply {
        setContentView(View(context))
        window?.apply {
            setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
            setGravity(Gravity.TOP)
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, height)
            setBackgroundDrawable(ColorDrawable(0x0A000000))   // a blur needs a window that is not completely transparent
            setBackgroundBlurRadius(0)
        }
        setCancelable(false)
        show()
    }

    private fun dock(on: Boolean) {
        val view = bubble ?: return
        snapAnim?.cancel(); dockAnim?.cancel()
        val fromX = params.x; val fromY = params.y; val fromS = sizePx
        val toS = if (on) dockSize else dp(OrbLook.sizeDip(settings.bubbleSize))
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
        val show = phase == Phase.Menu || (panelShown && (phase == Phase.Listening || phase == Phase.Result))
        // A window sized for two chips cannot grow to three: a new phase gets a new window.
        if (!show || chipsPhase != phase) { chips?.let { runCatching { wm.removeView(it) } }; chips = null }
        if (!show) return
        if (chips == null) {
            chipsPhase = phase
            val p = overlayParams(screenW - dp(16), WindowManager.LayoutParams.WRAP_CONTENT, touchable = true)
            chips = host { Chips() }.also { wm.addView(it, p) }
        }
        positionChips()
    }

    private fun positionChips() {
        val v = chips ?: return
        val p = v.layoutParams as? WindowManager.LayoutParams ?: return
        val above = params.y - dp(60)
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        p.x = 0; p.y = if (above > statusBarPx) above else params.y + sizePx + dp(8)
        runCatching { wm.updateViewLayout(v, p) }
    }

    // ---- what is drawn ----

    @Composable
    private fun BubbleOrb() {
        val state by controller.state.collectAsStateWithLifecycle()
        val live by controller.live.collectAsStateWithLifecycle()
        val rec = state as? VoiceState.Recording
        val busy = rec != null || state is VoiceState.Transcribing
        StrandsOrb(
            level = rec?.level ?: 0f,
            modifier = Modifier.fillMaxSize(),
            mode = when { state is VoiceState.Transcribing -> OrbMode.Thinking; rec != null && !rec.paused -> OrbMode.Listening; else -> OrbMode.Idle },
            tone = live.segments.lastOrNull()?.tone,
            palette = OrbLook.paletteOf(settings.orbPalette),
            pulse = live.segments.size,
            animate = busy || dragging,   // a parked bubble is a still picture: it costs no battery over other apps
        )
    }

    /** The top of the screen: a black gradient that fades to nothing at the middle, with the sentences on it. Tap it to stop (or to put the result away). */
    @Composable
    private fun PanelContent() {
        val live by controller.live.collectAsStateWithLifecycle()
        val state by controller.state.collectAsStateWithLifecycle()
        val scrim = if (blurOn) 0.88f else 0.97f
        val caption = when (val s = state) {
            is VoiceState.Recording -> stringResource(if (s.paused) R.string.live_paused else R.string.bubble_listening)
            VoiceState.Transcribing -> stringResource(R.string.bubble_working)
            is VoiceState.Done -> stringResource(if (s.cleanupNote != null) R.string.bubble_saved_no_cleanup else R.string.bubble_saved)
            is VoiceState.Failed -> stringResource(when (s.kind) { Failure.TooShort -> R.string.voice_error_short; Failure.Silent -> R.string.voice_error_silent; Failure.Empty -> R.string.voice_error_empty; else -> R.string.voice_error_mic })
            VoiceState.NoModel -> stringResource(R.string.bubble_no_model)
            VoiceState.Idle -> ""
        }
        Box(
            Modifier.fillMaxSize().alpha(panelProgress)
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = scrim), 0.55f to Color.Black.copy(alpha = scrim * 0.62f), 1f to Color.Transparent))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    when (phase) { Phase.Listening -> controller.stop(); Phase.Result -> dismissResult(); else -> Unit }
                }.testTag("bubble-panel"),
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = with(androidx.compose.ui.platform.LocalDensity.current) { statusBarPx.toDp() } + 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(caption, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
                ToneSentences(live, 30.sp, Color.White, Modifier.fillMaxWidth().heightIn(max = 420.dp), fadeTop = false)
            }
        }
    }

    @Composable
    private fun Chips() {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            when (phase) {
                Phase.Listening -> {
                    val rec = controller.state.collectAsStateWithLifecycle().value as? VoiceState.Recording
                    val paused = rec?.paused == true
                    Chip(Lucide.Trash2, stringResource(R.string.bubble_discard), "bubble-discard") { controller.discard() }
                    Chip(if (paused) Lucide.Play else Lucide.Pause, stringResource(if (paused) R.string.bubble_resume else R.string.bubble_pause), "bubble-pause") { if (paused) controller.resume() else controller.pause() }
                }
                Phase.Result -> {
                    val failed = controller.state.collectAsStateWithLifecycle().value.let { it is VoiceState.Failed || it == VoiceState.NoModel }
                    if (failed) {
                        Chip(Lucide.X, stringResource(R.string.voice_dismiss), "bubble-dismiss") { dismissResult() }
                    } else {
                        Chip(if (copied) Lucide.Check else Lucide.Copy, stringResource(if (copied) R.string.bubble_copied else R.string.bubble_copy), "bubble-copy") { copyToClipboard(controller.lastText.ifBlank { controller.live.value.noteText() }); copied = true }
                        val done = lastDone
                        val noteId = savedNoteId.takeIf { it != 0L } ?: done?.noteId?.takeIf { it != 0L }
                        if (noteId != null) {
                            Chip(Lucide.ExternalLink, stringResource(R.string.bubble_open_note), "bubble-open") { dismissResult(); openApp(Intent(this@BubbleService, MainActivity::class.java).putExtra(LaunchRequest.EXTRA_NOTE_ID, noteId)) }
                        } else if (done != null) {
                            Chip(Lucide.FilePlus, stringResource(R.string.bubble_save_note), "bubble-save") { timer?.cancel(); scope.launch { savedNoteId = controller.saveAsNote(done.dictationId) ?: 0L; autoDismiss(7_000) } }
                        }
                        if (done != null && savedNoteId == 0L) Chip(Lucide.Undo2, stringResource(R.string.bubble_undo), "bubble-undo") { scope.launch { controller.undo(done); dismissResult() } }
                    }
                }
                Phase.Menu -> {
                    Chip(Lucide.Mic, stringResource(R.string.bubble_menu_new), "bubble-menu-new") { closeMenu(); openApp(Intent(this@BubbleService, MainActivity::class.java).setAction(LaunchRequest.ACTION_START_VOICE).putExtra(LaunchRequest.EXTRA_TOKEN, LaunchRequest.token(this@BubbleService))) }
                    Chip(Lucide.ExternalLink, stringResource(R.string.bubble_menu_open), "bubble-menu-open") { closeMenu(); openApp(Intent(this@BubbleService, MainActivity::class.java)) }
                    Chip(Lucide.EyeOff, stringResource(R.string.bubble_menu_hide), "bubble-menu-hide") { settings.bubbleOn = false; stopSelf() }
                }
                else -> Unit
            }
        }
    }

    @Composable
    private fun Chip(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
        Surface(
            Modifier.testTag(tag).clickable(onClick = onClick), shape = CircleShape, color = Color(0xE6151922), contentColor = Color.White,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)), shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, Modifier.size(18.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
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
        private fun canDrag() = phase == Phase.Idle || phase == Phase.Menu

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnim?.cancel()
                    downX = e.rawX; downY = e.rawY; startX = params.x; startY = params.y; moved = false; longPressed = false
                    v.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!canDrag()) return true
                    val dx = e.rawX - downX; val dy = e.rawY - downY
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
                        e.actionMasked == MotionEvent.ACTION_UP && !longPressed -> { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onTap() }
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

    override fun onDestroy() {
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
        private const val BANDS = 12
        private const val BLUR_PER_BAND = 8

        /** Starts the bubble if the user has it on and has allowed drawing over other apps. Call only while talkto is on screen. */
        fun ensure(context: Context, settings: SettingsRepository) {
            if (settings.bubbleOn && Settings.canDrawOverlays(context)) start(context)
        }

        fun start(context: Context) { ContextCompat.startForegroundService(context, Intent(context, BubbleService::class.java)) }
        fun stop(context: Context) { context.stopService(Intent(context, BubbleService::class.java)) }
    }
}
